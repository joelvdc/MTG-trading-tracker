package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import com.mtgtrader.data.WinOddsCalc.Tally
import com.mtgtrader.data.WinOddsCalc.To
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.142's "how much and which": amounts that count, "choose one" on triggers and abilities, searches without a combo, copies,
 * pumps, haste, and other ways to cast. Made-up cards: each effect where it applies (faster than without it) and where it
 * doesn't (exactly as fast as a card without the text).
 */
class WinSim142Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")
    private fun rats(n: Int) = card("Ratcatcher", "Creature — Human", "{1}", 1, "When this creature enters, create two 1/1 black Rat creature tokens.", "1/1", n)
    private fun brutes(n: Int) = card("Brute", "Creature — Ogre", "{4}", 4, "", "6/6", n)

    /** The chances to have won by each turn, all together: higher is faster. */
    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200, keep = WinOddsCalc.KEEP_ALL)!!.byTurn.sum()

    private fun with(text: String, type: String, cost: String, cmc: Int, pt: String, extra: List<StatsCard>) =
        speed(card("Subject", type, cost, cmc, text, pt = if ("Creature" in type) pt else null, qty = 15), mountains(40), *extra.toTypedArray())

    private fun gate(
        applies: String, doesnt: String, extra: List<StatsCard> = listOf(rats(15)), plain: String = "",
        type: String = "Creature — Goat", cost: String = "{2}", cmc: Int = 2, pt: String = "1/1",
    ) {
        val blank = with(plain, type, cost, cmc, pt, extra)
        assertEquals("Doesn't apply: $doesnt", blank, with(doesnt, type, cost, cmc, pt, extra))
        val faster = with(applies, type, cost, cmc, pt, extra)
        assertTrue("Applies: $applies ($faster against $blank)", faster > blank)
    }

    private fun read(text: String, type: String = "Creature — Goat") =
        WinOddsCalc.classify(card("Subject", type, "{2}", 2, text, pt = "1/1"), setOf('R'), emptyList(), emptySet())

    @Test
    fun creaturesThatGrow() {
        gate("This creature gets +2/+2 for each Rat you control.", "This creature gets +2/+2 for each Elf you control.")
        // Without any it's a 0/0, which doesn't even stay.
        val (creatures, elves) = listOf("creatures", "Elves").map { with("This creature's power and toughness are each equal to the number of $it you control.", "Creature — Goat", "{2}", 2, "0/1", listOf(rats(15))) }
        assertTrue("$creatures against $elves", creatures > elves)
        assertEquals(Tally.GEAR, read("Other creatures you control get +1/+0 for each Aura and Equipment attached to this creature.").lords.single().per?.tally)
        // Nothing attached: nothing for the others.
        assertEquals(with("", "Creature — Goat", "{2}", 2, "1/1", listOf(rats(15))),
            with("Other creatures you control get +1/+0 for each Aura and Equipment attached to this creature.", "Creature — Goat", "{2}", 2, "1/1", listOf(rats(15))))
    }

    @Test
    fun amountsThatCount() {
        gate("At the beginning of your upkeep, create X 1/1 red Goblin creature tokens, where X is the number of Rats you control.",
            "At the beginning of your upkeep, create X 1/1 red Goblin creature tokens, where X is the number of Elves you control.")
        gate("This spell costs {1} less to cast for each creature you control.", "This spell costs {1} less to cast for each Elf you control.", cost = "{6}", cmc = 6, pt = "6/6")
        // Counted tokens attack too.
        val attacks = read("Whenever you attack, for each opponent, create a 1/1 red Goblin creature token that's tapped and attacking that player.")
        assertEquals(Tally.OPPONENTS, attacks.onYouAttack.amount!!.count!!.tally)
        assertTrue(attacks.onYouAttack.attackingTokens)
        // The opponents' creatures aren't ours.
        assertNull(read("Draw a card for each creature attacking you.", "Instant").onEnter.amount)
    }

    @Test
    fun theBestModeWhenItHappens() {
        val both = read("Whenever this creature attacks, choose one —\n• Draw a card.\n• Create a 3/3 red Ogre creature token.")
        assertEquals(2, both.onAttack.parts.single().choices.size)
        // One that does nothing for this deck is passed over, not taken for being first.
        gate("Whenever this creature attacks, choose one —\n• Destroy target enchantment.\n• Create a 3/3 red Ogre creature token.",
            "Whenever this creature attacks, choose one —\n• Destroy target enchantment.\n• Destroy target artifact.")
        assertEquals(2, read("Whenever this creature deals combat damage to a player, choose one that hasn't been chosen —\n• Draw a card.\n• Create a Treasure token.").onHit.parts.single().chooseNew)
        // A side is chosen once and for all.
        val siege = read("As this enchantment enters, choose Khans or Dragons.\n• Khans — At the beginning of your upkeep, draw a card.\n• Dragons — You gain 1 life.", "Enchantment")
        assertTrue(siege.text, "draw a card" in siege.text && "gain" !in siege.text)
    }

    @Test
    fun searches() {
        val find = "Search your library for a creature card, reveal it, put it into your hand, then shuffle."
        gate(find, "Search your library for an Elf card, reveal it, put it into your hand, then shuffle.", listOf(brutes(3), card("Relic", "Artifact", "{1}", 1, qty = 25)), type = "Sorcery", cost = "{R}", cmc = 1)
        val s = read("Search your library for up to two creature cards with mana value 1 or less, reveal them, put them into your hand, then shuffle.", "Sorcery").onEnter.search!!
        assertEquals(listOf(listOf("creature"), 1, To.HAND, 2), listOf(s.kinds, s.maxValue, s.to, s.n))
        assertEquals(To.TOP, read("Search your library for a card, then shuffle and put that card on top.", "Instant").onEnter.search!!.to)
    }

    @Test
    fun copies() {
        val clone = "You may have this creature enter as a copy of any creature you control."
        gate(clone, "You may have this creature enter as a copy of any artifact you control.", listOf(brutes(15)), cost = "{3}", cmc = 3)
        val echo = "Whenever you cast an instant or sorcery spell, copy that spell. You may choose new targets for the copy."
        val bolt = card("Burst", "Sorcery", "{R}", 1, "Each opponent loses 2 life.", qty = 15)
        gate(echo, "Whenever you cast a Dragon spell, copy that spell. You may choose new targets for the copy.", listOf(bolt))
        val twin = read("When this creature enters, if it was kicked, create two tokens that are copies of this creature.\nKicker {3}")
        assertEquals(2, twin.onEnter.parts.single().copyTimes)
    }

    @Test
    fun pumpsAndHaste() {
        gate("{T}: Creatures you control gain haste until end of turn.", "{T}: Target artifact gains indestructible until end of turn.", listOf(brutes(15)))
        assertEquals(3, read("Whenever this creature attacks, target creature gets +3/+3 until end of turn.").onAttack.bestPump)
        // An opponent's creature isn't there to be taken.
        assertTrue(!read("Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.", "Sorcery").onEnter.bestHaste)
    }

    @Test
    fun otherWaysToCast() {
        assertNotNull(read("Ninjutsu {1}{R}").ninjutsu)
        assertNotNull(read("If you control a commander, you may cast this spell without paying its mana cost.\nDraw a card.", "Instant").freeWith)
        assertTrue(read("You may cast spells from your hand without paying their mana costs.", "Enchantment").freeHand)
        gate("If one or more creature tokens would be created under your control, that many 4/4 white Angel creature tokens with flying are created instead.",
            "If one or more creature tokens would be created under an opponent's control, that many 4/4 white Angel creature tokens with flying are created instead.")
    }
}
