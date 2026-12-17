package io.github.nefedovnd.loyaltywallet

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal data class CashbackPromo(
    val id: String,
    val month: YearMonth,
    val title: String,
    val code: String = "",
    val discount: String = "",
    val bank: String = "",
    val owner: String = "",
    val conditions: String = "",
    val starts: LocalDate? = null,
    val ends: LocalDate? = null,
) {
    init {
        require(title.isNotBlank() && title.length <= 100) { "Введите название предложения." }
        require(code.isNotBlank() || discount.isNotBlank()) { "Укажите промокод или описание скидки." }
        require(code.length <= 160 && discount.length <= 200 && bank.length <= 60 && owner.length <= 60 && conditions.length <= 2000)
        require(starts == null || ends == null || !starts.isAfter(ends)) { "Дата окончания раньше даты начала." }
    }

    fun json() = JSONObject().put("id", id).put("month", month.toString()).put("title", title)
        .put("code", code).put("discount", discount).put("bank", bank).put("owner", owner)
        .put("conditions", conditions).put("starts", starts?.toString()).put("ends", ends?.toString())

    companion object {
        fun read(json: JSONObject): CashbackPromo {
            val bank = json.optString("bank")
            return CashbackPromo(
                id = json.getString("id").also { require(UUID.fromString(it).toString() == it) },
                month = YearMonth.parse(json.getString("month")), title = json.getString("title"),
                code = json.optString("code"), discount = json.optString("discount"),
                bank = CashbackBank.presetName(bank) ?: bank, owner = json.optString("owner"),
                conditions = json.optString("conditions"),
                starts = json.optString("starts").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                ends = json.optString("ends").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
            )
        }
    }
}
