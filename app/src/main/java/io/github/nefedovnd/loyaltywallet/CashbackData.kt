package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.FileNotFoundException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

internal enum class CashbackCategory(val label: String, val icon: Int, vararg val aliases: String) {
    RESTAURANTS("Рестораны", R.drawable.ic_cashback_dining, "Кафе и рестораны", "Рестораны / кафе"),
    FAST_FOOD("Фастфуд", R.drawable.ic_cashback_burger),
    SUPERMARKETS("Супермаркеты", R.drawable.ic_cashback_cart, "Продукты", "Продукты / супермаркеты"),
    CINEMA("Кино", R.drawable.ic_cashback_cinema, "Кино и развлечения"),
    MARKETPLACES("Маркетплейсы", R.drawable.ic_cashback_bag),
    DIXY("Дикси", R.drawable.ic_cashback_store),
    PHARMACIES("Аптеки", R.drawable.ic_cashback_pharmacy),
    FLOWERS("Цветы", R.drawable.ic_cashback_flower);

    companion object {
        fun iconFor(label: String): Int = entries.firstOrNull { category ->
            category.label.equals(label, true) || category.aliases.any { it.equals(label, true) }
        }?.icon ?: R.drawable.ic_cashback_tag
    }
}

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

internal data class CashbackData(
    val offers: List<CashbackOffer> = emptyList(),
    val categories: List<String> = emptyList(),
) {
    fun withOffer(offer: CashbackOffer): CashbackData {
        val label = (CashbackCategory.entries.map(CashbackCategory::label) + categories)
            .firstOrNull { it.equals(offer.category, true) } ?: offer.category
        val updated = offers.toMutableList()
        val existing = updated.indexOfFirst { it.id == offer.id }
        val record = offer.copy(category = label)
        if (existing < 0) updated.add(record) else updated[existing] = record
        return CashbackData(updated, customCategories(categories + label))
    }

    fun json() = JSONObject().put("offers", JSONArray(offers.map(CashbackOffer::json)))
        .put("categories", JSONArray(categories))

    companion object {
        fun read(text: String): CashbackData {
            val document = JSONTokener(text).nextValue()
            val offers = when (document) {
                is JSONArray -> document
                is JSONObject -> document.getJSONArray("offers")
                else -> error("Не удалось прочитать список кешбэка.")
            }
            val categories = (document as? JSONObject)?.optJSONArray("categories") ?: JSONArray()
            val records = List(offers.length()) { CashbackOffer.read(offers.getJSONObject(it)) }
            val names = List(categories.length(), categories::getString) + records.map(CashbackOffer::category)
            return CashbackData(records, customCategories(names))
        }

        private fun customCategories(names: List<String>): List<String> {
            val presets = CashbackCategory.entries.map { it.label.lowercase(Locale.ROOT) }.toSet()
            return names.filter { it.isNotBlank() && it.length <= 60 && it.lowercase(Locale.ROOT) !in presets }
                .distinctBy { it.lowercase(Locale.ROOT) }
        }
    }
}

internal class CashbackStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "cashback.json"))

    fun load(): CashbackData = try {
        CashbackData.read(file.readFully().toString(Charsets.UTF_8))
    } catch (error: FileNotFoundException) {
        if (file.baseFile.exists()) throw error
        CashbackData()
    }

    fun save(data: CashbackData) {
        val bytes = data.json().toString().toByteArray(Charsets.UTF_8)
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
