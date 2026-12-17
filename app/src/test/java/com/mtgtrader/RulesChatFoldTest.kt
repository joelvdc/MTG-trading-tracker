package com.mtgtrader

import com.mtgtrader.data.AiService
import com.mtgtrader.data.RulesCard
import com.mtgtrader.ui.AiModelPickerState
import com.mtgtrader.ui.aiModelPickerLine
import com.mtgtrader.ui.rulesCardsSummary
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.137: the one-line summaries the rules chat folds to — the cards' line ("1 card: …", "3 cards: …") and the AI
 * picker's line ("Mistral · mistral-5-flash · High", without the service when there is only one).
 */
class RulesChatFoldTest {
    @Test
    fun oneCardLine() {
        assertEquals("1 card: Sol Ring", rulesCardsSummary(listOf(RulesCard("Sol Ring"))))
    }

    @Test
    fun threeCardsLine() {
        val cards = listOf(
            RulesCard("Hidetsugu and Kairi, Wake the Dead"),
            RulesCard("Twilight Diviner"),
            RulesCard("Sol Ring"),
        )
        assertEquals("3 cards: Hidetsugu and Kairi, Wake the Dead, Twilight Diviner, Sol Ring", rulesCardsSummary(cards))
    }

    @Test
    fun pickerLineWithOneService() {
        val picker = AiModelPickerState("rules").apply {
            services = listOf(AiService("mistral", "Mistral"))
            service = services.first()
            models = listOf("mistral-5-flash")
            model = "mistral-5-flash"
            effort = "high"
        }
        // One service needs no name; the line is the model and the thinking level.
        assertEquals("mistral-5-flash · High", aiModelPickerLine(picker))
    }

    @Test
    fun pickerLineWithSeveralServices() {
        val picker = AiModelPickerState("rules").apply {
            services = listOf(AiService("mistral", "Mistral"), AiService("opencode", "OpenCode"))
            service = services.first()
            models = listOf("mistral-5-flash")
            model = "mistral-5-flash"
            effort = "medium"
        }
        assertEquals("Mistral · mistral-5-flash · Medium", aiModelPickerLine(picker))
    }
}
