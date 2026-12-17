package io.github.nefedovnd.loyaltywallet

import org.json.JSONObject

internal const val CardImageRatio = 1.6f
internal const val MaxPhotoZoom = 3f

internal data class PhotoFrame(val zoom: Float = 1f, val offsetX: Float = 0f, val offsetY: Float = 0f) {
    fun json() = JSONObject().put("zoom", zoom.toDouble())
        .put("x", offsetX.toDouble()).put("y", offsetY.toDouble())

    companion object {
        fun read(json: JSONObject?): PhotoFrame {
            if (json == null) return PhotoFrame()
            val zoom = json.optDouble("zoom", 1.0).toFloat().takeIf { it.isFinite() && it > 0f } ?: 1f
            fun offset(key: String) = json.optDouble(key, 0.0).toFloat()
                .takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: 0f
            return PhotoFrame(zoom.coerceAtMost(MaxPhotoZoom), offset("x"), offset("y"))
        }
    }
}

internal data class PhotoPlacement(val left: Float, val top: Float, val width: Float, val height: Float)

internal class PhotoGeometry(
    private val sourceWidth: Int,
    private val sourceHeight: Int,
    private val frameWidth: Float,
    private val frameHeight: Float,
) {
    private val cover = maxOf(frameWidth / sourceWidth, frameHeight / sourceHeight)
    val fitZoom = minOf(frameWidth / sourceWidth, frameHeight / sourceHeight) / cover
    val minZoom = minOf(fitZoom, .75f)

    fun place(frame: PhotoFrame): PhotoPlacement {
        val scale = cover * frame.zoom.coerceIn(minZoom, MaxPhotoZoom)
        val width = sourceWidth * scale
        val height = sourceHeight * scale
        return PhotoPlacement(
            (frameWidth - width) / 2f + overflow(width, frameWidth) * frame.offsetX,
            (frameHeight - height) / 2f + overflow(height, frameHeight) * frame.offsetY,
            width, height,
        )
    }

    fun transform(
        frame: PhotoFrame, zoom: Float, panX: Float, panY: Float, focusX: Float, focusY: Float,
    ): PhotoFrame {
        val previousZoom = frame.zoom.coerceIn(minZoom, MaxPhotoZoom)
        val nextZoom = zoom.coerceIn(minZoom, MaxPhotoZoom)
        val ratio = nextZoom / previousZoom
        val previous = place(frame)
        fun axisShift(size: Float, available: Float, offset: Float, pan: Float, focus: Float): Float {
            val room = overflow(size * ratio, available)
            if (room == 0f) return 0f
            val oldShift = overflow(size, available) * offset
            val shift = oldShift * ratio + (focus - available / 2f) * (1f - ratio) + pan
            return (shift / room).coerceIn(-1f, 1f)
        }
        return PhotoFrame(nextZoom,
            axisShift(previous.width, frameWidth, frame.offsetX, panX, focusX),
            axisShift(previous.height, frameHeight, frame.offsetY, panY, focusY))
    }

    private fun overflow(size: Float, available: Float): Float = ((size - available) / 2f).coerceAtLeast(0f)
}
