package com.scriptura.metropulse.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scriptura.metropulse.core.CrashBox
import com.scriptura.metropulse.core.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/* In-app OTA updates: the app polls its own GitHub releases for a newer build.
 * Android installs the downloaded APK via the system installer; iOS opens the
 * release page in Safari (unsigned dev IPAs must be sideloaded). */

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data object Available : UpdateStatus
    data object Downloading : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

data class AppRelease(
    val tag: String,
    val version: String?,
    val buildId: String?,
    val releaseUrl: String,
    val apkUrl: String?,
    val ipaUrl: String?,
)

object UpdateCenter {
    /* v1.56.0: this repo is Pedal — the fork left the updater pointed at
     * Scriptura, so every in-app check compared (and installed!) the OTHER
     * repo's releases. A Pedal 1.39.x install was silently OTA-updated to
     * Scriptura's MetroPulse 1.55.0 build (same package id + same signing
     * key), wiping whatever Pedal-only feature had just shipped — that is
     * exactly how the Home Quick Access Music Theory tile "disappeared"
     * from the phone. Update checks now target SaugatXthaa/Pedal. */
    private const val REPO = "SaugatXthaa/Pedal"
    private const val RELEASES_API = "https://api.github.com/repos/$REPO/releases"

    /* Auto-check defaults OFF (v1.26.2): the launch OTA check was the app's
     * ONLY network request in the first 12 seconds — and the with-internet
     * kill reports line up with that window ("crashes when there is internet
     * connection"). iOS validates a sideloaded profile against Apple's
     * servers when the device is online, and an app network request inside
     * that window drags the app into the validation (v1.9.x on-device
     * evidence: the killed run's LAST request was the OTA check; the same
     * app ran flawlessly in Airplane Mode). Zero launch-time traffic is the
     * only app-side lever that removes that window entirely: updates are
     * checked when the user opens Settings → Check now, or flips
     * "Automatic" there. */
    var autoCheck by mutableStateOf(false)
        private set
    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set
    var release by mutableStateOf<AppRelease?>(null)
        private set
    var showPrompt by mutableStateOf(false)
        private set

    private var settings: SettingsStore? = null
    private val mutex = Mutex()

    /** Call once at app start; loads the persisted automatic-check preference.
     *  The persisted default stays OFF — a fresh install must make zero
     *  network requests at launch (with-internet kill window). */
    fun attach(settings: SettingsStore) {
        if (this.settings != null) return
        this.settings = settings
        autoCheck = settings.getString("updAuto")?.toBooleanStrictOrNull() ?: false
    }

    /** Toggles the persisted automatic-check preference. */
    fun toggleAutoCheck() {
        autoCheck = !autoCheck
        settings?.putString("updAuto", autoCheck.toString())
    }

    fun dismissPrompt() {
        showPrompt = false
    }

    fun maybeShowPrompt() {
        if (status is UpdateStatus.Available) showPrompt = true
    }

    /** Queries GitHub and compares VERSION NUMBERS.
     *  The prompt must only fire when the newest published version is
     *  strictly greater than the installed one — same-version builds
     *  (dev-build refreshes) never nag.
     *
     *  v1.9.9 hardening (network-triggered kill window): the whole check
     *  runs on Dispatchers.Default — never the UI thread — and the fetch
     *  uses /releases/latest (a few KB) instead of the ~100 KB 30-release
     *  array, shrinking the online parse window by orders of magnitude. */
    suspend fun check() = withContext(Dispatchers.Default) {
        mutex.withLock {
            status = UpdateStatus.Checking
            // never let a failed check abort the app: this runs inside a root
            // LaunchedEffect on every launch — an uncaught exception there
            // crashes the whole process instead of just skipping the update.
            // Throwable (not Exception): a Kotlin/Native Error subclass must
            // never escape a startup coroutine either.
            try {
                // forensic marker: the exact instant the first network request
                // of the session goes out (Android actual of markStage is a
                // no-op)
                CrashBox.markStage("ota-net")
                val json = httpGetString("$RELEASES_API/latest", 15_000)
                CrashBox.markStage("ota-recv")
                val rels = if (json.isNullOrBlank()) {
                    emptyList()
                } else {
                    // bracket the parse with markers on BOTH sides: a report
                    // whose last stage is ota-recv proves the process died in
                    // the microsecond window before parsing even started (an
                    // external kill), while a death at ota-parse would point
                    // inside the parser (it can't throw — runCatching below —
                    // so only a hard native fault could land there).
                    CrashBox.markStage("ota-parse")
                    runCatching { parseAllReleases(json) }.getOrDefault(emptyList())
                }
                CrashBox.markStage("ota-parsed")
                if (rels.isEmpty()) {
                    status = UpdateStatus.Failed("Couldn't reach GitHub releases — check your connection.")
                    /* v1.39.3: mark ota-done BEFORE the early return — the
                     * offline failure path used to leave the forensic
                     * timeline inside the OTA window (last stage ota-parsed),
                     * misattributing later silent kills to the network call. */
                    CrashBox.markStage("ota-done")
                    return@withLock
                }
                // pick the release carrying the highest version number
                val best = rels.maxByOrNull { parseVersion(it.version) ?: -1 }
                release = best
                val latest = best?.version?.let(::parseVersion)
                val current = parseVersion(BuildInfo.VERSION_NAME)
                status = if (latest != null && current != null && latest > current) {
                    UpdateStatus.Available
                } else {
                    release = null // nothing actionable — hide the INSTALL affordances too
                    UpdateStatus.UpToDate
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                /* v1.39.3: the caller wraps check() in withTimeoutOrNull — the
                 * TimeoutCancellationException used to land here and be
                 * mislabelled "couldn't reach GitHub" (and the withLock body
                 * kept running on the IO thread). Rethrow so cancellation
                 * behaves as cancellation. */
                throw c
            } catch (t: Throwable) {
                status = UpdateStatus.Failed("Couldn't reach GitHub releases — check your connection.")
            }
            // forensic marker: the OTA check survived its network window.
            // Without this the last stage stays "ota-net" and every later
            // silent kill reads as if it happened during the network call.
            CrashBox.markStage("ota-done")
        }
    }

    /** Numeric encoding of "major.minor.patch" for ordering; null when
     *  unparseable. Encoded as major*1e6 + minor*1e3 + patch. */
    private fun parseVersion(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("v").removePrefix("V")
        val parts = clean.split(".")
        if (parts.isEmpty() || parts.any { it.toIntOrNull() == null }) return null
        fun p(i: Int) = parts.getOrNull(i)?.toIntOrNull() ?: 0
        return p(0) * 1_000_000 + p(1) * 1_000 + p(2)
    }

    /** Android: downloads the APK and hands it to the system installer.
     *  iOS: opens the GitHub release page in Safari. */
    suspend fun install() {
        val rel = release ?: return
        status = UpdateStatus.Downloading
        val error = performUpdateInstall(rel.releaseUrl, rel.apkUrl ?: rel.releaseUrl)
        status = if (error == null) UpdateStatus.Available else UpdateStatus.Failed(error)
    }

    fun openReleasePage() {
        release?.let { openInBrowser(it.releaseUrl) }
            ?: openInBrowser("https://github.com/$REPO/releases")
    }

    /** Human-readable status for the settings sheet. */
    fun statusLine(): String = when (val s = status) {
        UpdateStatus.Idle -> "Tap CHECK NOW to look for a newer build."
        UpdateStatus.Checking -> "Checking for updates…"
        UpdateStatus.UpToDate -> "You're on the latest build (v${BuildInfo.VERSION_NAME})."
        UpdateStatus.Available -> "Version ${release?.version ?: "unknown"} is ready to install"
        UpdateStatus.Downloading -> "Downloading update…"
        is UpdateStatus.Failed -> s.message
    }

    /* ── release JSON parsing (kept dependency-free on purpose) ── */

    private fun parseAllReleases(json: String): List<AppRelease> =
        releaseObjects(json).mapNotNull(::releaseFromObject)

    private fun releaseFromObject(obj: String): AppRelease? {
        val tag = jsonStringField(obj, "tag_name") ?: return null
        /* v1.39.3: drafts/prereleases flag is a JSON BOOLEAN ("draft": false)
         * — the old string-only matcher never matched it; check both shapes. */
        if (Regex("\"draft\"\\s*:\\s*true").containsMatchIn(obj)) return null
        val body = jsonStringField(obj, "body")
        val releaseUrl = jsonStringField(obj, "html_url") ?: "https://github.com/$REPO/releases"
        // tagged releases (v1.2.1) carry the version in the tag itself;
        // the rolling dev-build prerelease carries it in the notes body.
        val version = if (tag.matches(Regex("v?[0-9]+(\\.[0-9]+)+"))) {
            tag.removePrefix("v").removePrefix("V")
        } else {
            body?.let { Regex("Version:\\s*v?([0-9]+(\\.[0-9]+)+)").find(it)?.groupValues?.get(1) }
        }
        val buildId = body?.let { Regex("Build ID:\\s*([A-Za-z0-9._-]+)").find(it)?.groupValues?.get(1) }
        val apkUrls = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"")
            .findAll(obj).map { it.groupValues[1] }.toList()
        val ipaUrls = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.ipa)\"")
            .findAll(obj).map { it.groupValues[1] }.toList()
        // Prefer the matching signed release APK for OTA (stable signature across
        // builds; the dev-build can carry stale assets from older versions).
        fun pick(urls: List<String>, signedHint: String?) =
            urls.firstOrNull { u ->
                version != null && u.contains(version) &&
                    !u.contains("unsigned") && !u.contains("debug") &&
                    (signedHint == null || (u.contains(signedHint) && !u.contains("unsigned")))
            }
            ?: urls.firstOrNull { u -> version != null && u.contains(version) && !u.contains("debug") }
            ?: urls.firstOrNull { !it.contains("unsigned") && !it.contains("debug") }
            ?: urls.firstOrNull()
        val apkUrl = pick(apkUrls, null)
        // Prefer the fully signed IPA when present.
        val ipaUrl = ipaUrls.firstOrNull { u ->
            version != null && u.contains(version) && u.contains("signed") && !u.contains("unsigned")
        } ?: pick(ipaUrls, null)
        return AppRelease(
            tag = tag,
            version = version,
            buildId = buildId,
            releaseUrl = releaseUrl,
            apkUrl = apkUrl,
            ipaUrl = ipaUrl,
        )
    }

    private fun jsonStringField(json: String, key: String): String? {
        val m = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json) ?: return null
        /* v1.39.3: single-pass un-escape — the old sequential replace chain
         * corrupted a literal \\n (escaped backslash + n) into a real
         * newline, and dropped \r \t \/ entirely. */
        val raw = m.groupValues[1]
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val n = raw[i + 1]) {
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '/' -> { out.append('/'); i += 2 }
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'b' -> { out.append('\b'); i += 2 }
                    'f' -> { out.append('\u000C'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length + 1 && i + 6 <= raw.length) {
                            val hex = raw.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) { out.append(code.toChar()); i += 6 }
                            else { out.append(n); i += 2 }
                        } else { out.append(n); i += 2 }
                    }
                    else -> { out.append(n); i += 2 }
                }
            } else {
                out.append(c); i++
            }
        }
        return out.toString()
    }

    /** Slices the top-level objects out of a JSON array. String-aware: GitHub
     *  embeds literal {/...} URL templates inside strings, so a naive backward
     *  brace scan would start mid-string and slice garbage. */
    private fun releaseObjects(json: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var objStart = -1
        var inString = false
        var i = 0
        while (i < json.length) {
            val c = json[i]
            if (inString) {
                if (c == '\\') i++ else if (c == '"') inString = false
            } else when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) objStart = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && objStart >= 0) {
                        out.add(json.substring(objStart, i + 1))
                        objStart = -1
                    }
                }
            }
            i++
        }
        return out
    }
}
