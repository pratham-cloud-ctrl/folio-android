# Install the Folio preview

[← Overview](../README.md) · [Documentation](INDEX.md)

Folio supports **Android 9 / API 28 and newer**. This guide targets **0.3.0 / version code 5**, a development preview signed with the developer machine's debug key. It is not a Play Store release. Check the [0.3.0 validation record](VALIDATION-0.3.0.md) for this build's checks and limits; earlier results remain in the [0.2.2 record](VALIDATION-0.2.2.md).

## Download

Open the [upcoming v0.3.0 preview release](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.3.0) and expand **Assets** when published:

| File | Purpose |
|---|---|
| `Folio-0.3.0-preview.apk` | Optimized, debug-signed APK to install on Android |
| `Folio-0.3.0-source.zip` | Source snapshot for that release |
| `checksums.json` | File sizes and SHA-256 hashes |

This repository is private. Sign in with an account that has repository access; a 404 can mean you are signed out or lack access. The preview is a prerelease, so use the explicit release link above rather than assuming GitHub's `/releases/latest` shortcut selects it.

## Install or update

1. Save important PDFs outside Folio before changing installations. Folio's library holds private copies that Android removes on uninstall or clear-data.
2. Download the APK on your phone, open it from your file manager, and follow Android's installation prompt. If needed, allow installation from that file manager. You can revoke that permission afterward.
3. Open Folio and choose **Open PDF** to import a document.

An APK signed with the same key can normally update the earlier preview while retaining app data. A locally built APK, a CI artifact and an owner-signed release can use different keys. Android rejects a mismatched-signature update; export important files before considering an uninstall. The repository does not include the signing key.

With Android platform tools and an authorized USB-debugging connection:

```sh
adb devices
adb -s DEVICE_SERIAL install -r Folio-0.3.0-preview.apk
adb -s DEVICE_SERIAL shell am start -n app.folio.reader/.MainActivity
```

Replace `DEVICE_SERIAL` with your selected device. If Android returns `INSTALL_FAILED_USER_RESTRICTED`, unlock the phone and approve the installation. Some manufacturers also require an **Install via USB** developer setting. Do not clear app data to resolve an installation prompt.

## Check the download

Compare the APK's SHA-256 with the entry in the release's `checksums.json`:

```powershell
Get-FileHash -Algorithm SHA256 .\Folio-0.3.0-preview.apk
```

```sh
sha256sum Folio-0.3.0-preview.apk
# macOS alternative: shasum -a 256 Folio-0.3.0-preview.apk
```

The hashes identify the published files; they do not turn a development signing key into a production signing key.

## First things to try

- Open a PDF and switch between continuous scrolling and horizontal pages in Settings.
- Pinch around a detail, then pan the enlarged page. In Read mode, double-tap to zoom to 2.5× and double-tap again, or tap the zoom percentage, to reset. Try continuing a drag at a page edge to scroll the document.
- Choose **Pen**, then the sliders button with a color dot to adjust style, color, weight and opacity. **Read** stays pinned beside the tools.
- Choose **Select text**, drag across a passage, then copy or mark actual PDF text. Use **Find in document** for highlighted occurrences with case/whole-word controls.
- Choose **Reader options → Organize pages** for thumbnail selection, rotation, ordering, duplication and deletion before saving a new copy.
- In the library, choose **Select** or long-press a PDF to star, collect, merge or remove multiple local copies.
- Save an edited copy before sharing it. Folio retains the original imported copy.
- Browse **Tools** for page organization, exports, passwords and image preparation.

Read aloud needs an installed voice that advertises offline support. Scanned pages without a text layer still need OCR, which this preview does not include. See [feature coverage](FEATURES.md) for the complete limits.

The [0.3.0 walkthrough](UPGRADE-0.3.0.md) explains the new workflows; the [0.2.2 gesture walkthrough](UPGRADE-0.2.2.md) remains available. Historical release assets are under [v0.2.2](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.2). Earlier screenshots and test results do not establish validation of this update.
