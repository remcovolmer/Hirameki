// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover

import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Collection

/*
 * "What you know": growth measured in Anki, not in activity. Visible progress in meaningful work
 * motivates (Amabile & Kramer 2011), and feedback about the task helps where comparison with
 * others does not (Kluger & DeNisi 1996). So the app compares the user only with themselves
 * earlier, and counts a card as mastered only when Anki has it at an interval of three weeks or
 * more, Anki's own definition of a mature card. All numbers come from the collection; the app
 * keeps no scheduling of its own.
 */

/** A card counts as mastered from this interval on, in days (Anki's "mature"). */
const val MASTERED_INTERVAL_DAYS = 21

/** Weeks of history on the "then and now" line. */
const val GROWTH_WEEKS = 12

private const val DAY_MILLIS = 86_400_000L
private const val WEEK_MILLIS = 7 * DAY_MILLIS

/** The key of the stack for cards that belong to no lesson the service knows (older cards). */
const val EARLIER_STACK_KEY = "eerder"

/** One Brainiac card as the collection has it now. */
data class GrowthCard(
    val cardId: Long,
    /** 0 new, 1 learning, 2 review, 3 relearning (Anki's card type). */
    val type: Int,
    /** Interval in days; only meaningful for review cards. */
    val interval: Int,
    val tags: List<String>,
    val suspended: Boolean = false,
)

/** One review from the revlog: [interval] is in days when positive, in seconds (learning) when negative. */
data class GrowthReview(
    val cardId: Long,
    val timeMillis: Long,
    val interval: Int,
)

data class StackGrowth(
    val key: String,
    /** Null for [EARLIER_STACK_KEY]; the UI names it. */
    val title: String?,
    val kind: StackKind?,
    val mastered: Int,
    val learning: Int,
    val new: Int,
) {
    val total: Int get() = mastered + learning + new
}

data class GrowthStats(
    val mastered: Int,
    val learning: Int,
    val new: Int,
    /** Mastered cards at the end of each of the last [GROWTH_WEEKS] weeks, oldest first, ending with now. */
    val weekly: List<Int>,
    /** Per stack, most mastered first. */
    val stacks: List<StackGrowth>,
    /** The longest interval of any card, in days. */
    val longestInterval: Int,
) {
    val total: Int get() = mastered + learning + new

    /** Mastered now minus four weeks ago. */
    val lastFourWeeks: Int get() = if (weekly.size > 4) mastered - weekly[weekly.size - 5] else mastered

    fun stack(key: String): StackGrowth? = stacks.firstOrNull { it.key == key }

    companion object {
        val EMPTY = GrowthStats(0, 0, 0, emptyList(), emptyList(), 0)
    }
}

private fun GrowthCard.isMastered() = type == 2 && interval >= MASTERED_INTERVAL_DAYS

/** The lesson slug in the card's `les::` tag, lower case, or null. */
fun lessonSlugOf(tags: List<String>): String? =
    tags.firstOrNull { it.startsWith("les::", ignoreCase = true) }?.substring("les::".length)?.lowercase()

/**
 * Growth of [cards] at [nowMillis]. [lessons] maps a card to its stack through its `les::` tag;
 * other cards land in [EARLIER_STACK_KEY]. Suspended cards are left out. Past weeks come from
 * [reviews]: a card was mastered at a moment when its last review before then set an interval of
 * [MASTERED_INTERVAL_DAYS] or more.
 */
fun computeGrowth(
    cards: List<GrowthCard>,
    reviews: List<GrowthReview>,
    lessons: List<LessonSummary>,
    nowMillis: Long,
): GrowthStats {
    val active = cards.filterNot { it.suspended }
    val lessonBySlug = lessons.associateBy { it.slug.lowercase() }

    val stacks =
        active
            .groupBy { card -> lessonSlugOf(card.tags)?.let(lessonBySlug::get)?.let { stackOf(it) } }
            .map { (ref, group) ->
                StackGrowth(
                    key = ref?.key ?: EARLIER_STACK_KEY,
                    title = ref?.title,
                    kind = ref?.kind,
                    mastered = group.count { it.isMastered() },
                    learning = group.count { it.type != 0 && !it.isMastered() },
                    new = group.count { it.type == 0 },
                )
            }
            // two refs can share a key when titles differ between lessons; merge them
            .groupBy { it.key }
            .map { (_, same) ->
                same.reduce { a, b -> a.copy(mastered = a.mastered + b.mastered, learning = a.learning + b.learning, new = a.new + b.new) }
            }.sortedWith(compareByDescending<StackGrowth> { it.mastered }.thenByDescending { it.total })

    val mastered = active.count { it.isMastered() }
    val activeIds = active.map { it.cardId }.toSet()
    val byCard = reviews.filter { it.cardId in activeIds }.groupBy { it.cardId }.mapValues { (_, r) -> r.sortedBy { it.timeMillis } }
    val weekly =
        (GROWTH_WEEKS - 1 downTo 1).map { weeksAgo ->
            val at = nowMillis - weeksAgo * WEEK_MILLIS
            byCard.values.count { history ->
                val last = history.lastOrNull { it.timeMillis <= at }
                last != null && last.interval >= MASTERED_INTERVAL_DAYS
            }
        } + mastered

    return GrowthStats(
        mastered = mastered,
        learning = active.count { it.type != 0 && !it.isMastered() },
        new = active.count { it.type == 0 },
        weekly = weekly,
        stacks = stacks,
        longestInterval = active.filter { it.type == 2 }.maxOfOrNull { it.interval } ?: 0,
    )
}

/** Cards of Brainiac: in a `Brainiac` deck or with a `les::` tag. */
const val BRAINIAC_CARDS_SEARCH = "(deck:Brainiac or \"tag:les::*\")"

/** What [computeGrowth] needs from the collection. */
data class GrowthInput(
    val cards: List<GrowthCard>,
    val reviews: List<GrowthReview>,
)

fun Collection.loadGrowthInput(): GrowthInput {
    val ids = findCards(BRAINIAC_CARDS_SEARCH)
    if (ids.isEmpty()) return GrowthInput(emptyList(), emptyList())
    val idList = ids.joinToString(",")
    val cardsSql = "select c.id, c.type, c.ivl, c.queue, n.tags from cards c join notes n on c.nid = n.id where c.id in ($idList)"
    val cards =
        db.query(cardsSql).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        GrowthCard(
                            cardId = cursor.getLong(0),
                            type = cursor.getInt(1),
                            interval = cursor.getInt(2),
                            suspended = cursor.getInt(3) == -1,
                            tags =
                                cursor
                                    .getString(4)
                                    .trim()
                                    .split(Regex("\\s+"))
                                    .filter { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }
    val reviews =
        db.query("select cid, id, ivl from revlog where cid in ($idList)").use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(GrowthReview(cursor.getLong(0), cursor.getLong(1), cursor.getInt(2)))
            }
        }
    return GrowthInput(cards, reviews)
}

/**
 * A card from the archive that is close to being forgotten: a review card at an interval of a
 * week or more that is due today or overdue, the most overdue relative to its interval first.
 * Its first two fields serve as question and answer (Front/Back, or Scenario1/Antwoord1).
 */
data class ArchiveCard(
    val cardId: Long,
    val question: String,
    val answer: String,
)

fun Collection.findArchiveCard(): ArchiveCard? {
    val ids = findCards(BRAINIAC_CARDS_SEARCH)
    if (ids.isEmpty()) return null
    val today = sched.today
    return db
        .query(
            "select c.id, n.flds from cards c join notes n on c.nid = n.id " +
                "where c.id in (${ids.joinToString(",")}) and c.queue = 2 and c.ivl >= 7 and c.due <= ? " +
                "order by (? - c.due) * 1.0 / c.ivl desc limit 1",
            today,
            today,
        ).use { cursor ->
            if (!cursor.moveToNext()) return@use null
            val fields = cursor.getString(1).split('\u001f')
            val question = fields.getOrNull(0).orEmpty()
            val answer = fields.getOrNull(1).orEmpty()
            if (question.isBlank()) null else ArchiveCard(cursor.getLong(0), question, answer)
        }
}

/** Reads growth and archive cards from the collection; a fake in tests. */
interface GrowthSource {
    suspend fun growthInput(): GrowthInput

    suspend fun archiveCard(): ArchiveCard?
}

object CollectionGrowthSource : GrowthSource {
    override suspend fun growthInput(): GrowthInput = withCol { loadGrowthInput() }

    override suspend fun archiveCard(): ArchiveCard? = withCol { findArchiveCard() }
}
