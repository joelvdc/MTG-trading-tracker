package com.mtgtrader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.mtgtrader.data.*
import com.mtgtrader.ui.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 1.157: progress is in view wherever the page is scrolled: above the lists, and in the button that was pressed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h640dp-xhdpi")
class Release1157Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MtgApp>()

    /** Sets a private state flow of the app's, as the real job would. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> set(owner: Any, field: String, value: T) {
        val f = owner.javaClass.getDeclaredField(field).apply { isAccessible = true }
        (f.get(owner) as MutableStateFlow<T>).value = value
    }

    private fun show(content: @Composable (NavController) -> Unit) = compose.setContent {
        MtgColors(dark = false) { Surface(Modifier.fillMaxSize()) { content(rememberNavController()) } }
    }

    /** Retired decks, so opening the page starts no rating of its own. */
    private fun decks(n: Int) = runBlocking {
        repeat(n) { app.container.db.deckDao().upsert(deck(it + 1L)) }
    }

    private fun deck(id: Long) = Deck(id, "Deck %02d".format(id), "me", "Commander $id", null, null, "G", 1, retired = true)

    private fun card(deckId: Long, n: Int) = DeckCard(
        deckId = deckId, card = CardRef("card-$n", "Card %02d".format(n), "cmm", "Commander Masters", "$n", "rare", null, null, 1.0, null, true, false),
        quantity = 1, category = "Ramp", types = "Artifact", cmc = 1.0, commander = false, foil = false,
    )

    private fun waitForText(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private val list get() = compose.onAllNodes(hasScrollToIndexAction()).onFirst()

    @Test fun decksProgressShowsAtTheTopAndScrolledDown() {
        decks(30)
        show { DecksScreen(it) }
        waitForText("Deck 01")
        // At the very top too: the list used to keep its first row in place, with the card hidden above it.
        set(app.container.decks, "_job", DeckJob(null, "Checking your decks", canStop = true))
        compose.onNodeWithText("Checking your decks").assertIsDisplayed()
        set<DeckJob?>(app.container.decks, "_job", null)
        compose.onNodeWithText("Checking your decks").assertDoesNotExist()
        list.performScrollToIndex(25)
        set(app.container.decks, "_job", DeckJob(null, "Checking your decks", canStop = true))
        compose.onNodeWithText("Checking your decks").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertIsDisplayed()
        compose.onNodeWithText("Deck 01").assertDoesNotExist()
    }

    @Test fun deckPageProgressShowsScrolledDown() {
        decks(1)
        runBlocking { app.container.db.deckDao().insertCards((1..60).map { card(1, it) }) }
        show { DeckScreen(it, 1) }
        waitForText("Commander 1")
        list.performTouchInput { repeat(6) { swipeUp() } }
        set(app.container.decks, "_job", DeckJob(1, "Rating the deck"))
        compose.onNodeWithText("Rating the deck").assertIsDisplayed()
        // Another deck's job stays off this page.
        set(app.container.decks, "_job", DeckJob(2, "Rating the deck"))
        compose.onNodeWithText("Rating the deck").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h320dp-xhdpi") fun backupProgressShowsScrolledDown() {
        show { BackupsScreen(it) }
        waitForText("Back up now")
        list.performTouchInput { repeat(4) { swipeUp() } }
        compose.onNodeWithText("Back up now").assertIsNotDisplayed()
        set(app.container.backups, "_working", "Restoring")
        compose.onNodeWithText("Restoring").assertIsDisplayed()
        set<String?>(app.container.backups, "_working", null)
    }

    @Test @Config(qualifiers = "w411dp-h420dp-xhdpi") fun primerButtonAndErrorShowWithoutScrolling() {
        val state = AiPrimerState(hasMine = true)
        compose.setContent { MtgColors(dark = false) { AiPrimerDialogFrame(state, AiModelPickerState("primer"), {}, {}, {}) } }
        state.working = true
        compose.onNodeWithText("Writing…").assertIsDisplayed()
        compose.onNodeWithText("Write").assertDoesNotExist()
        state.working = false
        // Scrolled to the last choice, the error still shows.
        compose.onNodeWithText("Start from my primer").performScrollTo()
        state.error = "The AI took too long."
        compose.onNodeWithText("The AI took too long.").assertIsDisplayed()
        compose.onNodeWithText("Write").assertIsDisplayed()
    }

    @Test fun upgradesProgressIsInTheButtonPressed() {
        val state = UpgradesState().apply {
            answer = UpgradesAnswer(
                swaps = List(8) { i ->
                    UpgradeSwap(
                        cut = UpgradeSwap.Cut("Cut $i", "c$i", emptyList()),
                        add = UpgradeSwap.Add("Add $i", card(1, i).card, "Binder", 1, emptyList()),
                        reason = "Better.",
                    )
                },
                model = "m", left = 1, seconds = 1.0,
            )
            tickedSwaps = setOf(0)
        }
        show {
            UpgradesContent(state, listOf(UpgradeBinder("b", "Binder")), null, emptyMap(), "Apply ticked", {}, {}, {}, {}, {}, {}, {}, {})
        }
        state.working = true
        compose.onNodeWithText("Thinking…").assertIsDisplayed()
        state.working = false
        compose.onNodeWithText("Apply ticked").performScrollTo()
        state.applying = true
        state.working = true
        compose.onNodeWithText("Applying…").assertIsDisplayed()
        compose.onNodeWithText("Thinking…").assertDoesNotExist()
        state.working = false
        state.error = "That didn't work."
        assertEquals(1, compose.onAllNodesWithText("That didn't work.").fetchSemanticsNodes().size)
        compose.onNodeWithText("That didn't work.").performScrollTo().assertIsDisplayed()
    }
}
