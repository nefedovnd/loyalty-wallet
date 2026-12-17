package io.github.nefedovnd.loyaltywallet

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import org.json.JSONObject
import java.util.UUID

internal enum class CodeType(val label: String, val format: BarcodeFormat?) {
    QR("QR-код", BarcodeFormat.QR_CODE),
    CODE_128("Code 128", BarcodeFormat.CODE_128),
    EAN_13("EAN-13", BarcodeFormat.EAN_13),
    EAN_8("EAN-8", BarcodeFormat.EAN_8),
    UPC_A("UPC-A", BarcodeFormat.UPC_A),
    UPC_E("UPC-E", BarcodeFormat.UPC_E),
    CODE_39("Code 39", BarcodeFormat.CODE_39),
    CODE_93("Code 93", BarcodeFormat.CODE_93),
    ITF("ITF", BarcodeFormat.ITF),
    CODABAR("Codabar", BarcodeFormat.CODABAR),
    PDF_417("PDF417", BarcodeFormat.PDF_417),
    AZTEC("Aztec", BarcodeFormat.AZTEC),
    DATA_MATRIX("Data Matrix", BarcodeFormat.DATA_MATRIX),
    NUMBER("Только номер", null);

    fun encode(value: String, charset: String = "UTF-8"): BitMatrix {
        require(value.isNotEmpty() && value.length <= 4096) { "Длина кода должна быть от 1 до 4096 символов." }
        val barcode = requireNotNull(format)
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.CHARACTER_SET to charset)
        when (this) {
            QR -> hints[EncodeHintType.MARGIN] = 4
            AZTEC -> hints[EncodeHintType.MARGIN] = 3
            DATA_MATRIX -> hints[EncodeHintType.MARGIN] = 3
            PDF_417 -> hints[EncodeHintType.MARGIN] = 8
            else -> hints[EncodeHintType.MARGIN] = 24
        }
        return MultiFormatWriter().encode(value, barcode, 1, if (square) 1 else 90, hints)
    }

    val square get() = this == QR || this == AZTEC || this == DATA_MATRIX

    companion object {
        fun named(name: String): CodeType? {
            val normalized = name.removePrefix("PKBarcodeFormat").uppercase().filter(Char::isLetterOrDigit)
            if (normalized.isEmpty()) return null
            if (normalized == "I2OF5" || normalized == "INTERLEAVED2OF5") return ITF
            if (normalized == "QRCODE") return QR
            return entries.firstOrNull { it.name.filter(Char::isLetterOrDigit) == normalized }
        }
    }
}

internal data class WalletCard(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val note: String = "",
    val value: String = "",
    val type: CodeType = CodeType.CODE_128,
    val charset: String = "UTF-8",
    val caption: String = "",
    val front: String? = null,
    val back: String? = null,
    val favorite: Boolean = false,
    val frontFrame: PhotoFrame = PhotoFrame(),
    val backFrame: PhotoFrame = PhotoFrame(),
    val pinned: Boolean = false,
    val category: String = "",
    val createdAt: Long = 0L,
    val lastOpenedAt: Long = 0L,
) {
    val hasBarcode get() = value.isNotEmpty() && type.format != null
    fun photoFrame(backSide: Boolean) = if (backSide) backFrame else frontFrame

    fun json() = JSONObject()
        .put("id", id).put("name", name).put("note", note)
        .put("value", value).put("type", type.name).put("charset", charset)
        .put("caption", caption).put("front", front).put("back", back)
        .put("favorite", favorite)
        .put("frontFrame", frontFrame.takeUnless { it == PhotoFrame() }?.json())
        .put("backFrame", backFrame.takeUnless { it == PhotoFrame() }?.json())
        .put("pinned", pinned).put("category", category)
        .put("createdAt", createdAt).put("lastOpenedAt", lastOpenedAt)

    companion object {
        fun fromJson(json: JSONObject): WalletCard {
            val id = json.getString("id")
            require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false))
            val type = requireNotNull(CodeType.named(json.getString("type")))
            return WalletCard(
                id = id,
                name = json.getString("name").also { require(it.isNotBlank() && it.length <= 100) },
                note = json.optString("note").take(8000),
                value = json.optString("value").take(4096),
                type = type,
                charset = json.optString("charset", "UTF-8").take(50),
                caption = json.optString("caption").take(500),
                front = json.imageName("front"),
                back = json.imageName("back"),
                favorite = json.optBoolean("favorite"),
                frontFrame = PhotoFrame.read(json.optJSONObject("frontFrame")),
                backFrame = PhotoFrame.read(json.optJSONObject("backFrame")),
                pinned = json.optBoolean("pinned"),
                category = json.optString("category").trim().take(50),
                createdAt = json.optLong("createdAt").coerceAtLeast(0L),
                lastOpenedAt = json.optLong("lastOpenedAt").coerceAtLeast(0L),
            )
        }

        private fun JSONObject.imageName(key: String) = if (isNull(key)) null else
            getString(key).also { require(Regex("[a-f0-9]{64}\\.jpg").matches(it)) }
    }
}

internal fun JSONObject.firstText(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
    opt(key)?.takeUnless { it == JSONObject.NULL || it is JSONObject || it is org.json.JSONArray }
        ?.toString()?.takeIf(String::isNotBlank)
}.orEmpty()
