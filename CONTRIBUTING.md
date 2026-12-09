# Contributing

Thanks for helping improve InkTag.

## Before you start

- For bugs, include your phone model, Android version, tag model (Settings › Tag model) and
  what the transfer sheet said.
- For new features, open an issue first so we can agree on scope.

## Development

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest   # needs a device or emulator
```

- Kotlin, Jetpack Compose and Material 3. Follow the existing structure: `driver/core` stays
  free of `android.*` imports; Android specifics live in `driver/android`, `data` and `ui`.
- **Driver changes must keep byte-for-byte compatibility.** Run the differential tests in
  [docs/VERIFYING.md](docs/VERIFYING.md) and, if you can, test on a real tag.
- Strings live in `values/` (English), `values-zh-rTW/` (Traditional Chinese, Taiwan wording)
  and `values-zh-rCN/` (Simplified Chinese). `values-b+zh+Hant/` mirrors `values-zh-rTW/`.
  Add every new string to all of them.
- Use [Conventional Commits](https://www.conventionalcommits.org/) for commit messages and PR titles.
