package io.github.nefedovnd.loyaltywallet

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class CardRevision(val clock: Map<String, Long>, val card: WalletCard?) {
    fun json() = JSONObject().put("clock", JSONObject(clock)).put("card", card?.json())

    companion object {
        fun read(id: String, json: JSONObject): CardRevision {
            val counters = json.getJSONObject("clock")
            require(counters.length() in 1..128)
            val clock = counters.keys().asSequence().associateWith { actor ->
                require(UUID.fromString(actor).toString() == actor)
                counters.getLong(actor).also { require(it in 1..1_000_000_000L) }
            }
            val card = json.optJSONObject("card")?.let(WalletCard::fromJson)
            require(card == null || card.id == id)
            return CardRevision(clock, card?.copy(lastOpenedAt = 0))
        }
    }
}

internal data class CardSyncState(
    val revisions: Map<String, List<CardRevision>> = emptyMap(),
    val opened: Map<String, Long> = emptyMap(),
) {
    val cards: List<WalletCard> get() = revisions.mapNotNull { (id, heads) ->
        heads.firstNotNullOfOrNull(CardRevision::card)?.copy(lastOpenedAt = opened[id] ?: 0L)
    }
    val conflicts get() = revisions.mapValues { (_, heads) -> heads.distinctBy(CardRevision::card) }.filterValues { it.size > 1 }
    val photos get() = revisions.values.asSequence().flatten().mapNotNull(CardRevision::card)
        .flatMap { sequenceOf(it.front, it.back).filterNotNull() }.toSortedSet()

    fun edit(next: List<WalletCard>, actor: String): CardSyncState {
        val before = cards.associateBy(WalletCard::id)
        val after = next.associateBy(WalletCard::id)
        val updated = revisions.toMutableMap()
        for (id in before.keys + after.keys) {
            val card = after[id]?.copy(lastOpenedAt = 0)
            if (before[id]?.copy(lastOpenedAt = 0) != card) {
                val heads = revisions[id].orEmpty()
                val displayed = heads.firstOrNull { it.card != null }
                val clock = mutableMapOf<String, Long>()
                // Preserve the other versions while the user is still deciding which one to keep.
                heads.filter { it.card == displayed?.card }.forEach { head ->
                    head.clock.forEach { (key, n) -> clock[key] = maxOf(clock[key] ?: 0L, n) }
                }
                clock[actor] = 1 + (heads.maxOfOrNull { it.clock[actor] ?: 0L } ?: 0L)
                updated[id] = mergeHeads(heads + CardRevision(clock, card))
            }
        }
        return CardSyncState(updated, next.filter { it.lastOpenedAt > 0L }.associate { it.id to it.lastOpenedAt })
    }

    fun resolve(id: String, choice: CardRevision, actor: String): CardSyncState {
        val heads = revisions[id].orEmpty()
        require(heads.size > 1 && choice in heads)
        val clock = mutableMapOf<String, Long>()
        heads.forEach { head -> head.clock.forEach { (key, n) -> clock[key] = maxOf(clock[key] ?: 0L, n) } }
        clock[actor] = 1 + (clock[actor] ?: 0L)
        return copy(revisions = revisions + (id to listOf(CardRevision(clock, choice.card))))
    }

    fun merge(other: CardSyncState): CardSyncState = copy(revisions = (revisions.keys + other.revisions.keys)
        .associateWith { id -> mergeHeads(revisions[id].orEmpty() + other.revisions[id].orEmpty()) })

    fun json(includeOpened: Boolean = false): JSONObject {
        val records = JSONObject()
        revisions.forEach { (id, heads) -> records.put(id, JSONArray(heads.map(CardRevision::json))) }
        return JSONObject().put("schema", 1).put("records", records).apply {
            if (includeOpened) put("opened", JSONObject(opened))
        }
    }

    companion object {
        fun read(json: JSONObject, includeOpened: Boolean = false): CardSyncState {
            require(json.getInt("schema") == 1) { "Установите одинаковую версию «Кармана» на обоих телефонах." }
            val records = json.getJSONObject("records")
            require(records.length() <= 20_000)
            val revisions = records.keys().asSequence().associateWith { id ->
                require(UUID.fromString(id).toString() == id)
                val heads = records.getJSONArray(id)
                require(heads.length() in 1..32)
                mergeHeads(List(heads.length()) { CardRevision.read(id, heads.getJSONObject(it)) })
            }
            val timestamps = if (includeOpened) json.optJSONObject("opened") else null
            val opened = timestamps?.keys()?.asSequence()?.associateWith(timestamps::getLong).orEmpty()
            return CardSyncState(revisions, opened)
        }
    }
}

private fun mergeHeads(heads: List<CardRevision>): List<CardRevision> {
    val unique = heads.distinct()
    require(unique.groupBy(CardRevision::clock).values.none { it.size > 1 }) { "У карты повреждена история изменений." }
    return unique.filterNot { revision -> unique.any { newer ->
        newer.clock != revision.clock && revision.clock.all { (actor, counter) ->
            (newer.clock[actor] ?: 0L) >= counter
        }
    } }.sortedBy { it.clock.toSortedMap().entries.joinToString(",") }
}
