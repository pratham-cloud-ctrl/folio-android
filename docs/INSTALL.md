# Install the Folio preview

[← Overview](../README.md) · [Documentation](INDEX.md)

Folio supports **Android 9 / API 28 and newer**. The current downloadable build is **0.2.1**, a development preview signed with the developer machine's debug key. It is not a Play Store release.

## Download

Open the [v0.2.1 preview release](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.1) and expand **Assets**:

| File | Purpose |
|---|---|
| `Folio-0.2.1-preview.apk` | Install on Android; approximately 7.5 MB |
| `Folio-0.2.1-source.zip` | Source snapshot for that release |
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
adb -s DEVICE_SERIAL install -r Folio-0.2.1-preview.apk
adb -s DEVICE_SERIAL shell am start -n app.folio.reader/.MainActivity
```

Replace `DEVICE_SERIAL` with your selected device. If Android returns `INSTALL_FAILED_USER_RESTRICTED`, unlock the phone and approve the installation. Some manufacturers also require an **Install via USB** developer setting. Do not clear app data to resolve an installation prompt.

## Check the download

Compare the APK's SHA-256 with the entry in the release's `checksums.json`:

```powershell
Get-FileHash -Algorithm SHA256 .\Folio-0.2.1-preview.apk
```

```sh
sha256sum Folio-0.2.1-preview.apk
# macOS alternative: shasum -a 256 Folio-0.2.1-preview.apk
```

The hashes identify the published files; they do not turn a development signing key into a production signing key.

## First things to try

- Open a PDF and switch between continuous scrolling and horizontal pages in Settings.
- Choose **Pen**, then the sliders button with a color dot to adjust style, color, weight and opacity. **Read** stays pinned beside the tools.
- Save an edited copy before sharing it. Folio retains the original imported copy.
- Browse **Tools** for page organization, exports, passwords and image preparation.

Read aloud needs an installed voice that advertises offline support. Scanned pages without a text layer still need OCR, which this preview does not include. See [feature coverage](FEATURES.md) for the complete limits.
