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
        val offer = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Такси", "Банк", 500)
        val existing = CashbackData.read(JSONArray(listOf(offer.json())).toString())
        assertEquals(listOf(offer), existing.offers)
        assertEquals(listOf("Такси"), existing.categories)
        assertEquals(existing.categories, CashbackData.read(existing.copy(offers = emptyList()).json().toString()).categories)
    }

    @Test
    fun reusesPresetAndCustomNamesWithoutCaseDuplicates() {
        val offer = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Такси", "Банк", 500)
        val saved = CashbackData().withOffer(offer).withOffer(offer.copy(category = "ТАКСИ"))
        assertEquals(listOf("Такси"), saved.categories)
        assertEquals(offer, saved.offers.single())

        val updated = saved.withOffer(offer.copy(category = "кино"))
        assertEquals("Кино", updated.offers.single().category)
        assertEquals(listOf("Такси"), updated.categories)
    }

    @Test
    fun recoversPreviouslyEnteredBanksAndCombinesKnownSpellings() {
        val custom = CashbackOffer(UUID.randomUUID().toString(), YearMonth.of(2026, 12), "Такси", "Мой банк", 500)
        val otp = custom.copy(id = UUID.randomUUID().toString(), bank = "ОТП Банк")
        val previous = JSONObject().put("offers", JSONArray(listOf(custom.json(), otp.json())))
        val loaded = CashbackData.read(previous.toString())
        assertEquals(listOf(custom, otp.copy(bank = "ОТП")), loaded.offers)
        assertEquals(listOf("Мой банк"), loaded.banks)

        val afterDeletion = CashbackData.read(loaded.copy(offers = emptyList()).json().toString())
        val reused = afterDeletion.withOffer(custom.copy(bank = "МОЙ БАНК"))
        assertEquals(listOf(custom), reused.offers)
        assertEquals(listOf("Мой банк"), reused.banks)
    }
}
