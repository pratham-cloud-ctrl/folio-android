![Folio — a quiet home for your PDFs](docs/assets/folio-banner.svg)

# Folio for Android

A native PDF reader with a calm interface, editable handwriting and practical document tools. Built with **Kotlin and Jetpack Compose** for **Android 9+**. Your library and PDF operations stay on your device; no account, ads, analytics SDK or internet permission.

**[Download 0.2.1 preview](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.1)** · [Install guide](docs/INSTALL.md) · [Feature coverage](docs/FEATURES.md) · [Documentation](docs/INDEX.md)

> **Development preview.** The APK is debug signed and is not a store release. OCR, direct editing of existing page content, certificate signatures and secure redaction remain open. [See all limits and release gates →](docs/RELEASE.md)

## A little more room to read

<table>
  <tr>
    <td align="center"><strong>Your library</strong></td>
    <td align="center"><strong>Writing, your way</strong></td>
    <td align="center"><strong>The workbench</strong></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/0.2.1/01-library-light.png" width="240" alt="Folio library in warm light mode, with search and a resume card"></td>
    <td><img src="docs/screenshots/0.2.1/04-pen-controls.png" width="240" alt="Writing controls with calligraphy, live preview, custom color, thickness and opacity"></td>
    <td><img src="docs/screenshots/0.2.1/02-workbench.png" width="240" alt="Offline tools grouped by purpose, including merge, extract, organize and crop"></td>
  </tr>
</table>

<details>
<summary>Forest dark mode and large text</summary>
<br>
<img src="docs/screenshots/0.2.1/03-library-dark.png" width="260" alt="Folio library in forest dark mode">
<img src="docs/screenshots/0.2.1/05-large-text.png" width="260" alt="Reader at 200 percent Android font scale with Read, Style and Save controls visible">

Screenshots use generated sample documents. They show the 0.2.1 preview on an Android emulator.
</details>

## What you can do

- **Read comfortably:** continuous scrolling or horizontal pages, zoom, search, bookmarks, outlines, thumbnails and warm/night paper tones.
- **Make your mark:** pen, pencil, marker and calligraphy; ten colors and custom HEX; weight, opacity and supported stylus pressure; undo/redo, erase, select and move. Saved Folio marks remain editable.
- **Add context:** text labels, notes, shapes, arrows, stamps, visual signatures and basic form filling.
- **Organize and export:** merge, extract, reorder, rotate, crop visible margins, insert/duplicate pages, watermarks, page numbers, split-to-ZIP, PNG pages and UTF-8 text.
- **Prepare documents:** image-to-PDF with manual crop, rotation and filters; camera capture; photo compression; password protection and owner-authorized unlocking.
- **Keep reading offline:** selectable extracted text and read aloud using an installed voice that advertises offline support.

Folio imports private copies and tools create derivatives or explicit exports. Cropping and erasing marks are not secure redaction; visual signatures are not certificate signatures. [The feature matrix](docs/FEATURES.md) gives the exact scope and boundaries.

## Try the preview

1. Download `Folio-0.2.1-preview.apk` from the [preview release](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.1). This is a private repository, so GitHub access is required.
2. Open the APK on an Android 9+ phone and follow Android's installation prompt.
3. Choose **Open PDF**. For writing, choose **Pen** and the sliders button with a color dot. **Read** stays pinned beside the tools.

The release also includes a source snapshot and SHA-256 checksums. Builds from different machines can use different debug signing keys. Export important files before uninstalling or changing to an incompatible signer. [Installation, updating and checksums →](docs/INSTALL.md)

## Build it

Use JDK 17 or newer, Android SDK 36 and Build Tools 35.0.0. Android Studio can open the repository directly; the wrapper pins Gradle 8.14.3 and verifies its distribution checksum.

**Windows / PowerShell**

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

**macOS / Linux**

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Use `:app:assemblePreview` for the optimized review build. [Setup, device tests, architecture and diagnostics →](docs/DEVELOPMENT.md)

## Verification, with clear limits

The recorded **0.2.1** local checks include **51 passing tests**, **0 lint errors / 26 warnings**, a passing API 35 editor test, APK signature/alignment checks and manual light/dark/200% text checks. These are versioned results, not a promise that every PDF or device is covered. [Read the evidence and open checks →](docs/VALIDATION-0.2.1.md)

[Android verification](.github/workflows/android.yml) builds debug/optimized APKs, compiles the device-test helper, runs local tests and lint, and retains artifacts for 14 days. The [full hosted Android check passed on 1 November 2026](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/41334013186), alongside the [repository documentation checks](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/41334013214). CI does not run emulator tests; keep hosted-build results separate from the versioned device-validation record.

## Find your way around

| Path | Purpose |
|---|---|
| [`app/`](app/) | Android app, resources, local tests and device tests |
| [`docs/`](docs/INDEX.md) | Installation, features, development, privacy and validation |
| [`tools/`](tools/) | Local APK/source packaging |
| [`.github/`](.github/) | Verification workflow and contribution templates |

Bug reports and focused improvements are welcome through [the contribution guide](CONTRIBUTING.md). Use [security guidance](SECURITY.md) for sensitive reports, and share only synthetic or legally redistributable PDF fixtures.

## Privacy and licensing

See the [privacy policy draft](docs/PRIVACY.md) for local storage, temporary reading copies, sharing and encrypted revisions. Legal identity and support details are still needed before store publication.

The original application source remains the owner's work product; no open-source license has been assigned to it. Third-party components retain their own licenses. [Third-party notices](THIRD_PARTY_NOTICES.md) and bundled license texts are included in the app.
