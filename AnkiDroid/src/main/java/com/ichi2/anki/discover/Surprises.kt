// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.random.Random

/*
 * Now and then a surprise after a lesson. Rewards that are better than expected drive the reward
 * system most (Schultz, Dayan & Montague 1997), and unexpected rewards do not undermine interest
 * the way expected rewards for a task can (Deci, Koestner & Ryan 1999). So a surprise is rare
 * (about one lesson in four, at most one a day), never announced, and always about what the user
 * learns: a real milestone from their own collection, or an old card that is nearly forgotten.
 * No points, badges to collect or notifications.
 */

/** Chance of a surprise after a finished lesson. */
const val SURPRISE_CHANCE = 0.25

/** Mastered-card counts worth a milestone. */
val MASTERED_MILESTONES = listOf(1, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000)

/** Longest intervals (days) worth a milestone. */
val INTERVAL_MILESTONES = listOf(90, 180, 365, 730)

sealed interface Surprise {
    /** A milestone reached in the collection. [id] is what the store remembers. */
    sealed interface Milestone : Surprise {
        val id: String
    }

    data class MasteredCount(
        val count: Int,
    ) : Milestone {
        override val id get() = "mastered:$count"
    }

    data class LongInterval(
        val days: Int,
    ) : Milestone {
        override val id get() = "interval:$days"
    }

    /** The first mastered card of a stack. */
    data class FirstInStack(
        val stackKey: String,
        val title: String,
    ) : Milestone {
        override val id get() = "first:$stackKey"
    }

    /** An old card that is nearly forgotten, to try once more. */
    data class FromArchive(
        val card: ArchiveCard,
    ) : Surprise
}

/** What the app remembers about the Today card and surprises, per device. */
interface MotivationStore {
    var sessionLength: SessionLength

    /** The day ([dayKey]) of the last surprise. */
    var lastSurpriseDay: String?

    /** Milestones already shown, or passed before they could be shown. */
    var seenMilestones: Set<String>

    /** Lessons finished on [lessonsDay]. */
    var lessonsDay: String?
    var lessonsDone: Int
}

class InMemoryMotivationStore : MotivationStore {
    override var sessionLength = SessionLength.Normal
    override var lastSurpriseDay: String? = null
    override var seenMilestones: Set<String> = emptySet()
    override var lessonsDay: String? = null
    override var lessonsDone = 0
}

class SharedPreferencesMotivationStore(
    private val prefs: SharedPreferences,
) : MotivationStore {
    override var sessionLength: SessionLength
        get() =
            prefs.getString(KEY_LENGTH, null)?.let { name -> SessionLength.entries.firstOrNull { it.name == name } }
                ?: SessionLength.Normal
        set(value) = prefs.edit { putString(KEY_LENGTH, value.name) }

    override var lastSurpriseDay: String?
        get() = prefs.getString(KEY_SURPRISE_DAY, null)
        set(value) = prefs.edit { putString(KEY_SURPRISE_DAY, value) }

    override var seenMilestones: Set<String>
        get() = prefs.getStringSet(KEY_MILESTONES, null)?.toSet() ?: emptySet()
        set(value) = prefs.edit { putStringSet(KEY_MILESTONES, value.toSet()) }

    override var lessonsDay: String?
        get() = prefs.getString(KEY_LESSONS_DAY, null)
        set(value) = prefs.edit { putString(KEY_LESSONS_DAY, value) }

    override var lessonsDone: Int
        get() = prefs.getInt(KEY_LESSONS_DONE, 0)
        set(value) = prefs.edit { putInt(KEY_LESSONS_DONE, value) }

    private companion object {
        const val KEY_LENGTH = "motivation_session_length"
        const val KEY_SURPRISE_DAY = "motivation_last_surprise_day"
        const val KEY_MILESTONES = "motivation_seen_milestones"
        const val KEY_LESSONS_DAY = "motivation_lessons_day"
        const val KEY_LESSONS_DONE = "motivation_lessons_done"
    }
}

/** Lessons finished today, according to [store]. */
fun MotivationStore.lessonsDoneOn(day: String): Int = if (lessonsDay == day) lessonsDone else 0

/**
 * Every milestone [stats] has reached. Within the count and interval families only the highest
 * counts as a surprise; lower ones are passed along so they are never shown later.
 */
fun reachedMilestones(stats: GrowthStats): List<Surprise.Milestone> =
    MASTERED_MILESTONES.filter { stats.mastered >= it }.map { Surprise.MasteredCount(it) } +
        INTERVAL_MILESTONES.filter { stats.longestInterval >= it }.map { Surprise.LongInterval(it) } +
        stats.stacks
            .filter { it.mastered > 0 && it.key != EARLIER_STACK_KEY && it.title != null }
            .map { Surprise.FirstInStack(it.key, it.title!!) }

/** The milestones reached but not seen yet, most notable first. */
fun newMilestones(
    stats: GrowthStats,
    seen: Set<String>,
): List<Surprise.Milestone> =
    reachedMilestones(stats)
        .filter { it.id !in seen }
        .sortedByDescending {
            when (it) {
                is Surprise.MasteredCount -> 3_000_000 + it.count
                is Surprise.LongInterval -> 2_000_000 + it.days
                is Surprise.FirstInStack -> 1_000_000
            }
        }

/** Whether a finished lesson brings a surprise: not when there was one today, else with [SURPRISE_CHANCE]. */
fun surpriseDue(
    random: Random,
    day: String,
    store: MotivationStore,
): Boolean = store.lastSurpriseDay != day && random.nextDouble() < SURPRISE_CHANCE

/** Which surprise: a new milestone first, else a card from the archive, else none. */
fun pickSurprise(
    store: MotivationStore,
    stats: GrowthStats?,
    archiveCard: ArchiveCard?,
): Surprise? = stats?.let { newMilestones(it, store.seenMilestones).firstOrNull() } ?: archiveCard?.let { Surprise.FromArchive(it) }

/** Remembers that [surprise] was shown on [day]; a milestone also marks the lower ones of its family as seen. */
fun recordSurprise(
    store: MotivationStore,
    day: String,
    surprise: Surprise,
    stats: GrowthStats?,
) {
    store.lastSurpriseDay = day
    if (surprise is Surprise.Milestone) {
        val passed =
            stats?.let { reachedMilestones(it) }.orEmpty().filter {
                when (surprise) {
                    is Surprise.MasteredCount -> it is Surprise.MasteredCount
                    is Surprise.LongInterval -> it is Surprise.LongInterval
                    is Surprise.FirstInStack -> false
                }
            }
        store.seenMilestones = store.seenMilestones + surprise.id + passed.map { it.id }
    }
}
