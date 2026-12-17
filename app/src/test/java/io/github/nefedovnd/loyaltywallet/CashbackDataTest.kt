package io.github.nefedovnd.loyaltywallet

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import java.util.UUID

class CashbackDataTest {
    @Test
    fun readsExistingOffersAndKeepsTheirCustomCategories() {
        val offer = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Музеи", "Банк", 500)
        val existing = CashbackData.read(JSONArray(listOf(offer.json())).toString())
        assertEquals(listOf(offer), existing.offers)
        assertEquals(listOf("Музеи"), existing.categories)
        assertEquals(existing.categories, CashbackData.read(existing.copy(offers = emptyList()).json().toString()).categories)
    }

    @Test
    fun reusesPresetAndCustomNamesWithoutCaseDuplicates() {
        val offer = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Музеи", "Банк", 500)
        val saved = CashbackData().withOffer(offer).withOffer(offer.copy(category = "МУЗЕИ"))
        assertEquals(listOf("Музеи"), saved.categories)
        assertEquals(offer, saved.offers.single())

        val updated = saved.withOffer(offer.copy(category = "кино"))
        assertEquals("Кино и развлечения", updated.offers.single().category)
        assertEquals(listOf("Музеи"), updated.categories)
    }

    @Test
    fun recoversPreviouslyEnteredBanksAndCombinesKnownSpellings() {
        val custom = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Такси", "Мой банк", 500)
        val otp = custom.copy(id = UUID.randomUUID().toString(), bank = "ОТП")
        val previous = JSONObject().put("offers", JSONArray(listOf(custom.json(), otp.json())))
        val loaded = CashbackData.read(previous.toString())
        assertEquals(listOf(custom, otp.copy(bank = "ОТП Банк")), loaded.offers)
        assertEquals(listOf("Мой банк"), loaded.banks)

        val afterDeletion = CashbackData.read(loaded.copy(offers = emptyList()).json().toString())
        val reused = afterDeletion.withOffer(custom.copy(bank = "МОЙ БАНК"))
        assertEquals(listOf(custom), reused.offers)
        assertEquals(listOf("Мой банк"), reused.banks)
    }

    @Test
    fun migratesCinemaAndRecognizesExistingTaxiAsPreset() {
        val cinema = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Кино", "ВТБ", 500)
        val taxi = cinema.copy(id = UUID.randomUUID().toString(), category = "такси")
        val previous = JSONObject().put("offers", JSONArray(listOf(cinema.json(), taxi.json())))
            .put("categories", JSONArray(listOf("кино и развлечения", "такси")))
        val loaded = CashbackData.read(previous.toString())
        assertEquals(listOf("Кино и развлечения", "Такси"), loaded.offers.map(CashbackOffer::category))
        assertEquals(emptyList<String>(), loaded.categories)
    }

    @Test
    fun savesCategoryOrderOnlyForSelectedMonthAndKeepsItAfterEditingAnOffer() {
        val december = YearMonth.of(2026, 12)
        val january = december.plusMonths(1)
        val automatic = linkedSetOf("супермаркеты", "кино и развлечения", "такси")
        val manual = listOf("такси", "кино и развлечения", "супермаркеты")
        val offer = CashbackOffer(UUID.randomUUID().toString(), december, "Такси", "ВТБ", 500)
        val data = CashbackData().withCategoryOrder(december, manual).withOffer(offer)
        val loaded = CashbackData.read(data.json().toString())

        assertEquals(manual, orderCashbackCategories(automatic, loaded.categoryOrders[december].orEmpty()))
        assertEquals(automatic.toList(), orderCashbackCategories(automatic, loaded.categoryOrders[january].orEmpty()))
        assertEquals(listOf("такси", "супермаркеты", "аптеки"),
            orderCashbackCategories(linkedSetOf("аптеки", "супермаркеты", "такси"), manual))
        assertEquals(emptyMap<YearMonth, List<String>>(), loaded.withCategoryOrder(december, null).categoryOrders)
    }
}
