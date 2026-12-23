package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.149's turn: the main phase after combat, seven cards at the end of the turn, the monarch, the initiative and dungeons,
 * extra steps, and the extra turn that loses the game. Made-up cards, each with the condition met and not met.
 */
class WinSim149Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun goats(n: Int = 15, pt: String = "1/1") = card("Billy", "Creature — Goat", "{1}", 1, "", pt, n)
    private fun beast(text: String = "", pt: String = "4/4", qty: Int = 20, cost: String = "{2}") = card("Brute", "Creature — Beast", cost, 2, text, pt, qty)
    private fun giants(qty: Int = 20) = card("Colossus", "Creature — Giant", "{6}", 6, "", "7/7", qty)
    private fun aura(text: String, qty: Int = 4, cost: String = "{1}") = card("Banner", "Enchantment", cost, 1, text, qty = qty)
    private fun spell(text: String, qty: Int = 4, cost: String = "{1}", cmc: Int = 1) = card("Trick", "Sorcery", cost, cmc, text, qty = qty)

    private fun result(vararg cards: StatsCard) = WinOddsCalc.calculate(listOf(leader) + cards, "B", emptyList(), games = 200)!!
    private fun speed(vararg cards: StatsCard): Int = result(*cards).byTurn.sum()
    private fun with(subject: StatsCard, vararg extra: StatsCard) = speed(subject, swamps(), *(if (extra.isEmpty()) arrayOf(goats()) else extra))
    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('B'), emptyList(), emptySet())
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    // The main phase after combat.

    @Test
    fun manaMadeInCombatIsUsedTheSameTurn() {
        val plain = with(beast(), giants())
        // Kept until the end of the turn it pays for a Colossus; lost after combat it's nothing.
        faster(plain, with(beast("Whenever this creature attacks, add {B}{B}{B}. Until end of turn, you don't lose this mana as steps and phases end."), giants()))
        assertEquals(plain, with(beast("Whenever this creature attacks, add {B}{B}{B}."), giants()))
        faster(plain, with(beast("Whenever this creature attacks, add {B}{B} at the beginning of your next main phase this turn."), giants()))
    }

    @Test
    fun manaForTheLifeTheOpponentsLost() {
        val plain = with(beast(), giants())
        faster(plain, with(beast("At the beginning of each of your postcombat main phases, add {B} for each 1 life your opponents have lost this turn."), giants()))
        faster(plain, with(beast("At the beginning of each postcombat main phase, the active player adds {C}{C} for each of your opponents who lost life this turn."), giants()))
    }

    @Test
    fun secondMainPhaseAsksWhatHappened() {
        fun drain(condition: String) = with(beast("At the beginning of your second main phase, ${condition}each opponent loses 2 life."))
        val plain = with(beast())
        val always = drain("")
        faster(plain, always)
        faster(plain, drain("if you attacked this turn, "))
        assertTrue(drain("if you attacked this turn, ") <= always)
        faster(plain, drain("if this creature is tapped, "))
        faster(plain, drain("if an opponent lost life this turn, "))
        assertEquals(plain, drain("if you control a Dragon, "))
        // Something the game doesn't know isn't counted.
        assertEquals(plain, drain("if an opponent controls a Dragon, "))
    }

    @Test
    fun tappedOnlyAfterAttacking() {
        fun drain(words: String) = with(beast(words + "At the beginning of your second main phase, if this creature is tapped, each opponent loses 3 life."))
        faster(with(beast("Vigilance")), drain(""))
        assertEquals(with(beast("Vigilance")), drain("Vigilance\n"))
    }

    @Test
    fun cardsForTheOpponentsHit() {
        val plain = with(beast(cost = "{1}"), giants())
        faster(plain, with(beast("At the beginning of each of your postcombat main phases, you may pay X life, where X is the number of opponents that were dealt combat damage this turn. If you do, draw X cards.", cost = "{1}"), giants()))
    }

    @Test
    fun whatAsksForAnAttackWaitsForIt() {
        val plain = with(beast(pt = "3/3"))
        faster(plain, with(beast("When this creature enters, if you attacked this turn, each opponent loses 4 life.", pt = "3/3")))
        faster(plain, with(beast("When this creature enters, if an opponent lost life this turn, each opponent loses 4 life.", pt = "3/3")))
        assertTrue(read(beast("When this creature enters, if you attacked this turn, draw a card.")).waits)
        assertFalse(read(beast("When this creature enters, draw a card.")).waits)
    }

    // Seven cards at the end of the turn.

    @Test
    fun handSize() {
        val scholar = card("Scholar", "Creature — Giant", "{2}", 2, "This creature's power and toughness are each equal to the number of cards in your hand.", "*/*", 12)
        val books = card("Books", "Sorcery", "{3}", 3, "Draw four cards.", qty = 14)
        fun hand(text: String) = with(aura(text, qty = 8), scholar, books)
        val seven = hand("")
        val free = hand("You have no maximum hand size.")
        faster(seven, free)
        faster(seven, hand("Your maximum hand size is increased by five."))
        // A creature that makes it two.
        fun thinker(text: String) = with(beast(text, qty = 8), scholar, books)
        faster(thinker("Your maximum hand size is two."), thinker(""))
        // The opponents' hands are nothing here.
        assertEquals(seven, hand("Each opponent's maximum hand size is reduced by four."))
    }

    @Test
    fun handSizeRead() {
        assertTrue(read(aura("Players have no maximum hand size.")).noHandMax)
        assertEquals(-3, read(aura("Your maximum hand size is reduced by three.")).handMore)
        assertEquals(11, read(aura("Your maximum hand size is eleven.")).handMax)
        assertEquals(1, read(spell("Draw three cards. You have no maximum hand size for the rest of the game.")).onEnter.handFree)
        assertEquals(2, read(spell("Draw three cards. You have no maximum hand size until your next turn.")).onEnter.handFree)
        assertTrue(read(card("Tower", "Land", "", 0, "You have no maximum hand size.\n{T}: Add {C}.", produced = "C")).noHandMax)
        assertFalse(read(aura("Each opponent's maximum hand size is reduced by one.")).let { it.noHandMax || it.handMore != 0 })
    }

    @Test
    fun aLandForTheBigHand() {
        fun hand(text: String) = with(card("Tower", "Land", "", 0, "$text{T}: Add {B}.", qty = 6, produced = "B"), card("Books", "Sorcery", "{3}", 3, "Draw four cards.", qty = 18),
            card("Scholar", "Creature — Giant", "{2}", 2, "This creature's power and toughness are each equal to the number of cards in your hand.", "*/*", 12))
        faster(hand(""), hand("You have no maximum hand size.\n"))
    }

    // The monarch.

    @Test
    fun theMonarchDraws() {
        val plain = with(aura(""), goats(), giants(10))
        val crown = with(aura("When this enchantment enters, you become the monarch."), goats(), giants(10))
        faster(plain, crown)
        // However it's given.
        faster(plain, with(spell("You become the monarch."), goats(), giants(10)))
        assertTrue(read(beast("Whenever this creature deals combat damage to a player, you become the monarch.")).onHit.crown)
        assertTrue(read(spell("Target player becomes the monarch.")).onEnter.crown)
        // Only what's sure.
        assertFalse(read(spell("Whenever one or more creatures you control deal combat damage to one or more players this turn, you become the monarch.")).onEnter.crown)
        assertFalse(read(beast("When this creature enters, exile target creature an opponent controls until an opponent becomes the monarch.")).onEnter.crown)
    }

    @Test
    fun asLongAsYoureTheMonarch() {
        val plain = with(aura(""))
        val lord = "As long as you're the monarch, creatures you control get +2/+0."
        assertEquals(plain, with(aura(lord)))
        faster(with(aura("When this enchantment enters, you become the monarch.")), with(aura("When this enchantment enters, you become the monarch.\n$lord")))
    }

    @Test
    fun theCrownIsWonBack() {
        val lord = "\nAs long as you're the monarch, creatures you control get +2/+0."
        val given = "When this enchantment enters, target opponent becomes the monarch."
        faster(with(aura(given)), with(aura(given + lord)))
        // Without a creature that hits them it stays theirs.
        val wall = card("Figurehead", "Legendary Creature — Wall", "{1}", 1, "Defender", "0/4", commander = true)
        val bolts = card("Bolt", "Sorcery", "{1}", 1, "Each opponent loses 3 life.", qty = 25)
        fun still(text: String) = WinOddsCalc.calculate(listOf(wall, aura(text), bolts, swamps()), "B", emptyList(), games = 200)!!.byTurn.sum()
        val drain = "\nAt the beginning of your end step, if you're the monarch, each opponent loses 3 life."
        val theirs = still(given + drain)
        faster(theirs, still("When this enchantment enters, you become the monarch.$drain"))
        assertEquals(theirs, still("$given\nAt the beginning of your end step, if you're the monarch, each opponent loses 9 life."))
    }

    @Test
    fun wheneverYouBecomeTheMonarch() {
        val crown = "When this enchantment enters, you become the monarch."
        faster(with(aura(crown)), with(aura("Whenever you become the monarch, each opponent loses 5 life.\n$crown")))
        assertEquals(with(aura("")), with(aura("Whenever you become the monarch, each opponent loses 5 life.")))
    }

    // The initiative and dungeons.

    @Test
    fun initiative() {
        val plain = with(aura(""))
        val taken = "When this enchantment enters, you take the initiative."
        faster(plain, with(aura(taken)))
        val lord = "As long as you have the initiative, creatures you control get +2/+0."
        assertEquals(plain, with(aura(lord)))
        faster(with(aura(taken)), with(aura("$taken\n$lord")))
    }

    @Test
    fun dungeons() {
        fun with(subject: StatsCard) = with(subject, goats(pt = "3/3"))
        val plain = with(aura(""))
        val venture = "At the beginning of your upkeep, venture into the dungeon."
        faster(plain, with(aura(venture)))
        val done = "Whenever you complete a dungeon, each opponent loses 10 life."
        assertEquals(plain, with(aura(done)))
        faster(with(aura(venture)), with(aura("$venture\n$done")))
        val lord = "As long as you've completed a dungeon, creatures you control get +3/+0."
        assertTrue(with(aura(lord)) <= plain)
        faster(with(aura(venture)), with(aura("$venture\n$lord")))
        faster(with(aura(venture)), with(aura("$venture\nRoom abilities of dungeons you own trigger an additional time.")))
        assertEquals(0, read(spell("Whenever you venture into the dungeon, draw a card.")).onEnter.venture)
    }

    // Extra steps.

    @Test
    fun extraUpkeeps() {
        val bell = "At the beginning of your upkeep, each opponent loses 1 life."
        val more = "At the beginning of enchanted player's first upkeep each turn, that player gets an additional upkeep step after this step."
        val plain = with(aura(bell))
        faster(plain, with(aura("$bell\n$more")))
        // An end step isn't an upkeep.
        val end = "At the beginning of your end step, each opponent loses 1 life."
        assertEquals(with(aura(end)), with(aura("$end\n$more")))
        faster(0, with(aura(end)))
        assertEquals(with(aura("")), with(aura(more)))
        faster(with(beast(), aura(bell), goats()), with(beast("Whenever this creature deals combat damage to a player, you get that many additional upkeep steps after this phase."), aura(bell), goats()))
    }

    @Test
    fun extraBeginningPhase() {
        val plain = with(beast(cost = "{4}"), giants(5))
        faster(plain, with(beast("At the beginning of each of your postcombat main phases, there is an additional beginning phase after this phase.", cost = "{4}"), giants(5)))
        faster(plain, with(beast("Whenever this creature deals combat damage to a player, there is an additional beginning phase after this phase.", cost = "{4}"), giants(5)))
    }

    @Test
    fun extraEndStep() {
        val end = "At the beginning of your end step, each opponent loses 1 life."
        val more = "At the beginning of your end step, you gain 1 life. Then if it's the first end step of the turn, there is an additional end step after this step."
        faster(with(aura(end), beast()), with(aura(end), beast(more)))
    }

    // The extra turn that loses the game.

    @Test
    fun onlyTheTurnThatWins() {
        val fortune = "Take an extra turn after this one. At the beginning of that turn's end step, you lose the game."
        val plain = with(spell(""), beast())
        val once = with(spell(fortune), beast())
        faster(plain, once)
        // Never cast when it wouldn't win: without creatures the deck wins as often as without it.
        val bolts = card("Bolt", "Sorcery", "{1}", 1, "Each opponent loses 1 life.", qty = 25)
        assertEquals(with(spell(""), bolts), with(spell(fortune), bolts))
        // With something that keeps us in the game it's an extra turn like any other.
        faster(with(spell(fortune), aura(""), beast(pt = "2/2")), with(spell(fortune), aura("You can't lose the game and your opponents can't win the game."), beast(pt = "2/2")))
        assertTrue(read(spell(fortune)).onEnter.doom)
        assertFalse(read(spell("Take an extra turn after this one.")).onEnter.doom)
    }
}
