# Folio for Android

A native, offline PDF library and reader built with Kotlin and Jetpack Compose. Warm light mode, forest dark mode, editable markup and practical document tools. No account, ads, analytics SDK or internet permission.

**Folio 0.2 (27 October 2026)** expands the editor with multiple pen styles/colors, editable annotations, notes/shapes/stamps, undo/redo/erase, plus offline reading, document exports and manual scan cleanup. See [what changed and how to use it](docs/UPGRADE-0.2.md).

**0.2.1 polish (28 October 2026):** clearer library search and empty states, more comfortable long titles and large text, always-accessible reading controls, grouped PDF tools and reliable queued Open With requests. [Changes and verification](docs/UPGRADE-0.2.1.md).

| Your library | Writing tools | The workbench |
|---|---|---|
| ![Light library](docs/screenshots/0.2.1/01-library-light.png) | ![Pen controls](docs/screenshots/0.2.1/04-pen-controls.png) | ![Grouped tools](docs/screenshots/0.2.1/02-workbench.png) |

**Status: development preview, not yet a consumer release.** See [feature coverage](docs/FEATURES.md) and [release gates](docs/RELEASE.md) for precise scope. An APK build is not evidence of feature parity or measured superiority to another reader.

## Build and run

Open this folder in Android Studio. Use JDK 17 or newer, Android SDK 36 and Build Tools 35.0.0. The Gradle wrapper pins Gradle 8.14.3. Android 9 (API 28) and newer are supported by the manifest.

```powershell
# Set JAVA_HOME to your JDK installation, or use Android Studio's bundled JDK.
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Install on a device with `adb install -r <apk>`, or transfer the APK and use Android's package installer. Android may require allowing installation from the file manager used. Do not share a release signing key in this repository.

`gradlew :app:assemblePreview` builds a smaller R8-optimized APK at `app/build/outputs/apk/preview/app-preview.apk`. It uses the local debug signing key for review and is **not** a store-signed consumer release. Its debug-only diagnostics activity is absent. Current results are in [0.2.1 validation](docs/VALIDATION-0.2.1.md); [earlier 0.2 results](docs/VALIDATION.md) remain available separately.

GitHub Actions builds both debug and optimized preview APKs, compiles the device-test helper, runs local tests and lint, and uploads APKs/reports for 14 days. Device tests require an emulator or authorized phone and are not run by that workflow. Local preview APKs use your own debug key; builds from different machines or CI may require a different install because their signing keys differ. Export important library files before uninstalling.

For a debug-only native smoke check, install the debug APK and run `adb shell am start -n app.folio.reader/.diagnostics.NativeSmokeActivity`. It generates a public six-page guide, checks isolated rendering, saves local results under the app's private `files/diagnostics/`, and opens the generated guide through the app's normal import intent. It does not inspect library documents. This component is compiled only into debug and internal validation builds.

For the same smoke check with R8 shrinking enabled, build `:app:assembleValidation`. This internal QA variant includes the same diagnostic component and local debug signing, and temporarily replaces the review app without deleting its data. Restore the `preview` APK afterward. Consumer `release` and review `preview` variants exclude the diagnostic activity.

## Architecture

- `AppModel`: lifecycle-owned state, background operations, imports, reading state and operation feedback.
- `LibraryStore`: private SQLite metadata and private PDF copies. Bookmarks use a foreign key with cascading deletion. Reading progress updates only the reading columns, so starring or renaming cannot reset progress.
- `DraftStore`: atomic private editing drafts; large stroke arrays are not placed in Android saved-state bundles.
- `RenderService`: Android `PdfRenderer` in a manifest-declared isolated process. It receives read-only file descriptors rather than paths and streams PNGs through reliable descriptor pipes. Render width and pixel count are capped.
- `RenderClient`: connection ownership and a 28 MiB image cache. Off-screen eviction leaves bitmap disposal to the garbage collector while Compose may still hold a reference.
- `PdfEngine`: PDFBox Android for page operations, text, form filling, password protection and saved marks. Work is performed away from the UI thread with mixed memory/disk scratch space.
- Compose UI: library, workbench, settings, continuous and horizontal readers, zoom, focus mode, paper tones, contents, search, thumbnails and edit tools.

## Data behavior

Importing copies a PDF into Folio's private library. It does not edit, rename or delete the source URI. Tools produce separate documents. “Remove from library” deletes only Folio's local copy, bookmarks and draft. “Save to device” uses Android's document picker; sharing grants temporary URI access through FileProvider.

Encrypted documents stay encrypted in the library. Reading, raster exports and printing may create private temporary snapshots to display annotation appearances. Unlocked encrypted documents use decrypted snapshots in private cache; session copies are deleted on close and cleared on the next startup after an interrupted session. Passwords are not persisted. Backup is disabled in the manifest. Incremental edits to encrypted PDFs preserve passwords and permissions but can retain earlier revisions. Processing does not provide forensic secure erasure, DRM, or protection against a compromised device.

## Research baseline

There are many apps with similar “All PDF Reader” names. The requested baseline was broadened to popular PDF reader tools and Adobe Acrobat's documented Android capabilities, without copying their branding, UI, proprietary features or marketing claims.

- [All PDF Reader, PDF Viewer listing](https://play.google.com/store/apps/details?id=allpdfreader.pdfviewer.editfilepdf)
- [PDF Reader - All PDF Viewer listing](https://play.google.com/store/apps/details?id=com.pdfapp.pdfreader.pdfeditor.pdfscanner)
- [Adobe mobile reader FAQ](https://helpx.adobe.com/acrobat/mobile/get-started/faqs.html)
- [Android Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android PdfRenderer](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer)

Third-party notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). No license for the original Folio source is assumed on behalf of the product owner.
