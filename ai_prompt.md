# ai_prompt.md — context for the next AI working on JarScan

> Read this file first. It explains what JarScan is, how the code is organised, what has and has
> not been verified, and the decisions you should not undo without a reason.
> Last updated for **v1.0.0** (versionCode 3).

## 1. What this is

**JarScan** is an offline OCR scanner for Android. The long-term goal is a full document app
(PDF creation, saved documents, on-device translation). v0.2.0 is the OCR core:

- capture a page with the camera, or import images
- the document outline is detected and can be adjusted, then the page is perspective-corrected
- recognise the text **on the device** (no cloud, no upload)
- edit the text, copy it, share it, export **TXT** and **Word (.docx)**
- overlay mode shows which regions were read and copies one on a long press
- every scan is stored in a local history
- "Auto" runs both engines, scores every candidate result and keeps the best one
- the app learns on the device: which candidate usually wins, and the word fixes the user makes

The product owner writes in Persian and tests on a real phone. The UI ships in **English and
Persian** (`values/` and `values-fa/`), and RTL is a first-class concern.

**Scope note:** v0.1.0 could import PDFs. The owner asked for "file and photo only" for now, so
PDF import was removed in v0.2.0 (`util/PdfUtils.kt` is gone; the code is in git history).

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
app/src/main/assets/tessdata/  eng (fast) / fas (best) / ara (fast) traineddata bundled in the APK
app/src/main/java/app/jarscan/
  JarScanApp.kt                theme + locale at startup, unpacks bundled tessdata
  data/Prefs.kt                SharedPreferences: theme, UI language, engine mode, languages
  data/Scan.kt                 history model
  data/ScanRepository.kt       SQLite history (no ORM)
  data/AdaptiveStore.kt        on-device learning: which candidate wins per language set
  data/CorrectionRepository.kt on-device learning: word fixes from user edits (SQLite)
  data/CorrectionMatcher.kt    pure word-level diff used by the correction store (unit tested)
  export/DocxWriter.kt         hand-written OOXML writer, RTL aware, unit tested
  export/TxtWriter.kt          UTF-8 + BOM
  model/ScanSession.kt         in-memory page queue, per-page OCR results and blocks
  ocr/OcrLanguage.kt           language catalogue (ML Kit support, bundled flag, download URL)
  ocr/LanguagePackManager.kt   tessdata directory, asset unpacking, pack downloads
  ocr/Quad.kt                  document outline + NormalizedPoint (pure Kotlin)
  ocr/DocumentDetector.kt      the "vision" step: finds the page outline (pure Kotlin, unit tested)
  ocr/PerspectiveWarp.kt       flattens the outline into a rectangle (Matrix.setPolyToPoly)
  ocr/ImageFilter.kt           ORIGINAL / ENHANCE / MAGIC / GRAYSCALE / BLACK_WHITE (Otsu)
  ocr/ImagePreprocessor.kt     decode + EXIF rotation + downscale
  ocr/OcrBlock.kt              one recognised line + its box (normalised coordinates)
  ocr/OcrEngine.kt             engine interface, EngineMode, OcrResult
  ocr/MlKitOcrEngine.kt        ML Kit v2, bundled Latin model, line boxes
  ocr/TesseractOcrEngine.kt    Tesseract 5 via JNI, mutex protected, line boxes
  ocr/OcrCoordinator.kt        candidate ensemble, scoring, adaptive order, recognizePage()
  ocr/TextQuality.kt           scores an OCR result (pure Kotlin, unit tested)
  ui/MainActivity.kt           home: camera / file cards, languages row, recent scans
  ui/CameraActivity.kt         CameraX capture, tap-to-focus, flash, gallery import
  ui/CropActivity.kt           detected outline + draggable corners + confirm
  ui/QuadCropView.kt           custom view: page + outline + corner dragging
  ui/ReviewActivity.kt         page strip, crop/rotate/filter/delete/add, runs OCR, saves the scan
  ui/ResultActivity.kt         editable text, copy / share / TXT / DOCX, overlay mode
  ui/OverlayImageView.kt       custom view: page + boxes, long press to copy
  ui/HistoryActivity.kt        full history
  ui/LanguagesActivity.kt      language selection + pack downloads
  ui/SettingsActivity.kt       theme, UI language, engine, clear history, version
  ui/*Adapter.kt               RecyclerView adapters (ViewBinding)
  ui/UiHelpers.kt              toast helpers
  util/TextUtils.kt            RTL detection, stats, OCR text cleanup, slug (unit tested)
  util/FileUtils.kt            page cache, uri copying, mime helpers
app/src/test/java/...          26 JVM unit tests (TextUtils, DocxWriter, DocumentDetector/Quad)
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

1. **Capture** — `CameraActivity` takes one photo and hands the page straight to `CropActivity`
   (the camera does not wait for another shot; extra pages are added from the review screen).
2. **Detect** — `DocumentDetector` runs on a ~900 px copy of the page: Otsu split into bright/dark
   candidates, largest connected component, convex hull, four extreme corners, scored by
   rectangularity and by how many corners hug the frame. `null` means "no convincing outline" and
   the UI falls back to an inset full-frame quad.
3. **Adjust + flatten** — `QuadCropView` lets the user drag the corners; `PerspectiveWarp` writes a
   new, perspective-corrected JPEG and `ScanSession.applyCrop` points the page at it. The untouched
   capture stays in `Page.originalPath`, so a page can be re-cropped later.
4. **Prepare** — `ImagePreprocessor.prepare(path, rotation, filter)` decodes with `inSampleSize`,
   applies EXIF + user rotation, downscales to 2200 px and applies the page filter.
5. **Recognise** — `OcrCoordinator.recognizePage` builds a candidate list (engine x clean-up
   filter x page-segmentation mode), orders it with the learned preferences from `AdaptiveStore`,
   and reads the page with each candidate until one is good enough:
   - `AUTO` runs **both** engines; `MLKIT` / `TESSERACT` force one. Tesseract only ever uses
     installed packs and throws `MissingLanguagePackException` when nothing usable is on disk.
   - Every result is scored with `TextQuality.scoreWithConfidence`; the highest score wins. This
     is what fixes "Auto says there is no text, but ML Kit can read it": an empty result scores 0.
   - Tesseract output goes through `TextUtils.fixRtlLines` (see §9) before it is scored.
   - `AccuracyMode.FAST` = one read per engine, `ACCURATE` = up to 8 candidates with an early stop.
6. **Learn** — the winning candidate is counted in `AdaptiveStore`, and when the user edits the
   text before saving, `CorrectionRepository` stores the word fixes and applies them (after the
   same fix has been seen twice) to later scans. Both can be cleared in Settings.
7. **Store** — results (text, per-line blocks, confidence, engine, filter) go into
   `ScanSession.results` and the scan is inserted into SQLite immediately, so nothing is lost if
   the process dies. `ResultActivity` shows the text and, in overlay mode, the same page image with
   the boxes drawn on it.

## 6. Verification status — read this before claiming anything works

Verified for v1.0.0:

- `:app:assembleRelease` and `:app:bundleRelease` succeed; the APK is signed, `minSdk 24`,
  `targetSdk 36`, 44 MB, and lint reports 0 errors.
- 51 JVM unit tests pass (`TextUtils`, `DocxWriter`, `DocumentDetector`/`Quad`, `TextQuality`,
  `CorrectionMatcher`).
- The APK contains `assets/tessdata/{eng,fas,ara}.traineddata` (Persian is the 3.2 MB "best"
  model), both ABIs of `libtesseract.so` / `libleptonica.so` / `libmlkit_google_ocr_pipeline.so`,
  and the ML Kit model assets.
- **The OCR pipeline was measured, not guessed.** A throwaway harness (outside this repo) rendered
  synthetic phone photos (tilted page, uneven lighting, shadow, noise, blur) in English and Persian,
  ran the real Tesseract 5 CLI with the same traineddata the app ships, and scored every
  (filter x psm) combination against the ground truth:
  - Tesseract returns RTL lines mirrored. Unrepaired, Persian character error is ~78%; after
    `TextUtils.fixRtlLines` it is ~11-13%. This was the single biggest accuracy bug in v0.2.0.
  - No single filter or layout mode wins everywhere (0.126 to 0.35 character error on the same
    page), which is why the coordinator tries several.
  - `TextQuality` picks a candidate within 0.6% of the best possible result; "longest text" is off
    by 10%. Those weights are what `TextQuality` implements.
  - The Kotlin `fixRtlLines` was run against the captured raw Tesseract output and reproduces the
    same numbers as the Python reference used during tuning.

**Not verified:** nothing has been run on a device or emulator — the build machine has no KVM.
So the following are *unverified assumptions*, in priority order for the first device test:

1. `targetSdk 36` edge-to-edge behaviour: every activity now pads itself with the system bar
   insets (`View.applySystemBarInsets()`), but that has never been seen on a screen.
2. ML Kit bundled model initialises without Play Services (if it does not, Tesseract covers it).
3. The multi-pass ensemble is slower than v0.2.0 by design (up to 8 reads per page); check that the
   wait is acceptable, and that the early stop does not cut a good read short.
4. Overlay boxes line up with the text on a real photo (Tesseract line boxes in particular).
5. The learning stores behave after a long session (they are bounded, but untested on device).

## 7. Roadmap (owner asked for these next)

1. **PDF creation** — text → PDF, and ideally a searchable PDF. Natural home: a new
   `export/PdfWriter.kt` next to `DocxWriter`, wired into `ResultActivity` the same way
   (one `CreateDocument` contract + one button).
2. **Saved documents / folders** instead of the flat history list — this is the point where
   `ScanSession` should become persistent, and it is also what would let overlay mode work for
   scans reopened from history (today it only works for the session that produced the scan).
3. **Neural image enhancement** (super-resolution / denoise) before recognition — the owner asked
   for "a model that enhances the photo and then reads it". v0.2.0 ships the classical version of
   that idea (`ImageFilter.MAGIC`: illumination division + contrast stretch). A TFLite/ONNX model
   would need a new dependency, a bundled model file and a runtime check on a device first.
4. On-device translation / summarisation, batch export, Play Store release.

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
- **Bump `LanguagePackManager.BUNDLED_VERSION` whenever the assets in `assets/tessdata` change.**
  Otherwise an upgrade keeps the old file that is already unpacked in `filesDir` — that is how
  v0.1.0 users would have stayed on the weak Persian model.
- Cropping writes a **new** file and resets `Page.rotation`; the original capture stays in
  `Page.originalPath`. Never mutate the file a page points at.
- Overlay boxes are in normalised coordinates of the image that OCR actually read, so
  `ResultActivity` must prepare the page with `PageResult.filter` (the filter that was used), not
  with whatever filter the user has selected now.
- `TessBaseAPI` is **not** thread safe — keep the mutex in `TesseractOcrEngine`.
- `TessBaseAPI.init()` may be called again to switch languages, but after `recycle()` the
  instance is dead, hence `api = null` on failure.
- `TessBaseAPI.getResultIterator()` must be `delete()`d, and it is wrapped in `runCatching`
  because a failure there must never break recognition.
- ML Kit reports no confidence, so `OcrResult.confidence` is `null` for that engine — and the
  confidence retry in `OcrCoordinator` therefore only applies to Tesseract.
- `tessdata_fast` and `tessdata_best` files from the `main` branch are Tesseract 5 format
  (traineddata version 24), which matches the Tesseract 5.5.1 inside
  `tesseract4android-openmp:4.9.0`.
- **Tesseract emits right-to-left lines in visual order**: the RTL text is mirrored, while embedded
  Latin/digit runs keep their normal order. `TextUtils.fixRtlLines` reverses the line and then
  re-reverses those left-to-right segments. Do not "simplify" it to a plain `reversed()` - that
  breaks every number and English word inside Persian text.
- `CorrectionMatcher.wordPairs` only learns when the edited text has exactly the same number of
  words as the original; anything else is a rewrite and is ignored on purpose.
- `TextQuality` weights were tuned on real output; changing them without re-measuring will quietly
  change which candidate wins.
- Icons are generated: edit `tools/gen_icons.py` and re-run it rather than hand-editing XML.
- Unit tests compile against `android.jar`, so `java.awt` / `javax.imageio` are **not** available
  in `app/src/test`. Anything that needs them (e.g. a visual check of the detector) has to live in
  a throwaway JVM project outside the repo.

## 10. Release process used for v1.0.0

```bash
./gradlew :app:assembleRelease      # GitHub APK (demo key)
./gradlew :app:bundleRelease        # Play AAB (point keystore.properties at the Play key first)
gh release create v1.0.0 app/build/outputs/apk/release/app-release.apk \
   --title "JarScan v1.0.0" --notes "..."
```

The repository is public: <https://github.com/Daronely/JarScan>. Bump `versionCode` /
`versionName` in `app/build.gradle.kts` for every release.

## 12. Google Play notes

- `targetSdk` is 36 and `compileSdk` is 36 (AGP 8.5.2 needs
  `android.suppressUnsupportedCompileSdk=36` in `gradle.properties`).
- Upload the **AAB** from `bundleRelease`, signed with the owner's own key. The demo key must not
  be used for Play.
- The app declares `CAMERA` and `INTERNET`; Play asks for a short justification for the camera
  permission, and a privacy policy URL is mandatory.
- Everything the app does is on-device, which is the easiest story to tell in the data safety
  form: no data collected, no data shared.

## 11. Security notes

## 11. Security notes

- The demo keystore (`keystore/jarscan-demo.jks`, password `jarscan`) is committed **on purpose**
  so the signed build is reproducible. Replace it before any real distribution and keep the new
  keystore out of git.
- A GitHub token was pasted into the original chat by the owner. It was used only to create this
  repository and its first release, and the owner was told to revoke it. Never commit tokens.

