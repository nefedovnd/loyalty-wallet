package io.github.nefedovnd.loyaltywallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSyncStateTest {
    private val first = "00000000-0000-0000-0000-000000000001"
    private val second = "00000000-0000-0000-0000-000000000002"
    private val card = WalletCard(name = "Карта", front = "a".repeat(64) + ".jpg")
    private val common = CardSyncState().edit(listOf(card), first)

    @Test fun mergesIndependentCardsAndDoesNotShareOpeningHistory() {
        val otherCard = WalletCard(name = "Другая карта")
        val firstEdited = common.edit(listOf(card.copy(lastOpenedAt = 123)), first)
        val other = CardSyncState().edit(listOf(otherCard), second)
        val merged = firstEdited.merge(CardSyncState.read(other.json()))
        assertEquals(setOf(card.id, otherCard.id), merged.cards.map(WalletCard::id).toSet())
        assertEquals(123L, merged.cards.first { it.id == card.id }.lastOpenedAt)
        assertEquals(0L, CardSyncState.read(merged.json()).cards.first { it.id == card.id }.lastOpenedAt)
        assertEquals(merged, CardSyncState.read(merged.json(includeOpened = true), includeOpened = true))
    }

    @Test fun concurrentChangesStayAvailableUntilResolved() {
        val local = common.edit(listOf(card.copy(note = "Примечание")), first)
        val remote = common.edit(listOf(card.copy(back = "b".repeat(64) + ".jpg")), second)
        val merged = local.merge(remote)
        assertEquals(merged, remote.merge(local))
        assertEquals(2, merged.conflicts.getValue(card.id).size)
        assertEquals(2, merged.photos.size)
        val chosen = merged.conflicts.getValue(card.id).first { it.card?.note == "Примечание" }
        val resolved = merged.resolve(card.id, chosen, first)
        assertTrue(resolved.merge(remote).merge(local).conflicts.isEmpty())
        assertEquals(chosen.card, resolved.cards.single())
    }

    @Test fun deletionPropagatesWithoutResurrectingAnOldCard() {
        val deleted = common.edit(emptyList(), first)
        assertTrue(deleted.merge(common).merge(common).cards.isEmpty())
        assertTrue(common.merge(deleted).conflicts.isEmpty())
        val edited = common.edit(listOf(card.copy(name = "Новое имя")), second)
        val conflict = edited.merge(deleted)
        val deletion = conflict.conflicts.getValue(card.id).single { it.card == null }
        assertTrue(conflict.resolve(card.id, deletion, second).merge(edited).cards.isEmpty())
    }

    @Test fun identicalCopiesDoNotCreateAConflict() {
        val copied = CardSyncState().edit(listOf(card), second)
        val merged = common.merge(copied)
        assertTrue(merged.conflicts.isEmpty())
        val renamed = merged.edit(listOf(card.copy(name = "Новое имя")), first)
        assertTrue(renamed.merge(copied).conflicts.isEmpty())
    }
}
