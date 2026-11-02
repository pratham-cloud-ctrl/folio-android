# Feature coverage

**Updated for Folio 0.2.2 on 2 November 2026.** The offline feature walkthrough is in [UPGRADE-0.2.md](UPGRADE-0.2.md); [0.2.1](UPGRADE-0.2.1.md) covers earlier interface polish and [0.2.2](UPGRADE-0.2.2.md) covers page gestures. Capabilities below describe implemented code; current verification is recorded separately.

This matrix describes implemented code, not a blanket validation claim. Consult [0.2.2 validation](VALIDATION-0.2.2.md) for current checks and results. [0.2.1 validation](VALIDATION-0.2.1.md) and [0.2 validation](VALIDATION.md) remain historical.

| Capability | Current implementation | Boundary |
|---|---|---|
| PDF library | Multiple-file import, chosen-folder import, search, sorting, stars, named collections, rename and local removal | Folder import is one-time, up to 100 PDFs and 16 nested levels; no unrestricted background device scan |
| Opening PDFs | System file picker, Android Open With and Share PDF intents | Files copied into a private library; 500 MiB import limit |
| Reading | Lazy vertical pages, horizontal paging, focal pinch zoom at 1×–5×, 2.5× double-tap/reset, bounded pan with edge scroll/fling handoff, page jump, thumbnails, focus mode and saved progress | Continuous reading uses the most visible page for the page indicator/progress. Rendering capped at 2,400 px width and 6 million pixels; not yet a tiled extreme-zoom renderer |
| Comfort | System/light/dark app themes, original/warm/night PDF tones, screen-awake preference | Night/warm modes transform rendered colors, including photographs |
| Find and select | Text search with matching-page excerpts; selectable text view with font size, spacing and serif controls | Text tools limited to 2,500 pages / 8 million extracted characters; no OCR or semantic column reconstruction |
| Navigation | Local page bookmarks, embedded outline, internal and named PDF destinations through Links panel | External links require confirmation and open another app |
| Markup | Pen/pencil/marker/calligraphy; 10 colors/custom HEX; opacity/weight; pressure, stylus mode; shapes, text, notes, stamps; undo/redo, erase/select/move/edit; private drafts; inverse page-coordinate mapping while zoomed | New Folio marks are editable PDF annotation objects with appearances. Foreign annotation objects retained but not editable. Text/stamp basic Latin; note contents Unicode. Signatures are visual, not certificate-backed |
| Read aloud | Installed offline voices, speed/voice controls, page/forward reading, pause/resume/stop | No voice model bundled; device needs an installed non-network voice. No scanned-page OCR |
| Forms | Text fields, checkboxes and choice fields; save as separate PDF | Read-only fields excluded. No XFA, certificate signatures, rich text or complex JavaScript form calculations |
| Merge | Multiple PDFs in chosen order | Unlock protected documents first. Page import does not guarantee preservation of cross-document bookmarks, tagged structure, attachments or interactive forms |
| Extract/split | Choose ranges and individual pages for a new PDF; split semicolon-separated page groups into separate PDF files in a ZIP | Extract creates one library PDF; Split to ZIP exports the grouped outputs through Android's Save picker |
| Organize | Explicit page order, omit pages, rotate, insert blanks, duplicate pages, visible margin crop | Uses page-number entry rather than thumbnail dragging. View crop is not redaction. Coordinate-changing tools retain annotation appearance but detach stale Folio editing coordinates |
| Label/export | Watermark, page numbers; split groups to PDF ZIP; selected pages to PNG ZIP; UTF-8 text export | Image exports at most 250 pages / 2,400 px / 1 GiB. Extracted outputs unprotected; originals untouched |
| Images to PDF | Multiple images, preview, reorder/add/remove, rotate, manual per-edge crop, grayscale/high contrast, orientation-aware A4 fit | No perspective correction or automatic edge detection |
| Camera capture | Android camera capture to private temporary file, then image-to-PDF | Physical-camera quality and device app compatibility require testing |
| Passwords | AES-256 open password, password prompt, owner-authorized removal, restriction-aware processing | Passwords not recoverable by Folio; encryption is not a private-vault feature |
| Compress | Recompress large embedded photos when that makes the file smaller, preserving page text and vectors | Lossy photo changes; skips masks/stencils. Output retained at original size if optimization would grow it |
| Export/share/print | Android document picker, temporary FileProvider sharing, system print flow | Physical print services and provider interoperability still need device testing |

## Not implemented as of this preview

OCR/searchable scans; automatic document edge detection and perspective correction; Word/Excel/PowerPoint/HWP viewing or conversion; modification of existing PDF text/layout; editing foreign annotation objects, comment reply threads and selected-text markup handles; certificate signatures and signature validation; secure redaction; home-screen widgets; drag-and-drop page editing; right-to-left document optimization; and accessibility tagging remediation. Online features are outside the requested scope.

These are explicit parity gaps, not buttons that pretend to work. A consumer v1 scope must resolve which are necessary before claiming “all features.”
