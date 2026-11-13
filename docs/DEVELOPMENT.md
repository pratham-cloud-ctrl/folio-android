# Developing Folio

Folio is a native Kotlin/Jetpack Compose Android app. The current source version is **0.3.0 / version code 5, a development preview**. Building successfully does not establish consumer readiness or feature parity with another reader.

[Project overview](../README.md) · [Feature coverage](FEATURES.md) · [Current-version validation](VALIDATION-0.3.0.md) · [0.3.0 changes](UPGRADE-0.3.0.md) · [Earlier gesture changes](UPGRADE-0.2.2.md) · [Release gates](RELEASE.md) · [Privacy behavior](PRIVACY.md) · [Third-party notices](../THIRD_PARTY_NOTICES.md)

On this page: [Setup](#setup) · [Build and test](#build-and-test) · [Variants and signing](#variants-and-signing) · [Native diagnostics](#native-diagnostics) · [Packaging](#packaging) · [Code map](#code-map) · [Data behavior](#data-behavior) · [Validation boundaries](#validation-boundaries)

## Setup

Open the repository root in Android Studio, or use its Gradle wrapper from a terminal. Run the commands below from that root.

| Requirement | Repository configuration |
|---|---|
| Java | JDK 17 is the CI baseline; Java and Kotlin target JVM 17 |
| Android SDK | Compile/target API 36; install platform 36 and Build Tools 35.0.0, as the workflow does |
| Android device | Android 9 / API 28 or newer |
| Build tooling | Gradle 8.14.3 wrapper, Android Gradle Plugin 8.13.0, Kotlin 2.2.10 |

Set `JAVA_HOME` to a compatible JDK and configure the Android SDK through Android Studio, an `ANDROID_HOME` environment variable, or a local `local.properties` file containing `sdk.dir`. Keep that machine-specific file out of source control. For terminal use, add the SDK's `platform-tools` and `cmdline-tools/latest/bin` directories to `PATH` so `adb` and `sdkmanager` are available.

With Android SDK Command-line Tools installed, install the packages and accept their licenses:

**Windows PowerShell**

```powershell
sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
sdkmanager.bat --licenses
```

**macOS / Linux**

```sh
sdkmanager 'platforms;android-36' 'build-tools;35.0.0' 'platform-tools'
sdkmanager --licenses
# Needed only if the checkout lost the wrapper's executable bit:
chmod +x gradlew
```

The first build needs network access for the pinned Gradle distribution and dependencies. Robolectric also downloads its Android test runtimes when first used. This build-time access is separate from the app, whose manifest contains no internet permission. Do not depend on ignored `tools/local/` content for a portable checkout.

## Build and test

**Windows PowerShell**

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:assembleDebugAndroidTest
```

**macOS / Linux**

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleDebugAndroidTest
```

The first task creates `app/build/outputs/apk/debug/app-debug.apk`. Unit/framework tests run on the host using JUnit and Robolectric; lint checks the Android sources. `assembleDebugAndroidTest` compiles the instrumentation helper but **does not execute device tests**.

Install the debug APK on an emulator or a device you are authorized to use:

```sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then execute instrumentation tests with the appropriate wrapper:

```powershell
# Windows PowerShell
.\gradlew.bat :app:connectedDebugAndroidTest
```

```sh
# macOS / Linux
./gradlew :app:connectedDebugAndroidTest
```

Device tests install and launch the app and test helper, navigate the interface, and create test documents. Use a dedicated emulator or test installation. With several connected devices, choose the intended serial with `adb -s SERIAL ...`; set `ANDROID_SERIAL` for a targeted Gradle device run.

| Output | Location |
|---|---|
| Unit test HTML | `app/build/reports/tests/testDebugUnitTest/index.html` |
| Unit test XML | `app/build/test-results/testDebugUnitTest/` |
| Lint HTML | `app/build/reports/lint-results-debug.html` |
| Device test reports | `app/build/reports/androidTests/connected/` |

The [Android workflow](../.github/workflows/android.yml) builds debug and optimized preview APKs, compiles the instrumentation helper, runs unit/framework tests and lint, and uploads APKs/reports for 14 days. It uses Ubuntu 24.04 and JDK 17. It does not run an emulator. The [0.2.2 hosted run passed on 2 November 2026](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/41397040602); its [validation record](VALIDATION-0.2.2.md) preserves the separate local pointer-test results. This is historical evidence. Record current results in [0.3.0 validation](VALIDATION-0.3.0.md). The [0.2.1 verification](VALIDATION-0.2.1.md) preserves its historical billing-blocked attempt and local device evidence. Android CI runs for app/build-input changes or manual dispatch; documentation has its own lightweight [repository checks](../.github/workflows/repository.yml).

## Variants and signing

| Variant | Purpose | Optimization | Signing / diagnostics |
|---|---|---|---|
| `debug` | Daily development and instrumentation | Unshrunk | Local debug key; native diagnostic activity included |
| `preview` | Smaller APK for review | R8 and resource shrinking | Local debug key; diagnostic activity excluded |
| `validation` | Internal native smoke with shrinking enabled | Same as preview | Local debug key; debug diagnostic source set included |
| `release` | Foundation for an owner-signed release | R8 and resource shrinking | No release signing configuration or secret provided; diagnostics excluded |

Build the review APK with `.\gradlew.bat :app:assemblePreview` on Windows or `./gradlew :app:assemblePreview` on macOS/Linux. It appears at `app/build/outputs/apk/preview/app-preview.apk`. The corresponding validation task is `:app:assembleValidation`, producing `app/build/outputs/apk/validation/app-validation.apk`.

All variants use the same application ID, `app.folio.reader`. Debug, preview and validation normally share the debug key on a given machine, so they replace the same installed app when that key matches. `validation` inherits release-like settings; including debug diagnostic sources does not make it a debuggable build.

**Local and CI debug keys differ.** Android will reject an update signed by another key, even when the package name and version match. Use the original signing key to update in place. If you choose to uninstall before installing another build, first save important documents outside Folio: uninstalling removes its private library and drafts. A CI preview APK is not an owner-signed store release.

The repository contains no consumer signing key. `:app:bundleRelease` creates an unsigned release bundle for inspection. Configure secure signing outside source control when preparing a real release, and follow the [distribution gates](RELEASE.md). Do not commit keystores, passwords, `keystore.properties` or environment secrets.

## Native diagnostics

The [native smoke activity](../app/src/debug/java/app/folio/reader/diagnostics/NativeSmokeActivity.kt) processes generated public guide pages, not existing library documents. It checks real Android rendering and process isolation, page operations, encryption round trips, image-to-PDF, unchanged source bytes and saved editable annotation appearances. On success it opens a generated ink guide through the app's normal import flow.

After installing the debug APK, launch it with:

```sh
adb shell am start -n app.folio.reader/.diagnostics.NativeSmokeActivity
```

Results remain private under `files/diagnostics/`, including `native-smoke.json`, generated PDFs and rendered PNGs. With the debuggable `debug` variant installed, inspect the result using:

```sh
adb shell run-as app.folio.reader cat files/diagnostics/native-smoke.json
```

For a smoke check with R8 enabled, build and install the `validation` APK and launch the same activity. Its private files are not directly available through `run-as` because that variant is not debuggable. Restore the preview APK when finished reviewing. The delivered preview and release variants exclude the activity entirely; a missing diagnostic component there is expected.

## Packaging

The optional [PowerShell helper](../tools/package.ps1) copies an already-built preview APK into `dist/`, creates a source ZIP and writes sizes and SHA-256 hashes to `dist/checksums.json`. It requires Git and PowerShell; it does not build, test or supply consumer signing.

Build the preview from the same checkout first, then run:

```powershell
.\gradlew.bat :app:assemblePreview
pwsh -File .\tools\package.ps1 -Version 0.3.0
```

Use the version declared in [app/build.gradle.kts](../app/build.gradle.kts); the helper rejects a different requested version. It restricts the archive to Folio source paths and excludes local tool material, build output, `dist/` and unrelated projects. Verify the output and recorded checksums before sharing it. Packaging alone does not establish that an APK was built from the accompanying source.

## Code map

| Area | Entry points and responsibilities |
|---|---|
| Activity and incoming files | [MainActivity](../app/src/main/java/app/folio/reader/MainActivity.kt) handles Open With/Share PDF intents and keeps an incoming URI pending while the model is busy. General provider/process-restoration qualification remains open. |
| Application state | [AppModel](../app/src/main/java/app/folio/reader/AppModel.kt) owns lifecycle state, background operations, imports, progress, private drafts and operation feedback. |
| Persistent library | [LibraryStore](../app/src/main/java/app/folio/reader/core/LibraryStore.kt) stores SQLite metadata and private PDF copies. Bookmark rows cascade on document deletion; progress updates touch reading columns independently of rename/star updates. |
| Editing drafts | [DraftStore](../app/src/main/java/app/folio/reader/core/DraftStore.kt) writes private JSON through `AtomicFile`. Large stroke arrays stay out of Android saved-state bundles. |
| Native rasterization | [RenderService](../app/src/main/java/app/folio/reader/pdf/RenderService.kt) hosts Android `PdfRenderer` in an isolated process, accepts read-only file descriptors and returns PNG data through reliable descriptor pipes. [IRenderer](../app/src/main/aidl/app/folio/reader/pdf/IRenderer.aidl) defines its interface. |
| Render sessions/cache | [RenderClient](../app/src/main/java/app/folio/reader/pdf/RenderClient.kt) owns binding/session cleanup and a 28 MiB bitmap cache. Eviction leaves reclamation to GC because Compose may still display a bitmap. |
| PDF operations | [PdfEngine](../app/src/main/java/app/folio/reader/pdf/PdfEngine.kt) and other files in `pdf/` use PDFBox Android for document operations, extraction, forms, encryption and saved marks. Mixed memory/disk scratch uses a 24 MiB memory allowance; parsing for these tools remains in the app process. |
| Interface | [FolioApp](../app/src/main/java/app/folio/reader/ui/FolioApp.kt) routes library, reader, workbench and settings. [ReaderScreen](../app/src/main/java/app/folio/reader/ui/ReaderScreen.kt), [ReadingAssist](../app/src/main/java/app/folio/reader/ui/ReadingAssist.kt) and [ImagePreparationDialog](../app/src/main/java/app/folio/reader/ui/ImagePreparationDialog.kt) contain the reading, offline assistance and manual image-preparation flows. |
| Page gestures | [PageViewport](../app/src/main/java/app/folio/reader/ui/PageViewport.kt) contains focal zoom, bounded pan and inverse coordinate math. [PageNavigationGestures](../app/src/main/java/app/folio/reader/ui/PageNavigationGestures.kt) arbitrates page movement; [EditablePdfPage](../app/src/main/java/app/folio/reader/ui/EditablePdfPage.kt) applies transforms, maps ink coordinates and hands remaining movement to native scrolling. |
| Text selection and search | [PdfTextIndex](../app/src/main/java/app/folio/reader/pdf/PdfTextIndex.kt) builds bounded page indexes from the permitted source text. [ReaderTextTools](../app/src/main/java/app/folio/reader/ui/ReaderTextTools.kt) exposes selection/copy/markup and occurrence navigation; marks retain line regions and standard PDF quadrilaterals. |
| Visual page organization | [PageOrganizerDialog](../app/src/main/java/app/folio/reader/ui/PageOrganizerDialog.kt) previews a local page plan, including selection, arrow moves, rotation, duplication, deletion and undo; saving creates a derivative. |
| Library batch actions | [LibraryScreen](../app/src/main/java/app/folio/reader/ui/LibraryScreen.kt) keeps selected IDs across filtering and labels hidden selections. AppModel runs operations on workers; LibraryStore updates only requested metadata columns in a transaction. |
| Tests | [Host tests](../app/src/test/java/app/folio/reader/) use controlled document/geometry fixtures. [Device tests](../app/src/androidTest/java/app/folio/reader/) exercise Android rendering and Compose interactions. |

Render requests are capped at 2,400 pixels wide and six million pixels; this is not a tiled extreme-zoom renderer. Resource limits and implemented feature boundaries are collected in [FEATURES.md](FEATURES.md).

## Data behavior

Imports copy selected PDFs into `files/documents/`; original URIs are not edited, renamed or deleted. SQLite stores names, byte/page counts, reading progress, stars, collections and bookmarks. Reading preferences are local; drafts live under `files/drafts/`. Tools save separate library documents or explicit exports. “Remove from library” deletes Folio's PDF copy, associated bookmarks and draft, without removing original or previously exported files.

“Save to device” uses Android's document picker. Sharing uses temporary URI grants through [FileProvider](../app/src/main/res/xml/file_paths.xml); printing, camera capture and external links hand off to Android or another app. External document links require confirmation. Read aloud selects an installed voice that advertises offline support; Folio does not bundle a voice model. Providers, receiving apps and speech engines have their own behavior and privacy practices.

Encrypted originals remain encrypted in the library and passwords are held only for the active session. Reading annotated or encrypted documents can create private flattened snapshots; an unlocked encrypted document's snapshot may be decrypted. Session reading copies are deleted on close. Startup removes stale files from the `work`, `exports`, `camera` and `prepared` cache folders after interrupted sessions. PDFBox may also use the app cache for scratch files. Test cleanup under cancellation, force-stop and low storage before drawing stronger guarantees.

Android backup is disabled in the [manifest](../app/src/main/AndroidManifest.xml). Uninstalling or clearing app data removes the private library. There is no complete library export/restore feature yet. Incremental encrypted edits can retain earlier revisions; visible cropping does not remove hidden content. Folio does not provide secure redaction, forensic erasure, DRM or protection on a compromised device. See the [privacy draft](PRIVACY.md) and [release gates](RELEASE.md) for the remaining work.

## Validation boundaries

Keep executed results separate from intended coverage. Use the [0.3.0 record](VALIDATION-0.3.0.md) for current checks and results. The [0.2.2 record](VALIDATION-0.2.2.md), [0.2.1 record](VALIDATION-0.2.1.md) and [earlier 0.2 record](VALIDATION.md) describe their own fixtures, builds and limits and remain historical evidence.

- Robolectric's native image tests use API 34 because the configured API 35 native graphics backend is unsupported on Windows; other framework tests use API 35. Do not remove the native pixel checks to conceal a host/runtime mismatch.
- Emulator rendering and editor checks do not prove physical stylus pressure/palm rejection, camera quality, installed offline voices, printer/provider compatibility, TalkBack, broad Android/OEM reliability or performance on real phones.
- Software graphics and host memory pressure affect emulator responsiveness. No comparative smoothness, frame-rate or latency benchmark has been established. Macrobenchmarks, baseline profiles and named-device measurements remain release work.
- An exploratory lifecycle/recreation harness did not complete reliably and is not a passing committed test. Queued imports, process death and external providers still need qualification.
- OCR, automatic perspective correction, direct editing of existing page text, foreign-annotation editing, certificate signatures and secure redaction remain gaps. Review [feature coverage](FEATURES.md) before adding parity claims to documentation or a store listing.

Use generated or legally distributable PDFs in tests and screenshots. Keep personal documents, local diagnostic dumps and signing material out of the repository. Third-party dependencies and recorded lint warnings still require review before consumer distribution.
