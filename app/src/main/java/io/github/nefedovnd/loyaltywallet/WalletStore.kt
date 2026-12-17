package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

internal class WalletStore(private val context: Context) {
    private val catalog = AtomicFile(File(context.filesDir, "wallet.json"))
    private val photos = File(context.filesDir, "photos").apply { mkdirs() }

    val syncActor: String by lazy { actor(context) }

    fun load(): List<WalletCard> = loadState().cards

    fun loadState(): CardSyncState = try {
        when (val json = JSONTokener(catalog.readFully().toString(Charsets.UTF_8)).nextValue()) {
            is JSONObject -> CardSyncState.read(json, includeOpened = true)
            is JSONArray -> CardSyncState().edit(cardsFromArray(json), syncActor)
            else -> error("Не удалось прочитать список карт.")
        }
    } catch (error: FileNotFoundException) {
        if (catalog.baseFile.exists()) throw error
        CardSyncState()
    }

    fun save(state: CardSyncState) {
        val bytes = state.json(includeOpened = true).toString().toByteArray(Charsets.UTF_8)
        val stream = catalog.startWrite()
        try {
            stream.write(bytes)
            catalog.finishWrite(stream)
        } catch (error: Exception) {
            catalog.failWrite(stream)
            throw error
        }
    }

    fun open(uri: Uri): InputStream {
        require(uri.scheme == "content") { "Выберите файл через системное меню Android." }
        return context.contentResolver.openInputStream(uri) ?: error("Не удалось открыть выбранный файл.")
    }

    fun output(uri: Uri): OutputStream =
        context.contentResolver.openOutputStream(uri, "wt") ?: error("Не удалось создать файл.")

    fun photo(uri: Uri, scan: Boolean): Pair<String, ScannedCode?> = open(uri).use { input ->
        val bitmap = decode(readLimited(input, 32 * MIB), 2600)
        try {
            val code = if (scan) scanCode(bitmap) else null
            storePhoto(bitmap) to code
        } finally {
            bitmap.recycle()
        }
    }

    fun recognize(uri: Uri): ScannedCode? = open(uri).use { input ->
        val bitmap = decode(readLimited(input, 32 * MIB), 2600)
        try {
            scanCode(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun storeImage(bytes: ByteArray): String {
        val bitmap = decode(bytes, 2400)
        return try {
            storePhoto(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun restoreImage(name: String, bytes: ByteArray) {
        require(name == photoName(bytes)) { "Изображение в архиве повреждено." }
        if (!File(photos, name).exists()) {
            decode(bytes, 64).recycle()
            writePhoto(name, bytes)
        }
    }

    fun bitmap(name: String, maxSide: Int): Bitmap? =
        runCatching { decode(photoBytes(name), maxSide) }.getOrNull()

    fun photoBytes(name: String): ByteArray = File(photos, name).inputStream().use { readLimited(it, 12 * MIB) }

    fun photoSize(name: String): Long = File(photos, name).also { require(it.isFile) { "Не найдено изображение карты." } }.length()

    fun hasPhoto(name: String) = File(photos, name).isFile

    fun prunePhotos(state: CardSyncState) {
        val used = state.photos
        val yesterday = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        photos.listFiles()?.filter { it.name !in used && it.lastModified() < yesterday }?.forEach { it.delete() }
    }

    private fun storePhoto(bitmap: Bitmap): String {
        val bytes = ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it))
            it.toByteArray()
        }
        return photoName(bytes).also { if (!File(photos, it).exists()) writePhoto(it, bytes) }
    }

    private fun writePhoto(name: String, bytes: ByteArray) {
        val target = AtomicFile(File(photos, name))
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
    }

    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            require(width > 0 && height > 0)
            val scale = (maxSide.toDouble() / maxOf(width, height)).coerceAtMost(1.0)
            decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        }

    companion object {
        @Synchronized
        private fun actor(context: Context): String {
            val settings = context.getSharedPreferences("wallet-sync", Context.MODE_PRIVATE)
            return settings.getString("actor", null) ?: UUID.randomUUID().toString().also {
                check(settings.edit().putString("actor", it).commit())
            }
        }
    }
}

internal data class ScannedCode(val value: String, val type: CodeType)

private fun scanCode(bitmap: Bitmap): ScannedCode? {
    val formats = CodeType.entries.mapNotNull(CodeType::format)
    val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to formats, DecodeHintType.TRY_HARDER to true)
    val fullPixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(fullPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val source = RGBLuminanceSource(bitmap.width, bitmap.height, fullPixels)
    val reader = MultiFormatReader()
    val crops = mutableListOf<com.google.zxing.LuminanceSource>(source)
    if (source.height > source.width) {
        val half = source.height / 2
        for (top in listOf(0, half / 2, half)) {
            crops.add(source.crop(0, top, source.width, half))
        }
    }
    for (crop in crops) {
        for (candidate in listOf(crop, crop.invert())) {
            val result = runCatching { reader.decode(BinaryBitmap(HybridBinarizer(candidate)), hints) }.getOrNull()
            val type = CodeType.entries.firstOrNull { it.format == result?.barcodeFormat && it.format != null }
            if (result != null && type != null && result.text.isNotBlank()) {
                return ScannedCode(result.text.take(4096), type)
            }
        }
    }
    return null
}

internal const val MIB = 1024 * 1024

internal fun readLimited(input: InputStream, limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    copyLimited(input, output, limit.toLong())
    return output.toByteArray()
}

internal fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
    val buffer = ByteArray(32 * 1024)
    var size = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        size += count
        require(size <= limit) { "Размер файла или архива превышает допустимый предел." }
        output.write(buffer, 0, count)
    }
    return size
}

internal fun photoName(bytes: ByteArray) = sha256(bytes) + ".jpg"

internal fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

internal fun cardsFromArray(array: JSONArray): List<WalletCard> =
    List(array.length()) { WalletCard.fromJson(array.getJSONObject(it)) }
