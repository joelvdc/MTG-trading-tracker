package com.mtgtrader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.ui.MtgColors
import com.mtgtrader.ui.RulesChatContent
import com.mtgtrader.ui.RulesChatsList
import com.mtgtrader.ui.RulesChatState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The rules chat (since 1.125) drawn on the computer, compared with its picture in app/src/test/screenshots: two cards
 * (one on the battlefield, mine; one an ability on the stack, an opponent's), a question and its answer, with the
 * answer's bold first line, a bullet and a card link. A changed word, order or footer shows here.
 *   gradlew recordRoborazziDebug   – (re)draws the reference picture after an intended change
 *   gradlew verifyRoborazziDebug   – fails when the screen looks different from its picture
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class RulesChatScreenshotTest {
    @get:Rule val compose = createComposeRule()

    /** The chat as it stands after one answer: two cards at the table, what was asked, and what the website said. */
    private fun state() = RulesChatState().apply {
        id = "a-chat"
        created = 1_700_000_000_000
        cards = listOf(
            RulesCard("Sol Ring", "0e1a1c2a-6b3f-4c9e-9d3f-3a2b1c4d5e6f", "battlefield", "me"),
            RulesCard("Arcane Signet", "1f2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d", "stack-ability", "opponent"),
        )
        messages = listOf(
            RulesChatEntry("user", "My opponent taps the Signet for mana. Can I respond before it resolves?"),
            RulesChatEntry(
                "assistant",
                "**No.** Mana abilities don't use the stack, so there's nothing to respond to.\n\n" +
                    "The Signet's {T} ability is a mana ability (rule 605.1a): it resolves at once and can't be answered.\n" +
                    "- [[Sol Ring]] works the same way, and its {C}{C} can pay for anything colourless.\n" +
                    "- You can still respond to the spell the mana is spent on.\n\n" +
                    "Rules: 605.1a, 405.6c",
                "deepseek-v4.1-flash",
                3.2,
                96,
            ),
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun rulesChat() {
        val state = state()
        compose.setContent {
            MtgColors(dark = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    RulesChatContent(
                        state = state,
                        askEnabled = true,
                        onBack = {},
                        onHistory = {},
                        onAsk = {},
                        onSituation = {},
                        onCard = { _, _ -> },
                        onRemoveCard = {},
                        onAddCard = {},
                        onOpenCard = {},
                        search = { emptyList() },
                    )
                }
            }
        }
        // A whole screen, so the field and Ask under the messages are in the picture too.
        captureScreenRoboImage("src/test/screenshots/rules_chat.png", roborazziOptions = screenshotOptions)
    }

    /** The kept chats (since 1.126 the account's, shared with the website): the card filter, then three chats. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun keptChats() {
        val day = 86_400_000L
        val start = 1_764_000_000_000L
        val chats = listOf(
            RulesChat("a", start, start + 2 * day, listOf(RulesCard("Sol Ring"), RulesCard("Shatter"))),
            RulesChat("b", start, start + day, listOf(RulesCard("Teval, the Balanced Scale")), full = false),
            RulesChat("c", start, start, listOf(RulesCard("Arcane Signet"), RulesCard("Torpor Orb"), RulesCard("Blood Artist"))),
        )
        compose.setContent {
            MtgColors(dark = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // The window's inside: the window itself with a text field never settles in the computer's renderer.
                    Box(Modifier.padding(24.dp)) { RulesChatsList(chats = chats, error = null, onOpen = {}, onDelete = {}) }
                }
            }
        }
        captureScreenRoboImage("src/test/screenshots/rules_kept_chats.png", roborazziOptions = screenshotOptions)
    }
}
