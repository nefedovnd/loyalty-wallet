package io.github.nefedovnd.loyaltywallet

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal const val CASHBACK_IMPORT_LIMIT = 128_000

internal data class CashbackImport(
    val month: YearMonth,
    val offers: List<CashbackOffer>,
    val promos: List<CashbackPromo>,
    val review: List<String>,
) {
    companion object {
        fun read(input: String): CashbackImport {
            require(input.length <= CASHBACK_IMPORT_LIMIT) { "Ответ слишком длинный. Разделите его на несколько частей за один месяц." }
            val text = input.trim().removePrefix("\uFEFF").trim()
            val blocks = Regex("(?is)```(?:json)?[ \\t]*\\r?\\n(.*?)```").findAll(text).toList()
            require(blocks.size <= 1) { "Оставьте один блок JSON за нужный месяц." }
            val payload = blocks.singleOrNull()?.groupValues?.get(1) ?: text
            val parser = JSONTokener(payload)
            val json = (parser.nextValue() as? JSONObject) ?: error("Вставьте ответ в формате JSON для «Кармана».")
            require(parser.nextClean() == '\u0000' && json.optInt("version") == 1) { "Нужен формат «Кармана» версии 1." }
            val month = YearMonth.parse(json.requiredText("month", 7))
            require(month.year in 1900..2100) { "Укажите месяц и год в формате ГГГГ-ММ." }
            val cashback = json.getJSONArray("cashback")
            val promo = json.getJSONArray("promos")
            val review = json.optJSONArray("review") ?: JSONArray()
            require(cashback.length() + promo.length() <= 500 && review.length() <= 500) { "За один раз можно разобрать до 500 записей." }
            val warnings = List(review.length()) { review.getString(it).take(500) }.filter(String::isNotBlank).toMutableList()
            val offers = parseEntries(cashback, "Кешбэк", warnings) { row ->
                val rate = CashbackOffer.parseRate(row.get("rate").toString().trim().removeSuffix("%"))
                    ?: error("укажите процент от 0,01 до 100")
                CashbackOffer(
                    id = UUID.randomUUID().toString(), month = month, rate = rate,
                    category = row.requiredText("category", 60), bank = row.requiredText("bank", 60),
                    name = row.text("name", 100), owner = row.text("owner", 60), starts = row.date("starts"), ends = row.date("ends"),
                    conditions = row.text("conditions", 2000), limit = row.text("limit", 160), promoCode = row.text("promoCode", 160),
                )
            }
            val promos = parseEntries(promo, "Промокоды", warnings) { row ->
                CashbackPromo(
                    id = UUID.randomUUID().toString(), month = month, title = row.requiredText("title", 100),
                    code = row.text("code", 160), discount = row.text("discount", 200), bank = row.text("bank", 60),
                    owner = row.text("owner", 60), conditions = row.text("conditions", 2000),
                    starts = row.date("starts"), ends = row.date("ends"),
                )
            }
            return CashbackImport(month, offers, promos, warnings)
        }

        private fun <T> parseEntries(array: JSONArray, section: String, warnings: MutableList<String>, parse: (JSONObject) -> T): List<T> =
            (0 until array.length()).mapNotNull { index ->
                try {
                    parse(array.getJSONObject(index))
                } catch (error: Exception) {
                    warnings += "$section, строка ${index + 1} пропущена. ${error.message.orEmpty().take(180)}"
                    null
                }
            }
    }
}

private fun JSONObject.text(key: String, max: Int): String {
    if (isNull(key)) return ""
    val value = (get(key) as? String)?.trim() ?: error("поле $key должно быть текстом")
    require(value.length <= max) { "поле $key слишком длинное" }
    return value
}

private fun JSONObject.requiredText(key: String, max: Int): String = text(key, max).also {
    require(it.isNotBlank() && !it.contains("[неразборчиво]", ignoreCase = true)) { "не указано поле $key" }
}

private fun JSONObject.date(key: String): LocalDate? = text(key, 10).takeIf(String::isNotBlank)?.let { date ->
    runCatching { LocalDate.parse(date) }.getOrElse { error("поле $key должно содержать дату ГГГГ-ММ-ДД") }
}

internal fun cashbackExportPrompt(month: YearMonth): String = """
    Дополнение к промпту. Экспорт для приложения «Карман»

    При обычном ответе используй прежний формат отчёта для Telegram. По команде «Экспорт для Кармана» выведи только JSON из примера ниже, без вступления. Экспортируй только указанный пользователем месяц. Если месяц не указан, уточни его. Сейчас в приложении выбран $month.

    Бери каждый кешбэк из подробных разделов по человеку и банку один раз. Не повторяй строки из блока «Основное». Сохраняй предложения, если у них различаются процент, сроки или условия. В category укажи короткую категорию, а в name — оригинальное название категории или партнёра со скриншота. Используй готовые категории «Кармана», если они подходят: ${CashbackCategory.entries.joinToString { it.label }}. Иначе укажи свою категорию.

    rate — процент числом с десятичной точкой, например 1.5. starts и ends — даты ГГГГ-ММ-ДД. Сохрани условия и лимиты текстом. Переноси промокоды без изменений. Скидки и самостоятельные промокоды запиши в promos; промокод, являющийся условием кешбэка, оставь в promoCode у этого кешбэка. Для скидки без кода оставь code пустым.

    Не придумывай отсутствующие данные. Если неясны категория, банк или процент, добавь предложение со своим пояснением в review. Прочие отсутствующие поля оставляй пустыми, неизвестные даты — null. В review также укажи неясные сроки или условия. Если записей в разделе нет, верни пустой массив. Ниже пример структуры, его данные нужно заменить данными отчёта.

    {
      "version": 1,
      "month": "$month",
      "cashback": [
        {"category":"Супермаркеты","name":"Все супермаркеты","bank":"ВТБ","owner":"","rate":3,"starts":null,"ends":null,"conditions":"","limit":"","promoCode":""}
      ],
      "promos": [
        {"title":"Магазин","bank":"","owner":"","code":"","discount":"10% скидка","starts":null,"ends":null,"conditions":""}
      ],
      "review": []
    }
""".trimIndent()
