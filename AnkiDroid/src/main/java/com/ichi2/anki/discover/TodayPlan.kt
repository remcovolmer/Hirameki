// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover

import kotlin.random.Random

/*
 * "Today": a small menu instead of every open stack at once. A long list of open lessons is a
 * choice that discourages (Iyengar & Lepper 2000); a choice between a few options supports the
 * feeling of choosing for yourself (Patall, Cooper & Robinson 2008). The user also picks how
 * much to do today; the app never asks for more than that.
 */

/** How much the user wants to do today, chosen on the Today card. */
enum class SessionLength(
    /** Lessons that make the goal of the day. */
    val lessons: Int,
) {
    /** One lesson; its cards may wait. */
    Short(1),

    /** One lesson and its cards. */
    Normal(1),

    /** Two lessons. */
    Deep(2),
}

/** One choice on the Today card: a lesson and the stack it opens in. */
data class TodayOption(
    val kind: Kind,
    val stack: LessonStack,
    val lesson: LessonSummary,
) {
    enum class Kind {
        /** The next lesson of a learning path. */
        Path,

        /** The next lesson of a book or paper. */
        Book,

        /** The next lesson of some other open stack, picked at random for the day. */
        Surprise,
    }
}

/**
 * Up to three options: the next lesson of the first open path, of the first open book or paper,
 * and of one other open stack picked with [random]. Pass a random seeded with the day, so the
 * pick stays the same through the day. Stacks keep the order of the service.
 */
fun todayOptions(
    stacks: List<LessonStack>,
    random: Random,
): List<TodayOption> {
    val open = stacks.filter { !it.finished && it.nextLesson != null }
    val path = open.firstOrNull { it.kind == StackKind.PATH }
    val book = open.firstOrNull { it.hasSource }
    val rest = open.filter { it.key != path?.key && it.key != book?.key }
    val other = if (rest.isEmpty()) null else rest[random.nextInt(rest.size)]
    return listOfNotNull(
        path?.let { TodayOption(TodayOption.Kind.Path, it, it.nextLesson!!) },
        book?.let { TodayOption(TodayOption.Kind.Book, it, it.nextLesson!!) },
        other?.let { TodayOption(TodayOption.Kind.Surprise, it, it.nextLesson!!) },
    )
}
