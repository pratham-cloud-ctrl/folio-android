# Folio 0.2.2 verification — 2 November 2026

**Zoom and navigation patch; debug-signed development preview.** These checks establish the named functional behaviors on the stated targets, not consumer-release qualification or measured smoothness across phones.

| Check | Result | Evidence |
|---|---|---|
| Unit/framework tests | **61 passed, 0 failed**, eight suites; includes ten focal-zoom, pan-boundary, residual movement and inverse-coordinate tests | [Suite counts](verification/0.2.2/unit-tests.json) |
| Android lint | **0 errors, 26 warnings**; no errors baselined away | [Issue summary](verification/0.2.2/lint-summary.json) |
| Builds | Debug APK, instrumentation helper and R8-optimized preview built successfully | [Full build](verification/0.2.2/build.log), [final helper build](verification/0.2.2/helper-build.log) |
| Android pointer tests, API 35 x86_64 emulator | **8 passed:** seven new reader tests and the existing editor regression | [Standalone runner output](verification/0.2.2/reader-editor-api35.log) |
| Visual check | Inspected a native screenshot after pinch and pan at 233% zoom; page, reset control and reader navigation are visible | [Generated guide screenshot](screenshots/0.2.2/01-zoomed-reader.png) |
| Optimized APK | Version 0.2.2/code 4, 7,502,819 bytes; v2 signature and ZIP alignment pass; min API 28/target 36; no internet/broad-storage permission or diagnostic activity | [APK inspection](verification/0.2.2/apk-inspection.json) |
| Connected phone | Optimized preview updated **in place** on model 24116RNC1I using `adb install -r`; installer returned Success, launch returned Status: ok, installed version confirmed as 0.2.2/code 4 | [Installation record](verification/0.2.2/apk-inspection.json) |

## Pointer behavior exercised

The new device suite uses simultaneous moving pointers against generated six-page PDFs, rather than setting zoom through a test-only action. It checks:

- Pinch zoom, one-finger pan while enlarged, and double-tap reset.
- An off-center double tap keeping the tapped PDF coordinate under the finger, then native fitted-width vertical scrolling.
- Horizontal panning within an enlarged page, followed by a fitted-width page turn.
- Movement beyond the zoomed bottom edge continuing into the document.
- Two-finger navigation in Pen mode settling on the next horizontal page without creating ink.
- Two-finger Pen/Eraser cancellation and accurate PDF coordinates for a stroke drawn after zooming.
- Switching between continuous and horizontal reading through the actual appearance control while retaining the page and working Next/Previous buttons.

The existing editor regression also passed: writing styles, color and opacity, finger weight, tiny strokes, two-finger eraser cancellation, undo/redo, saving/reopening editable marks and native rendering. The suite creates and removes its own navigation fixtures and restores its preferences. It does not inspect personal phone documents.

## Provenance and remaining limits

The released preview SHA-256 is `42c0b1ad726f91febeec0eb9dab084b659bd3962d49c2572c4215b5cd45bd689`. [Source fingerprints](verification/0.2.2/source-sha256.json) identify the build configuration and gesture implementation used for these checks. The final helper-only change corrected dialog dismissal in the test harness; it did not change the app APK. The release includes an APK, source archive and checksums.

An initial layout-switch test selected two switches and then an earlier harness dispatched Back to the Activity rather than the sheet. Both harness issues were corrected and the complete eight-test run passed. A host-memory-related emulator System UI ANR also occurred during an earlier screenshot attempt; that obstructed image is excluded. The final screenshot was inspected without the system dialog. These are functional checks with software graphics, not frame-time, latency or fling-distance benchmarks.

The phone result confirms installation and launch of the optimized artifact. The automated pointer suite ran on the emulator using the debug variant; physical multi-touch feel, physical stylus pressure/palm rejection, accessibility/TalkBack, mixed page sizes, broad Android/OEM/PDF/provider coverage, process death and sustained performance still need qualification. Rendering remains bounded rather than tiled at extreme zoom. See [release gates](RELEASE.md) and [feature scope](FEATURES.md).

The 26 lint warnings remain visible and include dependency updates, backup configuration, API/style suggestions and a dependency trust-manager warning. The preview uses the local debug signing key; a CI build may have a different signer. Original 0.2.1 release assets and historical validation records are preserved.

Hosted [Android verification passed](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/41397040602) for source commit `8a9d9669a44ee73df455a193d9df8cec40a5298f`, alongside [repository checks](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/41397040578). The Android workflow built debug/optimized APKs and the instrumentation helper, ran host tests/lint, and uploaded artifacts. It does not execute emulator pointer tests; those are the separately recorded local results above.

The [v0.2.2 prerelease](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.2) points to that source commit. Its accompanying source ZIP is a snapshot of that commit; later documentation may record the completed hosted run without changing the APK or archived implementation.
