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
import com.mtgtrader.data.AiService
import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.ui.AiModelPickerState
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
 * The rules chat (since 1.125) drawn on the computer, compared with its pictures in app/src/test/screenshots: two cards
 * (one on the battlefield, mine; one an ability on the stack, an opponent's), a question and its answer, with the
 * answer's bold first line, a bullet and a card link; the model above the field; and, since 1.127, the chat while an
 * answer is being written. Since 1.137 the cards and the AI choices fold to one line each once the chat has messages
 * (rules_chat.png, rules_chat_streaming.png), and rules_chat_cards_open.png keeps the same chat unfolded on record.
 * A changed word, order or footer shows here.
 *   gradlew recordRoborazziDebug   – (re)draws the reference pictures after an intended change
 *   gradlew verifyRoborazziDebug   – fails when the screens look different from their pictures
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

    /** The service and the model above the field (since the picker): one service, so only the model's line shows. */
    private fun picker() = AiModelPickerState("rules").apply {
        services = listOf(AiService("mistral", "Mistral"))
        service = services.first()
        models = listOf("mistral-large-4", "deepseek-v4-1-flash-1017")
        model = "mistral-large-4"
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun rulesChat() {
        val state = state()
        val picker = picker()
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
                        picker = picker,
                    )
                }
            }
        }
        // A whole screen, so the field and Ask under the messages are in the picture too.
        captureScreenRoboImage("src/test/screenshots/rules_chat.png", roborazziOptions = screenshotOptions)
    }

    /**
     * The same chat as [rulesChat] with the cards and the AI choices unfolded (since 1.137 they fold to one line each
     * once the chat has messages; this picture keeps the unfolded look on record).
     */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun rulesChatCardsOpen() {
        val state = state()
        val picker = picker()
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
                        picker = picker,
                        cardsOpenStart = true,
                        pickerOpenStart = true,
                    )
                }
            }
        }
        captureScreenRoboImage("src/test/screenshots/rules_chat_cards_open.png", roborazziOptions = screenshotOptions)
    }

    /**
     * The chat while the website writes an answer (since 1.127): the answer so far and the line saying it is writing, with
     * the seconds counted from a fixed time, so the picture shows a fixed "12 s" whenever it is drawn.
     */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun rulesChatStreaming() {
        val askedAt = 1_764_000_000_000L
        val state = RulesChatState().apply {
            id = "a-chat"
            created = askedAt
            cards = listOf(RulesCard("Sol Ring", "0e1a1c2a-6b3f-4c9e-9d3f-3a2b1c4d5e6f", "battlefield", "me"))
            messages = listOf(RulesChatEntry("user", "Does each Shard copy trigger on its own?", cards = cards))
            working = true
            stage = "writing"
            streamed = "**Yes.** Each Shard copy gets its own melee trigger"
            startedAt = askedAt
        }
        val picker = picker()
        // The website is still writing, so the clock must not run the line on (and the spinner keeps turning).
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MtgColors(dark = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    RulesChatContent(
                        state = state,
                        askEnabled = false,
                        onBack = {},
                        onHistory = {},
                        onAsk = {},
                        onSituation = {},
                        onCard = { _, _ -> },
                        onRemoveCard = {},
                        onAddCard = {},
                        onOpenCard = {},
                        search = { emptyList() },
                        picker = picker,
                        now = { askedAt + 12_000 },
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        captureScreenRoboImage("src/test/screenshots/rules_chat_streaming.png", roborazziOptions = screenshotOptions)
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
