# Offline workflow reference: Adobe Acrobat

Researched **13 November 2026**. Adobe Acrobat was chosen as a widely used Android PDF reference: its official [Google Play listing](https://play.google.com/store/apps/details?id=com.adobe.reader) showed **500M+ downloads** on that date. This is a cumulative download band, not a ranking, active-user count or quality measurement.

The review used the public official listing and help documentation. The listing's screenshot images could not be fetched reliably, so no screenshot review is claimed. It was **not an installed, hands-on Acrobat test or a performance benchmark**. Adobe's documentation includes subscription, cloud and AI workflows; it does not establish that every listed feature works offline. Folio's scope here is local PDF reading, markup, page organization and library management. No Acrobat code, branding or proprietary assets were copied.

## Reference workflows and Folio 0.3.0

| Workflow | Official reference | Folio implementation and boundary |
|---|---|---|
| Read and navigate | Adobe describes viewing modes, navigation and document management in its [mobile overview](https://helpx.adobe.com/acrobat/mobile/get-started/overview.html). | Existing continuous/horizontal reading, focal zoom, bounded pan, bookmarks, outlines, paper tones and offline speech remain. The reader toolbar now starts compact, with writing tools available when needed. No semantic reflow equivalent is claimed. |
| Select and copy real text | Adobe documents long-press selection, draggable text handles and copying in its [copy-text guide](https://helpx.adobe.com/acrobat/mobile/edit-text-images/copy-text.html). | Long-press a word or choose **Select text** and drag a region. Copy uses extracted PDF text. Highlight, underline and strike through create editable standard text-markup annotations. Selection uses a rectangular region rather than draggable text-range handles; scans still need OCR. |
| Find a passage | Adobe includes document navigation/search in its [mobile overview](https://helpx.adobe.com/acrobat/mobile/get-started/overview.html). | Find lists individual occurrences, marks their page positions and provides previous/next result navigation, case matching and whole-word matching. It uses an existing PDF text layer. |
| Organize pages visually | Adobe's [rotation guide](https://helpx.adobe.com/acrobat/mobile/organize-pdfs/rotate-pages.html) describes selecting pages in **Organize pages** and rotating them; Adobe states a subscription is required for that workflow. | Folio adds thumbnail selection, move-earlier/later controls, 90° rotation, duplication, deletion, undo/reset and save-as-copy. This is explicit arrow-based ordering, without thumbnail dragging. PDF access permissions still apply. |
| Organize a local library | Adobe's [overview](https://helpx.adobe.com/acrobat/mobile/get-started/overview.html) covers file management. | Folio adds multiple-document selection, select-all for shown results, star/unstar, collection assignment, an ordered merge dialog and confirmed removal of local copies. Hidden selections remain counted when search/filter changes. This describes Folio's implementation, not an assertion about identical Acrobat batch behavior. |

## What changed and what remains

The 0.3.0 work closes specific workflow gaps: text-aware selection/markup, occurrence-based search, visual page organization, library batch actions and a less crowded reading toolbar. Existing offline tools already included merge/extract, passwords, forms, watermarks, page numbers, visible cropping, blank/duplicate pages, split/PDF-image/text exports, photo compression and manual image-to-PDF cleanup. They are not all new in this version.

OCR/searchable scans, automatic perspective correction, direct modification of existing PDF text/images, foreign-annotation editing, text-range handles, certificate signatures/validation, secure redaction, Office conversion and broader accessibility/device qualification remain open. Cloud accounts, sync, online collaboration and AI services are outside the requested scope.

Implementation coverage is in [FEATURES.md](FEATURES.md); usage is in [UPGRADE-0.3.0.md](UPGRADE-0.3.0.md). Executed checks belong in the separate [0.3.0 validation record](VALIDATION-0.3.0.md). No full Acrobat parity, superior smoothness or measured speed advantage is claimed.
