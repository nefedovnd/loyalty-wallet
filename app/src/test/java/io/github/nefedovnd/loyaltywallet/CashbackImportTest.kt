package io.github.nefedovnd.loyaltywallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CashbackImportTest {
    @Test
    fun readsCashbackAndDiscountsFromTheExportWithoutMixingThem() {
        val report = """
            Отчёт
            ```json
            {"version":1,"month":"2027-01","cashback":[
              {"category":"Такси","bank":"ОТП","owner":"Никита","rate":"1,5","starts":"2027-01-03","ends":"2027-01-12",
               "conditions":"За хранение остатков","limit":"2000 ₽","promoCode":"Taxi-abc"},
              {"category":"Аптеки","bank":"ВТБ","rate":5,"ends":"2027-01-32"}
            ],"promos":[{"title":"ВинЛаб","discount":"10% скидка","code":"10NT-3GWN-PA43-3K72"}],
            "review":["Нужно уточнить банк для другой строки"]}
            ```
        """.trimIndent()
        val imported = CashbackImport.read(report)
        val offer = imported.offers.single()
        val promo = imported.promos.single()
        assertEquals(YearMonth.of(2027, 1), offer.month)
        assertEquals(offer.month, promo.month)
        assertEquals(150, offer.rate)
        assertEquals(LocalDate.of(2027, 1, 3), offer.starts)
        assertEquals("2000 ₽", offer.limit)
        assertEquals("За хранение остатков", offer.conditions)
        assertEquals("Taxi-abc", offer.promoCode)
        assertEquals("10NT-3GWN-PA43-3K72", promo.code)
        assertEquals("10% скидка", promo.discount)
        assertTrue(imported.review.any { it.contains("строка 2") })

        val data = CashbackData().withOffer(offer).withPromo(promo)
        val reloaded = CashbackData.read(data.json().toString())
        assertEquals(data, reloaded)
        assertEquals("ОТП Банк", reloaded.offers.single().bank)
        assertEquals(reloaded, reloaded.withOffer(offer.copy(id = "other"), skipDuplicate = true)
            .withPromo(promo.copy(id = "other"), skipDuplicate = true))
        assertEquals(2, reloaded.withOffer(offer.copy(id = "other", conditions = "Другие условия"), skipDuplicate = true).offers.size)
    }
}
