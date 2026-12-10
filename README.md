<div align="center">

# JarScan

**Offline OCR scanner for Android — your text never leaves the device.**

[![](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![](https://img.shields.io/badge/Kotlin-1.9-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![](https://img.shields.io/badge/OCR-ML%20Kit%20%2B%20Tesseract-5B4BFF)](#-how-the-ocr-works)
[![](https://img.shields.io/badge/License-Apache%202.0-blue)](#-license)

</div>

---

## ✨ What it does

Point the camera at a page, or hand it a photo / PDF. JarScan reads the text **on the device**,
lets you edit it, and gives it back as **TXT** or **Word (.docx)** — or just copies it to the clipboard.

| | |
|---|---|
| 📷 **Camera** | Multi-page capture with flash control |
| 📄 **File** | Images *and* PDFs (every page is rendered and queued) |
| 🧠 **Two engines** | ML Kit for Latin script, Tesseract 5 for Persian / Arabic / 20+ other languages |
| 🪄 **Pre-processing** | Rotate, contrast enhance, grayscale, Otsu black & white |
| 📝 **Editable result** | Fix OCR mistakes before exporting |
| 📤 **Export** | Copy · Share · TXT (UTF-8 BOM) · Word (.docx, RTL-aware) |
| 🗂 **History** | Every scan is saved locally, searchable by opening it again |
| 🌍 **Languages** | English, Persian and Arabic ship in the app; more are one tap away |
| 🌙 **Polish** | Material 3, light/dark theme, Persian + English UI |

## 🧠 How the OCR works

JarScan runs two engines and picks the right one automatically:

| Engine | Script coverage | Notes |
|---|---|---|
| **ML Kit Text Recognition v2** (bundled model) | Latin | Most accurate, fully offline, no Play Services needed |
| **Tesseract 5 LSTM** (Tesseract4Android, OpenMP) | Persian, Arabic, Cyrillic, Greek, Hebrew, Hindi, Thai, CJK, … | Needs a `.traineddata` pack; `eng`, `fas` and `ara` are inside the APK |

`Auto` mode uses ML Kit when every selected language is Latin, and Tesseract otherwise.
You can force either engine from the review screen or in Settings.

## 📥 Install

Grab the latest APK from **[Releases](https://github.com/Daronely/JarScan/releases)** and install it
(Android will ask to allow "install unknown apps" — that is normal for a sideloaded APK).

> The release APK is signed with a **demo key** (see [Signing](#-signing)). It is fine for testing;
> replace the keystore before publishing anywhere.

## 🗺 Roadmap

- [x] Offline OCR engine (ML Kit + Tesseract) with downloadable language packs
- [x] Camera + file/PDF input, multi-page queue
- [x] TXT and Word export, copy, share, history
- [ ] PDF generation (text → PDF, searchable PDF)
- [ ] Saved documents / folders instead of a flat history
- [ ] On-device translation and summarisation
- [ ] Perspective crop + document edge detection
- [ ] Batch export (zip of all pages + text)
- [ ] Play Store release

## 🏗 Project layout

```
app/src/main/java/app/jarscan/
├── JarScanApp.kt              app-wide theme, locale and language-pack bootstrap
├── data/                      SharedPreferences + SQLite scan history
├── export/                    hand-rolled DOCX and TXT writers
├── model/ScanSession.kt       the in-memory page queue shared by the screens
├── ocr/                       engines, coordinator, image filters, language packs
├── ui/                        activities + RecyclerView adapters (ViewBinding)
└── util/                      text helpers, PDF rendering, file helpers
```

The app uses plain Android views + ViewBinding (no Compose, no DI framework, no ORM) on purpose:
it keeps the build fast and the code easy to follow.

## 🔨 Build it yourself

Requirements: JDK 17, Android SDK (compileSdk 34, build-tools 34.0.0).

```bash
# point the build at your SDK
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew :app:assembleRelease          # signed APK -> app/build/outputs/apk/release/
./gradlew :app:testReleaseUnitTest      # JVM unit tests
```

The release build is signed using `keystore.properties` in the repository root.

## 🔐 Signing

`keystore/jarscan-demo.jks` (password `jarscan`) is a **throwaway demo key committed to the repo**
so that the release build is reproducible out of the box. Before any real distribution:

```bash
keytool -genkeypair -v -keystore keystore/jarscan-release.jks -keyalg RSA -keysize 4096 \
        -validity 10000 -alias jarscan
```

and point `keystore.properties` at it. Keep that file out of version control.

## 🔒 Privacy

Recognition runs entirely on the device. The only network use is downloading extra language packs
(`tessdata_fast` from the official Tesseract repository). No analytics, no accounts, no uploads.

## 📄 License

Apache License 2.0. Bundled third-party components keep their own licenses
(ML Kit, Tesseract, Leptonica, AndroidX, Material Components).

---

<div align="center">

**فارسی** — JarScan یک اسکنر OCR کاملاً آفلاین برای اندروید است: با دوربین یا از روی فایل (عکس و PDF)
متن را روی خود دستگاه استخراج می‌کند و خروجی TXT، ورد، کپی و اشتراک‌گذاری می‌دهد.
از بخش [Releases](https://github.com/Daronely/JarScan/releases) آخرین APK را دانلود کنید.

</div>
