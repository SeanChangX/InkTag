**English** · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md)

# InkTag

[![check](https://img.shields.io/github/actions/workflow/status/SeanChangX/InkTag/check.yml?label=check)](https://github.com/SeanChangX/InkTag/actions/workflows/check.yml)
[![release](https://img.shields.io/github/v/release/SeanChangX/InkTag?label=release)](https://github.com/SeanChangX/InkTag/releases/latest)
[![license](https://img.shields.io/github/license/SeanChangX/InkTag)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg)](#requirements)

A clean, modern Android app for NFC-powered e-paper tags (the battery-free 1.54″ "TNEPD"
hang tags sold with the LaiTuShow / 来图Show app). Pick a photo, crop and tune it, then hold
your phone to the tag — the image is sent and the tag refreshes, powered only by NFC.

<p align="center">
  <img src="docs/screenshots/studio-light.png" width="240" alt="Studio screen: tag preview with the dithered image, model chip, Choose / Edit / Adjust tiles and a Send to tag button">
  <img src="docs/screenshots/transfer.png" width="240" alt="Transfer sheet asking to hold the phone to the tag, with tips">
  <img src="docs/screenshots/studio-dark.png" width="240" alt="Studio screen in dark mode">
</p>

**Contents:** [Features](#features) · [Supported tags](#supported-tags) · [Install](#install) ·
[Usage](#usage) · [Building from source](#building-from-source) · [Project layout](#project-layout) ·
[How compatibility was verified](#how-compatibility-was-verified) · [Privacy](#privacy) ·
[Contributing](#contributing) · [License](#license)

## Features

- **Same tags, same protocol.** The NFC driver is a faithful Kotlin port of the vendor SDK
  shipped in LaiTuShow 2.1.4, so frames, timings, retries and dithering match the original.
- **Studio:** a live preview that shows exactly the pixels the tag will display, with an
  "On tag / Original" toggle.
- **Editor:** square crop with pan, pinch-zoom and rotate, and a drawing board (pen, eraser,
  undo, redo, brush size) that only offers inks the tag can show.
- **Adjust:** brightness, dither strength, palette and invert colours (transparent areas stay
  white paper), previewed live as dithered pixels.
- **Transfer sheet:** progress ring, live status from the tag, haptics, clear recovery steps
  ("lift the tag away, then tap again"), and automatic model switching when a tag reports a
  different panel. NFC runs in Android's reader mode, so taps don't interrupt the screen and the
  platform stays quiet while the tag charges for its refresh.
- **History** of the last 20 images sent, with Google Photos-style multi-select, delete and
  one-tap resend.
- **Diagnostics:** a readable log of recent transfers that you can share when one fails.
- **Appearance:** light / dark / system, nine theme colours or any colour by hex code, Material
  You dynamic colour and four launcher icons, Telegram-style. Phones, foldables and tablets
  (navigation rail, two panes).
- **Languages:** English, 繁體中文, 简体中文, with Android 13 per-app language support.
- Works offline. No accounts, ads or analytics.

## Supported tags

| Model | Panel | Resolution | Colours |
| --- | --- | --- | --- |
| `E0154A66` | 1.54″ four-colour (default) | 200 × 200 | black, white, red, yellow |
| `HE0154203Y` | 1.54″ tri-colour L | 152 × 152 | black, white, red |
| `HINKE0154A07A1` | 1.54″ tri-colour H | 200 × 200 | black, white, red |
| `E0154A206` | 1.54″ black & white F | 200 × 200 | black, white |

The driver also carries the vendor's tables for its other panels; only the models above are
offered in the UI, as in the original app.

## Requirements

- Android 8.0 (API 26) or later with NFC.
- Bluetooth is used only if a tag's firmware asks for a BLE hand-off (the 1.54″ tags do not).

## Install

Download `inktag_<version>_android_universal.apk` from the
[latest release](https://github.com/SeanChangX/InkTag/releases/latest), check it against
`SHA256SUMS`, and open it on your phone. Android will ask you to allow installs from your
browser or file manager once.

## Usage

1. Turn on NFC.
2. If the tag has a switch on the back, slide it towards the lanyard hole.
3. In **Studio**, tap **Choose**, crop or draw in the editor and tap **Done**. Use **Adjust** to
   tune brightness, dithering and colours.
4. Tap **Send to tag** and hold the back of the tag against your phone's NFC area until the
   progress reaches 100 % and the tag refreshes. The NFC area is usually on the upper back of the
   phone, near the cameras.
5. If it fails, move the tag away and hold it to the phone again.

## Building from source

You need JDK 21 and the Android SDK (platform 37.2). A current Android Studio has both.

```bash
git clone https://github.com/SeanChangX/InkTag.git
cd InkTag
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # JVM unit tests
./gradlew connectedDebugAndroidTest   # device golden tests + UI flow on a device/emulator
```

Without Android Studio, point `ANDROID_HOME` at an SDK (or write `sdk.dir=` into
`local.properties`) and install `platforms;android-37.2` and `build-tools;36.0.0` with
`sdkmanager`.

**Release builds** read signing details from a git-ignored `keystore.properties` in the repo
root, or from `INKTAG_KEYSTORE`, `INKTAG_KEYSTORE_PASSWORD`, `INKTAG_KEY_ALIAS` and
`INKTAG_KEY_PASSWORD`. Without them, `assembleRelease` signs with the debug key.

```properties
storeFile=../signing/inktag-release.jks
storePassword=…
keyAlias=inktag
keyPassword=…
```

Pushing a `v*` tag runs [`release.yml`](.github/workflows/release.yml), which builds the APK,
writes `SHA256SUMS` and publishes a GitHub release. Store the keystore as the
`INKTAG_KEYSTORE_BASE64` secret plus the three password/alias secrets.

## Project layout

```text
app/src/main/java/app/inktag/
├── driver/            NFC e-paper driver (ported vendor SDK)
│   ├── core/          protocol, framing, commands, tables — no android.* imports
│   ├── image/         dithering, compression, bit packing — no android.* imports
│   └── android/       NfcA / BLE transports, Bitmap and asset adapters
├── data/              transfer state machine, image store, prefs, diagnostics log
└── ui/                Jetpack Compose screens, theme, vector art, navigation
app/src/main/assets/   driver tables, unlock table, sample images
app/src/test/          JVM golden tests (driver vs. original SDK)
app/src/androidTest/   device golden tests, UI flow test, screenshot tour
app/src/sharedTest/    simulated tag and test images shared by both
tools/                 regenerate driver assets and goldens from the original APK
docs/                  verification notes, screenshots
```

The driver core is kept free of Android types so it can move into a Kotlin Multiplatform
`commonMain` later (iOS supports ISO 14443-A transceive through Core NFC).

## How compatibility was verified

There is no hardware in CI, so compatibility is checked against the original app itself
([docs/VERIFYING.md](docs/VERIFYING.md)). The original SDK, including its native libraries, runs
unmodified on an emulator against a simulated tag and records goldens; InkTag's driver must
reproduce them exactly:

- 392 image renders across all four panels and seven palettes, pixel for pixel;
- 10 transfer scenarios (four panels, packet loss and resync, tag lost and reconnect, wrong panel,
  password rejected, unknown tag): 2,339 events including 862 NFC frames, byte for byte.

A first transfer on a real tag is still recommended after any driver change.

## Privacy

InkTag stores images only in its private app storage. Every tag model needs a password that
the vendor lists per production batch; InkTag ships that list and uses it offline. Only a tag
from a batch newer than the bundled list makes InkTag download the vendor's current list, once,
from the same URL the original app uses. Nothing else leaves the phone.

## Contributing

Issues and pull requests are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

## License

InkTag's own code is released under the [MIT License](LICENSE). The driver under
`app/inktag/driver/`, its data tables and the bundled unlock table derive from the vendor's app;
see [THIRD_PARTY.md](THIRD_PARTY.md).
