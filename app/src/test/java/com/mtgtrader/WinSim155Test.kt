package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.155: an effect behind a condition the game can't check never happens, and more conditions it can check. Made-up cards,
 * each condition met and not met.
 */
class WinSim155Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun goats(n: Int = 15, pt: String = "1/1", text: String = "") = card("Billy", "Creature — Goat", "{1}", 1, text, pt, n)
    private fun giants(qty: Int = 15) = card("Colossus", "Creature — Giant", "{6}", 6, "", "7/7", qty)
    private fun aura(text: String, qty: Int = 10) = card("Banner", "Enchantment", "{1}", 1, text, qty = qty)
    private fun gadgets(text: String = "", qty: Int = 15) = card("Widget", "Artifact", "{1}", 1, text, qty = qty)
    private fun spells(text: String, qty: Int = 15) = card("Trick", "Sorcery", "{1}", 1, text, qty = qty)

    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "B", emptyList(), games = 200)!!.byTurn.sum()
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    private val drain = "each opponent loses 3 life."

    /** The effect at each end step, behind [condition]: it helps the deck with [met] and does nothing in the one with [not]. */
    private fun counts(condition: String, met: Array<StatsCard>, not: Array<StatsCard>? = null) {
        assertNotNull(condition, WinOddsCalc.needOf(condition))
        val line = "At the beginning of your end step, if $condition, $drain"
        faster(speed(aura(""), swamps(), *met), speed(aura(line), swamps(), *met))
        if (not != null) assertEquals(condition, speed(aura(""), swamps(), *not), speed(aura(line), swamps(), *not))
    }

    // The rule.

    private fun left(text: String) = WinOddsCalc.settled(aura(text), text)

    @Test
    fun anUnknownConditionIsNeverMet() {
        val odd = "the moon is made of cheese"
        assertNull(WinOddsCalc.needOf(odd))
        for (line in listOf(
            "At the beginning of your upkeep, if $odd, $drain", "Whenever a creature you control attacks, if $odd, draw two cards.", "{T}: Draw a card. Activate only if $odd.",
            "As long as $odd, creatures you control get +5/+5.", "Creatures you control get +5/+5 as long as $odd.", "If $odd, $drain", "When this enchantment enters, draw three cards if $odd.",
        )) {
            assertEquals(line, "", left(line))
            assertEquals(line, speed(aura(""), swamps(), goats()), speed(aura(line), swamps(), goats()))
        }
    }

    @Test
    fun whatIsNotBehindItStays() {
        val odd = "the moon is made of cheese"
        assertEquals("When this enchantment enters, draw a card.", left("When this enchantment enters, draw a card. If $odd, draw two cards instead."))
        assertEquals("When this enchantment enters, draw a card.", left("When this enchantment enters, if you do, draw a card.").replace("if you do, ", ""))
        assertEquals("Draw a card.", left("If $odd, draw five cards. Otherwise, draw a card."))
        assertEquals("Draw a card.\nDraw two cards.", left("Draw a card.\nAs long as $odd, you win.\nDraw two cards."))
        // What is paid for it goes with it (Springheart Nantuko).
        assertEquals("Whenever a land you control enters, create a Food token.",
            left("Whenever a land you control enters, you may pay {1}{G} if $odd. If you do, draw two cards. If you didn't draw cards this way, create a Food token."))
        // Known conditions, choices and what only costs us something are left alone.
        for (line in listOf(
            "At the beginning of your end step, if you control three or more creatures, draw a card.", "Whenever this creature attacks, you may pay {1}. If you do, draw a card.",
            "At the beginning of your upkeep, if $odd, you lose 2 life.", "Creatures you control gain \"If $odd, draw a card.\"",
        )) assertEquals(line, left(line))
    }

    /** A condition with a reader of its own is known too (Baba Lysaga, Mechanized Production, The Reality Chip, Great Train Heist). */
    @Test
    fun aConditionWithItsOwnReaderStays() {
        for (line in listOf(
            "{T}, Sacrifice up to three permanents: If there were three or more card types among the sacrificed permanents, each opponent loses 3 life, you gain 3 life, and you draw three cards.",
            "At the beginning of your upkeep, create a token that's a copy of enchanted artifact. Then if you control eight or more artifacts with the same name as one another, you win the game.",
            "As long as this Equipment is attached to a creature, you may cast creature spells from the top of your library.",
            "As long as Banner is attached to a creature, you may play lands and cast spells from the top of your library.",
            "+ {2}{R} — Untap all creatures you control. If it's your combat phase, there is an additional combat phase after this phase.",
        )) assertEquals(line, left(line))
    }

    // Conditions it can check.

    @Test
    fun permanents() {
        counts("you control four or more untapped lands", arrayOf(goats(5)))
        counts("creatures you control have total toughness 10 or greater", arrayOf(goats(30, "1/4")), arrayOf(gadgets()))
        counts("you control three or more creatures with different powers", arrayOf(goats(10), giants(8), card("Brute", "Creature — Beast", "{2}", 2, "", "4/4", 10)), arrayOf(gadgets()))
        counts("you control the creature with the greatest power or tied for the greatest power", arrayOf(goats(15, "4/1")), arrayOf(gadgets()))
        counts("you have a full party", arrayOf(card("Hero", "Creature — Cleric Rogue Warrior Wizard", "{1}", 1, "", "1/1", 25)), arrayOf(goats()))
        counts("you control two or more Wolves and/or Werewolves", arrayOf(card("Fang", "Creature — Wolf", "{1}", 1, "", "1/1", 25)), arrayOf(goats()))
    }

    @Test
    fun thisTurn() {
        counts("an artifact entered the battlefield under your control this turn", arrayOf(goats(5), gadgets("When this artifact enters, draw a card.", 25)), arrayOf(goats()))
        counts("you've cast a noncreature spell this turn", arrayOf(goats(5), gadgets("When this artifact enters, draw a card.", 25)))
        counts("you descended this turn", arrayOf(goats(30, text = "When this creature enters, mill three cards.")))
        counts("you've cast a spell with mana value 2 or greater this turn", arrayOf(card("Brute", "Creature — Beast", "{2}", 2, "", "2/2", 30)), arrayOf(goats()))
        counts("you gained or lost life this turn", arrayOf(goats(30, text = "When this creature enters, you gain 1 life.")), arrayOf(goats()))
        counts("you discarded a card this turn", arrayOf(spells("Draw two cards, then discard a card.", 30)))
    }

    @Test
    fun wins() {
        for ((words, deck) in listOf(
            "you control three or more creatures" to goats(30), "creatures you control have total toughness 12 or greater" to goats(30, "1/4"),
        )) {
            val line = "At the beginning of your upkeep, if $words, you win the game."
            faster(speed(aura(""), swamps(), deck), speed(aura(line), swamps(), deck))
            assertEquals(words, speed(aura(""), swamps(), gadgets()), speed(aura(line), swamps(), gadgets()))
        }
    }

    /** The cards themselves: Revel in Riches, Triskaidekaphile, Knuckles the Echidna, Liliana's Contract. */
    @Test
    fun realWins() {
        val upkeep = "At the beginning of your upkeep, if"
        val treasures = spells("Create five Treasure tokens.", 25)
        for (words in listOf("you control ten or more Treasures", "you control thirty or more artifacts"))
            faster(speed(aura(""), swamps(), treasures), speed(aura("$upkeep $words, you win the game."), swamps(), treasures))
        val demons = (1..12).map { card("Fiend $it", "Creature — Demon", "{1}", 1, "", "1/1", 2) }.toTypedArray()
        val contract = "$upkeep you control four or more Demons with different names, you win the game."
        faster(speed(aura(""), swamps(), *demons), speed(aura(contract), swamps(), *demons))
        val same = card("Fiend", "Creature — Demon", "{1}", 1, "", "1/1", 24)
        assertEquals(speed(aura(""), swamps(), same), speed(aura(contract), swamps(), same))
        val cards = spells("Draw two cards.", 30)
        val thirteen = "You have no maximum hand size.\n$upkeep you have exactly thirteen cards in your hand, you win the game."
        faster(speed(aura("You have no maximum hand size."), swamps(), cards), speed(aura(thirteen), swamps(), cards))
    }

    @Test
    fun onlyTheSecondTimeOrWhenKicked() {
        val each = "Whenever a creature you control enters, you gain 1 life. If this is the second time this ability has resolved this turn, $drain"
        faster(speed(aura(""), swamps(), goats(30)), speed(aura(each), swamps(), goats(30)))
        faster(speed(aura(each), swamps(), goats(30)), speed(aura(each.replace("If this is the second time this ability has resolved this turn, each", "Each")), swamps(), goats(30)))
        val plain = card("Brute", "Creature — Beast", "{1}", 1, "Kicker {9}\nThis creature enters with nothing.", "1/1", 25)
        val kicked = plain.copy(oracleText = "Kicker {9}\nIf this creature was kicked, it enters with five +1/+1 counters on it.")
        val always = plain.copy(oracleText = "Kicker {9}\nThis creature enters with five +1/+1 counters on it.")
        faster(speed(kicked, swamps()), speed(always, swamps()))
    }
}
