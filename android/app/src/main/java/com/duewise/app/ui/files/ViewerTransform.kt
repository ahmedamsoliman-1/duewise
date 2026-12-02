package com.duewise.app.ui.files

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val MAX_VIEWER_ZOOM = 6f

internal data class ViewerSize(val width: Float, val height: Float)

/** Scale is relative to fitted content: 1 means fit, 2 means 200%. */
internal data class ViewerTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

internal object ViewerTransforms {
    fun fittedScale(viewport: ViewerSize, content: ViewerSize): Float {
        if (!viewport.isPositive() || !content.isPositive()) return 0f
        return min(viewport.width / content.width, viewport.height / content.height)
    }

    fun zoom(
        current: ViewerTransform,
        viewport: ViewerSize,
        content: ViewerSize,
        factor: Float,
        focusX: Float = viewport.width / 2f,
        focusY: Float = viewport.height / 2f,
    ): ViewerTransform {
        if (!factor.isFinite() || factor <= 0f) return constrain(current, viewport, content)
        val old = constrain(current, viewport, content)
        val nextScale = (old.scale * factor).coerceIn(1f, MAX_VIEWER_ZOOM)
        val ratio = nextScale / old.scale
        val relativeFocusX = focusX - viewport.width / 2f
        val relativeFocusY = focusY - viewport.height / 2f
        return constrain(
            ViewerTransform(
                scale = nextScale,
                offsetX = old.offsetX * ratio + relativeFocusX * (1f - ratio),
                offsetY = old.offsetY * ratio + relativeFocusY * (1f - ratio),
            ),
            viewport,
            content,
        )
    }

    fun pan(current: ViewerTransform, viewport: ViewerSize, content: ViewerSize, deltaX: Float, deltaY: Float): ViewerTransform =
        constrain(current.copy(offsetX = current.offsetX + deltaX, offsetY = current.offsetY + deltaY), viewport, content)

    fun doubleTap(current: ViewerTransform, viewport: ViewerSize, content: ViewerSize, focusX: Float, focusY: Float): ViewerTransform =
        if (current.scale > 1.01f) ViewerTransform() else zoom(current, viewport, content, 2f / current.scale, focusX, focusY)

    fun constrain(current: ViewerTransform, viewport: ViewerSize, content: ViewerSize): ViewerTransform {
        val fit = fittedScale(viewport, content)
        if (fit <= 0f) return ViewerTransform()
        val scale = current.scale.takeIf { it.isFinite() && it > 0f }?.coerceIn(1f, MAX_VIEWER_ZOOM) ?: 1f
        val scaledWidth = content.width * fit * scale
        val scaledHeight = content.height * fit * scale
        val maxX = max(0f, (scaledWidth - viewport.width) / 2f)
        val maxY = max(0f, (scaledHeight - viewport.height) / 2f)
        val x = current.offsetX.takeIf(Float::isFinite) ?: 0f
        val y = current.offsetY.takeIf(Float::isFinite) ?: 0f
        return ViewerTransform(scale, x.coerceIn(-maxX, maxX), y.coerceIn(-maxY, maxY))
    }

    fun percent(transform: ViewerTransform): Int = (transform.scale * 100f).roundToInt()

    private fun ViewerSize.isPositive(): Boolean = width.isFinite() && height.isFinite() && width > 0f && height > 0f
}
