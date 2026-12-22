package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.144's other ways to play a card: face down, cheaper now or later, and with extra mana or from the graveyard. Made-up
 * cards: each with a cost that can be paid (faster than without it) and with one that can't (exactly as fast).
 */
class WinSim144Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")
    private fun goats(n: Int) = card("Billy", "Creature — Goat", "{1}", 1, "", "1/1", n)
    private fun mill(n: Int) = card("Sluice", "Sorcery", "{R}", 1, "Mill four cards.", qty = n)

    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200)!!.byTurn.sum()

    private fun subject(text: String, cost: String, cmc: Int, pt: String?, type: String) = card("Subject", type, cost, cmc, text, pt, 20)

    private fun with(text: String, cost: String = "{9}", cmc: Int = 9, pt: String? = "9/9", type: String = "Creature — Beast", extra: StatsCard = goats(15)) =
        speed(subject(text, cost, cmc, pt, type), mountains(40), extra)

    private fun read(text: String, cost: String = "{9}", cmc: Int = 9, pt: String? = "9/9", type: String = "Creature — Beast") =
        WinOddsCalc.classify(subject(text, cost, cmc, pt, type), setOf('R'), emptyList(), emptySet())

    /** [way] with a cost of {3} is faster than the card without it; with one of {40} it's exactly as fast. */
    private fun gate(way: (String) -> String, rest: String = "", cost: String = "{9}", cmc: Int = 9, pt: String? = "9/9", type: String = "Creature — Beast", extra: StatsCard = goats(15), low: String = "{3}") {
        val blank = with(rest, cost, cmc, pt, type, extra)
        assertEquals("Can't be paid: ${way("{40}")}", blank, with(way("{40}") + "\n" + rest, cost, cmc, pt, type, extra))
        val faster = with(way(low) + "\n" + rest, cost, cmc, pt, type, extra)
        assertTrue("Can be paid: ${way(low)} ($faster against $blank)", faster > blank)
    }

    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    // Face down.

    @Test
    fun faceDownAndTurnedUp() {
        val blank = with("")
        val onlyDown = with("Morph—Sacrifice two Goblins.")
        val up = with("Morph {4}{R} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)")
        assertTrue("A 2/2 for {3} ($onlyDown against $blank)", onlyDown > blank)
        assertTrue("Turned up ($up against $onlyDown)", up > onlyDown)
        assertTrue("Megamorph's counter", with("Megamorph {4}{R}", pt = "3/3") > with("Morph {4}{R}", pt = "3/3"))
        assertEquals(up, with("Disguise {4}{R}"))
        faster(onlyDown, with("Morph—Discard a card."))
        assertTrue("Nothing blue to show", with("Morph—Reveal a red card in your hand.", "{8}{R}") > with("Morph—Reveal a blue card in your hand.", "{8}{R}"))
    }

    @Test
    fun turnedUpDoesSomething() {
        val plain = with("Morph {2}", "{4}", 4, "2/2")
        faster(plain, with("Morph {2}\nWhen this creature is turned face up, it deals 3 damage to each opponent.", "{4}", 4, "2/2"))
        assertEquals(plain, with("Morph {2}\nWhen this creature is turned face up, destroy target enchantment.", "{4}", 4, "2/2"))
        val both = read("Morph {2}\nWhen this creature enters or is turned face up, create three 1/1 red Goblin creature tokens.")
        assertEquals(3, both.tokensOnce + both.onEnter.tokens)
        assertEquals(3, both.turnDoes.tokens)
        assertEquals(5, read("Morph {4}{G}\nAs this creature is turned face up, put five +1/+1 counters on it.").turnDoes.selfCounters)
    }

    @Test
    fun othersAreTurnedUp() {
        val morphs = card("Lurker", "Creature — Beast", "{5}", 5, "Morph {2}", "3/3", 15)
        val blank = with("", "{2}", 2, null, "Enchantment", morphs)
        faster(blank, with("Whenever a permanent you control is turned face up, this enchantment deals 3 damage to each opponent.", "{2}", 2, null, "Enchantment", morphs))
        faster(blank, with("Whenever a face-down creature you control enters, this enchantment deals 3 damage to each opponent.", "{2}", 2, null, "Enchantment", morphs))
        faster(blank, with("The first face-down creature spell you cast each turn costs {3} less to cast.", "{2}", 2, null, "Enchantment", morphs))
        // Without any of them it does nothing.
        assertEquals(with("", "{2}", 2, null, "Enchantment"), with("Whenever a permanent you control is turned face up, this enchantment deals 3 damage to each opponent.", "{2}", 2, null, "Enchantment"))
    }

    @Test
    fun manifest() {
        fun spell(text: String) = with(text, "{2}", 2, null, "Sorcery")
        val blank = spell("")
        val one = spell("Manifest the top card of your library.")
        assertTrue(one > blank)
        assertEquals(blank, spell("Exile target creature. Its controller manifests the top card of their library."))
        assertEquals(one, spell("Cloak the top card of your library."))
        faster(one, spell("Manifest the top two cards of your library."))
        faster(one, spell("Manifest the top card of your library, then put two +1/+1 counters on it."))
        faster(blank, spell("Manifest dread."))
        assertTrue(read("When this enchantment enters, manifest dread.", type = "Enchantment", pt = null).onEnter.dread)
        assertEquals(1, read("When this creature dies, manifest dread.").onDeath.manifest)
        assertEquals(3, read("At the beginning of each opponent's upkeep, manifest dread.").onUpkeep.manifest)
        assertEquals(1, read("{T}: Manifest a card from your hand.", type = "Artifact", pt = null).taps.single().manifestHand)
    }

    /** A creature card that was manifested turns up for its own mana cost; another card stays a 2/2. */
    @Test
    fun manifestedCreaturesTurnUp() {
        fun deck(text: String) = speed(card("Digging", "Sorcery", "{2}", 2, text, qty = 25), card("Hidden", "Creature — Beast", "{R}{R}{R}{R}", 4, "", "8/8", 30), mountains(45))
        faster(deck("Create a 2/2 green Bear creature token."), deck("Manifest the top card of your library."))
    }

    // Cheaper now, less or later.

    @Test
    fun evoke() = gate({ "Evoke $it" }, "When this creature enters, it deals 4 damage to each opponent.", pt = "3/3")

    @Test
    fun evokeForACardIsntCounted() {
        val does = "When this creature enters, it deals 4 damage to each opponent."
        assertEquals(with(does), with("$does\nEvoke—Exile a red card from your hand."))
    }

    @Test
    fun warp() {
        gate({ "Warp $it" }, "Haste")
        gate({ "Warp $it" }, "When this creature enters, it deals 2 damage to each opponent.", "{5}", 5, "3/3")
        // Without haste or anything it does when it enters there's no point.
        assertEquals(with(""), with("Warp {3}"))
        // It comes back from exile for its own cost.
        faster(with("Haste", "{4}", 4, "4/4"), with("Warp {1}\nHaste", "{4}", 4, "4/4"))
    }

    @Test
    fun impending() {
        gate({ "Impending 4—$it (If you cast this spell for its impending cost, it enters with four time counters.)" })
        faster(with("Impending 6—{3}"), with("Impending 2—{3}"))
        faster(with("Impending 9—{2}"), with("Impending 9—{2}\nWhenever this permanent enters or attacks, it deals 3 damage to each opponent."))
    }

    @Test
    fun suspend() {
        gate({ "Suspend 3—$it" }, low = "{2}")
        faster(with("Suspend 6—{1}"), with("Suspend 2—{1}"))
        // No mana cost: only this way.
        val none = with("Suspend 4—{40}", "", 0, null, "Sorcery")
        assertEquals(none, with("Suspend 4—{40}\nThis spell deals 6 damage to each opponent.", "", 0, null, "Sorcery"))
        faster(none, with("Suspend 4—{R}\nThis spell deals 6 damage to each opponent.", "", 0, null, "Sorcery"))
        // It suspends itself again.
        assertTrue(with("Subject deals 2 damage to each opponent. Exile Subject with three time counters on it.\nSuspend 3—{2}", "{4}", 4, null, "Sorcery") >
            with("Subject deals 2 damage to each opponent.\nSuspend 3—{2}", "{4}", 4, null, "Sorcery"))
        // For each time counter.
        faster(with("Suspend X—{X}{R}. X can't be 0."), with("Suspend X—{X}{R}. X can't be 0.\nWhenever a time counter is removed from this card while it's exiled, it deals 1 damage to each opponent."))
    }

    @Test
    fun foretellAndPlot() {
        gate({ "Foretell $it" })
        gate({ "Plot $it" })
        val plot = "Plot {1}{R}"
        faster(with(plot), with("$plot\nWhen this card becomes plotted, it deals 2 damage to each opponent."))
        assertEquals(with(plot), with("$plot\nWhen this card becomes plotted, destroy target artifact."))
    }

    @Test
    fun prototype() {
        gate({ "Prototype $it — 3/3 (You may cast this spell with different mana cost, color, and size.)" })
        val small = read("Prototype {2}{R} — 3/2\nHaste").prototype!!.second
        assertEquals(listOf(3, 2, 3), listOf(small.power, small.toughness, small.manaValue))
        assertTrue(small.haste)
    }

    // More for extra mana, or a second time.

    @Test
    fun offspring() {
        gate({ "Offspring $it" }, "When this creature enters, it deals 1 damage to each opponent.", "{2}", 2, "2/2", low = "{1}")
        val w = read("Offspring {2}\nFlying", "{2}", 2, "4/4")
        assertEquals(1, w.offspring!!.power)
        assertTrue(w.offspring!!.flying)
    }

    @Test
    fun bestow() {
        gate({ "Bestow $it" }, "Enchanted creature gets +5/+5.", "{7}", 7, "5/5")
        // As a creature the pump isn't its own.
        assertEquals(with("", "{2}", 2, "2/2"), with("Bestow {40}\nEnchanted creature gets +5/+5.", "{2}", 2, "2/2"))
        assertEquals(5, read("Bestow {3}\nEnchanted creature gets +5/+5.").bestow!!.second.bonus)
    }

    @Test
    fun mutate() {
        gate({ "Mutate $it" })
        // Not onto a Human, and what it does each time.
        assertEquals(with("", extra = card("Someone", "Creature — Human", "{1}", 1, "", "1/1", 15)), with("Mutate {3}", extra = card("Someone", "Creature — Human", "{1}", 1, "", "1/1", 15)))
        faster(with("Mutate {3}"), with("Mutate {3}\nWhenever this creature mutates, it deals 3 damage to each opponent."))
        assertEquals(WinOddsCalc.Tally.MUTATED, read("Mutate {3}\nWhenever this creature mutates, each opponent loses X life, where X is the number of times this creature has mutated.").onMutate.single().amount!!.count!!.tally)
        assertTrue(read("Mutate {3}\nWhenever this creature mutates, destroy target artifact.").onMutate.isEmpty())
        // The one underneath keeps what it does.
        val biter = card("Biter", "Creature — Goat", "{1}", 1, "Whenever Biter attacks, it deals 1 damage to each opponent.", "1/1", 15)
        faster(with("Mutate {3}"), with("Mutate {3}", extra = biter))
    }

    @Test
    fun levelUp() {
        val levels = "LEVEL 1-2\n5/5\nLEVEL 3+\n9/9\nWhenever this creature attacks, it deals 1 damage to each opponent."
        val blank = with("", "{1}", 1, "1/1")
        assertEquals(blank, with("Level up {40}\n$levels", "{1}", 1, "1/1"))
        val up = with("Level up {2}\n$levels", "{1}", 1, "1/1")
        assertTrue(up > blank)
        assertTrue(up > with("Level up {2}\nLEVEL 1-2\n5/5\nLEVEL 90+\n9/9", "{1}", 1, "1/1"))
    }

    @Test
    fun fromTheGraveyard() {
        for (way in listOf("Embalm", "Eternalize", "Encore")) gate({ "$way $it" }, "", "{9}", 9, "6/6", extra = mill(20))
        assertEquals(4, read("Eternalize {3}", pt = "1/2").again!!.second.power)
        assertEquals(1, read("Embalm {3}", pt = "1/2").again!!.second.power)
        assertEquals(1, read("Eternalize—{3}{U}{U}, Discard a card.").again!!.first.discard)
    }

    @Test
    fun otherCardsAreReadAsAlways() {
        for (text in listOf("", "Flying", "Put a time counter on target permanent.", "Exile target card face down.")) {
            val w = read(text)
            assertTrue(!w.hasWays)
            assertNull(w.up)
        }
        // A land with morph is a land; a cost that isn't known isn't paid.
        assertTrue(read("{T}: Add {C}.\nMorph {2}", "", 0, null, "Land").land)
        val odd = read("Morph—Return two Islands you control to their owner's hand.")
        assertNotNull(odd.down)
        assertNull(odd.up)
        assertNull(read("Warp {X}{G}").warp)
    }
}
