# Verification — Folio 0.2, 27 October 2026

**Result: an expanded development preview. Consumer release and full offline competitor parity remain open.** No physical phone installation was performed for this upgrade, as requested. Earlier physical-device evidence applies to version 0.1 and is preserved in [the historical report](verification/0.1-validation.md).

## Executed checks

| Check | Result | Evidence |
|---|---|---|
| Local unit / Android-framework tests | **51 passed, 0 failed** across seven suites | [JUnit summary](verification/0.2/unit-tests.json); original XML under `app/build/test-results/testDebugUnitTest/` |
| Android lint | **0 errors, 26 warnings** | [Lint summary](verification/0.2/lint-summary.json); full report under `app/build/reports/lint-results-debug.html` |
| API 35 emulator native rendering | **Pass:** public six-page guide rendered at 768 × 1,086; 13,056 sampled non-white pixels; isolated renderer process | [Native result](verification/0.2/native-smoke-api35.json) |
| API 35 emulator document operations | **Pass:** ordered page operations, AES-256 round trip, saved text, image-to-PDF and unchanged source | Same native result |
| Editable ink appearance rendering | **Pass:** colored pen/pencil/marker/calligraphy annotations saved, reopened and rendered through a temporary appearance snapshot; 5,546 sampled colored pixels | Native result; [render](screenshots/0.2/ink-studio-render.png) |
| Compose editor instrumentation, API 35 | **Pass, 1 end-to-end test:** style/color/opacity controls, finger weight, tiny handwriting strokes, two-finger eraser cancellation, undo/redo, saving a copy, reopening editable marks and native page rendering | [Runner result](verification/0.2/editor-instrumentation-api35.log); [saved copy](screenshots/0.2/03-saved-editable-ink.png) |
| Final optimized preview build | **Pass:** R8 preview, debug, Android test helper, local tests and lint; optimized APK 7,467,918 bytes | [Final build log](verification/0.2/build.log) |
| Optimized emulator launch/read smoke | **Pass:** final preview installed and launched; saved editable-ink PDF opened from the library and rendered | [Preview screenshot](screenshots/0.2/05-optimized-preview.png) |
| APK inspection | **Pass:** v2 signature, one local debug signer; ZIP alignment; version 0.2.0/code 2; min SDK 28/target 36; no internet or broad storage permission; diagnostic activity absent | [Inspection result](verification/0.2/apk-inspection.json) |

The delivered APK remains debug signed for review. Native and full editor instrumentation checks use the debug build; the optimized preview has a separate launch/read smoke, not a full optimized instrumentation run. Native smoke uses a debug-only component; the delivered optimized preview excludes that component. Screenshots and fixtures contain generated public documents, not personal PDFs. Artifact sizes and SHA-256 hashes are in `dist/checksums.json`.

## Coverage and practical limits

The unit/framework suites cover page-range bounds and order, protected-document rights, encryption-preserving incremental edits, editable annotations and their appearances, rotated/cropped coordinates, foreign annotation preservation and flattening, explicit empty drafts, brush geometry and pressure, annotation hit testing, crop/blank/duplicate/watermark/number/split/text tools, image preparation, document links and speech chunking. These are controlled fixtures rather than a broad document corpus.

The emulator adds real Android `PdfRenderer` pixels and an isolated process. It does not establish real stylus pressure, palm rejection, offline voice availability, camera quality, printer/provider compatibility, accessibility, broad device reliability or comparative smoothness. Host memory pressure affects emulator responsiveness, so no FPS or latency claim is made.

Robolectric's native image-preparation tests run with API 34 because its Windows native graphics package does not support the configured API 35 runtime; other framework tests use API 35. Android API 35 emulator checks cover the actual app runtime separately.

Lint warnings include available dependency updates, backup-rule configuration, Kotlin/API style suggestions, a diagnostic string and a dependency trust-manager warning. No lint baseline suppresses errors. Folio has no internet permission, but dependencies and all warnings still require review before public release.

OCR, automatic perspective scanning, direct editing of existing page content, certificate signatures, secure redaction and foreign-annotation editing remain unimplemented. See [feature boundaries](FEATURES.md), [upgrade guide](UPGRADE-0.2.md) and [consumer release gates](RELEASE.md).

