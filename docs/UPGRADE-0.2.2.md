# Folio 0.2.2 — page gestures

2 November 2026. Version **0.2.2 / code 4** focuses on zooming, panning and navigation while preserving the existing offline PDF tools. It remains a debug-signed development preview. See the [current validation record](VALIDATION-0.2.2.md) for executed checks, results and limits.

## Zoom around a detail

Pinch with two fingers over the part of the page you want to inspect. Zoom ranges from **1× to 5×**. The transform uses the pinch's focal point, so zooming follows the detail beneath your fingers. Pan stays within the enlarged page's bounds; zooming out can adjust that position to keep the page fitted within its box.

In **Read** mode, double-tap a detail to zoom to **2.5×**. Double-tap again to return to fitted width, or tap the **percentage · Reset** control on a zoomed page. Zoom/reset transitions are animated. The page also exposes **Zoom in**, **Zoom out** and **Fit page width** accessibility actions; broader accessibility qualification remains open.

## Move through the document

- At fitted width in Read mode, one-finger scrolling and flinging use the native continuous list or horizontal pager.
- When enlarged in Read mode, drag with one finger to pan within the page. Remaining movement at a page boundary can continue scrolling the document, including a vertical page inside the horizontal reader.
- One-finger pan release retains velocity through the page and native scroll handoff. A new touch stops the previous movement or zoom animation.
- In an editing tool, two fingers move or zoom the page. This cancels the pending mark or erasure instead of saving it. With **Stylus only** enabled for handwriting, a finger can navigate while the stylus writes.

The page stays bounded during zoom and pan. This change does not add a tiled renderer or promise unlimited detail at high zoom.

## Keep marks attached to the page

Gesture coordinates are now read from the fixed page box, outside the transformed graphics layer. The editor converts pointer positions back into page coordinates before placing, drawing, selecting or moving a Folio mark. Touch slop remains measured in screen pixels so zoom does not change the tap-versus-drag threshold.

Saved annotations, local drafts, undo/redo and the existing color/style controls retain their roles. A visual signature remains an annotation, and erasing a mark is not secure redaction.

<img src="screenshots/0.2.2/01-zoomed-reader.png" width="280" alt="Generated Folio guide enlarged to 233 percent with the Reset control and page navigation visible">

Native API 35 emulator screenshot after pinch and pan; functional visual evidence rather than a performance benchmark.

## See which page you are reading

In continuous reading, the page with the greatest visible region supplies the page number, bookmark target and saved progress. A small strip of the preceding page no longer determines the current page by itself. Horizontal reading uses the pager's selected page.

## Try the patch

1. Open a generated or redistributable multi-page PDF in **Read** mode.
2. Pinch near an off-center word or illustration, then drag around the enlarged page.
3. Continue dragging at a page edge, release a one-finger pan, and try both continuous and horizontal reading.
4. Double-tap to zoom/reset; check the page number as the next page becomes mostly visible.
5. Choose **Pen**, zoom with two fingers, add a mark, then save and reopen a copy to inspect placement.

The expected release location is [v0.2.2](https://github.com/pratham-cloud-ctrl/folio-android/releases/tag/v0.2.2); follow the [installation guide](INSTALL.md) when assets are available. The **0.2.1** screenshots and earlier local/hosted test results remain historical evidence. Device coverage, physical stylus behavior, broad PDF compatibility, measured performance and the [consumer release gates](RELEASE.md) remain separate work.
