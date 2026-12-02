package com.duewise.app.ui.files

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class FileViewerTransformTest {
    private val viewport = ViewerSize(1000f, 500f)
    private val squareContent = ViewerSize(1000f, 1000f)

    @Test
    fun doubleTapTogglesBetweenFitAndTwoTimesFit() {
        val fitted = ViewerTransform()
        val zoomed = ViewerTransforms.doubleTap(fitted, viewport, squareContent, 500f, 250f)
        assertThat(zoomed.scale).isEqualTo(2f)
        assertThat(ViewerTransforms.percent(zoomed)).isEqualTo(200)
        assertThat(zoomed.offsetX).isZero()
        assertThat(zoomed.offsetY).isZero()

        val restored = ViewerTransforms.doubleTap(zoomed, viewport, squareContent, 500f, 250f)
        assertThat(restored).isEqualTo(fitted)
        assertThat(ViewerTransforms.percent(restored)).isEqualTo(100)
    }

    @Test
    fun pinchZoomIsBoundedAndPanCannotExposeOutsideContent() {
        val zoomed = ViewerTransforms.zoom(ViewerTransform(), viewport, squareContent, 40f)
        assertThat(zoomed.scale).isEqualTo(MAX_VIEWER_ZOOM)

        val panned = ViewerTransforms.pan(zoomed, viewport, squareContent, 10_000f, 10_000f)
        // Fit is 0.5; at 6x the square is 3000 px high, leaving 1250 px of vertical travel.
        assertThat(panned.offsetY).isEqualTo(1250f)
        assertThat(panned.offsetX).isEqualTo(1000f)

        val opposite = ViewerTransforms.pan(panned, viewport, squareContent, -20_000f, -20_000f)
        assertThat(opposite.offsetX).isEqualTo(-1000f)
        assertThat(opposite.offsetY).isEqualTo(-1250f)

        val fitAgain = ViewerTransforms.constrain(ViewerTransform(), viewport, squareContent)
        assertThat(fitAgain.offsetX).isZero()
        assertThat(fitAgain.offsetY).isZero()
    }

    @Test
    fun offCenterZoomKeepsRequestedFocusAndPanResetsAtFit() {
        val wideContent = ViewerSize(2000f, 1000f)
        val zoomed = ViewerTransforms.zoom(ViewerTransform(), viewport, wideContent, 2f, 750f, 100f)
        assertThat(zoomed.offsetX).isEqualTo(-250f)
        assertThat(zoomed.offsetY).isEqualTo(150f)
        val draggedAtFit = ViewerTransforms.pan(ViewerTransform(), viewport, squareContent, 300f, 300f)
        assertThat(draggedAtFit.offsetX).isZero()
        assertThat(draggedAtFit.offsetY).isZero()
    }

    @Test
    fun storageTitleUsesOnlyDisplayNameAndRemovesControls() {
        assertThat(fileViewerTitle("uid/documents/Passport.pdf")).isEqualTo("Passport.pdf")
        assertThat(fileViewerTitle("uid/documents/bad\u0000name.png")).isEqualTo("bad name.png")
        assertThat(fileViewerTitle("uid/documents/")).isEqualTo("Attachment")
    }

    @Test
    fun invalidPdfPageDimensionsAreRejectedInsteadOfAllocating() {
        assertThrows(Exception::class.java) {
            com.duewise.app.data.files.boundedPdfPageSize(0, 792, 1080, 1920)
        }
    }
}
