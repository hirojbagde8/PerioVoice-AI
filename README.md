# HirojPerioChart AI

**Made by Dr Hiroj Siddharth Bagde**

Voice-driven periodontal charting. Say "three two four, bleeding distal" and the chart fills in, reads the entry back, and lets you correct it by hand.

- **Android app** (native Kotlin): speech recognition runs on the phone, with no internet permission at all.
- **Web app** ([`web/index.html`](web/index.html)): one file, no server. Same chart, same rules, same backups.

<p><img src="docs/chart.png" width="240" alt="Chart screen with six readings per tooth"> <img src="docs/mic.png" width="240" alt="Listening for readings"> <img src="docs/diagnosis.png" width="240" alt="Suggested stage and grade with reasons"> <img src="docs/themes.png" width="240" alt="Theme settings with a colour slider"></p>

## Install

**Android 8.0 or later:** open [Releases](../../releases/latest) on the phone, download `HirojPerioChart-AI.apk`, open it, and allow installs from your browser when asked.

Earlier versions were called PerioVoice AI. This one installs over them and keeps their charts, because the app ID (`com.periovoice.ai`) is unchanged.

**Web:** download `HirojPerioChart-AI-web.html` from the same page and open it in Chrome or Edge.

## What it charts

Six sites per tooth: probing depth, recession or margin above the CEJ, bleeding, pus and plaque. Per tooth: furcation (Hamp I to III, only at entrances that exist on that tooth), mobility (Miller 0 to 3), keratinised tissue width, missing teeth and implants. FDI or Universal numbers.

CAL is calculated as probing depth plus recession. If recession was not charted, CAL stays unknown; it is never assumed to be zero.

## How it classifies

It suggests a diagnosis from the 2017 World Workshop classification (AAP/EFP) and lists the findings behind it:

| Step | Rule |
|---|---|
| Periodontitis | Interdental CAL at 2 or more non-adjacent teeth, or buccal/oral CAL of 3 mm or more with pockets over 3 mm at 2 or more teeth |
| Stage | Worst interdental CAL (1–2, 3–4, 5 mm or more), or bone loss if CAL is unknown; then tooth loss, pocket depth, furcation, vertical bone loss, ridge defects, need for complex rehabilitation |
| Grade | Five-year progression, or bone loss divided by age (under 0.25, up to 1.0, over 1.0); then smoking and HbA1c |
| Extent | Localised under 30% of teeth, generalised from 30%, or molar–incisor |
| Status | Stable, in remission or unstable (BSP implementation) |
| Health and gingivitis | Bleeding under 10%, 10 to 30%, over 30% |

Findings that need judgement, such as mobility that may be secondary occlusal trauma, are flagged for the clinician and do not change the stage by themselves.

**The suggestion is for a clinician to review. This is not a certified medical device and has not been clinically validated.**

References: Tonetti, Greenwell and Kornman 2018, *J Periodontol* 89:S159; Papapanou et al. 2018, *J Periodontol* 89:S173; Chapple et al. 2018, *J Periodontol* 89:S74; Dietrich et al. 2019, *Br Dent J* 226:16.

## Themes

Eight light themes, or pick your own colour with a slider. The header can be coloured or light, and pages white or tinted. Colours are darkened as needed so text always stays readable. Clinical colours (amber from 4 mm, red from 6 mm, bleeding, pus, plaque) never change.

## Voice commands

| Say | Result |
|---|---|
| three two four | Three readings for the current surface, then moves on |
| tooth one six | Goes to tooth 16 |
| buccal, palatal, lingual | Chooses the surface |
| recession two one two | Recession for the last surface entered |
| recession minus one zero one | Minus means the margin is above the CEJ |
| bleeding, bleeding mesial distal | Marks all three sites, or those named (also pus and plaque) |
| furcation two, furcation mesial one | Furcation degree |
| mobility one, width four | Mobility; keratinised tissue |
| missing, implant | Status of the current tooth |
| correction distal five | Fixes one site |
| next, back, skip, undo, repeat, stop | Moves around |

Readings of 10 mm or more, and anything heard with low confidence, are held until you say yes. An utterance with an unclear word changes nothing.

### How well it hears

Measured on 31 December 2026 with the packed speech model and grammar:

| Test | Understood |
|---|---|
| Synthetic Indian English voices, commands and readings | 92% |
| Synthetic US and other voices | 100% |
| Real people, three single-digit recordings joined ([Speech Commands](https://arxiv.org/abs/1804.03209)) | 80% |

No dentist, patient or clinic noise was involved. "Four" and "five" are the commonest mix-up, and short words can be dropped. That is why entries are read back, and why the app says "1 more" when a surface has only two readings. Keep read-back on, and check the chart before you rely on it. A headset microphone helps.

The Indian English Vosk model was tried and left out: it understood 78% of the Indian-voice readings and 35% of the real recordings.

## Privacy

- **Android:** charts are in an AES-256 encrypted SQLite database (SQLCipher). Its random key is wrapped by the Android Keystore. The app has no internet permission. Optional screen-lock on opening; screenshots are blocked by default.
- **Web:** charts are in the browser's own storage, encrypted only if you set a passcode. Most browsers send speech to their maker's online service, so do not say patient names. Use the Android app if speech must stay on the device.
- PDF and Excel files you save or share are not encrypted. Backups are (AES-256-GCM, password-derived key).
- Uninstalling the app, or clearing browser data, deletes the charts. Save backups.

## Build

Every push to `main` runs the tests, builds the APK, uses it on an emulated phone, and publishes a release if all of that passes ([workflow](.github/workflows/build-apk.yml)). To build it yourself, open the folder in Android Studio, or run `./gradlew assembleRelease` with JDK 17 and the Android SDK.

### Before clinical use: your own signing key

Releases are signed with a **public test key** in `signing/`, so anyone could make an update your phone would accept. For real patients, create a private key, keep it out of the repository, and set `SIGNING_STORE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` for the build. Changing the key means uninstalling the old app first, so save a backup.

## Layout

| Folder | Contents |
|---|---|
| `app/src/main/java/com/periovoice/core` | Charting rules, classification, voice commands, chart drawing, report, Excel, backup. Plain Kotlin |
| `app/src/main/java/com/periovoice/ai` | Android screens, Vosk speech, encrypted database |
| `web` | The web app |
| `shared/parity.json` | Random charts and voice sessions that both engines must answer identically |
| `tools` | Engine comparison, voice check, phone test |

## Third-party work

[Vosk](https://alphacephei.com/vosk/) and its small US English model (Apache 2.0), [SQLCipher](https://www.zetetic.net/sqlcipher/) Community Edition (© Zetetic LLC, BSD-style licence), [JNA](https://github.com/java-native-access/jna) (Apache 2.0 or LGPL 2.1), Hanken Grotesk (SIL Open Font License).
