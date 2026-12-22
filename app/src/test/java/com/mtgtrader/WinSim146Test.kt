package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.146's own life total: what cards cost of it, what looks at it and what losing it sets off. Opponents never touch it.
 * Made-up cards, each with the condition met and not met.
 */
class WinSim146Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun goats(n: Int = 15) = card("Billy", "Creature — Goat", "{1}", 1, "", "1/1", n)
    private val beast = "Creature — Beast"

    private fun result(vararg cards: StatsCard) = WinOddsCalc.calculate(listOf(leader) + cards, "B", emptyList(), games = 200)!!
    private fun speed(vararg cards: StatsCard): Int = result(*cards).byTurn.sum()
    private fun with(subject: StatsCard, vararg extra: StatsCard) = speed(subject, swamps(), *(if (extra.isEmpty()) arrayOf(goats()) else extra))
    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('B'), emptyList(), emptySet())
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    private fun machine(text: String, cost: String = "{2}", qty: Int = 20) = card("Engine", "Artifact", cost, 2, text, qty = qty)

    /** Costs. */

    @Test
    fun lifePaidForAnAbility() {
        val none = with(machine(""))
        // One life at a time down to 1, never 40 at once.
        faster(none, with(machine("Pay 5 life: This artifact deals 5 damage to each opponent.")))
        assertEquals(none, with(machine("Pay 40 life: This artifact deals 5 damage to each opponent.")))
        assertEquals(5, read(machine("{1}, Pay 5 life: Draw a card.")).activated.single().payLife)
        assertTrue(read(machine("Pay 2 life: This artifact deals 1 damage to each opponent. Activate only once each turn.")).activated.single().oncePerTurn)
    }

    @Test
    fun allButTheLastLife() {
        // The last life is never paid: at 0 the game is lost before anything happens.
        val none = with(machine(""))
        faster(none, with(machine("Pay 39 life: This artifact deals 40 damage to each opponent.")))
        assertEquals(none, with(machine("Pay 40 life: This artifact deals 40 damage to each opponent.")))
    }

    @Test
    fun lifePaidForASpell() {
        fun bolt(life: String) = card("Zap", "Sorcery", "{B}", 1, "As an additional cost to cast this spell, pay $life life.\nZap deals 10 damage to each opponent.", qty = 20)
        val none = with(card("Zap", "Sorcery", "{B}", 1, "", qty = 20))
        faster(none, with(bolt("3")))
        assertEquals(none, with(bolt("40")))
        // Four at 13 life don't fit in 40.
        faster(with(bolt("13")), with(bolt("3")))
        assertEquals(4, read(card("Zap", "Sorcery", "{B}", 1, "As an additional cost to cast this spell, sacrifice a creature or pay 4 life.\nDraw two cards.")).payLife)
    }

    @Test
    fun phyrexianMana() {
        val spell = card("Zap", "Sorcery", "{B/P}{B/P}", 2, "Zap deals 1 damage to each opponent.", qty = 1)
        assertEquals(2, read(spell).phyrexian.size)
        assertTrue(read(spell).takesLife)
        assertTrue(read(card("Zap", "Sorcery", "{B}{B}", 2, "Draw a card.")).phyrexian.isEmpty())
        // Paid with life while there is some: as fast as a free spell, until the life runs out.
        fun zap(cost: String) = card("Zap", "Sorcery", cost, 2, "Zap deals 10 damage to each opponent.", qty = 20)
        faster(with(zap("{B}{B}{B}{B}")), with(zap("{B/P}{B/P}{B/P}{B/P}")))
    }

    @Test
    fun lifeInsteadOfColouredMana() {
        fun king(text: String) = card("Regent", beast, "{2}", 2, text, "2/2", 20)
        val heavy = card("Hulk", beast, "{B}{B}{B}{B}{B}{B}", 6, "", "6/6", 15)
        faster(with(king(""), heavy), with(king("For each {B} in a cost, you may pay 2 life rather than pay that mana."), heavy))
        faster(with(king(""), heavy), with(king("As an additional cost to cast black permanent spells, you may pay 2 life. Those spells cost {B} less to cast if you paid life this way."), heavy))
        // Of another colour it does nothing.
        assertEquals(with(king(""), heavy), with(king("For each {R} in a cost, you may pay 2 life rather than pay that mana."), heavy))
    }

    @Test
    fun landsThatCostLife() {
        assertEquals(2, read(card("Vault", "Land — Swamp", "", 0, "({T}: Add {B}.)\nAs this land enters, you may pay 2 life. If you don't, it enters tapped.", produced = "B")).enterLife)
        assertEquals(1, read(card("Reef", "Land", "", 0, "{T}: Add {C}.\n{T}: Add {B}. This land deals 1 damage to you.", produced = "BC")).pain)
        assertEquals(0, read(card("Reef", "Land", "", 0, "{T}: Add {B}.", produced = "B")).pain)
        assertEquals(1, read(card("Delta", "Land", "", 0, "{T}, Pay 1 life, Sacrifice this land: Search your library for a Swamp card, put it onto the battlefield, then shuffle.")).fetchLife)
    }

    /** Losses. */

    @Test
    fun ownLossCanLoseTheGame() {
        // Four upkeeps of 12 are more than 40; with a card that keeps us in the game it doesn't matter.
        fun drain(n: Int) = card("Leech", beast, "{1}", 1, "At the beginning of your upkeep, you lose $n life.", "4/4", 20)
        faster(with(drain(12)), with(drain(0)))
        val saint = card("Saint", beast, "{2}", 2, "You can't lose the game and your opponents can't win the game.", "2/2", 20)
        faster(with(drain(6), goats(20)), with(drain(6), saint))
    }

    @Test
    fun lossesAreRead() {
        fun spell(text: String) = read(card("Pact", "Sorcery", "{B}", 1, text)).onEnter
        assertEquals(2, spell("You draw two cards and you lose 2 life.").loseLife)
        assertEquals(3, spell("Pact deals 3 damage to each creature and each player.").loseLife)
        assertTrue(spell("You draw four cards and you lose half your life, rounded up.").loseHalf)
        assertTrue(spell("Put target creature card from a graveyard onto the battlefield under your control. You lose life equal to its mana value.").loseValue)
        // What opponents lose, what's in doubt and what would happen instead isn't ours.
        assertFalse(spell("Each opponent loses 2 life.").loses)
        assertFalse(spell("Target player loses 2 life.").loses)
        assertFalse(spell("Draw a card. You lose 2 life unless you control a Pirate.").loses)
        assertFalse(spell("Pact deals 3 damage to any target.").loses)
        assertEquals(1, read(card("Seer", beast, "{2}", 2, "Whenever this creature attacks, you draw a card and you lose 1 life.", "2/2")).onAttack.loseLife)
    }

    @Test
    fun broughtBackForItsManaValue() {
        // Each costs 11 life: three times, never a fourth that would lose the game. One of 45 isn't brought back at all.
        val looter = card("Looter", "Legendary Creature — Human", "{B}", 1, "{T}: Draw a card, then discard a card.", "0/1", commander = true)
        fun fatty(value: Int) = card("Fatty", "Creature — Horror", "{${value - 2}}{B}{B}", value, "", "20/20", 20)
        fun raise(text: String) = card("Raise", "Sorcery", "{B}", 1, text, qty = 20)
        val real = "Put target creature card from a graveyard onto the battlefield under your control. You lose life equal to that card's mana value."
        fun run(value: Int, text: String) = WinOddsCalc.calculate(listOf(looter, fatty(value), raise(text), swamps(39)), "B", emptyList(), games = 200)!!.byTurn
        assertTrue(run(11, real)[7] > run(11, "")[7] + 20)
        assertTrue(run(11, real).last() >= 95)
        assertEquals(run(45, ""), run(45, real))
    }

    /** What looks at the life total. */

    @Test
    fun enoughLifeWins() {
        fun monk(n: Int) = card("Abbot", "Enchantment", "{4}", 4, "At the beginning of your upkeep, if you have $n or more life, you win the game.", qty = 10)
        val none = with(card("Abbot", "Enchantment", "{4}", 4, "", qty = 10))
        faster(none, with(monk(40)))
        assertEquals(none, with(monk(50)))
        // Gained life gets there.
        val balm = card("Balm", "Sorcery", "{1}", 1, "You gain 5 life.", qty = 15)
        faster(with(monk(50), goats()), with(monk(50), goats(), balm))
        assertTrue(result(monk(40), swamps(), goats()).byTurn.last() > 0)
    }

    @Test
    fun lifeIsKeptForWhatAsksForIt() {
        // With the card that wins at 40 life at hand (the commander here), none of it is paid.
        val monk = card("Abbot", "Legendary Creature — Human", "{6}", 6, "At the beginning of your upkeep, if you have 40 or more life, you win the game.", "0/4", commander = true)
        val pump = card("Imp", beast, "{1}", 1, "Pay 1 life: This creature gets +1/+0 until end of turn. Activate only once each turn.", "1/1", 15)
        val plain = card("Imp", beast, "{1}", 1, "", "1/1", 15)
        fun led(imps: StatsCard) = WinOddsCalc.calculate(listOf(monk, swamps(), imps), "B", emptyList(), games = 200)!!.byTurn.sum()
        faster(0, led(plain))
        assertEquals(led(plain), led(pump))
    }

    @Test
    fun attackedPlayerLosesAtEnoughLife() {
        fun seraph(more: Int) = card("Seraph", "Creature — Angel", "{3}", 3, "At the beginning of your end step, if you have at least $more life more than your starting life total, each player this creature attacked this turn loses the game.", "1/4", 15)
        val balm = card("Balm", "Sorcery", "{1}", 1, "You gain 5 life.", qty = 15)
        faster(with(seraph(500), balm), with(seraph(5), balm))
    }

    @Test
    fun moreOrLessLifeThan() {
        fun guard(condition: String) = card("Guard", beast, "{2}", 2, "As long as $condition, this creature gets +5/+5.", "1/1", 20)
        val none = with(card("Guard", beast, "{2}", 2, "", "1/1", 20))
        faster(none, with(guard("you have 30 or more life")))
        assertEquals(none, with(guard("you have 45 or more life")))
        assertEquals(none, with(guard("you have 10 or less life")))
        assertEquals(WinOddsCalc.Check.LIFE_MOST, WinOddsCalc.needOf("you have 10 or less life")!!.check)
        assertEquals(20, WinOddsCalc.needOf("your life total is less than or equal to half your starting life total")!!.n)
        assertEquals(41, WinOddsCalc.needOf("your life total is greater than your starting life total")!!.n)
    }

    @Test
    fun powerEqualToLife() {
        fun avatar(text: String, pt: String) = card("Avatar", beast, "{4}", 4, text, pt, 15)
        faster(with(avatar("", "7/7")), with(avatar("This creature's power and toughness are each equal to your life total.", "*/*")))
        // Smaller for each life: not cast while it would die.
        val shadow = card("Shade", beast, "{B}", 1, "This creature gets -X/-X, where X is your life total.", "13/13", 15)
        assertEquals(with(card("Shade", "Enchantment", "{B}", 1, "", qty = 15)), with(shadow))
    }

    @Test
    fun doublingAndSwapping() {
        assertTrue(read(card("Boon", "Sorcery", "{3}", 3, "Double your life total.")).onEnter.doubleLife)
        assertEquals(40, read(card("Boon", "Sorcery", "{3}", 3, "Your life total becomes equal to your starting life total.")).onEnter.lifeTo)
        assertEquals(10, read(card("Boon", "Sorcery", "{3}", 3, "Your life total becomes 10.")).onEnter.lifeTo)
        fun swap(text: String) = card("Trade", "Sorcery", "{2}", 2, text, qty = 10)
        val burn = card("Pyre", "Sorcery", "{B}", 1, "You lose 12 life.\nPyre deals 6 damage to each opponent.", qty = 20)
        val brutes = card("Brute", beast, "{1}{B}", 2, "", "4/4", 10)
        faster(with(swap(""), burn, brutes), with(swap("Exchange life totals with target opponent."), burn, brutes))
    }

    /** What losing life sets off. */

    @Test
    fun losingLifeSetsOff() {
        val bleed = card("Bleed", "Sorcery", "{B}", 1, "You draw a card and you lose 3 life.", qty = 10)
        fun demon(text: String) = card("Fiend", beast, "{2}", 2, text, "2/2", 20)
        val draws = "Whenever you lose life, draw that many cards."
        val hits = "Whenever you lose life, each opponent loses that much life."
        faster(with(demon(""), bleed), with(demon(hits), bleed))
        // Nothing takes life: nothing happens.
        assertEquals(with(demon("")), with(demon(hits)))
        assertEquals(WinOddsCalc.Gives.DRAW, read(demon(draws)).loseGives)
        assertTrue(read(demon("Whenever you lose life for the first time each turn, put a +1/+1 counter on this creature.")).onLose.oncePerTurn)
        // Losing something for each life is not a gain.
        assertFalse(read(demon("Whenever you lose life, sacrifice a permanent for each 1 life you lost.")).onLose.any)
    }

    @Test
    fun lifeLostThisTurn() {
        val bleed = card("Bleed", "Sorcery", "{B}", 1, "You draw a card and you lose 5 life.", qty = 15)
        fun knight(text: String) = card("Knight", beast, "{2}", 2, text, "2/2", 20)
        val grows = "This creature gets +X/+0, where X is the amount of life you've lost this turn."
        faster(with(knight(""), bleed), with(knight(grows), bleed))
        assertEquals(with(knight("")), with(knight(grows)))
    }

    @Test
    fun lifeThatCantChange() {
        val lock = "Your life total can't change."
        val none = with(machine(""))
        faster(none, with(machine("Pay 5 life: This artifact deals 5 damage to each opponent.")))
        assertEquals(none, with(machine("$lock\nPay 5 life: This artifact deals 5 damage to each opponent.")))
    }

    @Test
    fun cardsForLife() {
        val haul = "Skip your draw step.\nAt the beginning of your end step, you may pay any amount of life. If you do, draw that many cards."
        val rats = card("Rat", beast, "{B}", 1, "", "2/2", 30)
        faster(with(machine("", "{B}{B}{B}", 8), rats), with(machine(haul, "{B}{B}{B}", 8), rats))
        val delve = "Reveal the top card of your library and put that card into your hand. You lose life equal to its mana value. You may repeat this process any number of times."
        assertTrue(read(card("Delve", "Instant", "{3}{B}{B}", 5, delve)).onEnter.digLife)
        val top = "You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost."
        val hulks = card("Hulk", beast, "{5}{B}", 6, "", "9/9", 30)
        faster(with(machine("", "{3}", 6), hulks), with(machine(top, "{3}", 6), hulks))
    }
}
