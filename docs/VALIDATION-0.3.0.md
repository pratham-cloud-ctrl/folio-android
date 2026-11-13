# Folio 0.3.0 verification — 13 November 2026

**Offline workflow upgrade; development preview, version code 5.** The [reference review](REFERENCE-ACROBAT.md) records why Acrobat was selected and which offline workflows informed this update. The tests below concern Folio, not a comparative speed or usability benchmark against Acrobat.

| Check | Result | Evidence |
|---|---|---|
| Unit/framework tests | **87 passed, 0 failed**, 13 suites | [Suite counts](verification/0.3.0/unit-tests.json) |
| Android lint | **0 errors, 27 warnings** | [Issue summary](verification/0.3.0/lint-summary.json) |
| Builds | Debug, instrumentation helper and R8-optimized preview built successfully | [Build](verification/0.3.0/build.log), [device build](verification/0.3.0/device-build.log), [final test helper](verification/0.3.0/helper-build.log) |
| Android UI tests | **13 passed** on API 35 x86_64 emulator | [Standalone runner output](verification/0.3.0/reader-tools-api35.log) |
| APK inspection | 0.3.0/code 5; **7,633,891 bytes**; v2 signature and ZIP alignment pass; min API 28/target 36, no internet/broad-storage permission or diagnostic activity | [Inspection](verification/0.3.0/apk-inspection.json) |

## Scope exercised by the new host tests

- Text extraction and rectangle selection on cropped pages and all four standard rotations; page-local indexing, actual occurrence counts, phrase/case/whole-word matching, word hit testing, extraction rights, cancellation and dense-page limits.
- Standard multiline Highlight/Underline/StrikeOut quadrilaterals, Unicode selected-text contents, editable annotation round trips, source-byte preservation, thick-stroke bounds, and rejecting stale overlays when another editor changes quads or subtype.
- Page-plan moves, rotation, duplication, deletion guards and original identities. Saved PDFs retain page resources, valid first-occurrence destinations, independent duplicate annotations and protection settings; duplicates receive distinct editable mark IDs.
- Transactional library updates that preserve newer reading progress and unrelated metadata, handle missing/duplicate IDs and clear collections, survive reopening, leave PDF bytes intact, and roll back a failed transaction.

The earlier gesture, editor, image-preparation, PDF tools and reading-assistance suites also remain part of the 87-test host run. Historical results for earlier versions remain in their own records.

## Android workflow checks

The thirteen interface tests cover two selected-text/search flows, two visual-organizer flows, one full batch-library flow, seven zoom/navigation flows and the existing editor regression. They exercise real pointer selection and clipboard contents, case/whole-word result counts and next/previous search navigation, saved standard text-markup quads, visual page order/rotation/duplication/deletion/undo/reset, ordered PDF merge, collection/star actions, hidden selections, deletion confirmation, source-byte preservation and local draft/bookmark cleanup. The touch tests ran with the debug variant; the optimized preview was separately installed and launched successfully.

Native screenshots were inspected for [the compact reader](screenshots/0.3.0/00-reader.png), [text selection](screenshots/0.3.0/01-text-selection.png), [search positions](screenshots/0.3.0/02-search-highlight.png), [page organization](screenshots/0.3.0/02-organizer.png) and [batch selection](screenshots/0.3.0/03-library-selection.png). The [optimized preview also opened and rendered the generated field guide with saved blue ink](screenshots/0.3.0/04-optimized-reader.png). These show generated fixtures, including deliberately distinctive test names; they are not promotional mockups or performance measurements.

Initial UI runs exposed test-harness selectors targeting unmerged text labels rather than editable/disabled controls, plus a lookup of a lazy-list row before scrolling it into composition. Those selectors were corrected and the complete thirteen-test run passed. The final helper rebuild did not alter the app APK. [Source fingerprints](verification/0.3.0/source-sha256.json) identify the main implementation files used for these checks. The preview SHA-256 is `fc156c003548459b91596d1560f6af90d6e7bccf9cb7a9879898f9d4e7c617a4`.

## Boundaries

Text tools require an existing PDF text layer and obey extraction permissions. Selection is a rectangular region or an extracted word; it does not provide draggable text-range handles, OCR, semantic reflow, or exact glyph outlines. Complex bidirectional/ligature mappings may use whole-word rectangles. Text extraction does not prove that content is visible or securely redacted. Search is limited to 2,500 pages, eight million extracted characters and 500 results in the interface; per-page indexing is bounded at 50,000 glyphs and 100,000 characters.

Visual page ordering uses explicit move controls. Page changes always create a new library copy; encrypted copies retain their credentials/permission settings. Incremental encrypted edits can retain prior revisions, and deleting pages or cropping is not secure erasure. Foreign annotations, complex forms, tagged structure, cross-page links and unusual PDF features still need a broader compatibility corpus. The source files used by the new tests are generated fixtures, not personal documents.

The preview is debug signed. The automated touch tests use the debug variant and software-rendered API 35 emulator; they do not establish physical stylus behavior, TalkBack coverage, Android/OEM/provider compatibility or frame-rate/latency targets. No physical phone is currently connected for this update. OCR, direct existing-content editing, certificate signatures and secure redaction remain open; see [feature coverage](FEATURES.md) and [release gates](RELEASE.md).

The 27 lint warnings remain visible; the additional batch-update warning recommends the KTX transaction helper, while the explicit transaction is covered by a rollback test. Other warnings include dependency updates, backup configuration, API/style suggestions and a dependency trust-manager warning. No errors are baselined away.

Hosted [Android verification passed](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/43439195256) for source commit `1c95615554cc0def9a67b25671faa3fa0f2de1ee`, alongside [repository checks](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/43439195277). CI built debug/optimized APKs and the instrumentation helper, ran host tests/lint, and uploaded artifacts. It does not execute emulator tests; the thirteen interface tests are the separate local results above.

The published [v0.3.0 prerelease](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.3.0) points to that implementation commit. The source ZIP is its snapshot; subsequent documentation adds the hosted result and optimized-reader screenshot without changing the APK or implementation. The APK/source digests match the release's `checksums.json`, and the APK signing certificate matches the earlier locally signed 0.2.2 preview. Earlier release assets are preserved.
