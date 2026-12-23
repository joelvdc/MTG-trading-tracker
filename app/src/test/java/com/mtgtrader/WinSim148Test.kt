package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.148's combat: who may attack, extra combats that are really played, how hard creatures hit, one attacker or many, and a
 * whole new hand. Made-up cards, each with the condition met and not met.
 */
class WinSim148Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun goats(n: Int = 15, pt: String = "1/1") = card("Billy", "Creature — Goat", "{1}", 1, "", pt, n)
    private fun beast(text: String = "", pt: String = "4/4", qty: Int = 20, cost: String = "{2}") = card("Brute", "Creature — Beast", cost, 2, text, pt, qty)
    private fun aura(text: String, qty: Int = 4, cost: String = "{1}") = card("Banner", "Enchantment", cost, 1, text, qty = qty)

    private fun result(vararg cards: StatsCard) = WinOddsCalc.calculate(listOf(leader) + cards, "B", emptyList(), games = 200, keep = WinOddsCalc.KEEP_ALL)!!
    private fun speed(vararg cards: StatsCard): Int = result(*cards).byTurn.sum()
    private fun with(subject: StatsCard, vararg extra: StatsCard) = speed(subject, swamps(), *(if (extra.isEmpty()) arrayOf(goats()) else extra))
    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('B'), emptyList(), emptySet())
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    /** Who may attack. */

    @Test
    fun defendersStayHome() {
        val free = with(beast())
        val wall = with(beast("Defender"))
        faster(wall, free)
        // As slow as one without any power.
        assertEquals(with(beast(pt = "0/4")), wall)
        faster(wall, with(beast("Defender\nThis creature can attack as though it didn't have defender as long as you control a Goat.")))
        assertEquals(wall, with(beast("Defender\nThis creature can attack as though it didn't have defender as long as you control a Gate.")))
        faster(wall, with(beast("Defender\n{1}: This creature can attack this turn as though it didn't have defender.")))
    }

    @Test
    fun anotherCardLetsThemAttack() {
        val walls = with(aura(""), beast("Defender"))
        faster(walls, with(aura("Creatures you control with defender can attack as though they didn't have defender."), beast("Defender")))
        assertEquals(with(aura(""), goats()), with(aura("Creatures you control with defender can attack as though they didn't have defender."), goats()))
    }

    @Test
    fun cantAttackUnless() {
        val never = with(beast("This creature can't attack."))
        faster(never, with(beast("This creature can't attack unless you control a Goat.")))
        assertEquals(never, with(beast("This creature can't attack unless you control a Dragon.")))
        // Something the game doesn't know keeps it home too.
        assertEquals(never, with(beast("This creature can't attack unless defending player controls an Island.")))
        assertTrue(read(beast("This creature can't attack unless defending player controls an Island.")).noAttack)
        faster(never, with(beast("This creature can't attack or block alone.")))
        // The commander is the only other one.
        fun alone(text: String) = with(beast(text), swamps(20))
        faster(alone("This creature can't attack unless at least three other creatures attack."), alone(""))
    }

    @Test
    fun othersKeptHome() {
        // On a creature: as a card that only holds back, it would never be cast.
        val moat = "Creatures without flying can't attack."
        faster(with(beast(moat)), with(beast()))
        faster(with(beast(moat)), with(beast("Flying\n$moat")))
        val leviathan = read(card("Depth", "Creature — Leviathan", "{8}", 8, "Islandwalk\nCreatures without flying or islandwalk can't attack.", "8/8"))
        assertTrue(leviathan.islandwalk)
        assertEquals(listOf(listOf("creature", "nonflying", "nonislandwalk")), leviathan.gives.single().who!!.kinds)
    }

    /** Extra combats. */

    private fun rush(text: String, cost: String = "{3}") = card("Rush", "Sorcery", cost, 3, text, qty = 8)

    @Test
    fun extraCombatNeedsUntappedCreatures() {
        val none = with(rush(""), beast(qty = 15))
        val tapped = with(rush("After this main phase, there is an additional combat phase followed by an additional main phase."), beast(qty = 15))
        assertEquals("nothing untaps, nothing attacks again", none, tapped)
        val all = with(rush("Untap all creatures that attacked this turn. After this main phase, there is an additional combat phase followed by an additional main phase."), beast(qty = 15))
        faster(none, all)
        // Vigilance attacks again by itself.
        faster(with(rush(""), beast("Vigilance", qty = 15)), with(rush("After this main phase, there is an additional combat phase followed by an additional main phase."), beast("Vigilance", qty = 15)))
    }

    @Test
    fun attackTriggersComeAgain() {
        fun raid(text: String) = with(rush("Untap all creatures you control. After this phase, there is an additional combat phase."), beast(text, "1/1", 15))
        fun once(text: String) = with(rush(""), beast(text, "1/1", 15))
        val trigger = "Whenever this creature attacks, each opponent loses 2 life."
        assertTrue(raid(trigger) - once(trigger) > 0)
        // Only the first time each turn: the second combat brings the hits alone.
        faster(raid("Whenever this creature attacks for the first time each turn, each opponent loses 2 life."), raid(trigger))
    }

    @Test
    fun onlyInTheFirstCombat() {
        fun blade(condition: String) = beast("Whenever this creature attacks, ${condition}untap it. After this phase, there is an additional combat phase.", "2/2")
        val one = with(blade("if it's the first combat phase of the turn, "))
        faster(with(beast(pt = "2/2")), one)
        // Without that condition it goes round, up to the limit, and still ends.
        faster(one, with(blade("")))
    }

    @Test
    fun anotherCombatPaidFor() {
        fun engine(cost: String) = aura("$cost: Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase. Activate only as a sorcery.")
        val none = with(aura(""), beast(qty = 15))
        faster(none, with(engine("{2}"), beast(qty = 15)))
        assertEquals(none, with(engine("{30}"), beast(qty = 15)))
    }

    /** How hard. */

    @Test
    fun strikes() {
        val single = with(beast(pt = "2/2"))
        val double = with(beast("Double strike", "2/2"))
        faster(single, double)
        faster(double, with(beast("Triple strike", "2/2")))
        faster(with(rush("", "{1}"), beast()), with(rush("Target creature gains double strike until end of turn.", "{1}"), beast()))
        val team = with(aura(""), beast(pt = "2/2"))
        faster(team, with(aura("Creatures you control have double strike."), beast(pt = "2/2")))
        assertEquals(team, with(aura("Dragons you control have double strike."), beast(pt = "2/2")))
        assertEquals(3, read(rush("Target creature gains triple strike until end of turn.")).onEnter.strikes)
    }

    @Test
    fun strikeWithACondition() {
        val single = with(beast(pt = "2/2"))
        faster(single, with(beast("This creature has double strike as long as you control a Goat.", "2/2")))
        assertEquals(single, with(beast("This creature has double strike as long as you control a Dragon.", "2/2")))
    }

    @Test
    fun damageByToughness() {
        val rule = "Each creature you control assigns combat damage equal to its toughness rather than its power."
        val none = with(aura(""), beast(pt = "0/5"))
        faster(none, with(aura(rule), beast(pt = "0/5")))
        // Never for more than the toughness: 5/1 hits for one.
        faster(with(aura(rule), beast(pt = "5/1")), with(aura(""), beast(pt = "5/1")))
        val more = "Each creature you control with toughness greater than its power assigns combat damage equal to its toughness rather than its power."
        assertEquals(with(aura(""), beast(pt = "5/1")), with(aura(more), beast(pt = "5/1")))
        faster(none, with(aura(more), beast(pt = "0/5")))
        // A wall still needs leave to attack.
        assertEquals(with(aura(""), beast("Defender", "0/5")), with(aura(rule), beast("Defender", "0/5")))
        faster(with(aura(rule), beast("Defender", "0/5")), with(aura("Each creature you control with defender assigns combat damage equal to its toughness rather than its power and can attack as though it didn't have defender."), beast("Defender", "0/5")))
    }

    @Test
    fun powerDoubled() {
        val none = with(aura(""), beast(pt = "3/3"))
        faster(none, with(aura("At the beginning of each combat, double the power and toughness of each creature you control until end of turn."), beast(pt = "3/3")))
        // Twice nothing is nothing.
        val zero = "At the beginning of each combat, double the power of each creature you control until end of turn."
        faster(with(aura(zero), beast(pt = "0/3")), with(aura(zero), beast(pt = "3/3")))
    }

    /** One or many. */

    @Test
    fun attackingAlone() {
        val none = with(aura(""), goats(20))
        val alone = with(aura("Whenever a creature you control attacks alone, it gets +10/+0 until end of turn."), goats(20))
        faster(none, alone)
        // Not when all of them together do more.
        val strong = with(aura(""), beast(pt = "6/6"))
        assertTrue(with(aura("Whenever a creature you control attacks alone, it gets +1/+0 until end of turn."), beast(pt = "6/6")) >= strong)
        assertEquals(none, with(aura("Whenever a Dragon you control attacks alone, it gets +10/+0 until end of turn."), goats(20)))
    }

    @Test
    fun exalted() {
        assertEquals(1, read(beast("Exalted")).exalted)
        faster(with(beast(pt = "0/1"), swamps(1)), with(beast("Exalted", "0/1"), swamps(1)))
        val pump = read(aura("Whenever a creature you control attacks alone, it gets +1/+0 until end of turn for each Goat you control."))
        // Counted once, not once more for the "+1".
        assertEquals(0, pump.reactions.single().does.itPump)
        assertTrue(pump.reactions.single().does.amountIt)
    }

    @Test
    fun attackingWithMany() {
        fun flag(n: String) = aura("Whenever you attack with $n or more creatures, each opponent loses 3 life.")
        val none = with(aura(""), goats(20))
        val two = with(flag("two"), goats(20))
        val four = with(flag("four"), goats(20))
        faster(none, two)
        faster(four, two)
        assertEquals(none, with(aura("Whenever you attack with two or more Dragons, each opponent loses 3 life."), goats(20)))
        val brute = beast("Whenever this creature and at least two other creatures attack, each opponent loses 3 life.", "1/1", 8)
        fun battalion(other: StatsCard) = speed(brute, swamps(), other)
        assertTrue(read(beast("Whenever this creature and at least two other creatures attack, draw a card.")).onMany.single().n == 3)
        faster(battalion(card("Rock", "Artifact", "{1}", 1, qty = 20)), battalion(goats(20)))
    }

    @Test
    fun exert() {
        val none = with(beast(pt = "2/2"))
        // It misses the next attack, so a small pump isn't worth it and a big effect is.
        assertTrue(with(beast("You may exert this creature as it attacks. When you do, it gets +1/+1 until end of turn.", "2/2")) >= none)
        faster(none, with(beast("You may exert this creature as it attacks. When you do, each opponent loses 5 life.", "2/2")))
        val again = read(beast("If this creature hasn't been exerted this turn, you may exert it as it attacks. When you do, untap all other creatures you control and after this phase, there is an additional combat phase."))
        assertTrue(again.exertDoes!!.extraCombat)
    }

    @Test
    fun vigilanceAttacksAndTaps() {
        val ability = "{T}: This creature deals 1 damage to each opponent."
        val one = with(beast(ability, "4/4"))
        val both = with(beast("Vigilance\n$ability", "4/4"))
        faster(one, both)
        assertEquals(with(beast(pt = "4/4")), with(beast("Vigilance", "4/4")))
    }

    /** A whole new hand. */

    private fun wheel(text: String, cost: String = "{2}") = card("Turn", "Sorcery", cost, 2, text, qty = 8)

    @Test
    fun drawingSeven() {
        val none = with(wheel(""), goats(30, "2/2"))
        faster(none, with(wheel("Draw seven cards."), goats(30, "2/2")))
        faster(none, with(wheel("Each player discards their hand, then draws seven cards."), goats(30, "2/2")))
        faster(none, with(wheel("Each player shuffles their hand and graveyard into their library, then draws seven cards."), goats(30, "2/2")))
        assertEquals(7, read(beast("Pay 7 life: Draw seven cards.")).activated.single().draw)
    }

    @Test
    fun noNewHandForFewerCards() {
        // One card for a whole hand: only with an empty one, and then it isn't worth two cards.
        assertEquals(with(wheel(""), goats(30, "2/2")), with(wheel("Discard your hand, then draw a card."), goats(30, "2/2")))
        val w = read(wheel("Each player discards their hand, then draws seven cards.")).onEnter
        assertEquals(7, w.wheelDraw)
        assertTrue(w.wheelAll)
        assertEquals(0, w.draw)
        assertFalse(read(wheel("Draw seven cards.")).onEnter.wheel > 0)
    }

    @Test
    fun discardingTheHandSetsThingsOff() {
        val payoff = aura("Whenever you discard a card, each opponent loses 1 life.", 8)
        val plain = speed(wheel("Draw seven cards.", "{9}"), swamps(), payoff, goats(20))
        faster(plain, speed(wheel("Discard your hand, then draw seven cards."), swamps(), payoff, goats(20)))
    }

    @Test
    fun drawsForEveryone() {
        val punish = aura("Whenever an opponent draws a card, that player loses 1 life.", 8)
        val mine = speed(wheel("Discard your hand, then draw seven cards."), swamps(), punish, goats(20))
        faster(mine, speed(wheel("Each player discards their hand, then draws seven cards."), swamps(), punish, goats(20)))
    }

    @Test
    fun notFromTheBattlefield() {
        val dragon = read(beast("{5}, Exile this card from your graveyard: Each player discards their hand, then draws seven cards."))
        assertTrue(dragon.activated.none { it.wheel > 0 })
        assertEquals(1, read(beast("{B}, Discard your hand: Draw three cards.")).activated.size)
    }

    /** Nothing taken from an opponent counts as ours to untap. */
    @Test
    fun takenCreatures() {
        assertEquals(0, read(rush("Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")).onEnter.untap)
    }
}
