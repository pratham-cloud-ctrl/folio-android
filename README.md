![Folio — a quiet home for your PDFs](docs/assets/folio-banner.svg)

# Folio for Android

A native PDF reader with a calm interface, editable handwriting and practical document tools. Built with **Kotlin and Jetpack Compose** for **Android 9+**. Your library and PDF operations stay on your device; no account, ads, analytics SDK or internet permission.

**[Download 0.3.0 preview](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.3.0)** · [Install guide](docs/INSTALL.md) · [Feature coverage](docs/FEATURES.md) · [Documentation](docs/INDEX.md)

> **Development preview.** The APK is debug signed and is not a store release. OCR, direct editing of existing page content, certificate signatures and secure redaction remain open. [See all limits and release gates →](docs/RELEASE.md)

**0.3.0 adds text-aware workflows:** copy/highlight/underline/strike through actual PDF text, find individual occurrences on the page, organize thumbnails and work with several library PDFs. The reader starts with a compact toolbar. [What changed and how to use it →](docs/UPGRADE-0.3.0.md)

The offline comparison uses [Acrobat's official listing and mobile help documentation](docs/REFERENCE-ACROBAT.md), reviewed on 13 November 2026. It is not an installed Acrobat benchmark or a claim of complete feature parity. The earlier [0.2.2 gesture improvements](docs/UPGRADE-0.2.2.md) remain available.

## A little more room to read

<table>
  <tr>
    <td align="center"><strong>Work with real text</strong></td>
    <td align="center"><strong>Arrange your pages</strong></td>
    <td align="center"><strong>Organize your library</strong></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/0.3.0/01-text-selection.png" width="240" alt="Actual PDF text selected for copying, highlighting, underlining or strike-through"></td>
    <td><img src="docs/screenshots/0.3.0/02-organizer.png" width="240" alt="Page thumbnails with individual rotation, ordering controls, undo and save as a new copy"></td>
    <td><img src="docs/screenshots/0.3.0/03-library-selection.png" width="240" alt="Batch PDF selection with stars, collections, merge and hidden selection count"></td>
  </tr>
</table>

Native **0.3.0** screenshots use generated test documents. [See the compact reader and on-page search →](docs/VALIDATION-0.3.0.md)

<details>
<summary>Compact reading and on-page search</summary>
<br>
<img src="docs/screenshots/0.3.0/04-optimized-reader.png" width="260" alt="Optimized Folio reader displaying the generated field guide with saved blue ink and compact controls">
<img src="docs/screenshots/0.3.0/02-search-highlight.png" width="260" alt="An exact search occurrence highlighted on the PDF with previous and next match controls">
</details>

<details>
<summary>Forest dark mode and large text</summary>
<br>
<img src="docs/screenshots/0.2.1/03-library-dark.png" width="260" alt="Folio library in forest dark mode">
<img src="docs/screenshots/0.2.1/05-large-text.png" width="260" alt="Reader at 200 percent Android font scale with Read, Style and Save controls visible">

Screenshots use generated sample documents. They show the 0.2.1 preview on an Android emulator.
</details>

## What you can do

- **Read comfortably:** continuous scrolling or horizontal pages, focal pinch zoom from 1× to 5×, double-tap zoom/reset, bookmarks, outlines, thumbnails and warm/night paper tones.
- **Find and select:** individual search occurrences highlighted on the page, case/whole-word matching, word/region selection, copying and editable text highlights/underlines/strikeouts.
- **Make your mark:** pen, pencil, marker and calligraphy; ten colors and custom HEX; weight, opacity and supported stylus pressure; undo/redo, erase, select and move. Saved Folio marks remain editable.
- **Add context:** text labels, notes, shapes, arrows, stamps, visual signatures and basic form filling.
- **Organize and export:** thumbnail selection with move/rotate/duplicate/delete and undo; merge, extract, crop visible margins, insert blank pages, watermarks, page numbers, split-to-ZIP, PNG pages and UTF-8 text.
- **Manage the library:** select several PDFs to star, assign collections, merge in a chosen order or remove only their local copies, with clear confirmation.
- **Prepare documents:** image-to-PDF with manual crop, rotation and filters; camera capture; photo compression; password protection and owner-authorized unlocking.
- **Keep reading offline:** selectable extracted text and read aloud using an installed voice that advertises offline support.

Folio imports private copies and tools create derivatives or explicit exports. Cropping and erasing marks are not secure redaction; visual signatures are not certificate signatures. [The feature matrix](docs/FEATURES.md) gives the exact scope and boundaries.

## Try the preview

1. Download `Folio-0.3.0-preview.apk` from the [preview release](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.3.0). This is a private repository, so GitHub access is required.
2. Open the APK on an Android 9+ phone and follow Android's installation prompt.
3. Choose **Open PDF**. Try **Select text**, **Find in document** or **Reader options → Organize pages**. For writing, choose **Pen** and its style controls; **Read** stays pinned beside the tools.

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

The **0.3.0** patch passed **87 unit/framework tests**, **13 Android interface tests** on an API 35 emulator, and lint with **0 errors / 27 warnings**. The optimized preview passed signature/alignment checks and launched on the emulator. [Current evidence and limits →](docs/VALIDATION-0.3.0.md)

The earlier **0.2.2** patch passed **61 unit/framework tests**, **8 Android gesture/editor tests** on an API 35 emulator, and lint with **0 errors / 26 warnings**. Its optimized preview was installed in place and launched on the connected phone. Those results apply to that version. [Historical evidence and limits →](docs/VALIDATION-0.2.2.md) · [0.2.2 release](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.2)

The recorded **0.2.1** local checks include **51 passing tests**, **0 lint errors / 26 warnings**, a passing API 35 editor test, APK signature/alignment checks and manual light/dark/200% text checks. These are historical results for that version, not evidence for 0.3.0 or a promise that every PDF or device is covered. [Earlier evidence →](docs/VALIDATION-0.2.1.md)

[Android verification](.github/workflows/android.yml) builds debug/optimized APKs, compiles the device-test helper, runs host tests and lint, and retains artifacts for 14 days. The [0.3.0 hosted Android check passed on 13 November 2026](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/43439195256), alongside the [repository documentation checks](https://github.com/pratham-cloud-ctrl/folio-android/actions/runs/43439195277). CI does not run emulator tests; keep hosted-build results separate from the versioned device-validation record.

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
