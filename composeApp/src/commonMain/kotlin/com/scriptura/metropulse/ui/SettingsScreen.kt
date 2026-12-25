package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.bible.BIBLE_TRANSLATIONS
import com.scriptura.metropulse.bible.BibleRepo
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.core.setKeepScreenAwake
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.update.UpdateCenter
import kotlinx.coroutines.launch

/* Settings — exact port of the web Settings screen (q6, opened from the
 * header gear via W6): Account, App Language, App Theme (the COLD BLUES /
 * METAL palettes + Light/Dark that drive the MetroPulse metronome),
 * Always On Display, Bible Translations (offline, bundled) and App
 * Updates. Font Size and My Notes were removed on user request — the
 * reader keeps its own in-page font-size control (font_size store key). */

@Composable
fun SettingsScreen(
    store: ScripturaStore,
    dark: Boolean,
    onClose: () -> Unit,
    onSetDark: (Boolean) -> Unit,
    onSetPal: (String) -> Unit,
    onSetAppLang: (String?) -> Unit,
    onOpenChapter: (String, Int) -> Unit,
) {
    scripturaTheme(dark)
    val scope = rememberCoroutineScope()

    var appLang by remember { mutableStateOf(store.getString("app_lang")?.takeIf { it == "en" || it == "ne" } ?: "auto") }
    var metroPal by remember { mutableStateOf(store.getString("pal") ?: "cold") }
    var metroMode by remember { mutableStateOf(store.getString("theme") ?: "dark") }
    // keep the chips in sync with the app theme when it changes elsewhere
    LaunchedEffect(dark) { metroMode = if (dark) "dark" else "light" }
    var alwaysOn by remember { mutableStateOf(store.getString("always_on")?.toBooleanStrictOrNull() ?: false) }
    var showTranslations by remember { mutableStateOf(false) }
    var showUpdates by remember { mutableStateOf(false) }
    var updateTick by remember { mutableIntStateOf(0) }

    /* BACK GESTURE (user request): the settings screen closes its own layers
     * first — the App Updates sheet, then the full-screen Translations
     * picker — before the App root's handler pops back to the previous tab. */
    ScBackHandler(enabled = showUpdates) { showUpdates = false }
    ScBackHandler(enabled = showTranslations) { showTranslations = false }

    if (showTranslations) {
        TranslationsScreen(dark, onClose = { showTranslations = false })
        return
    }

    // keep the status line fresh while the updates sheet is open
    /* v1.39.3: the 800 ms polling loop was REMOVED — UpdateCenter.status is
     * already Compose-observed state, so the poll only forced a full-screen
     * recomposition ~1.25×/s for nothing. */

    Column(
        Modifier
            .fillMaxSize()
            .background(scColors().background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 48.dp),
    ) {
        // header (web: X + "Settings")
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, onClose, size = 36.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                ne("Settings", "सेटिङहरू"),
                fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().foreground,
            )
        }

        Column(Modifier.padding(horizontal = 16.dp)) {
            // ── Account/login rows REMOVED (user, v1.28.0: "remove login
            //    options from settings menu") — the offline build has no
            //    backend, so the Continue-with-Google/Facebook/Apple rows and
            //    the sign-in hint only dangled dead UI in the settings menu.

SettingsDivider()

            // ── App Language (web: English / नेपाली) ──
            // "auto" = follow the active Bible translation's language (the
            // default the user asked for: picking a Nepali bible makes the
            // WHOLE app Nepali); explicit English/Nepali force the language.
            ScSectionHeader(title = ne("App Language", "एप भाषा"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    null to ("Auto" to "स्वतः"),
                    "en" to ("English" to "English"),
                    "ne" to ("नेपाली" to "नेपाली"),
                ).forEach { (id, pair) ->
                    val sel = appLang == (id ?: "auto")
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) scColors().primary else scColors().border, RoundedCornerShape(10.dp))
                            .background(if (sel) scColors().primary.copy(alpha = 0.1f) else Color.Transparent)
                            .clickable {
                                appLang = id ?: "auto"
                                onSetAppLang(id)
                            }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(pair.first, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
                        Text(pair.second, fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg)
                    }
                }
            }

SettingsDivider()

            // ── App Theme (web: palettes + mode — the metronome palette keys) ──
            ScSectionHeader(title = ne("App Theme", "एप थिम"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("cold" to ("COLD BLUES" to Color(0xFF7B6FEA)), "metal" to ("METAL" to Color(0xFF8FE7F7))).forEach { (id, pair) ->
                    val sel = metroPal == id
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) scColors().primary else scColors().border, RoundedCornerShape(10.dp))
                            .background(if (sel) scColors().primary.copy(alpha = 0.1f) else Color.Transparent)
                            .clickable {
                                metroPal = id
                                store.putString("pal", id)
                                // drives the WHOLE app (every tab, settings and
                                // all options) through the App-root palette —
                                // the old code only wrote a key the metronome
                                // read, so COLD BLUES / METAL changed nothing
                                // outside the metronome dial
                                onSetPal(id)
                            }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(pair.second))
                        Spacer(Modifier.width(8.dp))
                        Text(pair.first, fontFamily = ScBody, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp.trackedFor(pair.first), color = scColors().foreground)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("light" to ne("LIGHT", "उज्यालो"), "dark" to ne("DARK", "अँध्यारो")).forEach { (id, label) ->
                    val sel = metroMode == id
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) scColors().primary else scColors().border, RoundedCornerShape(10.dp))
                            .background(if (sel) scColors().primary.copy(alpha = 0.1f) else Color.Transparent)
                            .clickable {
                                metroMode = id
                                store.putString("theme", id)
                                // drives the WHOLE app + tuner (the old code only
                                // wrote a key the metronome read — the app itself
                                // never changed, and the tuner stayed light)
                                onSetDark(id == "dark")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp.trackedFor(label), color = scColors().foreground)
                    }
                }
            }

SettingsDivider()

            // ── Always On Display (web nk switch) ──
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ne("Always On Display", "सधैँ खुला डिस्प्ले"), fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                    Text(ne("Keep screen awake while reading", "पढ्दा स्क्रिन खुला राख्नुहोस्"), fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg)
                }
                ToggleSwitch(alwaysOn, scColors().primary, scColors().muted) {
                    alwaysOn = !alwaysOn
                    store.putString("always_on", if (alwaysOn) "true" else "false")
                    setKeepScreenAwake(alwaysOn)
                }
            }

SettingsDivider()

            // ── Bible Translations (all bundled in the app — status page) ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().muted.copy(alpha = 0.4f))
                    .clickable { showTranslations = true }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScBibleIcon(Modifier.size(18.dp), scColors().primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ne("Bible Translations", "बाइबल अनुवादहरू"), fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                    Text(ne("Included offline — no download needed", "अफलाइन समावेश — डाउनलोड आवश्यक छैन"), fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg)
                }
                ScChevronRight(Modifier.size(18.dp), scColors().mutedFg)
            }

SettingsDivider()

            // ── App Updates (in-app OTA updater; moved out of the metronome
            //    settings so every update control lives in the settings menu) ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().muted.copy(alpha = 0.4f))
                    .clickable { showUpdates = true }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (UpdateCenter.status is com.scriptura.metropulse.update.UpdateStatus.Available) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(scColors().primary))
                    } else {
                        ScRefreshIcon(Modifier.size(16.dp), scColors().primary)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ne("App Updates", "एप अपडेटहरू"), fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                    Text(
                        if (UpdateCenter.status is com.scriptura.metropulse.update.UpdateStatus.Available) ne("New version available", "नयाँ संस्करण उपलब्ध छ")
                        else ne("Current version", "हालको संस्करण") + " ${com.scriptura.metropulse.update.BuildInfo.VERSION_NAME}",
                        fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                    )
                }
                ScChevronRight(Modifier.size(18.dp), scColors().mutedFg)
            }

        }
    }

    // App Updates sheet (scColors-styled port of the metronome APP UPDATES sheet)
    if (showUpdates) {
        val st = UpdateCenter.status
        ScSheet(open = true, onDismiss = { showUpdates = false }, title = "App Updates") {
            Column(Modifier.padding(horizontal = 14.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Current version",
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${com.scriptura.metropulse.update.BuildInfo.VERSION_NAME} · ${com.scriptura.metropulse.update.BuildInfo.BUILD_ID}",
                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground,
                    )
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Status",
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        UpdateCenter.statusLine(),
                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (st is com.scriptura.metropulse.update.UpdateStatus.Available) scColors().primary else scColors().foreground,
                    )
                }
                // PLAY-PROTECT VERIFICATION (user, v1.28.0: "the self signing
                // play store warning is only showing for our app, do full
                // proper check and fix it. And verify it"): the sheet prints
                // the signing-certificate fingerprint of THIS installed build
                // and marks it against the release keystore's known SHA-256.
                // Every update ships from that ONE keystore (it has never been
                // regenerated — git history: committed once at the OTA
                // feature), so this fingerprint is the on-device proof that a
                // new APK really is the same publisher — the exact property
                // that keeps Google's verifiers from re-flagging updates.
                val sigFp = remember { com.scriptura.metropulse.core.appSigningSha256() }
                val sigVerified = sigFp != null && sigFp == com.scriptura.metropulse.update.BuildInfo.RELEASE_SIGNING_SHA256
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ne("Signature", "हस्ताक्षर"),
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            when {
                                sigFp == null -> "n/a"
                                sigVerified -> ne("Release signature verified", "रिलिज हस्ताक्षर पुष्टि")
                                else -> ne("Different signer", "फरक हस्ताक्षर")
                            },
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = when {
                                sigVerified -> scColors().primary
                                sigFp == null -> scColors().mutedFg
                                else -> scColors().foreground
                            },
                        )
                        if (sigFp != null) {
                            Text(
                                sigFp,
                                fontFamily = ScBody, fontSize = 8.5.sp,
                                color = scColors().mutedFg.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Automatic update checks",
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().foreground,
                        modifier = Modifier.weight(1f),
                    )
                    ToggleSwitch(UpdateCenter.autoCheck, scColors().primary, scColors().muted) {
                        UpdateCenter.toggleAutoCheck()
                        updateTick++
                    }
                }
                Text(
                    "Automatic checks are OFF by default: the app makes no network request at launch (online launch-kill protection). Tap Check Now any time, or turn the toggle on to poll after launch.",
                    fontFamily = ScBody, fontSize = 11.sp, lineHeight = 15.sp,
                    color = scColors().mutedFg.copy(alpha = 0.8f),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                Text(
                    "Android downloads and installs the update directly. iOS opens the GitHub release page — download the IPA and sideload it with YOUR OWN Apple ID (AltStore, Sideloadly or Xcode); pre-signed IPAs whose profile expires get killed by iOS the moment the device is online.",
                    fontFamily = ScBody, fontSize = 11.sp, lineHeight = 15.sp,
                    color = scColors().mutedFg.copy(alpha = 0.8f),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                Spacer(Modifier.height(6.dp))
                if (st is com.scriptura.metropulse.update.UpdateStatus.Available || st is com.scriptura.metropulse.update.UpdateStatus.Downloading) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(scColors().primary)
                            .clickable {
                                if (st !is com.scriptura.metropulse.update.UpdateStatus.Downloading) {
                                    scope.launch { UpdateCenter.install(); updateTick++ }
                                }
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (st is com.scriptura.metropulse.update.UpdateStatus.Downloading) "Downloading…" else "Install Update",
                            fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().primaryFg,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, scColors().border)
                        .clickable { scope.launch { UpdateCenter.check(); updateTick++ } }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Check Now",
                        fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(scColors().border.copy(alpha = 0.4f)))
    Spacer(Modifier.height(14.dp))
}

/* ── Bible Translations (web J6) — now a STATUS page ─────────────────────
 * Every translation ships INSIDE the app (bundled packs in the APK/IPA), so
 * there is nothing left to download: the user asked for all translations,
 * books, verses and topics to be usable offline from the very first install,
 * exactly like the bundled songbook. The screen reports that everything is
 * already on the device. */
@Composable
fun TranslationsScreen(dark: Boolean, onClose: () -> Unit) {
    scripturaTheme(dark)

    Column(
        Modifier
            .fillMaxSize()
            .background(scColors().background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 48.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, onClose, size = 36.dp)
            Spacer(Modifier.width(8.dp))
            Text("Bible Translations", fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x1416A34A))
                    .border(1.dp, Color(0x3316A34A), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScCheckIcon(Modifier.size(15.dp), Color(0xFF16A34A))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "All translations are already included",
                            fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF16A34A),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Every translation, book, verse and chapter topic ships inside this app — they all work offline from the moment you install it. Nothing to download, ever.",
                        fontFamily = ScBody, fontSize = 12.sp, lineHeight = 17.sp,
                        color = scColors().mutedFg,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            listOf("English" to BIBLE_TRANSLATIONS.filter { !it.nepali }, "नेपाली" to BIBLE_TRANSLATIONS.filter { it.nepali }).forEach { (label, list) ->
                Text(
                    label,
                    fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp.trackedFor(label), color = scColors().foreground.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(8.dp))
                list.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(scColors().muted.copy(alpha = 0.4f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(t.name, fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                                Spacer(Modifier.width(6.dp))
                                Text(t.fullName, fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ScCheckIcon(Modifier.size(13.dp), Color(0xFF16A34A))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "Included · offline",
                                fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                color = Color(0xFF16A34A),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
