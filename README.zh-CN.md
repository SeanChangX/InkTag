[English](README.md) · [繁體中文](README.zh-TW.md) · **简体中文**

# InkTag

[![check](https://img.shields.io/github/actions/workflow/status/SeanChangX/InkTag/check.yml?label=check)](https://github.com/SeanChangX/InkTag/actions/workflows/check.yml)
[![release](https://img.shields.io/github/v/release/SeanChangX/InkTag?label=release)](https://github.com/SeanChangX/InkTag/releases/latest)
[![license](https://img.shields.io/github/license/SeanChangX/InkTag)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg)](#系统要求)

一款简洁、现代的 Android 应用，用来操作 NFC 无源墨水屏吊牌（与「来图Show / LaiTuShow」搭售的
1.54 英寸 TNEPD 吊牌）。选一张照片、裁剪调整后把手机贴近吊牌，图片就会发送过去并刷新——全程只靠 NFC 供电。

<p align="center">
  <img src="docs/screenshots/studio-light.png" width="240" alt="创作页：吊牌预览、型号、选图／编辑／调整与发送按钮">
  <img src="docs/screenshots/transfer.png" width="240" alt="发送面板：提示把手机贴近吊牌">
  <img src="docs/screenshots/studio-dark.png" width="240" alt="深色模式的创作页">
</p>

**目录：** [功能](#功能) · [支持的吊牌](#支持的吊牌) · [安装](#安装) ·
[使用方法](#使用方法) · [从源码构建](#从源码构建) · [项目结构](#项目结构) ·
[兼容性如何验证](#兼容性如何验证) · [隐私](#隐私) · [参与贡献](#参与贡献) · [许可](#许可)

## 功能

- **同一款吊牌、同一套协议**：NFC 驱动是来图Show 2.1.4 内置原厂 SDK 的逐行 Kotlin 移植，数据帧、时序、重试与抖色算法都与原版一致。
- **创作页**：实时显示吊牌上实际会出现的像素，可切换「吊牌效果／原图」。
- **编辑器**：正方形裁剪（拖动、双指缩放、旋转）与涂鸦（画笔、橡皮擦、撤销／重做、笔刷大小），只提供吊牌能显示的颜色。
- **调整**：亮度、混色强度、色彩与反转颜色（透明处保持白纸），以抖色后的像素实时预览。
- **发送面板**：进度环、吊牌回报的实时状态、振动反馈、清楚的失败处理（「移开再贴」），吊牌回报不同型号时自动切换。NFC 使用 Android 的读卡模式，贴上吊牌不会打断画面，吊牌充电时系统也不会插话。
- **历史记录**：保留最近 20 张已发送的图片，像 Google 相册一样多选、删除，一键重发。
- **诊断记录**：看得懂的传送记录，失败时可以直接分享。
- **外观**：浅色／深色／跟随系统、9 种主题色或输入色号自定义、Material You 动态取色、4 款应用图标（类似 Telegram）；支持手机、折叠屏与平板。
- **语言**：English、繁體中文、简体中文，支持 Android 13 的「单独设置应用语言」。
- 可离线使用，无账号、无广告、无统计。

## 支持的吊牌

| 型号 | 屏幕 | 分辨率 | 颜色 |
| --- | --- | --- | --- |
| `E0154A66` | 1.54 英寸四色（默认） | 200 × 200 | 黑、白、红、黄 |
| `HE0154203Y` | 1.54 英寸三色 L | 152 × 152 | 黑、白、红 |
| `HINKE0154A07A1` | 1.54 英寸三色 H | 200 × 200 | 黑、白、红 |
| `E0154A206` | 1.54 英寸黑白 F | 200 × 200 | 黑、白 |

驱动也带有原厂其他屏幕的数据表；界面上只提供上面这几款，与原厂应用相同。

## 系统要求

- Android 8.0（API 26）及以上，并具备 NFC。
- 只有在吊牌固件要求改走蓝牙时才会用到蓝牙（1.54 英寸吊牌不会）。

## 安装

在 [最新版本](https://github.com/SeanChangX/InkTag/releases/latest) 下载
`inktag_<版本>_android_universal.apk`，可用 `SHA256SUMS` 校验，然后在手机上打开安装。首次安装时 Android 会请你允许从浏览器或文件管理器安装应用。

## 使用方法

1. 打开 NFC。
2. 吊牌背面如有开关，请拨到有吊绳孔的一侧。
3. 在「创作」页点「选图」，在编辑器裁剪或涂鸦后点「完成」；用「调整」微调亮度、混色与色彩。
4. 点「发送到吊牌」，把吊牌背面贴住手机的 NFC 感应区，直到进度 100% 且吊牌刷新。NFC 感应区通常在手机背面上方、摄像头附近。
5. 失败时把吊牌移开，再重新贴近即可。

## 从源码构建

需要 JDK 21 与 Android SDK（platform 37.2），新版 Android Studio 已内置。

```bash
git clone https://github.com/SeanChangX/InkTag.git
cd InkTag
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # JVM 单元测试
./gradlew connectedDebugAndroidTest   # 在真机或模拟器上运行 golden 测试与 UI 流程
```

没有 Android Studio 时，把 `ANDROID_HOME` 指向 Android SDK（或在 `local.properties` 写入 `sdk.dir=`），
再用 `sdkmanager` 安装 `platforms;android-37.2` 与 `build-tools;36.0.0`。

**正式版构建**会从仓库根目录的 `keystore.properties`（已被 git 忽略）读取签名配置，或读取
`INKTAG_KEYSTORE`、`INKTAG_KEYSTORE_PASSWORD`、`INKTAG_KEY_ALIAS`、`INKTAG_KEY_PASSWORD` 环境变量。
两者都没有时，`assembleRelease` 会改用 debug 密钥签名。

```properties
storeFile=../signing/inktag-release.jks
storePassword=…
keyAlias=inktag
keyPassword=…
```

推送 `v*` tag 会运行 [`release.yml`](.github/workflows/release.yml)：构建 APK、生成 `SHA256SUMS` 并发布
GitHub Release。keystore 以 `INKTAG_KEYSTORE_BASE64` secret 保存，另外再配置密码与别名三个 secret。

## 项目结构

```text
app/src/main/java/app/inktag/
├── driver/            NFC 墨水屏驱动（移植自原厂 SDK）
│   ├── core/          协议、数据帧、指令、数据表——不引用 android.*
│   ├── image/         抖色、压缩、位打包——不引用 android.*
│   └── android/       NfcA／BLE 传输、Bitmap 与 asset 适配
├── data/              发送状态机、图片存储、偏好设置、诊断记录
└── ui/                Jetpack Compose 界面、主题、矢量图、导航
app/src/main/assets/   驱动数据表、解锁清单、示例图片
app/src/test/          JVM golden 测试（驱动对照原厂 SDK）
app/src/androidTest/   设备 golden 测试、UI 流程测试、截图导览
app/src/sharedTest/    两者共用的模拟吊牌与测试图片
tools/                 从原厂 APK 重新生成驱动数据与 golden
docs/                  验证说明、截图
```

驱动核心刻意不使用 Android 类型，日后可以直接迁入 Kotlin Multiplatform 的 `commonMain`
（iOS 通过 Core NFC 支持 ISO 14443-A 收发）。

## 兼容性如何验证

CI 中没有实体吊牌，因此以原厂应用本身作为对照组（[docs/VERIFYING.md](docs/VERIFYING.md)）：原厂 SDK（含 native
库）在模拟器上不加修改地运行、面对模拟吊牌并录下 golden 数据，InkTag 的驱动必须完全重现：

- 392 组图像（覆盖全部四种屏幕与七种色板）逐像素一致；
- 10 个发送场景（四种屏幕、丢包与重新同步、吊牌离开后重连、屏幕不符、密码被拒、未知吊牌）共 2,339 个事件、
  其中 862 个 NFC 数据帧，逐字节一致。

修改驱动之后，仍建议先在实体吊牌上试发一次。

## 隐私

图片只保存在应用私有存储中。每款吊牌都需要原厂按生产批次提供的密码，InkTag 内置这份清单，离线就能用；只有遇到比内置清单更新的批次时，才会从原厂应用相同的地址下载一次最新清单。其他数据都不会离开手机。

## 参与贡献

欢迎提交 issue 与 pull request，请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 许可

InkTag 自有代码采用 [MIT 许可](LICENSE)。`app/inktag/driver/` 中的驱动、数据表与内置的解锁清单源自原厂应用，详见 [THIRD_PARTY.md](THIRD_PARTY.md)。
