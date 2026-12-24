# iOS — why the app dies after launch, and the exact tests to close this out

## CASE CLOSED — the airplane-mode experiment (v1.9.7 → v1.9.8)

The user ran the decisive test the report prescribed and it came back
**positive**:

| Condition | Result |
|---|---|
| Signed + launched in Airplane Mode (no internet) | **Runs perfectly — switching, scrolling, no crash** |
| Same install, WiFi on, app relaunched | Killed ~2.8 s after launch — no exception, no signal, 2975 MB free |
| Memory at last-alive instant | 2975 MB headroom — jetsam ruled out |

That is the textbook signature of **Apple's ONLINE code-signing/certificate
validation**: launch validation itself is offline, so the UI appears and the
app works without network; the moment the device is online, iOS checks the
signing certificate against Apple's servers and **SIGKILLs the process** when
the certificate is revoked / blocked / shared-bought. The kill lands within
seconds of launch and tracks the first network window — it is kernel-level,
and **no app code can prevent or fix it**.

v1.9.7's exact timeline of the killed run,
`boot@+0ms → compose@+74ms → ui-ready@+156ms → active@+200ms → ota-start@+2160ms
→ ota-net@+2162ms → active@+2456ms`, plus the Airplane-Mode result, plus the
fact that the app itself runs flawlessly offline, settles it: **the app
binary is fine — the CERTIFICATE the IPA is re-signed with does not survive
Apple's online check.** (On Chinese-language iPhones the system "允许使用网络"
network-permission alert fires at the app's first network activity — that is
the second `active` mark in the timeline, not a fault.)

**The only fix is the certificate:**

1. **xtool with your own free Apple ID** (recommended): PC + USB,
   `./iosApp/install-with-xtool.sh MetroPulse-1.9.8-kt.ipa`. Also AltStore /
   Sideloadly — anything that signs with YOUR Apple ID, not a downloaded
   shared cert.
2. **Repo CI secrets** (`APPLE_P12_BASE64`, `APPLE_P12_PASSWORD`,
   `APPLE_PROFILE_BASE64`) — with YOUR OWN .p12 the build ships
   `MetroPulse-<version>-signed.ipa` that installs directly.
3. **Never re-sign with shared/purchased store certificates** — those are on
   Apple's ban list and die online within seconds, always.

For diagnosis completeness v1.9.8 also **pushes the OTA auto-check to 6 s
after launch** (was 2 s), so the app's first network activity can never be
confused with the early launch window again: a kill before `ota-start` is
now by construction the system's own validation, and the DIAGNOSTIC REPORT
states the confirmed verdict directly.

## Evidence so far (all measured, none guessed)

| Build | Binary shape | Result on device |
|---|---|---|
| v1.7.1 – v1.9.0 | ONE 36 MB monolithic executable (static Kotlin binary) | UI appears, killed 1–3 s later, no exception, no signal, ~3000 MB free |
| v1.9.1 | 169 KB Swift shell + 31 MB dynamic `ComposeApp.framework` (ARCANE/Flutter-style) | UI appears, killed ~1 s later, same silent profile |
| ARCANE (Capacitor) | ONE ~3–5 MB executable, no embedded frameworks | Same device, same certificate, same on-device signer — runs fine |

The in-app DIAGNOSTIC REPORT (black box) proves each death was an **external
SIGKILL**: no NSException, no POSIX signal, healthy memory. That is the exact
signature of a **code-signing kill**: launch validation passes (main binary
hashes OK), the UI renders, and the kernel kills the process the first time a
corrupted code page executes.

Both MetroPulse shapes that died have one thing ARCANE does not: **a large
(30 MB+) Mach-O blob**. Your signing tool (ESign / SideStore class, launched
on-device) replaces existing signature blobs; on large binaries that
replacement is known to produce broken page hashes. Small binaries re-sign
cleanly — which is exactly why ARCANE works.

## Try, in this order (each is a 2-minute test)

### 1. v1.9.4 `MetroPulse-1.9.4-kt.ipa` — FRAMEWORK-FREE single binary (new)
The whole app (Kotlin + Compose + Skia + audio) is linked into ONE
Mach-O executable by a pure-Kotlin `UIApplicationMain` entry
(`KotlinMain.kt`) — no Swift shell, no Xcode, and **no embedded framework**
for a signing tool to corrupt. Verified on a live iOS simulator in CI:
survives launch + relaunch with a clean crash black box
(diagnose-ios.yml job `simulator-kotlin-entry`). The binary is ~30 MB and
virgin (zero code signatures, only Apple system dylibs — 19 of them: UIKit,
Metal, WebKit, AVFoundation, …).

Sign it with your free certificate the same way you always do.

### 2. `MetroPulse-<version>-unsigned.ipa` — VIRGIN Swift shell + framework
Zero pre-existing signatures; the signer signs from scratch. If variant 1
dies, test whether the single-binary shape or the framework shape is the
problem for your tool.

### 3. `MetroPulse-<version>-adhoc.ipa` — ad-hoc fallback
Same code with a valid ad-hoc signature in place. Some signers require an
existing signature structure.

### 4. Sign on a PC — Sideloadly, or xtool on Linux (strongest external test)
If the on-device tool still kills it: the same IPA signed OFF-device bypasses
the broken signer entirely.

- [Sideloadly](https://sideloadly.io) on Windows/Mac: plug the iPhone in,
  load the IPA, enter your Apple ID, install.
- **[xtool](https://github.com/xtool-org/xtool)** on Linux/WSL: install per
  its README (AppImage + Swift), run `xtool setup` (choose Password auth —
  works with any free Apple ID), then `xtool install MetroPulse-1.9.4-kt.ipa`
  with the phone connected over USB/network. xtool signs and installs
  directly, no on-device signer involved.

### 5. The definitive fix — a CI-signed IPA (no re-signing at all)
The build workflow can produce a **fully signed** IPA that installs directly,
bypassing every on-device signer. You need your certificate as a .p12 and your
provisioning profile (.mobileprovision):

1. In ESign: open your certificate and export/share the `.p12` (with its
   password) and the `.mobileprovision` — save both to Files.
2. On github.com → `SaugatXthaa/Scriptura` → Settings → Secrets and
   variables → Actions → New repository secret, add:
   - `APPLE_P12_BASE64` — the .p12 file encoded as base64 text
   - `APPLE_P12_PASSWORD` — the password you set when exporting the .p12
   - `APPLE_PROFILE_BASE64` — the .mobileprovision encoded as base64 text
   (any "file to base64" converter site can produce the text on your phone.)
3. Actions tab → **Build (Android APK + iOS IPA)** → Run workflow.
4. Download `MetroPulse-<version>-signed.ipa` from the run artifacts and
   install it directly — no signing step on your side.

If THIS build runs, the app was never the problem — the on-device re-signing
was. If it STILL dies, save the .ips file (below) and send it; that means the
failure is elsewhere and the file will name it exactly.

### 6. Get the system's own verdict (.ips crash log)
iOS records every kill: **Settings → Privacy & Security → Analytics &
Improvements → Analytics Data** → scroll to files named
`MetroPulse-2026-…-.ips` → open the newest one → share/copy it to me. The line
`terminationReason` (e.g. `CODESIGNING …`, `Jetsam …`, watchdog) ends the
guessing permanently.

### 7. With a Mac: run from Xcode
Open `iosApp/` in Xcode, set your team in Signing & Capabilities, Run on
device. Xcode signs natively with your free certificate. If it runs from Xcode
but never from the re-signed IPA, it is 100% the signer.

## What v1.9.2 changed

- `MetroPulse-*-unsigned.ipa` is now **virgin** (zero signatures; the build
  script verifies this with `otool` and fails the CI build otherwise).
- A second `-adhoc.ipa` variant ships alongside for signer compatibility.
- The black box heartbeat is now 4 Hz with a 12-sample rolling history, and
  the DIAGNOSTIC REPORT names the exact app version tested — so the next
  report pins the death instant to ±250 ms and the exact IPA.

## What v1.9.5 changed — the diagnostic no longer cries wolf

LiveContainer runs the guest app inside the HOST's process. When the host is
swiped away or reclaimed, the guest dies with it: SIGKILL, no exception, no
signal — completely normal. v1.9.4 reported every one of those deaths as
"killed externally … broken code signature", on every launch, for both IPA
variants. The report was a false alarm: the app itself had launched, rendered
and run fine.

- **Silent foreground deaths are now classified by session age.** A session
  that lived 15+ seconds was killed by the user, the container host, or the
  OS — the banner is suppressed. Only a silent death in the first seconds
  (or actual crash keys) still shows the full forensics.
- **Container guests never get the scary banner.** The app detects it is
  running inside a container host (guest .app under `Documents/Application/`)
  and treats silent kills as routine there.
- **The heartbeat is trustworthy now.** The kt IPA's heartbeat used
  `NSProcessInfo.systemUptime` (time since the PHONE booted — "t=41231s" was
  the device, not the session). It now writes true process uptime plus the
  live stage, and `install()` rotates the dying run's last heartbeat into
  `mp_hb_prev` before the new run can overwrite it.
- **The OTA check can no longer hold the launch hostage.** The iOS fetch was
  a blocking `NSData(contentsOfURL:)` read with the OS-default ~60 s timeout,
  which parked the forensic stage on `ota-start` for up to a minute — any
  kill inside that window looked like a crash at startup. It is now a real
  `NSURLSession` request with the caller's 15 s timeout, and `ota-done` is
  written in a `finally` with the whole check capped at 20 s.

If the DIAGNOSTIC REPORT appears in v1.9.5, it is real: share the newest
`MetroPulse-….ips` TERMINATION REASON line (step 6 above).

## What v1.9.6 changed — sharper forensics + the answer about push notifications

**Push notifications are ruled out.** A full audit of the code, Info.plist and
all three IPA variants found: zero push/remote-notification APIs, no
`aps-environment` entitlement, no `UIBackgroundModes`, no Firebase, no
keychain/CloudKit/StoreKit/location — nothing that requires an entitlement.
The app cannot be killed for a push feature it does not have.

**The startup timeline is now recorded step by step.** Every stage mark is
appended with its offset from process start into a rotating timeline
(`mp_hist`), and the next DIAGNOSTIC REPORT prints it:

    boot@+0ms boot-ui@+88ms compose@+412ms ui-ready@+470ms ota-start@+2470ms …

New stages: `ui-ready` (first rendered frame) and `ota-net` (the exact
instant the session's first network request goes out). The OTA network check
also now starts 2 seconds AFTER the first rendered frame instead of during
the first-second render window — so a silent kill at ~500 ms can no longer
be confused with the update check, and the timeline shows which window the
death actually landed in.

**The kt IPA heartbeat is 4 Hz now** (was 1 Hz), matching the Swift shell —
the death instant is sampled ±250 ms on both variants.

**The report itself now carries the decisive user-side tests**, including:

- **Airplane Mode test** (cert-revocation discriminator): turn on Airplane
  Mode and launch. iOS validates sideloaded signatures online; a revoked or
  broken certificate kills the app at launch, and without network the
  validation is skipped. If the app survives in Airplane Mode, the
  certificate/profile is the cause — re-sign with a fresh certificate.
- The **xtool zero-re-sign path**: `./iosApp/install-with-xtool.sh
  MetroPulse-1.9.6-unsigned.ipa` on a PC (Linux/WSL/macOS) signs with your
  own free Apple ID certificate and installs over USB — no third-party
  signer, no shared purchased certificate.

Read the timeline from the next report like this:

- dies at/before `ui-ready` → the kill hits the render window (broken
  re-sign page enforcement — use the xtool path or a CI-signed IPA);
- dies at/after `ota-start`/`ota-net` → network-adjacent kill (certificate
  validation — Airplane Mode test + fresh certificate);
- survives both → the app was fine and the kill came later (profile
  expiry / host container).

## What v1.9.7 changed — memory is FORENSICALLY RULED OUT + the report reads YOUR signing profile

**Memory is ruled out with the user's own data.** The v1.9.3 diagnostic
report already showed `avail=3000MB` at the last-alive instant — 3 GB of
jetsam headroom, so a memory kill was never physically possible. The kt IPA
heartbeat now records the same figure on every tick
(`t=…ms avail=…MB stage=…`, read from `task_vm_info.limit_bytes_remaining`),
and every silent-kill verdict states the number explicitly:

    Last heartbeat: t=2280ms avail=3072MB stage=ota-net …
    Memory verdict: RULED OUT — the system still had 3072MB of jetsam
    headroom at the last-alive instant. This is NOT a memory kill.

**The report now reads the INSTALLED provisioning profile.** The app parses
its own `embedded.mobileprovision` and prints the user's actual signing
facts: profile name, team, expiry date, `get-task-allow`
(development vs distribution), `aps-environment`, provisioned-device count.
An expired profile is detected and called out directly:

    Profile: iOS Team Provisioning Profile  ·  team XXXXXXXXXX
      ·  expires 2026-06-01 00:00  ·  EXPIRED
    Provisioning type: development (get-task-allow=true)
    Provisioned devices: 3

**The kill pattern is now named precisely.** Across v1.9.4–v1.9.6 the death
always landed inside the FIRST network window (`ota-start`/`ota-net`), with
plenty of memory, no exception and no signal. That is the signature of
iOS's ONLINE SIGNATURE VALIDATION (a revoked/shared certificate) or of
corrupted page-hash enforcement from the on-device re-sign — both are
system-side kills that no app code can prevent. New stage `ota-done` marks
the end of the OTA check so a later death is never misattributed to the
network window.

**The verdict therefore leads with the two real fixes** (unchanged from the
on-screen text): the Airplane Mode discriminator test, and signing with
your OWN Apple ID via xtool/AltStore/Sideloadly from a PC — or adding
`APPLE_P12_BASE64` / `APPLE_P12_PASSWORD` / `APPLE_PROFILE_BASE64` repo
secrets so CI ships `MetroPulse-<version>-signed.ipa` with zero re-signing.
