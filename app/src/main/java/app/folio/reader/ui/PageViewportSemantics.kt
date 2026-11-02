package app.folio.reader.ui

import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver

/** Viewport state on the untransformed `pdf-page-$page` node; dimensions/pan use pixels. */
val PageScaleKey = SemanticsPropertyKey<Float>("PdfPageScale")
val PagePanXKey = SemanticsPropertyKey<Float>("PdfPagePanX")
val PagePanYKey = SemanticsPropertyKey<Float>("PdfPagePanY")
val PageWidthKey = SemanticsPropertyKey<Float>("PdfPageWidth")
val PageHeightKey = SemanticsPropertyKey<Float>("PdfPageHeight")

var SemanticsPropertyReceiver.pageScale by PageScaleKey
var SemanticsPropertyReceiver.pagePanX by PagePanXKey
var SemanticsPropertyReceiver.pagePanY by PagePanYKey
var SemanticsPropertyReceiver.pageWidth by PageWidthKey
var SemanticsPropertyReceiver.pageHeight by PageHeightKey
