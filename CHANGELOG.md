# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [1.0.0] - 2026-12-09

First public release.

### Added

- **Driver:** a Kotlin port of the e-paper driver in LaiTuShow 2.1.4, checked against the
  original with golden tests (NFC frames, timings, retries and dithering). The refresh wait is
  25 s longer than the vendor's, which was too short for the four-colour panel on some phones.
- **Studio:** live preview of the exact pixels the tag will show, with an On tag / Original
  toggle; model chip with automatic switching when a tag reports a different panel.
- **Editor:** square crop with pan, pinch-zoom and rotate; drawing board (pen, eraser, undo,
  redo, brush size) limited to inks the tag can show. Transparent images keep their
  transparency until the panel image is made.
- **Adjust:** brightness, dither strength, palette and invert colours.
- **Transfer sheet:** progress ring, live status, haptics and clear recovery steps. NFC runs in
  Android's reader mode.
- **History** of the last 20 images, with Google Photos-style multi-select, delete and resend.
- **Diagnostics:** a logcat-style English log of recent transfers to share when one fails. It
  never contains unlock codes.
- **Unlock list:** bundled and used offline; the current list is downloaded only when a tag's
  SN head is unknown.
- **Appearance:** light / dark / system, nine theme colours or any hex colour, Material You
  dynamic colour, four launcher icons; layouts for phones, foldables and tablets.
- **Languages:** English, Traditional Chinese and Simplified Chinese, with per-app language.

[1.0.0]: https://github.com/SeanChangX/InkTag/releases/tag/v1.0.0
