# Contributing to Folio

Folio is an offline Android PDF reader and document workbench in development preview. Read the [feature coverage](docs/FEATURES.md) and [release gates](docs/RELEASE.md) before proposing changes. Discuss major features, new dependencies, storage/security changes or broad UI rewrites in an issue and agree on scope with the owner before starting substantial work.

Use the bug and offline feature forms for ordinary reports. Follow [SECURITY.md](SECURITY.md) for suspected vulnerabilities. Share only generated or public fixtures that you have permission to redistribute. Remove personal document contents, passwords, private filenames/paths and unique device identifiers from reports, screenshots and logs.

## Development and checks

Follow the [development guide](docs/DEVELOPMENT.md#setup): JDK 17, Android SDK 36, Build Tools 35.0.0 and the checked-in Gradle wrapper. Do not commit `local.properties`, build output, signing keys or credentials.

For app changes, run the relevant checks from the repository root:

```powershell
.\gradlew.bat :app:assembleDebug :app:assemblePreview :app:testDebugUnitTest :app:lintDebug
```

On macOS/Linux, use `./gradlew`. For changes affecting device tests, compile `:app:assembleDebugAndroidTest` and run relevant tests on an emulator or a phone whose owner authorizes testing. `:app:connectedDebugAndroidTest` requires a suitable connected target; CI does not currently execute device tests. Documentation-only changes need a link/content review rather than an Android build.

Use focused tests for meaningful behavior: page order and geometry, unchanged source files, PDF access permissions, editable annotations, encrypted outputs, and cleanup on failure as applicable. Verify UI changes with safe screenshots and record the Android version/device. A successful build or emulator run does not establish general document compatibility, physical stylus behavior or comparative performance.

For repository documentation, run `python tools/check_repository.py` with Python 3.10+ and Git available. It checks inline Markdown/HTML links, heading anchors, images, code fences, JSON and SVG without fetching external URLs. Review issue forms and workflow YAML separately. The lightweight Repository checks workflow runs this same command; Android verification runs when app/build inputs change or when manually dispatched.

## Pull requests

Keep each change focused and explain the problem, resulting behavior, checks performed and practical limits. Add or update documentation when a capability or boundary changes. Describe unexecuted checks plainly. Preserve offline operation, permission-aware processing and source-file safety; discuss changes to these properties before implementation.

Retain third-party copyright/license notices and identify any added dependency or borrowed asset. This guide grants no new license for Folio's original source; see [third-party notices](THIRD_PARTY_NOTICES.md). Do not include unrelated projects from a shared local workspace.
