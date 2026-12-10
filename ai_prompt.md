# ai_prompt.md — context for the next AI working on JarScan

> Read this file first. It explains what JarScan is, how the code is organised, what has and has
> not been verified, and the decisions you should not undo without a reason.
> Last updated for **v0.1.0** (versionCode 1).

## 1. What this is

**JarScan** is an offline OCR scanner for Android. The long-term goal is a full document app
(PDF creation, saved documents, on-device translation). v0.1.0 is the OCR core:

- capture pages with the camera, or import images / a PDF
- recognise the text **on the device** (no cloud, no upload)
- edit the text, copy it, share it, export **TXT** and **Word (.docx)**
- every scan is stored in a local history

The product owner writes in Persian and tests on a real phone. The UI ships in **English and
Persian** (`values/` and `values-fa/`), and RTL is a first-class concern.

## 2. Repository map

```
settings.gradle.kts            repositories: google(), mavenCentral(), JitPack (Tesseract)
build.gradle.kts               AGP 8.5.2 + Kotlin 1.9.24
gradle.properties              small-memory build settings (see §4)
keystore.properties            release signing config (demo key - see §10)
keystore/jarscan-demo.jks      the demo signing key
tools/gen_icons.py             regenerates every vector icon + launcher PNG
app/build.gradle.kts           deps, ABI filter (arm64-v8a + armeabi-v7a), signing, R8 off
app/proguard-rules.pro         ready for the day R8 is switched on
app/src/main/AndroidManifest.xml
app/src/main/assets/tessdata/  eng / fas / ara traineddata bundled in the APK
app/src/main/java/app/jarscan/
  JarScanApp.kt                theme + locale at startup, unpacks bundled tessdata
  data/Prefs.kt                SharedPreferences: theme, UI language, engine mode, languages
  data/Scan.kt                 history model
  data/ScanRepository.kt       SQLite history (no ORM)
  export/DocxWriter.kt         hand-written OOXML writer, RTL aware, unit tested
  export/TxtWriter.kt          UTF-8 + BOM
  model/ScanSession.kt         in-memory page queue + per-page OCR results
  ocr/OcrLanguage.kt           language catalogue (ML Kit support, bundled flag, download URL)
  ocr/LanguagePackManager.kt   tessdata directory, asset unpacking, pack downloads
  ocr/ImageFilter.kt           ORIGINAL / ENHANCE / GRAYSCALE / BLACK_WHITE (Otsu)
  ocr/ImagePreprocessor.kt     decode + EXIF rotation + downscale
  ocr/OcrEngine.kt             engine interface, EngineMode, OcrResult
  ocr/MlKitOcrEngine.kt        ML Kit v2, bundled Latin model
  ocr/TesseractOcrEngine.kt    Tesseract 5 via JNI, mutex protected
  ocr/OcrCoordinator.kt        engine selection + fallback + MissingLanguagePackException
  ui/MainActivity.kt           home: camera / file cards, languages row, recent scans
  ui/CameraActivity.kt         CameraX multi-page capture, flash, gallery import
  ui/ReviewActivity.kt         page strip, rotate/filter/delete/add, runs OCR, saves the scan
  ui/ResultActivity.kt         editable text, copy / share / TXT / DOCX
  ui/HistoryActivity.kt        full history
  ui/LanguagesActivity.kt      language selection + pack downloads
  ui/SettingsActivity.kt       theme, UI language, engine, clear history, version
  ui/*Adapter.kt               RecyclerView adapters (ViewBinding)
  ui/UiHelpers.kt              toast helpers
  util/TextUtils.kt            RTL detection, stats, OCR text cleanup, slug (unit tested)
  util/FileUtils.kt            page cache, uri copying, mime helpers
  util/PdfUtils.kt             PdfRenderer -> JPEG pages
app/src/test/java/...          17 JVM unit tests (TextUtils, DocxWriter)
```

## 3. How to build

Toolchain used for v0.1.0: JDK 17 (Temurin), Gradle 8.7 (wrapper), Android SDK platform 34,
build-tools 34.0.0.

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :app:assembleRelease            # signed APK
./gradlew :app:testReleaseUnitTest        # JVM tests
./gradlew :app:lintRelease                # lint (abortOnError is false)
```

The signed APK lands in `app/build/outputs/apk/release/app-release.apk` (~42 MB).

## 4. Decisions that are deliberate (do not "fix" them blindly)

- **Views + ViewBinding, no Compose, no DI, no ORM.** The build has to work on small CI machines
  (the v0.1.0 build ran on 2 cores / 4 GB RAM), and the codebase should stay approachable.
  `gradle.properties` sets `org.gradle.jvmargs=-Xmx1536m` and
  `kotlin.compiler.execution.strategy=in-process` for the same reason.
- **Two OCR engines.** ML Kit (bundled model) is far more accurate for Latin script; Tesseract is
  the only offline option here for Persian/Arabic and other scripts. `OcrCoordinator` picks
  automatically and falls back to Tesseract when ML Kit throws and a pack is installed.
- **Tesseract packs: 3 bundled, the rest downloaded.** `eng`, `fas` and `ara` live in
  `assets/tessdata/` and are copied to `filesDir/tesseract/tessdata` on first launch, because
  Tesseract cannot read from the APK. Extra packs come from `tessdata_fast` over HTTPS and are
  then used offline. This is the only reason the app has the `INTERNET` permission.
- **Hand-written DOCX.** A `.docx` is a zip with a few XML parts; writing it directly avoids a
  ~10 MB document library and lets us set `w:bidi` / `w:rtl` per line, which is what makes mixed
  Persian/English output readable in Word.
- **R8 is off** (`isMinifyEnabled = false`). The native OCR pipelines have not been runtime
  verified with shrinking enabled; rules are already in `app/proguard-rules.pro`.
- **ABI filter** keeps only `arm64-v8a` and `armeabi-v7a` (drops ~35 MB of x86 emulator code).
- **ScanSession is an in-memory singleton.** Simple and good enough for v0.1; pages live in the
  cache directory. When "saved documents" arrives, replace it with a persisted store.

## 5. OCR pipeline in detail

1. `ReviewActivity` iterates `ScanSession.pages`.
2. `ImagePreprocessor.prepare(path, rotation, filter)` decodes with `inSampleSize`, applies the
   EXIF rotation plus the user's rotation, downscales to 2200 px on the long edge, then applies the
   page filter (`ENHANCE` = desaturate + contrast, `BLACK_WHITE` = Otsu threshold).
3. `OcrCoordinator.recognize(bitmap, languages, mode)`:
   - `AUTO` → ML Kit when every selected language is Latin (`OcrLanguage.mlKit`), else Tesseract.
   - `MLKIT` / `TESSERACT` force one engine. Tesseract only ever uses packs that are installed,
     and throws `MissingLanguagePackException` when nothing usable is on disk (the UI then sends
     the user to the languages screen).
4. Results are normalised by `TextUtils.normalizeOcrText`, stored in `ScanSession.results`, and the
   scan is inserted into SQLite **immediately** (`ReviewActivity.saveScan`) so nothing is lost if
   the process dies.

## 6. Verification status — read this before claiming anything works

Verified for v0.1.0:

- `:app:assembleRelease` succeeds; APK is signed, `minSdk 24`, `targetSdk 34`, 42 MB.
- APK contains `assets/tessdata/{eng,fas,ara}.traineddata`, both ABIs of
  `libtesseract.so` / `libleptonica.so` / `libmlkit_google_ocr_pipeline.so`, and the ML Kit model
  assets.
- 17 JVM unit tests pass (`TextUtils`, `DocxWriter`).

**Not verified:** nothing has been run on a device or emulator — the build machine has no KVM.
So the following are *unverified assumptions*, in priority order for the first device test:

1. ML Kit bundled model initialises without Play Services (it should; if it does not, the
   Tesseract fallback in `OcrCoordinator` covers it).
2. Tesseract initialises from `filesDir/tesseract` with `fas+eng` and returns sensible Persian text.
3. CameraX capture, PDF import and the DOCX/TXT export intents behave on a real phone.
4. `AppCompatDelegate.setApplicationLocales` in `Application.onCreate` switches the UI language
   without a restart loop.

## 7. Roadmap (owner asked for these next)

1. **PDF creation** — text → PDF, and ideally a searchable PDF. Natural home: a new
   `export/PdfWriter.kt` next to `DocxWriter`, wired into `ResultActivity` the same way
   (one `CreateDocument` contract + one button).
2. **Saved documents / folders** instead of the flat history list — this is the point where
   `ScanSession` should become persistent.
3. On-device translation / summarisation, perspective crop, edge detection, batch export,
   Play Store release.

## 8. Conventions

- Kotlin, 4-space indent, no wildcard imports, no `!!`.
- Every user-visible string goes in **both** `values/strings.xml` and `values-fa/strings.xml`.
- New screens: XML layout + ViewBinding, ids in `camelCase`, list screens use a small
  `RecyclerView.Adapter` in `ui/`.
- Anything pure (text handling, file formats) goes in `util/` or `export/` and gets a JVM unit test.
- Add a dependency only when it earns its size; the APK is already 42 MB because of the two
  offline engines.

## 9. Gotchas that already cost time

- **Android's `java.util.zip.ZipOutputStream` has `putNextEntry(ZipEntry)`, not `putEntry`.**
  (`putEntry` exists nowhere; the first compile failed on exactly this.)
- `PdfRenderer` / `PdfRenderer.Page` are closed explicitly in `PdfUtils` instead of with `use`.
- `TessBaseAPI` is **not** thread safe — keep the mutex in `TesseractOcrEngine`.
- `TessBaseAPI.init()` may be called again to switch languages, but after `recycle()` the
  instance is dead, hence `api = null` on failure.
- ML Kit reports no confidence, so `OcrResult.confidence` is `null` for that engine.
- `tessdata_fast` files from the `main` branch are Tesseract 5 format (traineddata version 24),
  which matches the Tesseract 5.5.1 inside `tesseract4android-openmp:4.9.0`.
- Icons are generated: edit `tools/gen_icons.py` and re-run it rather than hand-editing XML.

## 10. Release process used for v0.1.0

```bash
./gradlew :app:assembleRelease
gh release create v0.1.0 app/build/outputs/apk/release/app-release.apk \
   --title "JarScan v0.1.0" --notes "..."
```

The repository is public: <https://github.com/Daronely/JarScan>. Bump `versionCode` /
`versionName` in `app/build.gradle.kts` for every release.

## 11. Security notes

- The demo keystore (`keystore/jarscan-demo.jks`, password `jarscan`) is committed **on purpose**
  so the signed build is reproducible. Replace it before any real distribution and keep the new
  keystore out of git.
- A GitHub token was pasted into the original chat by the owner. It was used only to create this
  repository and its first release, and the owner was told to revoke it. Never commit tokens.

