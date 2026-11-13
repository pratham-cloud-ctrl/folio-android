# Folio 0.3.0 — selected text, page organization and batch actions

**13 November 2026 · version code 5 · development preview.** This update improves offline workflows using [Adobe Acrobat's public mobile documentation as a reference](REFERENCE-ACROBAT.md). Current executed checks and limits are recorded separately in [0.3.0 validation](VALIDATION-0.3.0.md).

## Select and mark actual PDF text

Open a PDF with a text layer. Long-press a word, or choose **Select text** and drag across the passage. The selection bar offers **Copy**, **Highlight**, **Underline** and **Strike through**, plus markup colors. One selection creates one undoable mark, with a region for each selected line. Save a marked copy before sharing or printing changes.

These marks retain the extracted text and standard PDF text-markup quadrilaterals, and can be reopened in Folio. Selection currently uses a rectangular region; draggable start/end handles and scanned-page OCR remain open. Extraction and annotation permissions are checked separately. Unicode copied text depends on the source PDF's text mappings; visible text labels still use the existing basic-Latin fonts.

Choose **Find in document** to search literal words or phrases. Use **Match case** or **Whole words** to narrow results, select an occurrence to show its page highlight, and use **Previous match** / **Next match** to continue. Search returns up to 500 occurrences; refine the query for more.

## Organize pages from thumbnails

Choose **Reader options → Organize pages**. Select thumbnails and use **Move earlier**, **Move later**, **Rotate 90°**, **Duplicate** or **Delete**. Original page numbers stay visible while the plan changes. **Undo** reverses the last action; **Reset** restores the source plan. Enter a new name and choose **Save organized copy**. The source stays unchanged.

Save any reader editing draft before organizing its pages. Access permissions and document limits apply. Page deletion and cropping are not secure redaction; cross-page links, forms, outlines and tagged structure need independent document compatibility checks.

## Work with several library PDFs

Choose **Select** in the library, or long-press a document. Tap rows to toggle selection. **Select all shown** selects the current search/filter results; existing selections stay selected across later searches and filters, with a count of files outside the results.

- **Star / Unstar** updates the selected library entries.
- **Collection** assigns a new/existing collection; a blank name clears membership.
- **Merge** lets you reorder selected documents with arrows and choose a new output name. Select 2–100 unlocked PDFs; permission checks still apply.
- **Remove** asks for confirmation before deleting Folio's selected private copies, bookmarks and drafts. Imported originals and files already exported elsewhere stay in their locations. Save important drafts outside Folio first.

The reading toolbar now opens with a small set of common controls. **All annotation tools** exposes the remaining tools; choosing a writing tool reveals its editing controls. Existing pen styles, colors, undo/redo, exports and offline document tools remain available.

OCR, direct editing of existing page content, certificate signatures, secure redaction and full competitor parity remain unfinished. See [feature coverage](FEATURES.md) and [release gates](RELEASE.md).
