# Verifying the EPD driver against the original SDK

InkTag's driver (`app/src/main/java/app/inktag/driver/`) is a port of the vendor SDK in LaituShow 2.1.4
(`com.tnepd.*` and the obfuscated classes that go with it, plus the native libraries
`libnative-imlib.so` and `libNativeImageProcessor.so`). It has to drive real tags byte for byte like the
original, so it is checked by **differential testing**. The original SDK runs unmodified in an
*oracle* app and records goldens. The repo tests then run the port on the same inputs and require
identical output.

## The oracle (`tools/oracle/`)

The oracle is a small standalone Gradle Android app. It is **not** part of the InkTag build.

- Its APK carries the original `classes.dex` and `classes2.dex` as assets, loaded with a `DexClassLoader`.
  It also carries the original `lib/arm64-v8a/*.so`. It is built with `abiFilters arm64-v8a` only, so
  on an x86_64 emulator the process runs under the emulator's ARM translation and the real vendor
  native code executes. The libraries are loaded by the vendor's own `MyApplication` static
  initializer, exactly as in the original app.
- The harness calls vendor code only through reflection; no vendor code is changed.
  - **Images:** `com.tnepd.ImageProcess.BitmapCreator.createBitmap(bitmap, EPDs.getEPDInfo(type), shake, contrast, brightness, dotDensity, style)`.
  - **Protocol:** the full `com.tnepd.task.EPDTask`, set up as `TNEPDPlugin.refreshEPD` does:
    - `DeviceInfo(Boards.boardHardwareInfoTNEPDV3, info)`
    - `setBitmap` / `setCurrentScreenType` / `setChangeScreenTypeListener` / `setListener`
    - the task is created on the main thread
    - the auth table is loaded first from the bundled `CodeAll.txt`, through the vendor's offline path `utils.f`

    `EPDTask.start(NfcA)` then gets a **real `android.nfc.tech.NfcA`**. Its hidden `android.nfc.INfcTag`
    service is a dynamic proxy that forwards to the simulated tag.
- Vendor string resources are resolved to `{resource_name}` tokens. The hard-coded Chinese texts
  become `{waiting_charge}` and `{refreshing_energy|…|n}`. This keeps the logs language-independent.

## The simulated tag (`app/src/sharedTest/java/app/inktag/driver/testsim/`)

The simulated tag is a deterministic, pure-Java model of a TNEPDV3 board. The oracle, the JVM tests
and the instrumented tests all use the same source.

- **`SimTag`** answers the tag side of the protocol:
  - firmware info `BC B1` (API 1.6.5, NFC only, configurable compression and measurement mode)
  - the serial at page 24 via NFC-A READ `30 xx 00`
  - power `BD 57` and voltage `BD 51` signal readings (three weak, then strong)
  - password `FD…` (accept or reject)
  - the busy pin `CD 08` (8 busy polls, then idle, with the panel's polarity)
  - `00 00` acknowledgements for everything else

  Responses echo the request sequence number. Faults are injected per scenario: a packet-loss or
  cannot-sync header, or `TAGLOST` on a given transceive. Its methods mirror `INfcTag`, so the oracle
  and the port produce the same service-level log.
- **`NfcAModel`** reproduces `android.nfc.tech.NfcA` / `BasicTagTechnology` behaviour for the JVM tests,
  as measured on Android 15 with `tools/oracle/probe/NfcAProbe.java`:
  - a second `connect()` throws "Only one TagTechnology…"
  - `transceive` before `connect` throws `IllegalStateException`
  - `isConnected` = connected && `isPresent`
- **Scenarios** (`Scenario.all()`), one golden log each:

| Scenario | Purpose |
|---|---|
| `ok_E0154A66_compressed_power` | 4-colour BWYR, 2 bpp, FastLZ-compressed stream, power-profile signal check |
| `ok_E0154A66_plain_volt` | same panel, uncompressed, voltage signal check |
| `ok_HINKE0154A07A1_compressed_power` | BWR two-plane transfer, compressed |
| `ok_HE0154203Y_plain_power` | 152×152 BWR with MirrorY transform |
| `ok_E0154A206_compressed_volt` | BW unified data with MirrorY, compressed |
| `unknown_auth_head` | SN head missing from the auth table: empty password, vendor fails (`length=1; index=1`) |
| `wrong_screen_type` | tag reports HE0154203Y while E0154A66 is selected: screen type change + `CommonError` |
| `packet_loss_and_resync` | packet-loss (sync=2) and cannot-sync (sync=1) answers mid-stream; proxy resend passes |
| `tag_lost_reconnect` | `TagLostException` mid-stream, reconnect attempt, frame resent |
| `password_rejected` | `CommonError` "非授权产品" |

## What is compared

**Protocol.** Every event of a session must be identical and in the same order:
- each transceive request and response (hex)
- each service call (`connect`, `setTimeout`, `isPresent`, `resetTimeouts`, `reconnect`)
- each listener callback (`onStart`, text, number progress, signal, screen type change,
  `onSuccess` / `onFail` with exception class, message, warn and string id, `onComplete`)

Goldens: 10 scenarios, 2,339 events, 862 transceives (`app/src/test/resources/golden/protocol/*.log`).

**Images.** The SHA-256 of the output ARGB pixels must match for 392 renders:
- inputs: 4 panels (E0154A66, HE0154203Y, HINKE0154A07A1, E0154A206), every palette (7), 6 synthetic
  images (gradient, colour bars, noise, procedural photo, checkers, portrait)
- 9 parameter sets: the defaults 70/50/50/3, extremes 0 and 100, dithering kernels 0–6 and 100–106,
  and out-of-range values that get clamped
- 14 extra renders from non-square, oversized inputs (333×517 and 517×333)

Seven full ARGB dumps are also kept (`golden/image/hashes.tsv`, `golden/image/full/*.argb.gz`).

## Test suites

| Command | What runs |
|---|---|
| `./gradlew testDebugUnitTest` | `ImageGoldenTest`: the 378 renders whose input is already at the panel size, pixel-exact on the JVM (photofilters + dithering on `IntArray`), plus the 7 full dumps. `ProtocolGoldenTest`: all 10 scenarios through `EpdTaskRunner` + `NfcAModel`, event-exact. |
| `./gradlew connectedDebugAndroidTest` (emulator or device) | `EpdDeviceGoldenTest`: all 392 renders through `EpdImage.render`, which includes Android's scaling for the non-square inputs, and all 10 scenarios through the public `EpdSession.run(NfcA, …)` with a real `NfcA` (`FakeNfc`: `Tag` and `TransceiveResult` are built through their `Parcelable` creators, so no hidden-API exemption is needed). `TransferFlowTest`: the UI flow (Send → waiting → simulated tap → running → Sent → History has 1 item; then password rejection and wrong panel), with screenshots saved to the app's external files dir under `screens/`. |

The JVM tests need neither the original APK nor a device. One runtime difference is normalised:
an `ArrayIndexOutOfBounds` message is formatted differently by HotSpot than by ART, and the JVM test
rewrites it to ART's format. The instrumented test compares without any normalisation.

## Regenerating

You need the original APK, an emulator or device that can run arm64-v8a code (for example an x86_64
emulator image with ARM translation), JDK 17 and python3. Nothing from the vendor is committed:
`tools/extract-apk.sh` unzips what is needed into the git-ignored `tools/.work/`.

The goldens were made from `com.chivotech.laitushow_2.1.4.apk` (LaiTuShow 2.1.4) with SHA-256
`961000a9f5d963248e175606f1832f52f4a2d6fdd37f32e095bfd83c62324211`; check a copy against it
before regenerating.

- **Goldens:** `tools/oracle/regen-goldens.sh /path/to/com.chivotech.laitushow_2.1.4.apk [adb-serial]`
- **Driver data assets** (`app/src/main/assets/driver/`):
  `JADX_JAR=/path/to/jadx-all.jar tools/driver-assets/regen.sh /path/to/original.apk`
  1. decompiles the vendor tables with literal constants
  2. runs them on a JVM (`harness/DumpData.java`)
  3. `gen_driver_assets.py` independently re-parses the Java literals (power-profile JSON, the
     driver-script builder chains, `EPDInfo` arguments), checks everything bit-exactly, then writes
     the assets and re-reads them

Never edit goldens by hand. If a test fails, fix the port.

## Results

- All goldens match, both in the JVM suite and on the Android 15 emulator.
- One mismatch was found and fixed in the port. The vendor's no-op `if (frame[1] == 5) frame[1] = 5`
  throws for 1-byte frames, which is the empty-password case (`unknown_auth_head`). The port had
  dropped that statement; it is now reproduced.
- Mutation checks confirmed the suites are sensitive. Changing the FastLZ literal run length breaks
  the protocol test. Changing the dithering error-reduction factor makes 114 of 378 image renders
  differ.
- Regenerating the goldens from the repo scripts reproduces the committed files byte for byte.

## Not covered

- **Real RF behaviour.** Coupling, power harvesting, timing of busy and refresh, actual tag firmware
  answers, real `TagLostException` patterns. The simulated tag follows the protocol as
  reverse-engineered, not a captured trace.
- **Hardware timing.** Sleeps and timeouts match the source but are not measured on hardware.
- **The BLE transfer path** (`BleTransfer`, the BLE-address step). It needs a BLE-capable board and
  cannot be faked through `INfcTag`.
- **Code paths no supported 1.54" panel takes:** EEPROM script mode, the energy reports of the
  "busy-or-full" command, bit remapping, and power checks before refresh.
- **The online auth table.** Only the bundled `CodeAll.txt` is used.

**Recommendation:** before release, do one transfer to a real 1.54" tag per panel family, and one
deliberate lift-and-re-tap.
