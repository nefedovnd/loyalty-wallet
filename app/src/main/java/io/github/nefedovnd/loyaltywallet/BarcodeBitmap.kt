package io.github.nefedovnd.loyaltywallet

import android.graphics.Bitmap
import android.graphics.Color

internal fun WalletCard.barcodeBitmap(): Bitmap {
    val matrix = type.encode(value, charset)
    val margin = if (type == CodeType.AZTEC || type == CodeType.DATA_MATRIX) 4 else 0
    val width = matrix.width + 2 * margin
    val height = matrix.height + 2 * margin
    val pixels = IntArray(width * height) { Color.WHITE }
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            if (matrix[x, y]) pixels[(y + margin) * width + x + margin] = Color.BLACK
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
