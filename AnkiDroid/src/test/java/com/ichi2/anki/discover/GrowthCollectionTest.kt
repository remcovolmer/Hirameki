// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.testutils.JvmTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** Reading growth and archive cards from a real (in-memory) collection. */
@RunWith(AndroidJUnit4::class)
class GrowthCollectionTest : JvmTest() {
    private fun addCard(
        front: String,
        tags: List<String>,
        deck: String = "Brainiac::AI-ML",
        interval: Int? = null,
        dueInDays: Int = 10,
    ): Long {
        val result = col.addDiscoverNote(NoteSpec(deck, "Basic", mapOf("Front" to front, "Back" to "Antwoord op $front"), tags))
        val noteId = assertIs<NoteCreationResult.Created>(result).noteId
        val card = col.getNote(noteId).cards().single()
        if (interval != null) {
            card.type = CardType.Rev
            card.queue = QueueType.Rev
            card.ivl = interval
            card.due = col.sched.today + dueInDays
            col.updateCard(card)
        }
        return card.id
    }

    @Test
    fun `Brainiac cards are read with their interval and tags, other cards are not`() {
        addCard("Tokens", listOf("brainiac", "les::tokens"), interval = 30)
        addCard("Nieuw", listOf("brainiac", "les::tokens"))
        addCard("Los getagd", listOf("les::los-1"), deck = "Default", interval = 3)
        addCard("Ander deck", listOf("frans"), deck = "Frans", interval = 50)

        val input = col.loadGrowthInput()

        assertEquals(3, input.cards.size)
        val tokens = input.cards.single { it.interval == 30 }
        assertEquals(2, tokens.type)
        assertEquals("tokens", lessonSlugOf(tokens.tags))
        val lessons = listOf(LessonSummary(id = 1, slug = "tokens", title = "Tokens", track = "ai"))
        val stats = computeGrowth(input.cards, input.reviews, lessons, System.currentTimeMillis())
        assertEquals(1, stats.mastered)
        assertEquals(1, stats.new)
        assertEquals(1, stats.stack("pad:ai")?.mastered)
    }

    @Test
    fun `the archive card is the most overdue relative to its interval`() {
        addCard("Bijna vergeten", listOf("les::a"), interval = 10, dueInDays = -8)
        addCard("Iets over tijd", listOf("les::b"), interval = 40, dueInDays = -8)
        addCard("Nog niet aan de beurt", listOf("les::c"), interval = 30, dueInDays = 5)
        addCard("Te kort", listOf("les::d"), interval = 3, dueInDays = -30)

        val card = assertNotNull(col.findArchiveCard())

        assertEquals("Bijna vergeten", card.question)
        assertEquals("Antwoord op Bijna vergeten", card.answer)
    }

    @Test
    fun `no archive card when nothing is due`() {
        addCard("Nog niet aan de beurt", listOf("les::c"), interval = 30, dueInDays = 5)

        assertNull(col.findArchiveCard())
    }
}
