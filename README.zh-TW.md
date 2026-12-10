[English](README.md) · **繁體中文** · [简体中文](README.zh-CN.md)

# InkTag

[![check](https://img.shields.io/github/actions/workflow/status/SeanChangX/InkTag/check.yml?label=check)](https://github.com/SeanChangX/InkTag/actions/workflows/check.yml)
[![release](https://img.shields.io/github/v/release/SeanChangX/InkTag?label=release)](https://github.com/SeanChangX/InkTag/releases/latest)
[![license](https://img.shields.io/github/license/SeanChangX/InkTag)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg)](#系統需求)

一款簡潔、現代的 Android App，用來操作 NFC 無源電子紙吊牌（與「来图Show / LaiTuShow」搭售的
1.54 吋 TNEPD 吊牌）。選一張照片、裁切調整後把手機貼近吊牌，圖片就會傳過去並刷新——全程只靠 NFC 供電。

<p align="center">
  <img src="docs/screenshots/studio-light.png" width="240" alt="創作頁：吊牌預覽、型號、選圖／編輯／調整與傳送按鈕">
  <img src="docs/screenshots/transfer.png" width="240" alt="傳送面板：提示將手機靠近吊牌">
  <img src="docs/screenshots/studio-dark.png" width="240" alt="深色模式的創作頁">
</p>

**目錄：** [功能](#功能) · [支援的吊牌](#支援的吊牌) · [安裝](#安裝) ·
[使用方式](#使用方式) · [從原始碼建置](#從原始碼建置) · [專案結構](#專案結構) ·
[相容性如何驗證](#相容性如何驗證) · [隱私](#隱私) · [參與貢獻](#參與貢獻) · [授權](#授權)

## 功能

- **同一款吊牌、同一套協定**：NFC 驅動是来图Show 2.1.4 內附原廠 SDK 的逐行 Kotlin 移植，封包、時序、重試與抖色演算法都與原版一致。
- **創作頁**：即時顯示吊牌上實際會出現的像素，可切換「吊牌效果／原圖」。
- **編輯器**：正方形裁切（拖曳、雙指縮放、旋轉）與塗鴉（畫筆、橡皮擦、復原／重做、筆刷大小），只提供吊牌能顯示的顏色。
- **調整**：亮度、混色強度、色彩與反轉顏色（透明處維持白紙），以抖色後的像素即時預覽。
- **傳送面板**：進度環、吊牌回報的即時狀態、震動回饋、清楚的失敗處理（「移開再貼」），吊牌回報不同型號時自動切換。NFC 使用 Android 的讀卡模式，貼上吊牌不會打斷畫面，吊牌充電時系統也不會插話。
- **歷史紀錄**：保留最近 20 張已傳送的圖片，像 Google 相簿一樣多選、刪除，一鍵重傳。
- **診斷記錄**：看得懂的傳送記錄，失敗時可以直接分享。
- **外觀**：淺色／深色／跟隨系統、9 種主題色或輸入色碼自訂、Material You 動態色彩、4 款 App 圖示（類似 Telegram）；支援手機、摺疊機與平板。
- **語言**：English、繁體中文、简体中文，支援 Android 13 的「個別 App 語言」。
- 可離線使用，無帳號、無廣告、無追蹤。

## 支援的吊牌

| 型號 | 面板 | 解析度 | 顏色 |
| --- | --- | --- | --- |
| `E0154A66` | 1.54 吋四色（預設） | 200 × 200 | 黑、白、紅、黃 |
| `HE0154203Y` | 1.54 吋三色 L | 152 × 152 | 黑、白、紅 |
| `HINKE0154A07A1` | 1.54 吋三色 H | 200 × 200 | 黑、白、紅 |
| `E0154A206` | 1.54 吋黑白 F | 200 × 200 | 黑、白 |

驅動程式也帶有原廠其他面板的資料表；介面上只提供上面這幾款，和原廠 App 相同。

## 系統需求

- Android 8.0（API 26）以上，且具備 NFC。
- 只有在吊牌韌體要求改走藍牙時才會用到藍牙（1.54 吋吊牌不會）。

## 安裝

到 [最新版本](https://github.com/SeanChangX/InkTag/releases/latest) 下載
`inktag_<版本>_android_universal.apk`，可用 `SHA256SUMS` 核對，再在手機上開啟安裝。第一次安裝時 Android 會請你允許從瀏覽器或檔案管理員安裝。

## 使用方式

1. 開啟 NFC。
2. 吊牌背面若有開關，請撥到有吊繩孔的一側。
3. 在「創作」頁點「選擇圖片」，於編輯器裁切或塗鴉後點「完成」；用「調整」微調亮度、混色與色彩。
4. 點「傳送到吊牌」，把吊牌背面貼住手機的 NFC 感應區，直到進度 100% 且吊牌刷新。NFC 感應區通常在手機背面上方、相機附近。
5. 失敗時把吊牌移開，再重新貼近即可。

## 從原始碼建置

需要 JDK 21 與 Android SDK（platform 37.2），新版 Android Studio 已內含。

```bash
git clone https://github.com/SeanChangX/InkTag.git
cd InkTag
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # JVM 單元測試
./gradlew connectedDebugAndroidTest   # 在實機或模擬器上跑 golden 測試與 UI 流程
```

沒有 Android Studio 時，把 `ANDROID_HOME` 指向 Android SDK（或在 `local.properties` 寫入 `sdk.dir=`），
再用 `sdkmanager` 安裝 `platforms;android-37.2` 與 `build-tools;36.0.0`。

**正式版建置**會從 repo 根目錄的 `keystore.properties`（已被 git 忽略）讀取簽章設定，或讀取
`INKTAG_KEYSTORE`、`INKTAG_KEYSTORE_PASSWORD`、`INKTAG_KEY_ALIAS`、`INKTAG_KEY_PASSWORD` 環境變數。
兩者都沒有時，`assembleRelease` 會改用 debug 金鑰簽章。

```properties
storeFile=../signing/inktag-release.jks
storePassword=…
keyAlias=inktag
keyPassword=…
```

推送 `v*` tag 會執行 [`release.yml`](.github/workflows/release.yml)：建置 APK、產生 `SHA256SUMS` 並發布
GitHub Release。keystore 以 `INKTAG_KEYSTORE_BASE64` secret 儲存，另外再設定密碼與別名三個 secret。

## 專案結構

```text
app/src/main/java/app/inktag/
├── driver/            NFC 電子紙驅動（移植自原廠 SDK）
│   ├── core/          協定、封包、指令、資料表——不引用 android.*
│   ├── image/         抖色、壓縮、位元打包——不引用 android.*
│   └── android/       NfcA／BLE 傳輸、Bitmap 與 asset 轉接
├── data/              傳送狀態機、圖片儲存、偏好設定、診斷記錄
└── ui/                Jetpack Compose 畫面、主題、向量圖、導覽
app/src/main/assets/   驅動資料表、解鎖清單、範例圖片
app/src/test/          JVM golden 測試（驅動對照原廠 SDK）
app/src/androidTest/   裝置 golden 測試、UI 流程測試、截圖導覽
app/src/sharedTest/    兩者共用的模擬吊牌與測試圖片
tools/                 從原廠 APK 重新產生驅動資料與 golden
docs/                  驗證說明、截圖
```

驅動核心刻意不使用 Android 型別，日後可以直接搬進 Kotlin Multiplatform 的 `commonMain`
（iOS 透過 Core NFC 支援 ISO 14443-A 收發）。

## 相容性如何驗證

CI 裡沒有實體吊牌，因此以原廠 App 本身作為對照組（[docs/VERIFYING.md](docs/VERIFYING.md)）：原廠 SDK（含 native
函式庫）在模擬器上不經修改地執行、面對模擬吊牌並錄下 golden 資料，InkTag 的驅動必須完全重現：

- 392 組影像（涵蓋全部四種面板與七種色盤）逐像素一致；
- 10 個傳輸情境（四種面板、封包遺失與重新同步、吊牌離開後重連、面板不符、密碼遭拒、未知吊牌）共 2,339 個事件、
  其中 862 個 NFC 封包，逐位元組一致。

修改驅動之後，仍建議先在實體吊牌上試傳一次。

## 隱私

圖片只存在 App 私有空間。每款吊牌都需要原廠按生產批次提供的密碼，InkTag 內建這份清單，離線就能用；只有遇到比內建清單更新的批次時，才會從原廠 App 相同的網址下載一次最新清單。其他資料都不會離開手機。

## 參與貢獻

歡迎提出 issue 與 pull request，請先閱讀 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 授權

InkTag 自有程式碼採 [MIT 授權](LICENSE)。`app/inktag/driver/` 的驅動、資料表與內附的解鎖清單源自原廠 App，詳見 [THIRD_PARTY.md](THIRD_PARTY.md)。
