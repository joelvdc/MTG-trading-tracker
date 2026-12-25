package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import com.mtgtrader.data.WinOddsCalc.On
import com.mtgtrader.data.WinOddsCalc.Who
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.141's "when something happens": triggers on dying, being sacrificed, casting, attacking and hitting, sacrifices as a cost,
 * and triggers that happen twice. Made-up cards: each effect where it applies (faster than without it) and where it doesn't
 * (exactly as fast as a card without the text).
 */
class WinSim141Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")
    private fun rats(n: Int) = card("Ratcatcher", "Creature — Human", "{1}", 1, "When this creature enters, create two 1/1 black Rat creature tokens.", "1/1", n)
    private val altar = card("Altar", "Artifact", "{1}", 1, "Sacrifice a creature: Add {C}.", qty = 6)
    private fun cantrip(n: Int, text: String = "Scry 1.") = card("Trick", "Instant", "{R}", 1, text, qty = n)

    /** The chances to have won by each turn, all together: higher is faster. */
    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200, keep = WinOddsCalc.KEEP_ALL)!!.byTurn.sum()

    private fun with(text: String, type: String, cost: String, cmc: Int, pt: String, extra: List<StatsCard>) =
        speed(card("Subject", type, cost, cmc, text, pt = if ("Creature" in type) pt else null, qty = 15), mountains(40), *extra.toTypedArray())

    private fun gate(
        applies: String, doesnt: String, extra: List<StatsCard> = emptyList(), plain: String = "",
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
    fun permanentsAreRead() {
        assertEquals(Who(listOf(listOf("creature"))), WinOddsCalc.whoOf("creature you control"))
        assertEquals(Who(listOf(listOf("nontoken", "zombie")), other = true), WinOddsCalc.whoOf("nontoken Zombie you control", other = true))
        assertEquals(Who(listOf(listOf("artifact"), listOf("creature"))), WinOddsCalc.whoOf("artifact or creature"))
        assertEquals(Who(listOf(listOf("creature")), minPower = 4), WinOddsCalc.whoOf("creature you control with power 4 or greater"))
        // Since 1.153 the battlefield knows who flies.
        assertEquals(Who(listOf(listOf("creature", "flying"))), WinOddsCalc.whoOf("creature with flying"))
        // What the battlefield here can't tell isn't guessed.
        listOf("creature an opponent controls", "creature with hexproof", "creature dealt damage this turn", "snow permanent").forEach { assertNull(it, WinOddsCalc.whoOf(it)) }
    }

    @Test
    fun otherSidesTriggersStayOut() {
        listOf(
            "Whenever a creature an opponent controls dies, draw a card.",
            "Whenever an opponent sacrifices a creature, draw a card.",
            "Whenever another creature you control dies, if it was a Demon with flying, draw a card.",
            "Whenever a creature an opponent controls attacks, create a 1/1 red Goblin creature token.",
        ).forEach { assertTrue(it, read(it).reactions.isEmpty()) }
        assertEquals(On.DIE, read("Whenever another creature you control dies, create a Treasure token.").reactions.single().on)
    }

    @Test
    fun deaths() {
        val board = listOf(rats(15), altar)
        gate("Whenever another creature you control dies, put three +1/+1 counters on this creature.", "Whenever another Elf you control dies, put three +1/+1 counters on this creature.", board)
        gate("Whenever a creature token you control dies, create a 3/3 red Ogre creature token.", "Whenever an artifact token you control dies, create a 3/3 red Ogre creature token.", board)
        // The same without anything that dies.
        assertEquals(
            with("", "Creature — Goat", "{2}", 2, "1/1", listOf(rats(15))),
            with("Whenever another creature you control dies, put three +1/+1 counters on this creature.", "Creature — Goat", "{2}", 2, "1/1", listOf(rats(15))),
        )
    }

    @Test
    fun sacrifices() {
        val board = listOf(rats(15), altar)
        gate("Whenever you sacrifice a creature, this creature deals 2 damage to any target.", "Whenever you sacrifice a land, this creature deals 2 damage to any target.", board)
        // An outlet for one kind only.
        gate(
            "Sacrifice a Rat: This creature deals 2 damage to any target.", "Sacrifice an Elf: This creature deals 2 damage to any target.",
            listOf(rats(15)),
        )
        gate("{1}, Sacrifice a Rat: Each opponent loses 2 life.", "{1}, Sacrifice an Elf: Each opponent loses 2 life.", listOf(rats(15)))
        val drain = read("{1}, Sacrifice another creature: Each opponent loses life equal to the sacrificed creature's power.").activated.single()
        assertEquals(WinOddsCalc.Of.POWER to WinOddsCalc.Gives.EACH, drain.amount!!.of to drain.amount!!.gives)
    }

    @Test
    fun sacrificeAsACost() {
        fun draw(text: String, extra: List<StatsCard>) = speed(card("Rite", "Sorcery", "{R}", 1, text, qty = 15), mountains(35), card("Bear", "Creature — Bear", "{3}", 3, pt = "4/4", qty = 15), *extra.toTypedArray())
        val free = "Draw two cards."
        val paid = "As an additional cost to cast this spell, sacrifice a creature.\nDraw two cards."
        assertTrue("With no spare creature it's worse than free", draw(paid, emptyList()) < draw(free, emptyList()))
        // Nothing to pay with: like a card that does nothing.
        val elf = "As an additional cost to cast this spell, sacrifice an Elf.\nDraw two cards."
        assertEquals(draw("Scry 1.", emptyList()), draw(elf, emptyList()))
        assertTrue("Tokens pay for it", draw(paid, listOf(rats(10))) > draw(elf, listOf(rats(10))))
    }

    @Test
    fun spellsCast() {
        val board = listOf(cantrip(20))
        gate("Whenever you cast an instant or sorcery spell, create a 2/2 red Imp creature token.", "Whenever you cast an artifact spell, create a 2/2 red Imp creature token.", board)
        gate("Whenever you cast a red spell, put a +1/+1 counter on this creature.", "Whenever you cast a blue spell, put a +1/+1 counter on this creature.", board)
        gate("Whenever you cast a noncreature spell, this creature gets +2/+0 until end of turn.", "Whenever you cast an Equipment spell, this creature gets +2/+0 until end of turn.", board)
        gate(
            "Whenever you cast a spell with mana value 1 or greater, create a 1/1 red Imp creature token.",
            "Whenever you cast a spell with mana value 9 or greater, create a 1/1 red Imp creature token.", board,
        )
        // Damage for instants and sorceries isn't set off by an artifact.
        val trinket = listOf(card("Trinket", "Artifact", "{1}", 1, "Vigilance", qty = 20))
        val burn = "Whenever you cast an instant or sorcery spell, this creature deals 1 damage to each opponent."
        assertTrue(with(burn, "Creature — Goat", "{2}", 2, "1/1", board) > with(burn, "Creature — Goat", "{2}", 2, "1/1", trinket))
    }

    @Test
    fun attacks() {
        val board = listOf(rats(15))
        gate("Whenever a creature you control attacks, it gets +1/+0 until end of turn.", "Whenever an Elf you control attacks, it gets +1/+0 until end of turn.", board)
        gate("Whenever a creature you control attacks, this creature deals 1 damage to the player or planeswalker it's attacking.", "Whenever an Elf you control attacks, this creature deals 1 damage to the player or planeswalker it's attacking.", board)
        gate("Whenever a creature you control with power 1 or less attacks, defending player loses 1 life.", "Whenever a creature you control with power 9 or greater attacks, defending player loses 1 life.", board)
        gate("Whenever one or more Rats you control attack, create a 1/1 red Imp creature token.", "Whenever one or more Elves you control attack, create a 1/1 red Imp creature token.", board)
        gate("Whenever this creature attacks, put a +1/+1 counter on each attacking creature.", "Whenever this creature attacks, scry 1.", board)
        gate(
            "Whenever a creature you control attacks, it gets +1/+0 until end of turn for each other attacking creature that shares a creature type with it.", "", board,
        )
    }

    @Test
    fun hits() {
        val board = listOf(rats(15))
        gate("Whenever a creature you control deals combat damage to a player, put a +1/+1 counter on it.", "Whenever an Elf you control deals combat damage to a player, put a +1/+1 counter on it.", board)
        gate("Whenever this creature deals combat damage to a player, create that many 1/1 red Imp creature tokens.", "Whenever this creature deals combat damage to a creature, create that many 1/1 red Imp creature tokens.", board)
        gate(
            "Equipped creature gets +1/+1.\nWhenever equipped creature deals combat damage to a player, create a 2/2 red Imp creature token.\nEquip {1}",
            "Equipped creature gets +1/+1.\nWhenever equipped creature deals combat damage to a player, scry 1.\nEquip {1}",
            board, plain = "Equipped creature gets +1/+1.\nEquip {1}", type = "Artifact — Equipment",
        )
    }

    @Test
    fun triggersTwice() {
        val board = listOf(rats(15), altar, cantrip(5), card("Mourner", "Creature — Human", "{1}", 1, "Whenever another creature you control dies, each opponent loses 1 life.", "1/1", 6))
        val again = "that ability triggers an additional time."
        gate(
            "If a creature dying causes a triggered ability of a permanent you control to trigger, $again",
            "If a creature attacking causes a triggered ability of a permanent you control to trigger, $again", board, cost = "{1}", cmc = 1,
            // Compared with another such card: the outlet doesn't sacrifice those.
            plain = "If a land entering causes a triggered ability of a permanent you control to trigger, $again",
        )
        val marcher = listOf(card("Marcher", "Creature — Human", "{2}", 2, "Whenever this creature attacks, create a 1/1 red Imp creature token.", "1/1", 15))
        gate(
            "If a creature attacking causes a triggered ability of a permanent you control to trigger, $again",
            "If a creature dying causes a triggered ability of a permanent you control to trigger, $again", marcher,
        )
        gate("If a triggered ability of another Human you control triggers, $again", "If a triggered ability of another Elf you control triggers, $again", marcher)
        gate(
            "If a permanent entering causes a triggered ability of a permanent you control to trigger, $again",
            "If a land entering causes a triggered ability of a permanent you control to trigger, $again", listOf(rats(20)),
        )
        val apprentice = listOf(cantrip(15), card("Apprentice", "Creature — Human", "{2}", 2, "Whenever you cast an instant or sorcery spell, create a 1/1 red Imp creature token.", "1/1", 10))
        gate(
            "If you casting or copying an instant or sorcery spell causes a triggered ability of a permanent you control to trigger, $again",
            "If a creature dying causes a triggered ability of a permanent you control to trigger, $again", apprentice,
        )
    }

    @Test
    fun ownDeath() {
        val board = listOf(altar)
        gate("When this creature dies, create X 2/2 red Imp creature tokens, where X is its power.", "When this creature leaves, create X 2/2 red Imp creature tokens, where X is its power.", board, pt = "2/2")
        // A sacrifice for cards only once something is spare.
        gate("When this creature enters, you may sacrifice another creature. If you do, draw three cards.", "When this creature enters, you may sacrifice another Elf. If you do, draw three cards.", listOf(rats(10)))
    }
}
