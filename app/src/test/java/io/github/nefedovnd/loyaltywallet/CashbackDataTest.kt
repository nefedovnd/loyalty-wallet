package io.github.nefedovnd.loyaltywallet

import org.json.JSONArray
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
}
