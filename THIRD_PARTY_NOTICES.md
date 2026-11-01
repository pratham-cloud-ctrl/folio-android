# Third-party software

Original app source is the product owner's work product; this document does not assign it an open-source license.

| Component | Version family | License / source |
|---|---|---|
| AndroidX / Jetpack Compose and Material icons | Pinned in Gradle | Apache 2.0, https://android.googlesource.com/platform/frameworks/support/ |
| Kotlin and kotlinx.coroutines | 2.2.10 / 1.10.2 | Apache 2.0, https://github.com/JetBrains/kotlin and https://github.com/Kotlin/kotlinx.coroutines |
| PDFBox Android / FontBox Android | 2.0.27.0 | Apache 2.0, https://github.com/TomRoush/PdfBox-Android |
| Liberation Sans bundled by PDFBox Android | Embedded fallback font | SIL Open Font License 1.1, [upstream copyright and license](https://github.com/liberationfonts/liberation-fonts/blob/main/LICENSE) |
| Bouncy Castle | 1.81 | MIT-style Bouncy Castle license, https://www.bouncycastle.org/licence.html |
| Gradle | 8.14.3 | Apache 2.0, https://github.com/gradle/gradle |
| JUnit and Robolectric | Test dependencies only | EPL 1.0 / MIT, https://junit.org/junit4/ and https://robolectric.org/ |

PDFBox Android includes its own NOTICE and resources from Apache PDFBox/FontBox. Full upstream license/notice texts and Bouncy Castle's license are bundled in `app/src/main/assets/licenses/` and exposed in Settings. Review the resolved dependency tree and all additional bundled font/resource notices before distributing. The Gradle packaging exclusions avoid duplicate resource names; they do not remove notice obligations.

The bundled `LiberationSans-Regular.ttf` carries Google (2010) and Red Hat (2012) copyright notices and the SIL OFL 1.1 in its metadata. A standalone copy is now included at [Liberation-Sans-OFL.txt](app/src/main/assets/licenses/Liberation-Sans-OFL.txt) for subsequent builds and the existing Settings license viewer. This repository notice addition does not replace or rebuild the already-published v0.2.1 APK or its source snapshot.

The selected Material icon sources in `app/src/main/java/app/folio/reader/ui/icons/` are from Google's official `material-icons-core-android` and `material-icons-extended-android` 1.7.8 source artifacts. Their Apache 2.0 copyright/license headers are retained; only their Kotlin packages were relocated. Shipping this subset avoids bundling the entire extended icon library.
