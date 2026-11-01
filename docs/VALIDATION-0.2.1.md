# Folio 0.2.1 verification — 28 October 2026

**Polished development preview. Consumer-release qualification remains open.** This patch does not claim full competitor parity or measured performance superiority. Historical 0.2 evidence is preserved in [VALIDATION.md](VALIDATION.md).

| Check | Result | Evidence |
|---|---|---|
| Local tests | **51 passed, 0 failed**, seven suites | [Summary](verification/0.2.1/unit-tests.json) |
| Android lint | **0 errors, 26 warnings** | [Summary](verification/0.2.1/lint-summary.json) |
| Build | Debug APK, instrumentation helper and R8-optimized preview built successfully | [Build log](verification/0.2.1/build.log) |
| Editor instrumentation, API 35 | **1 passed:** writing styles/color/opacity, finger weight, tiny strokes, two-finger eraser cancellation, undo/redo, save/reopen and native rendering | [Standalone runner result](verification/0.2.1/editor-api35.log) |
| Optimized preview, API 35 | Installed and launched; opened and rendered a saved editable-ink guide; manually navigated Library, Tools, Settings and brush controls | [Screenshots](screenshots/0.2.1/) |
| Large text | Changed Android font scale to **200%**; reader returned with Read, Style and wrapped Save controls visible; restored normal text size | [Screenshot](screenshots/0.2.1/05-large-text.png) |
| APK inspection | v0.2.1/code 3, 7,500,686 bytes, v2 signature and ZIP alignment pass; min SDK 28/target 36; no internet/broad-storage permission or diagnostic activity | [Inspection](verification/0.2.1/apk-inspection.json) |

Screenshots contain only generated public guide pages. No phone installation was performed for this patch. The preview is signed with the local debug key; other machines and CI use different debug keys. Do not treat it as an owner-signed store release.

## Verification limits

An exploratory queued-intent/recreation instrumentation harness repeatedly failed to complete `ActivityScenario.recreate()` and teardown lifecycle transitions. Emulator System UI ANRs also occurred. That investigation is not a passing test and was removed from the committed suite. The pending-intent save/restore change is implemented, but general queued-import, process-death and external-provider lifecycle qualification remains open.

The standalone editor check passed after isolating it from that harness. Direct screenshot checks used the optimized preview on a clean API 35 emulator with software graphics. This is functional/visual evidence, not a latency or frame-rate benchmark. Physical stylus, accessibility/TalkBack, arbitrary PDF/provider/printer compatibility, localization and broad-device coverage remain open.

The 26 lint warnings include dependency-update notices, backup-rule configuration, API/style suggestions and a dependency trust-manager warning. No errors are baselined away. See [RELEASE.md](RELEASE.md) for the remaining distribution, security and consumer-quality gates.

The GitHub Actions workflow is configured to build debug/preview APKs, compile the committed device-test helper, run local tests and lint, and upload reports. It does not run emulator tests.

The [first GitHub run](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/40638905148) was blocked **before any job steps ran** by GitHub's account billing/spending-limit gate. No hosted-CI success is claimed. The owner must resolve the account issue and rerun the workflow. The workflow pins Ubuntu 24.04 to keep its native test environment stable.
