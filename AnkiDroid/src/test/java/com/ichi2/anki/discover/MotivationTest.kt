// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertIs

/** The Today menu, growth from the collection and the rules for surprises; no Android needed. */
class MotivationTest {
    private val bookRef = LessonStackRef("bron:3", "Atomic Habits", StackKind.BOOK)
    private val pathRef = LessonStackRef("pad:ai", "AI-pad", StackKind.PATH)
    private val looseRef = LessonStackRef("los", "Losse lessen", StackKind.LOOSE)
    private val verzRef = LessonStackRef("pad:verz", "Verzekeringspad", StackKind.PATH)

    private fun lesson(
        id: Long,
        stack: LessonStackRef,
        done: Boolean = false,
        slug: String = "les-$id",
    ) = LessonSummary(
        id = id,
        slug = slug,
        title = "Les $id",
        status = if (done) LessonStatus.READ else LessonStatus.NEW,
        stack = stack,
        sourceId = if (stack.kind == StackKind.BOOK) 3 else null,
    )

    private val lessons =
        listOf(
            lesson(101, bookRef, done = true),
            lesson(102, bookRef),
            lesson(201, pathRef),
            lesson(202, pathRef),
            lesson(301, looseRef),
            lesson(401, verzRef),
        )

    // ---- today ----

    @Test
    fun `today offers the next path lesson, the next book lesson and one other stack`() {
        val options = todayOptions(groupIntoStacks(lessons), Random(1))

        assertEquals(listOf(TodayOption.Kind.Path, TodayOption.Kind.Book, TodayOption.Kind.Surprise), options.map { it.kind })
        assertEquals(201L, options[0].lesson.id)
        assertEquals("the first lesson that is not done", 102L, options[1].lesson.id)
        assertTrue(options[2].stack.key in setOf("los", "pad:verz"))
    }

    @Test
    fun `the surprise pick is the same for the same seed`() {
        val stacks = groupIntoStacks(lessons)

        val picks = (1..5).map { todayOptions(stacks, Random("2026-12-12".hashCode())).last().stack.key }

        assertEquals(1, picks.distinct().size)
    }

    @Test
    fun `today leaves out what is not there`() {
        val onlyPath = groupIntoStacks(listOf(lesson(201, pathRef), lesson(202, pathRef)))

        val options = todayOptions(onlyPath, Random(1))

        assertEquals(listOf(TodayOption.Kind.Path), options.map { it.kind })
        assertTrue(todayOptions(groupIntoStacks(listOf(lesson(101, bookRef, done = true))), Random(1)).isEmpty())
    }

    // ---- growth ----

    private val day = 86_400_000L
    private val now = 1_000 * day

    private fun card(
        id: Long,
        slug: String?,
        type: Int,
        interval: Int,
        suspended: Boolean = false,
    ) = GrowthCard(id, type, interval, listOfNotNull("brainiac", slug?.let { "les::$it" }), suspended)

    @Test
    fun `growth counts mastered, learning and new per stack`() {
        val cards =
            listOf(
                card(1, "les-102", type = 2, interval = 30),
                card(2, "les-102", type = 2, interval = 5),
                card(3, "les-201", type = 0, interval = 0),
                card(4, "les-201", type = 2, interval = 21),
                card(5, null, type = 2, interval = 100),
                card(6, "les-201", type = 2, interval = 400, suspended = true),
            )

        val stats = computeGrowth(cards, emptyList(), lessons, now)

        assertEquals(3, stats.mastered)
        assertEquals(1, stats.learning)
        assertEquals(1, stats.new)
        assertEquals("suspended cards are left out", 100, stats.longestInterval)
        val book = stats.stack("bron:3")!!
        assertEquals(1, book.mastered)
        assertEquals(1, book.learning)
        assertEquals("Atomic Habits", book.title)
        assertEquals(1, stats.stack("pad:ai")!!.new)
        assertEquals(1, stats.stack(EARLIER_STACK_KEY)!!.mastered)
    }

    @Test
    fun `the weekly line follows the review history and ends with now`() {
        val cards = listOf(card(1, "les-102", 2, 40), card(2, "les-201", 2, 25))
        val reviews =
            listOf(
                // card 1 mastered five weeks ago, card 2 only one day ago
                GrowthReview(1, now - 35 * day, 30),
                GrowthReview(1, now - 2 * day, 40),
                GrowthReview(2, now - 50 * day, 3),
                GrowthReview(2, now - 1 * day, 25),
            )

        val stats = computeGrowth(cards, reviews, lessons, now)

        assertEquals(GROWTH_WEEKS, stats.weekly.size)
        assertEquals(2, stats.weekly.last())
        assertEquals("a week ago only card 1", 1, stats.weekly[stats.weekly.size - 2])
        assertEquals("six weeks ago none", 0, stats.weekly[stats.weekly.size - 7])
        assertEquals(1, stats.lastFourWeeks)
    }

    @Test
    fun `lesson tags are read case-insensitively`() {
        assertEquals("les-102", lessonSlugOf(listOf("brainiac", "LES::Les-102")))
        assertNull(lessonSlugOf(listOf("brainiac")))
    }

    // ---- surprises ----

    private val alwaysYes =
        object : Random() {
            override fun nextBits(bitCount: Int) = 0
        }
    private val alwaysNo =
        object : Random() {
            // all bits set: nextDouble() just below 1
            override fun nextBits(bitCount: Int) = (1 shl bitCount) - 1
        }

    private fun stats(
        mastered: Int,
        longest: Int = 30,
        stacks: List<StackGrowth> = emptyList(),
    ) = GrowthStats(mastered, 0, 0, listOf(mastered), stacks, longest)

    @Test
    fun `a surprise comes at most once a day and only when the dice say so`() {
        val store = InMemoryMotivationStore()

        assertTrue(surpriseDue(alwaysYes, "2026-12-12", store))
        assertFalse(surpriseDue(alwaysNo, "2026-12-12", store))

        store.lastSurpriseDay = "2026-12-12"
        assertFalse(surpriseDue(alwaysYes, "2026-12-12", store))
        assertTrue(surpriseDue(alwaysYes, "2026-12-13", store))
    }

    @Test
    fun `the highest new milestone comes first and passes the lower ones`() {
        val store = InMemoryMotivationStore()
        val now = stats(mastered = 120, longest = 200)

        val first = pickSurprise(store, now, archiveCard = null)
        assertEquals(Surprise.MasteredCount(100), first)
        recordSurprise(store, "2026-12-12", first!!, now)

        assertTrue("10 and 50 are passed, never shown later", "mastered:50" in store.seenMilestones)
        assertEquals(Surprise.LongInterval(180), pickSurprise(store, now, archiveCard = null))
    }

    @Test
    fun `the first mastered card of a stack is a milestone`() {
        val store = InMemoryMotivationStore()
        store.seenMilestones = setOf("mastered:1", "mastered:10")
        val now = stats(10, stacks = listOf(StackGrowth("bron:3", "Atomic Habits", StackKind.BOOK, 1, 0, 0)))

        assertEquals(Surprise.FirstInStack("bron:3", "Atomic Habits"), pickSurprise(store, now, archiveCard = null))
    }

    @Test
    fun `without a new milestone an archive card is the surprise`() {
        val store = InMemoryMotivationStore()
        store.seenMilestones = reachedMilestones(stats(12)).map { it.id }.toSet()
        val card = ArchiveCard(1, "Vraag", "Antwoord")

        assertIs<Surprise.FromArchive>(pickSurprise(store, stats(12), card))
        assertNull(pickSurprise(store, stats(12), archiveCard = null))
    }

    @Test
    fun `lessons done count per day`() {
        val store = InMemoryMotivationStore()
        store.lessonsDay = "2026-12-11"
        store.lessonsDone = 3

        assertEquals(3, store.lessonsDoneOn("2026-12-11"))
        assertEquals(0, store.lessonsDoneOn("2026-12-12"))
    }
}
