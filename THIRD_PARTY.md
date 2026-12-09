# Third-party material

## Vendor-derived parts

| Path | Origin |
| --- | --- |
| `app/src/main/java/app/inktag/driver/` | Kotlin port of the e-paper driver SDK (`com.tnepd`, "EPDDriver") bundled in LaiTuShow 2.1.4 (`com.chivotech.laitushow`). Protocol, timings and dithering follow the original. |
| `app/src/main/assets/driver/` | Panel, power-profile and driver-script tables converted from that SDK. |
| `app/src/main/assets/CodeAll.txt` | The SDK's bundled, encrypted tag unlock table (used offline). |

All illustrations, icons, phone/tag diagrams and the sample image are original InkTag artwork.

These parts were obtained by analysing a publicly distributed APK for interoperability with
hardware the author owns. They are **not** covered by InkTag's MIT licence; rights remain with
their owners. If you are a rights holder and object to their inclusion, please open an issue.

## Libraries

| Library | Licence |
| --- | --- |
| AndroidX (Compose, Activity, AppCompat, Core, Lifecycle, Navigation, ExifInterface) | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 |
| Material icons | Apache-2.0 |
