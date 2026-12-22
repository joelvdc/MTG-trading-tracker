package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.143's cards with two sides: turning over by a trigger, an ability, a condition, a Saga's last chapter, into a land, and
 * by day and night. Made-up cards: each where it turns (faster than the front alone) and where it doesn't (exactly as fast).
 */
class WinSim143Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "", back: String? = null) =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, back)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")
    private fun rats(n: Int) = card("Ratcatcher", "Creature — Human", "{1}", 1, "When this creature enters, create two 1/1 black Rat creature tokens.", "1/1", n)
    private fun bolts(n: Int) = card("Spark", "Instant", "{R}", 1, "Draw a card.", qty = n)

    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200)!!.byTurn.sum()

    private fun two(front: String, back: String, type: String, backType: String, backStats: String?, qty: Int = 15, pt: String = "1/1", cost: String = "{2}", cmc: Int = 2) =
        card("Subject // Otherside", "$type // $backType", cost, cmc, "$front\n//\n$back", if ("Creature" in type) pt else null, qty, back = backStats)

    private fun with(front: String, back: String, type: String, backType: String, backStats: String?, extra: List<StatsCard>) =
        speed(two(front, back, type, backType, backStats), mountains(40), *extra.toTypedArray())

    /** Turning into a 9/9: [applies] does, [doesnt] never does. */
    private fun gate(applies: String, doesnt: String, plain: String = "", type: String = "Creature — Goat", backType: String = "Creature — Ogre", back: String = "", backStats: String = "9/9", extra: List<StatsCard> = listOf(rats(15))) {
        val blank = with(plain, back, type, backType, backStats, extra)
        assertEquals("Doesn't turn: $doesnt", blank, with(doesnt, back, type, backType, backStats, extra))
        val faster = with(applies, back, type, backType, backStats, extra)
        assertTrue("Turns: $applies ($faster against $blank)", faster > blank)
    }

    private fun read(front: String, back: String = "", type: String = "Creature — Goat", backType: String = "Creature — Ogre", backStats: String? = "9/9") =
        WinOddsCalc.classify(two(front, back, type, backType, backStats), setOf('R'), emptyList(), emptySet())

    @Test
    fun byATrigger() {
        gate("At the beginning of your upkeep, transform this creature.", "At the beginning of your upkeep, if you control an Elf, transform this creature.")
        gate("When this creature deals combat damage to a player, transform it.", "Whenever one or more creatures deal combat damage to you, transform this creature.")
        gate("Whenever you attack with three or more creatures, transform this creature.", "Whenever you attack with twenty or more creatures, transform this creature.")
        gate("When a non-Angel creature you control dies, transform this creature at the beginning of the next upkeep.", "When equipped creature transforms, transform this creature.",
            extra = listOf(card("Altarboy", "Creature — Human", "{1}", 1, "{1}, Sacrifice another creature: Draw a card.", "1/1", 15), rats(15)))
    }

    @Test
    fun byAnAbility() {
        gate("{3}: Transform this creature.", "{30}: Transform this creature.")
        gate("{T}, Sacrifice two creatures: Transform this creature.", "{T}, Sacrifice two Elves: Transform this creature.")
        gate("At the beginning of your first main phase, you may pay {R}. If you do, transform this creature.",
            "At the beginning of your first main phase, you may pay {W}{W}{U}{U}{B}{B}{G}{G}{W}{W}{W}{W}{W}{W}{W}{W}{W}{W}{W}{W}. If you do, transform this creature.")
    }

    @Test
    fun byACondition() {
        gate("At the beginning of your upkeep, if you control four or more creatures, transform this creature.", "At the beginning of your upkeep, if you control four or more Elves, transform this creature.")
        gate("At the beginning of your end step, if you control five or more lands, transform this creature.", "At the beginning of your end step, if you control forty or more lands, transform this creature.")
        gate("Whenever you cast an instant or sorcery spell, put an oil counter on this creature. Then if it has two or more oil counters on it, transform it.",
            "Whenever you cast an instant or sorcery spell, put an oil counter on this creature. Then if it has ninety or more oil counters on it, transform it.", extra = listOf(bolts(20)))
        gate("At the beginning of your upkeep, look at the top card of your library. You may reveal that card. If an instant or sorcery card is revealed this way, transform this creature.",
            "At the beginning of your upkeep, look at the top card of your library. You may reveal that card. If a creature card with mana value 6 or greater is revealed this way, transform this creature.", extra = listOf(bolts(20)))
    }

    @Test
    fun whatIsntUnderstoodNeverTurns() {
        for (front in listOf(
            "At the beginning of your upkeep, if the moon is made of cheese, transform this creature.",
            "Whenever you cast a spell, flip a coin. If you win the flip, transform this creature.",
            "At the beginning of your upkeep, any opponent may sacrifice a creature of their choice. If no one does, transform this creature.",
        )) assertNull(front, read(front).back)
        // Without the back's numbers only the front counts, as before 1.143.
        assertNull(read("At the beginning of your upkeep, transform this creature.", backStats = null).back)
    }

    @Test
    fun exiledAndReturned() {
        // A new permanent: what happens when the back enters happens; turning over in place doesn't enter.
        val tokens = "When this creature enters, create five 3/3 red Ogre creature tokens."
        val returned = "{2}: Exile this creature, then return it to the battlefield transformed under its owner's control."
        assertEquals(2, read(returned).activated.single().turn)
        assertEquals(1, read("{2}: Transform this creature.").activated.single().turn)
        // Turning over in place into a 0/1 whose entering is what counts isn't worth it.
        gate(returned, "{2}: Transform this creature.", back = tokens, backStats = "0/1")
    }

    @Test
    fun aSagasLastChapter() {
        gate("I, II — Draw a card.\nIII — Exile this Saga, then return it to the battlefield transformed under your control.", "I, II — Draw a card.\nIII — Draw no card.",
            plain = "I, II — Draw a card.\nIII — You may.", type = "Enchantment — Saga", backType = "Enchantment Creature — Ogre")
    }

    @Test
    fun intoALand() {
        val front = "When this artifact enters, draw a card."
        val plain = with(front, "{T}: Add {R}{R}{R}.", "Artifact", "Land", "", listOf(card("Brute", "Creature — Ogre", "{6}", 6, "", "7/7", 20)))
        val turned = with("$front\nAt the beginning of your end step, transform this artifact.", "{T}: Add {R}{R}{R}.", "Artifact", "Land", "", listOf(card("Brute", "Creature — Ogre", "{6}", 6, "", "7/7", 20)))
        assertTrue("$turned against $plain", turned > plain)
        // It's cast as the front, not played as a land.
        val card = read(front + "\nAt the beginning of your end step, transform this artifact.", "{T}: Add {R}{R}{R}.", "Artifact", "Land", "")
        assertTrue(!card.land && card.back!!.land)
    }

    @Test
    fun aPlaneswalkerBack() {
        val card = read("{2}: Exile this creature, then return it to the battlefield transformed under its owner's control.", "+1: Draw a card.", backType = "Legendary Planeswalker — Otherside", backStats = "4")
        assertTrue(card.back!!.planeswalker)
        assertEquals(4, card.back!!.loyalty)
    }

    @Test
    fun dayAndNight() {
        // Night comes by itself when a turn goes by without a spell of ours; nothing the opponents do counts.
        val wolf = read("Daybound", "Nightbound")
        assertTrue(wolf.daybound && wolf.back!!.nightbound)
        val plain = with("", "", "Creature — Goat", "Creature — Ogre", "9/9", listOf(card("Brute", "Creature — Ogre", "{7}", 7, "", "7/7", 20)))
        val night = with("Daybound", "Nightbound", "Creature — Goat", "Creature — Ogre", "9/9", listOf(card("Brute", "Creature — Ogre", "{7}", 7, "", "7/7", 20)))
        assertTrue("$night against $plain", night > plain)
    }

    @Test
    fun theSamePermanent() {
        // Turning over in place keeps the counters.
        val grow = "Whenever this creature attacks, put a +1/+1 counter on it."
        val kept = with("$grow\nAt the beginning of your upkeep, if you control five or more lands, transform this creature.", grow, "Creature — Goat", "Creature — Ogre", "1/1", listOf(rats(15)))
        val lost = with("$grow\nAt the beginning of your upkeep, if you control five or more lands, exile this creature, then return it to the battlefield transformed under its owner's control.", grow, "Creature — Goat", "Creature — Ogre", "1/1", listOf(rats(15)))
        assertTrue("$kept against $lost", kept >= lost)
        assertNotNull(read(grow + "\n{1}: Transform this creature.").back)
    }
}
