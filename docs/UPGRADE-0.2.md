# Folio 0.2 — offline editing and document tools

Requested scope: expand offline reader/editor capabilities, particularly multiple pen colors and writing styles. No cloud account, sync, collaboration or other online service was added. This is an expanded development preview, not a claim of complete Acrobat or Foxit parity.

## Writing and markup

- Pen, pencil, marker and calligraphy styles, with shared vector geometry for the live preview and saved appearance. Pen/pencil/calligraphy use lightweight stroke smoothing; supported stylus pressure changes line width.
- Ten named color presets, custom six-digit HEX colors, thickness and opacity sliders, with a live stroke sample. Settings are remembered for subsequent sessions. Text, notes and highlights keep separate appearance preferences.
- Stylus-only writing mode, two-finger zoom/pan while drawing, finger scrolling in stylus-only mode, and the stylus eraser pointer where Android reports one.
- Undo and redo, stroke eraser, selection, moving a selected mark, editing color/weight/text later, deleting one mark, and clearing a page's Folio marks. Erasing edits annotation objects; it is not content redaction.
- Lines, arrows, rectangles, ellipses, drawn underlines/strikeouts, check/cross marks, PDF note comments, custom or preset text stamps, and multi-line text labels with size and six font variants.
- Notes support Unicode comment contents. Visible text/stamps use the PDF base fonts and currently support basic Latin plus line breaks.
- New marks are standard PDF annotation objects with normal appearance streams. Saved Folio annotations can be reopened, recolored, moved and deleted in Folio. Existing page content and other applications' annotation objects are retained. Editing foreign annotation objects is not implemented.
- Drafts survive process restoration, including an explicit draft that deletes every saved Folio mark. Saved PDFs use new library copies. Password-protected edits preserve the original owner/user passwords and permission bits through incremental saving; incremental revisions can retain earlier content and are not secure deletion.

To use the new pens: open a PDF, choose **Pen**, then **Style** beside the color dot. Choose a writing style, preset/custom color, weight and opacity, then **Done**. Use **Read** to scroll normally, or enable **Stylus only**. Use **Select** or the **Marks** list to edit a saved Folio mark. Save a copy before sharing, exporting or printing changed drafts.

## Offline reading

- Read aloud with installed voices that explicitly advertise offline support. Voice and speed selection, page navigation, pause/resume/stop and optional continuation across pages. Playback stops in the background; resume repeats the interrupted passage. No offline voice is bundled, so the device must have one installed. Scans without text still need OCR.
- Selectable text view with page controls, type size, line spacing and serif/sans choices. It uses extracted PDF text; it does not reconstruct article columns semantically.
- Embedded link list: internal/named destinations jump within the document; external links require an explicit confirmation and open another app. Following a web link is a user-selected external action, not an offline network service in Folio.
- Document information, including PDF metadata and security capabilities. Session brightness can be adjusted without changing the device-wide setting.

## Document workbench

- Watermarks with opacity and page-range selection.
- Page numbers with starting number, prefix and chosen page order.
- Visible margin cropping, explicitly labeled as reversible view cropping. Hidden content remains recoverable.
- Blank-page insertion matching adjacent page size/orientation and duplication of selected pages.
- Split page groups into separate PDFs packaged in a ZIP; PDF pages to PNG images in a ZIP; UTF-8 text export. Android's Save picker chooses the destination. PDF-to-image exports are bounded to 250 pages, 2,400 px width and a 1 GiB output cap.
- Image-to-PDF preparation: preview, rotation, individual margin crops, original/grayscale/high-contrast filters, reordering, removal and adding more images. Final images are capped to 2,400 px; originals stay unchanged. This is manual scan cleanup, not automatic edge detection or perspective correction.
- Private flattened rendering snapshots preserve annotation appearances for raster export and printing while the saved PDF retains editable objects. Unsupported foreign objects without appearance streams may still depend on Android renderer support.

## Boundaries still open

OCR/searchable scanned PDFs, automatic perspective scanning, direct editing of existing page text/images, true selected-text markup handles, foreign annotation editing, certificate signatures/validation, secure redaction, Office/HWP conversion, tagged-PDF accessibility repair, extensive real-device/stylus/provider/printer testing and performance benchmarks remain open. No UI button claims these are complete.

The comparison used published offline capabilities, including Foxit's documented drawing styles, per-tool color/opacity/weight, persistent properties and stylus controls: [Foxit mobile comment and drawing guide](https://help.foxit.com/manuals/pdf-editor/mobile/en_us/2026.4.0/Comment.html). Folio's implementation is independent and uses its own UI and code.
