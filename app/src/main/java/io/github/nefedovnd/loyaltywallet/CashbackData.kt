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
    CINEMA("Кино и развлечения", R.drawable.ic_cashback_cinema, "Кино"),
    TAXI("Такси", R.drawable.ic_cashback_taxi),
    MARKETPLACES("Маркетплейсы", R.drawable.ic_cashback_bag),
    DIXY("Дикси", R.drawable.ic_cashback_store),
    PHARMACIES("Аптеки", R.drawable.ic_cashback_pharmacy),
    FLOWERS("Цветы", R.drawable.ic_cashback_flower),
    MEDICINE("Медицина", R.drawable.ic_cashback_medicine),
    HOME_REPAIR("Дом и ремонт", R.drawable.ic_cashback_repair),
    EXHIBITIONS_MUSEUMS("Выставки и музеи", R.drawable.ic_cashback_museum),
    CONCERTS("Концерты", R.drawable.ic_cashback_concert),
    BEAUTY("Красота", R.drawable.ic_cashback_beauty),
    COSMETICS("Косметика", R.drawable.ic_cashback_cosmetics);

    companion object {
        fun presetName(name: String): String? = entries.firstOrNull { it.label.equals(name, true) }?.label
            ?: CINEMA.label.takeIf { name.equals("Кино", true) }

        fun iconFor(label: String): Int = entries.firstOrNull { category ->
            category.label.equals(label, true) || category.aliases.any { it.equals(label, true) }
        }?.icon ?: R.drawable.ic_cashback_tag
    }
}

internal enum class CashbackBank(val label: String, vararg val aliases: String) {
    VTB("ВТБ"),
    T_BANK("Т-Банк", "Т Банк"),
    ALFA("Альфа-Банк", "Альфа Банк"),
    OTP("ОТП Банк", "ОТП", "ОТП-Банк"),
    SBER("Сбербанк", "Сбер"),
    MTS("МТС Банк", "МТС-Банк"),
    YANDEX("Яндекс Банк", "Яндекс-Банк");

    companion object {
        fun presetName(name: String): String? = entries.firstOrNull { bank ->
            bank.label.equals(name, true) || bank.aliases.any { it.equals(name, true) }
        }?.label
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
    val conditions: String = "",
    val limit: String = "",
    val promoCode: String = "",
) {
    init {
        require(category.isNotBlank() && category.length <= 60) { "Введите категорию." }
        require(bank.isNotBlank() && bank.length <= 60) { "Введите название банка." }
        require(rate in 1..10_000) { "Введите процент от 0,01 до 100." }
        require(name.length <= 100 && owner.length <= 60)
        require(conditions.length <= 2000 && limit.length <= 160 && promoCode.length <= 160)
        require(starts == null || ends == null || !starts.isAfter(ends)) { "Дата окончания раньше даты начала." }
    }

    val rateText get() = rateInput + "%"
    val rateInput get() = BigDecimal.valueOf(rate.toLong(), 2).stripTrailingZeros().toPlainString().replace('.', ',')

    fun json() = JSONObject().put("id", id).put("month", month.toString())
        .put("category", category).put("bank", bank).put("rate", rate)
        .put("name", name).put("owner", owner).put("starts", starts?.toString()).put("ends", ends?.toString())
        .put("conditions", conditions).put("limit", limit).put("promoCode", promoCode)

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
            conditions = json.optString("conditions"), limit = json.optString("limit"), promoCode = json.optString("promoCode"),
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
    val banks: List<String> = emptyList(),
    val categoryOrders: Map<YearMonth, List<String>> = emptyMap(),
    val promos: List<CashbackPromo> = emptyList(),
) {
    fun withOffer(offer: CashbackOffer, skipDuplicate: Boolean = false): CashbackData {
        val label = CashbackCategory.presetName(offer.category)
            ?: categories.firstOrNull { it.equals(offer.category, true) } ?: offer.category
        val bank = CashbackBank.presetName(offer.bank) ?: banks.firstOrNull { it.equals(offer.bank, true) } ?: offer.bank
        val updated = offers.toMutableList()
        val existing = updated.indexOfFirst { it.id == offer.id }
        val record = offer.copy(category = label, bank = bank)
        if (skipDuplicate && offers.any { it.copy(id = record.id) == record }) return this
        if (existing < 0) updated.add(record) else updated[existing] = record
        return copy(offers = updated, categories = customCategories(categories + label), banks = customBanks(banks + bank))
    }

    fun withPromo(promo: CashbackPromo, skipDuplicate: Boolean = false): CashbackData {
        val bank = CashbackBank.presetName(promo.bank) ?: banks.firstOrNull { it.equals(promo.bank, true) } ?: promo.bank
        val record = promo.copy(bank = bank)
        if (skipDuplicate && promos.any { it.copy(id = record.id) == record }) return this
        val next = promos.toMutableList()
        val index = next.indexOfFirst { it.id == record.id }
        if (index < 0) next.add(record) else next[index] = record
        return copy(promos = next, banks = customBanks(banks + bank))
    }

    fun withCategoryOrder(month: YearMonth, order: List<String>?): CashbackData = copy(categoryOrders =
        if (order == null) categoryOrders - month else categoryOrders + (month to order.distinct()))

    fun json() = JSONObject().put("offers", JSONArray(offers.map(CashbackOffer::json)))
        .put("categories", JSONArray(categories)).put("banks", JSONArray(banks))
        .put("categoryOrders", JSONObject(categoryOrders.mapKeys { it.key.toString() }.mapValues { JSONArray(it.value) }))
        .put("promos", JSONArray(promos.map(CashbackPromo::json)))

    companion object {
        fun read(text: String): CashbackData {
            val document = JSONTokener(text).nextValue()
            val offers = when (document) {
                is JSONArray -> document
                is JSONObject -> document.getJSONArray("offers")
                else -> error("Не удалось прочитать список кешбэка.")
            }
            val categories = (document as? JSONObject)?.optJSONArray("categories") ?: JSONArray()
            val banks = (document as? JSONObject)?.optJSONArray("banks") ?: JSONArray()
            val promoArray = (document as? JSONObject)?.optJSONArray("promos") ?: JSONArray()
            val promos = List(promoArray.length()) { CashbackPromo.read(promoArray.getJSONObject(it)) }
            val records = List(offers.length()) { index ->
                val offer = CashbackOffer.read(offers.getJSONObject(index))
                offer.copy(
                    bank = CashbackBank.presetName(offer.bank) ?: offer.bank,
                    category = CashbackCategory.presetName(offer.category) ?: offer.category,
                )
            }
            val categoryNames = List(categories.length(), categories::getString) + records.map(CashbackOffer::category)
            val bankNames = List(banks.length(), banks::getString) + records.map(CashbackOffer::bank) + promos.map(CashbackPromo::bank)
            val savedOrders = (document as? JSONObject)?.optJSONObject("categoryOrders")
            val orders = savedOrders?.let { json ->
                json.keys().asSequence().associate { key ->
                    val order = json.getJSONArray(key)
                    YearMonth.parse(key) to List(order.length(), order::getString).map(::cashbackCategoryKey).distinct()
                }
            }.orEmpty()
            return CashbackData(records, customCategories(categoryNames), customBanks(bankNames), orders, promos)
        }

        private fun customCategories(names: List<String>): List<String> =
            customNames(names.filter { CashbackCategory.presetName(it) == null })

        private fun customBanks(names: List<String>): List<String> =
            customNames(names.filter { CashbackBank.presetName(it) == null })

        private fun customNames(names: List<String>): List<String> =
            names.filter { it.isNotBlank() && it.length <= 60 }
                .distinctBy { it.lowercase(Locale.ROOT) }
    }
}

internal fun cashbackCategoryKey(name: String): String = (CashbackCategory.presetName(name) ?: name).lowercase(Locale.ROOT)

internal fun orderCashbackCategories(automatic: Set<String>, saved: List<String>): List<String> =
    saved.filter { it in automatic }.let { present -> present + (automatic - present.toSet()) }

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
