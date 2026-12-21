package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import com.mtgtrader.data.WinOddsCalc.Check
import com.mtgtrader.data.WinOddsCalc.Need
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.140's reading and playing of conditions, kickers, one creature attacking again and the effects added after them. Made-up
 * cards, so nothing depends on a card's name: each effect with its condition met (faster than without it) and not met (exactly
 * as fast as a card without the text).
 */
class WinSim140Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")

    /** The chances to have won by each turn, all together: higher is faster. */
    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200)!!.byTurn.sum()

    /** A deck of [text] on a cheap 1/1 (or [type]), with 40 lands and [extra] cards. */
    private fun with(text: String, type: String = "Creature — Goat", cost: String = "{2}", cmc: Int = 2, extra: List<StatsCard> = emptyList()) =
        speed(card("Subject", type, cost, cmc, text, pt = if ("Creature" in type) "1/1" else null, qty = 20), mountains(40), *extra.toTypedArray())

    private fun gate(met: String, unmet: String, plain: String = "", type: String = "Creature — Goat", cost: String = "{2}", cmc: Int = 2, extra: List<StatsCard> = emptyList()) {
        val blank = with(plain, type, cost, cmc, extra)
        assertEquals("Not met does nothing: $unmet", blank, with(unmet, type, cost, cmc, extra))
        val faster = with(met, type, cost, cmc, extra)
        assertTrue("Met helps: $met ($faster against $blank)", faster > blank)
    }

    private fun need(words: String) = WinOddsCalc.needOf(words)

    @Test
    fun conditionsAreRead() {
        assertEquals(Need(Check.CONTROL, 6, "land"), need("you control six or more lands"))
        assertEquals(Need(Check.CONTROL, 1, "artifact"), need("you control an artifact"))
        assertEquals(Need(Check.CONTROL, 1, "elf", other = true), need("you control another Elf"))
        assertEquals(Need(Check.CONTROL, 3, "elf"), need("you control three or more Elves"))
        assertEquals(Need(Check.CONTROL, 2, "artifact&creature"), need("you control two or more artifact creatures"))
        assertEquals(Need(Check.CONTROL, 1, "forest|plains"), need("you control a Forest or a Plains"))
        assertEquals(Need(Check.CONTROL, 1, "creature&decayed", none = true), need("you control no creatures with decayed"))
        assertEquals(Need(Check.POWER, 1, power = 4), need("you control a creature with power 4 or greater"))
        assertEquals(Need(Check.GRAVEYARD_TYPES, 4), need("there are four or more card types among cards in your graveyard"))
        assertEquals(Need(Check.GRAVEYARD, 7), need("there are seven or more cards in your graveyard"))
        assertEquals(Need(Check.GRAVEYARD, 4, "creature"), need("you have four or more creature cards in your graveyard"))
        assertEquals(Need(Check.DRAWN, 2), need("you've drawn more than one card this turn"))
        assertEquals(Need(Check.GAINED, 3), need("you gained 3 or more life this turn"))
        assertEquals(Need(Check.HAND_MOST, 1), need("you have one or fewer cards in hand"))
        // What it can't tell stays as it was: the opponents' side, and kinds the battlefield doesn't know.
        listOf(
            "an opponent controls more lands than you", "you control seven or more lands with different names", "you control a snow permanent",
            "you control the creature with the greatest power", "you do", "able",
        ).forEach { assertNull(it, need(it)) }
    }

    @Test
    fun upkeepCombatAndEndStepConditions() {
        val dragon = "create a 5/5 red Dragon creature token with flying."
        gate("At the beginning of your upkeep, if you control three or more lands, $dragon", "At the beginning of your upkeep, if you control 30 or more lands, $dragon")
        gate("At the beginning of combat on your turn, if you control your commander, $dragon", "At the beginning of combat on your turn, if you control a Gate, $dragon")
        gate("At the beginning of your end step, if you attacked this turn, $dragon", "At the beginning of your end step, if you attacked with 30 or more creatures this turn, $dragon")
        gate("At the beginning of your end step, if you control no Gates, $dragon", "At the beginning of your end step, if you control no lands, $dragon")
        // The more lands it asks for, the later it helps.
        assertTrue(with("At the beginning of your upkeep, if you control two or more lands, $dragon") > with("At the beginning of your upkeep, if you control eight or more lands, $dragon"))
        // At the end of the sentence, and as a second sentence.
        gate("At the beginning of your end step, $dragon".removeSuffix(".") + " if you control a creature.", "At the beginning of your end step, ${dragon.removeSuffix(".")} if you control a Gate.")
    }

    @Test
    fun enteringSpellsAndLordsWithAConditon() {
        gate("When Subject enters, if you control a creature with power 1 or greater, create a 4/4 green Beast creature token.", "When Subject enters, if you control a creature with power 40 or greater, create a 4/4 green Beast creature token.")
        val burn = "Subject deals 15 damage to each opponent."
        gate("If you control two or more lands, $burn", "If you control a Gate, $burn", type = "Sorcery")
        gate("As long as you control three or more lands, creatures you control get +2/+2.", "As long as you control 30 or more lands, creatures you control get +2/+2.")
        gate("This creature gets +5/+5 as long as you control three or more lands.", "This creature gets +5/+5 as long as you control 30 or more lands.")
        // "Instead" replaces: three cards, not two and three.
        val instead = WinOddsCalc.classify(card("Subject", "Sorcery", "{2}", 2, "Draw two cards. If you control an artifact, draw three cards instead."), setOf('R'), emptyList(), emptySet())
        assertEquals(2, instead.drawOnce)
        assertEquals(1, instead.onEnter.parts.single().draw)
    }

    @Test
    fun kickerIsPaid() {
        val burn = "If this spell was kicked, Subject deals 20 damage to each opponent."
        val cheap = with("Kicker {1}\n$burn", "Sorcery")
        val dear = with("Kicker {5}\n$burn", "Sorcery")
        assertTrue("A dearer kicker is slower: $cheap, $dear", cheap > dear)
        assertEquals("Never paid does nothing", with("", "Sorcery"), with("Kicker {25}\n$burn", "Sorcery"))
        assertEquals("Colours the deck hasn't got", with("", "Sorcery"), with("Kicker {U}\n$burn", "Sorcery"))
        // Without its kicker the rest still happens, and a permanent's kicker works on entering.
        assertTrue(with("Kicker {25}\nSubject deals 9 damage to each opponent. $burn", "Sorcery") > with("", "Sorcery"))
        val beast = "When Subject enters, if it was kicked, create a 6/6 green Beast creature token."
        assertTrue(with("Kicker {1}\n$beast") > with("Kicker {25}\n$beast"))
        assertEquals(with(""), with("Kicker {25}\n$beast"))
    }

    @Test
    fun oneCreatureAttacksAgain() {
        val big = listOf(card("Ox", "Creature — Ox", "{2}", 2, pt = "4/4", qty = 10))
        val after = "After this phase, there is an additional combat phase."
        val none = with("", extra = big)
        val one = with("Whenever this creature attacks, untap target creature. $after", extra = big)
        val itself = with("Whenever this creature attacks, untap it. $after", extra = big)
        val all = with("Whenever this creature attacks, untap all creatures you control. $after", extra = big)
        assertTrue("All $all, the best $one, itself $itself, none $none", all > one && all > itself && minOf(one, itself) > none)
        // Delirium (four card types in the graveyard) doesn't happen in a deck of creatures.
        val delirium = "Delirium — Whenever this creature attacks for the first time each turn, if there are four or more card types among cards in your graveyard, untap target creature. $after"
        assertEquals(none, with(delirium, extra = big))
    }

    @Test
    fun optionalPaymentsCostMana() {
        val after = "untap all attacking creatures and after this phase, there is an additional combat phase."
        val free = with("Whenever this creature attacks, $after")
        val paid = with("Whenever this creature attacks, you may pay {5}{R}{R}. If you do, $after")
        val never = with("Whenever this creature attacks, you may pay {5}{U}{U}. If you do, $after")
        assertTrue("$free, $paid, $never", free > paid && paid > never)
        assertEquals(with(""), never)
    }
}
