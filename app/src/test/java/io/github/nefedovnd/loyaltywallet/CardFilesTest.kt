package io.github.nefedovnd.loyaltywallet

import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CardFilesTest {
    @Test
    fun passUsesSupportedFallbackAndKeepsIssuerFields() {
        val pass = JSONObject(
            """{
                "organizationName": "Магазин",
                "description": "Карта участника",
                "barcodes": [
                    {"format":"future-code","message":"ignored"},
                    {"format":"PKBarcodeFormatQR","message":"000123","altText":"Номер 000123","messageEncoding":"iso-8859-1"}
                ],
                "storeCard":{"backFields":[{"label":"Уровень","value":"Золотой"}]}
            }""",
        )
        val card = passCard(pass)
        assertEquals("Магазин", card.name)
        assertEquals("Карта участника\nУровень — Золотой", card.note)
        assertEquals("000123", card.value)
        assertEquals(CodeType.QR, card.type)
        assertEquals("Номер 000123", card.caption)
        assertEquals("iso-8859-1", card.charset)
    }

    @Test
    fun legacyPassKeepsCodeWhenRenderingIsUnavailable() {
        val card = passCard(JSONObject(
            """{"description":"Legacy","barcode":{"format":"PKBarcodeFormatEAN13","message":"00012"}}""",
        ))
        assertEquals("00012", card.value)
        assertEquals(CodeType.NUMBER, card.type)
    }

    @Test
    fun csvKeepsLeadingZeroesQuotesAndNewlines() {
        val source = "name;number;format;note\r\n\"Shop; City\";\"000120\";QR;\"line 1\r\n\"\"line 2\"\"\"\r\n"
        val card = csvCards(source).single()
        assertEquals("Shop; City", card.name)
        assertEquals("000120", card.value)
        assertEquals("line 1\r\n\"line 2\"", card.note)
        assertEquals(CodeType.QR, card.type)
    }

    @Test
    fun exportedCsvNeutralizesFormulasAndRecoversTheOriginalText() {
        val formula = "=1+2"
        val safe = csvSafe(formula)
        assertEquals("'=1+2", safe)
        assertEquals(formula, csvCards("name,number,note,karman_escape_v1\nMarket,123,$safe,1").single().note)
    }

    @Test
    fun archivedCardKeepsBothPhotosNotesAndIdentity() {
        val card = WalletCard(name = "Аптека", note = "Заметка", value = "0000123", favorite = true,
            front = "a".repeat(64) + ".jpg", back = "b".repeat(64) + ".jpg")
        val archived = JSONArray(listOf(card.json())).toString()
        assertEquals(card, cardsFromArray(JSONArray(archived)).single())
    }

    @Test
    fun generatedQrAndCode128DecodeToTheOriginalText() {
        for ((type, text) in listOf(CodeType.QR to "Карта № 123", CodeType.CODE_128 to "001234567890")) {
            val matrix = type.encode(text)
            val scale = 4
            val width = matrix.width * scale
            val height = matrix.height * scale
            val pixels = IntArray(width * height) { index ->
                if (matrix[(index % width) / scale, (index / width) / scale]) 0xFF000000.toInt()
                else 0xFFFFFFFF.toInt()
            }
            val result = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels))))
            assertEquals(text, result.text)
        }
    }
}
