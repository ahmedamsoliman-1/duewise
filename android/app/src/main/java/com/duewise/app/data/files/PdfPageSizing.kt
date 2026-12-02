package com.duewise.app.data.files

import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MAX_PDF_PAGE_DIMENSION = 4_096
private const val MAX_PDF_PAGE_PIXELS = 12_000_000.0

internal data class PdfPixelSize(val width: Int, val height: Int)

internal fun boundedPdfPageSize(pageWidth: Int, pageHeight: Int, viewportWidth: Int, viewportHeight: Int): PdfPixelSize {
    if (pageWidth <= 0 || pageHeight <= 0 || viewportWidth <= 0 || viewportHeight <= 0) {
        throw InvalidFileContentException("This PDF page has invalid dimensions and cannot be rendered.")
    }
    val fit = min(viewportWidth.toDouble() / pageWidth, viewportHeight.toDouble() / pageHeight)
    // Constrain in floating-point first: converting an extreme desired size to Int can distort its aspect ratio.
    val desiredWidth = pageWidth * fit * 2.0
    val desiredHeight = pageHeight * fit * 2.0
    val pixelReduction = sqrt(MAX_PDF_PAGE_PIXELS / (desiredWidth * desiredHeight))
    val reduction = minOf(
        1.0,
        pixelReduction,
        MAX_PDF_PAGE_DIMENSION / desiredWidth,
        MAX_PDF_PAGE_DIMENSION / desiredHeight,
    )
    var width = (desiredWidth * reduction).roundToInt().coerceAtLeast(1)
    var height = (desiredHeight * reduction).roundToInt().coerceAtLeast(1)
    // Rounding near the budget boundary must not allocate a larger bitmap than intended.
    while (width.toLong() * height > MAX_PDF_PAGE_PIXELS || maxOf(width, height) > MAX_PDF_PAGE_DIMENSION) {
        width = ceil(width * 0.99).toInt().coerceAtLeast(1)
        height = ceil(height * 0.99).toInt().coerceAtLeast(1)
    }
    return PdfPixelSize(width, height)
}
