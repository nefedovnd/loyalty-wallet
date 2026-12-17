package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal data class CashbackOffer(
    val id: String,
    val month: YearMonth,
    val category: String,
    val bank: String,
    val rate: Int,
    val name: String = "",
    val owner: String = "",
    val starts: LocalDate? = null,
    val ends: LocalDate? = null,
) {
    init {
        require(category.isNotBlank() && category.length <= 60) { "Введите категорию." }
        require(bank.isNotBlank() && bank.length <= 60) { "Введите название банка." }
        require(rate in 1..10_000) { "Введите процент от 0,01 до 100." }
        require(name.length <= 100 && owner.length <= 60)
        require(starts == null || ends == null || !starts.isAfter(ends)) { "Дата окончания раньше даты начала." }
    }

    val rateText get() = rateInput + "%"
    val rateInput get() = BigDecimal.valueOf(rate.toLong(), 2).stripTrailingZeros().toPlainString().replace('.', ',')

    fun json() = JSONObject().put("id", id).put("month", month.toString())
        .put("category", category).put("bank", bank).put("rate", rate)
        .put("name", name).put("owner", owner).put("starts", starts?.toString()).put("ends", ends?.toString())

    companion object {
        fun read(json: JSONObject) = CashbackOffer(
            id = json.getString("id").also { require(UUID.fromString(it).toString() == it) },
            month = YearMonth.parse(json.getString("month")),
            category = json.getString("category"),
            bank = json.getString("bank"),
            rate = json.getInt("rate"),
            name = json.optString("name"),
            owner = json.optString("owner"),
            starts = json.optString("starts").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
            ends = json.optString("ends").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
        )

        fun parseRate(text: String): Int? {
            val value = text.trim()
            if (!Regex("[0-9]{1,3}([.,][0-9]{1,2})?").matches(value)) return null
            return value.replace(',', '.').toBigDecimal().movePointRight(2).toInt().takeIf { it in 1..10_000 }
        }
    }
}

internal class CashbackStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "cashback.json"))

    fun load(): List<CashbackOffer> = try {
        val entries = JSONArray(file.readFully().toString(Charsets.UTF_8))
        List(entries.length()) { CashbackOffer.read(entries.getJSONObject(it)) }
    } catch (error: FileNotFoundException) {
        if (file.baseFile.exists()) throw error
        emptyList()
    }

    fun save(offers: List<CashbackOffer>) {
        val bytes = JSONArray(offers.map(CashbackOffer::json)).toString().toByteArray(Charsets.UTF_8)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }
}
