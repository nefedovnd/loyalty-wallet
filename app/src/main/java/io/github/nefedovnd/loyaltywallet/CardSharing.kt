package io.github.nefedovnd.loyaltywallet

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.TimeUnit

class SharedCardProvider : FileProvider()

internal enum class CardShareFormat { ARCHIVE, IMAGE, PKPASS, PKGPASS }

internal class CardSharing(
    private val context: Context,
    private val files: CardFiles,
    private val store: WalletStore,
    private val appleSigning: AppleWalletSigning,
) {
    fun prepare(card: WalletCard, format: CardShareFormat): Intent {
        val directory = File(context.cacheDir, "shared-cards")
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        check(directory.isDirectory || directory.mkdirs()) { "Не удалось создать файл карты." }

        val extension = when {
            format == CardShareFormat.ARCHIVE -> "zip"
            format == CardShareFormat.PKPASS -> "pkpass"
            format == CardShareFormat.PKGPASS -> "pkgpass"
            card.hasBarcode -> "png"
            else -> "jpg"
        }
        val mime = when (extension) {
            "zip" -> "application/zip"
            "png" -> "image/png"
            "pkpass", "pkgpass" -> "application/vnd.apple.pkpass"
            else -> "image/jpeg"
        }
        val file = File.createTempFile("card-", ".$extension", directory)
        try {
            when (extension) {
                "zip" -> files.backup(listOf(card.copy(
                    favorite = false, pinned = false, createdAt = 0L, lastOpenedAt = 0L,
                )), file::outputStream)
                "png" -> writeBarcode(card, file)
                "pkpass", "pkgpass" -> file.outputStream().use {
                    AppleWalletPass(context, store).write(card, it, appleSigning.current())
                }
                else -> {
                    val photo = card.back ?: card.front ?: error("У карты нет изображения.")
                    file.writeBytes(store.photoBytes(photo))
                }
            }
            val name = card.name.map { char ->
                if (char.isISOControl() || char in "\\/:*?\"<>|") '_' else char
            }.joinToString("").trim(' ', '.').take(80).ifBlank { "Карта" }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.shared-cards", file, "$name.$extension")
            return Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, card.name)
                clipData = ClipData.newRawUri(card.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun writeBarcode(card: WalletCard, file: File) {
        val source = card.barcodeBitmap()
        try {
            val uniform = card.type.square || card.type == CodeType.PDF_417
            val widthForScale = if (uniform) maxOf(source.width, source.height) else source.width
            val widthScale = (960 / widthForScale).coerceAtLeast(1)
            val heightScale = if (uniform) widthScale else (240 / source.height).coerceAtLeast(1)
            val width = source.width * widthScale
            val height = source.height * heightScale
            val margin = 48
            val image = Bitmap.createBitmap(width + 2 * margin, height + 2 * margin, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(source, null, Rect(margin, margin, margin + width, margin + height),
                    Paint().apply { isFilterBitmap = false })
                file.outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Не удалось сохранить изображение кода." }
                }
            } finally {
                image.recycle()
            }
        } finally {
            source.recycle()
        }
    }
}
