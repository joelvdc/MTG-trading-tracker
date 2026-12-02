package com.mtgtrader

import com.mtgtrader.data.CardInfo
import com.mtgtrader.data.CardRef
import com.mtgtrader.data.Deck
import com.mtgtrader.data.DeckCard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 1.125: "Upgrades from my cards" takes the AI's swaps into a deck as one change, so one undo puts the deck back. The
 * tests here use the app's own container (and so a real database): one copy of a cut card goes, a line with more copies
 * only goes down by one, the card that comes in lands in its auto category (by card type here, with the website's auto
 * categories switched off), and a commander is never cut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DeckSwapTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var c: AppContainer

    private fun ref(id: String, name: String) = CardRef(id, name, "cmr", "Commander Legends", "1", "rare", null, 1, 1.0, null, true, false)

    @Before
    fun setUp() {
        context.getSharedPreferences("settings", 0).edit().clear().commit()
        context.deleteDatabase("mtgtrader.db")
        c = AppContainer(context)
        // New cards go by card type, so nothing is asked of the website.
        c.settings.setDeckAutoCategories(false)
        runBlocking {
            // The details of the cards that come in, as if Scryfall had given them before.
            c.db.cardInfoDao().putAll(
                listOf(
                    CardInfo("signet", null, "", "", "Artifact", 2.0, 1),
                    CardInfo("clamp", null, "", "", "Artifact", 1.0, 1),
                ),
            )
        }
    }

    /** A local deck of [lines] (a negative id: made in the app), with the commanders the deck keeps. */
    private suspend fun deck(id: Long, vararg lines: DeckCard): Long {
        val commanders = lines.filter { it.commander }.map { it.card.name }.distinct().joinToString(" & ")
        c.db.deckDao().upsert(Deck(id, "Brew", "", commanders, null, null, "G", lines.filter { !it.maybeboard }.sumOf { it.quantity }))
        c.db.deckDao().insertCards(lines.map { it.copy(deckId = id) })
        return id
    }

    private fun line(card: CardRef, quantity: Int = 1, category: String = "Deck", commander: Boolean = false) =
        DeckCard(
            deckId = 0,
            card = card,
            quantity = quantity,
            category = category,
            types = "Artifact",
            cmc = 1.0,
            commander = commander,
            foil = false,
            lineUid = "l-${card.scryfallId}",
        )

    private suspend fun lines(id: Long) = c.db.deckDao().allLines(id).map { it.card.name to it.quantity }.sortedBy { it.first }

    @Test
    fun oneCopyGoesAndTheAddedCardComesInItsCategory() = runBlocking {
        val id = deck(-9, line(ref("sol", "Sol Ring")), line(ref("cultivate", "Cultivate"), quantity = 2, category = "Ramp"))
        c.deckEditor.swap(
            id,
            listOf("Sol Ring" to ref("signet", "Arcane Signet"), "Cultivate" to ref("clamp", "Skullclamp")),
        )
        val now = c.db.deckDao().allLines(id)
        // A line with two copies only goes down by one; a line with one goes altogether.
        assertEquals(1, now.first { it.card.name == "Cultivate" }.quantity)
        assertTrue(now.none { it.card.name == "Sol Ring" })
        // The cards that came in are lines of one copy, in their auto category (by card type: Artifact).
        listOf("Arcane Signet", "Skullclamp").forEach { name ->
            val added = now.first { it.card.name == name }
            assertEquals(1, added.quantity)
            assertEquals("Artifact", added.category)
            assertTrue(!added.commander && !added.maybeboard)
        }
        // The deck's own count follows its lines.
        assertEquals(3, c.db.deckDao().get(id)!!.cardCount)
    }

    @Test
    fun oneUndoPutsTheWholeDeckBack() = runBlocking {
        val id = deck(-9, line(ref("sol", "Sol Ring")), line(ref("cultivate", "Cultivate"), quantity = 2, category = "Ramp"))
        val was = lines(id)
        val undo = c.deckEditor.swap(
            id,
            listOf("Sol Ring" to ref("signet", "Arcane Signet"), "Cultivate" to ref("clamp", "Skullclamp")),
        )
        undo()
        assertEquals(was, lines(id))
        assertEquals(3, c.db.deckDao().get(id)!!.cardCount)
    }

    @Test
    fun aCommanderIsNeverCut() = runBlocking {
        val id = deck(-9, line(ref("sol", "Sol Ring"), commander = true), line(ref("cultivate", "Cultivate")))
        // The only Sol Ring is the commander, so that swap has nothing to cut and is left out whole.
        c.deckEditor.swap(id, listOf("Sol Ring" to ref("signet", "Arcane Signet")))
        assertEquals(listOf("Cultivate" to 1, "Sol Ring" to 1), lines(id))
        assertTrue(c.db.deckDao().allLines(id).first { it.card.name == "Sol Ring" }.commander)
    }

    @Test
    fun aCardTheDeckDoesNotHaveIsLeftOut() = runBlocking {
        val id = deck(-9, line(ref("cultivate", "Cultivate")))
        c.deckEditor.swap(id, listOf("Rhystic Study" to ref("signet", "Arcane Signet"), "cultivate" to ref("clamp", "Skullclamp")))
        // Only the swap whose cut card the deck has shows: the names are compared ignoring case.
        assertEquals(listOf("Skullclamp" to 1), lines(id))
    }

    @Test
    fun addingACardTheDeckAlreadyHasRaisesItsCopies() = runBlocking {
        val id = deck(-9, line(ref("sol", "Sol Ring")), line(ref("signet", "Arcane Signet"), quantity = 1, category = "Ramp"))
        c.deckEditor.swap(id, listOf("Sol Ring" to ref("signet", "Arcane Signet")))
        val lines = c.db.deckDao().allLines(id)
        // Next to the same printing and finish, as addCard places a card.
        assertEquals(listOf("Arcane Signet"), lines.map { it.card.name })
        assertEquals(2, lines.single().quantity)
        assertEquals("Ramp", lines.single().category)
    }
}
