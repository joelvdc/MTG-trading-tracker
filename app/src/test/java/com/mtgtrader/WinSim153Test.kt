package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.153's cards the win turn couldn't read before: free and cheaper spells, cards played from exile and the graveyard,
 * creatures from the library, attack and hit triggers, haste for a group, energy, experience counters, creatures that come
 * back, mana for life or cards, untappers and lands that work together. Made-up cards, each with its condition met and not
 * met.
 */
class WinSim153Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun goats(n: Int = 15, pt: String = "1/1") = card("Billy", "Creature — Goat", "{1}", 1, "", pt, n)
    private fun beast(text: String = "", pt: String = "4/4", qty: Int = 20, cost: String = "{2}") = card("Brute", "Creature — Beast", cost, 2, text, pt, qty)
    private fun giants(qty: Int = 20) = card("Colossus", "Creature — Giant", "{6}", 6, "", "7/7", qty)
    private fun aura(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Banner", "Enchantment", cost, cmc, text, qty = qty)
    private fun gadget(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Widget", "Artifact", cost, cmc, text, qty = qty)
    private fun spell(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Trick", "Sorcery", cost, cmc, text, qty = qty)
    private fun land(text: String, qty: Int = 10, produced: String = "B") = card("Old Hill", "Land", "", 0, text, qty = qty, produced = produced)

    private fun result(vararg cards: StatsCard) = WinOddsCalc.calculate(listOf(leader) + cards, "B", emptyList(), games = 200)!!
    private fun speed(vararg cards: StatsCard): Int = result(*cards).byTurn.sum()
    private fun with(subject: StatsCard, vararg extra: StatsCard) = speed(subject, swamps(), *(if (extra.isEmpty()) arrayOf(goats()) else extra))
    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('B'), emptyList(), emptySet())
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    // Attacking and hitting.

    @Test
    fun manaForTheAttackingPower() {
        val text = "Whenever this creature attacks, add X mana in any combination of colors, where X is the total power of attacking creatures. Spend this mana only to cast spells. Until end of turn, you don't lose this mana as steps and phases end."
        faster(with(beast(), giants()), with(beast(text), giants()))
        // Nothing to spend it on.
        assertTrue(with(beast(text), swamps(30)) <= with(beast(), swamps(30)) + 40)
    }

    @Test
    fun theTopCardsManaValueFromAKind() {
        fun ninja(kind: String) = with(beast("Whenever a $kind you control deals combat damage to a player, reveal the top card of your library and put that card into your hand. Each opponent loses life equal to that card's mana value.", "2/2"), giants())
        faster(ninja("Ninja"), ninja("Beast"))
        val does = read(beast("Whenever a Beast you control deals combat damage to a player, reveal the top card of your library and put that card into your hand. Each opponent loses life equal to that card's mana value.")).reactions.single().does
        assertTrue(does.topDrain && !does.topDrainGain)
    }

    @Test
    fun poisonFromAKind() {
        fun snake(kind: String) = with(beast("Whenever a creature you control with $kind deals combat damage to a player, that player gets two poison counters.\nDeathtouch", "1/1"))
        faster(snake("trample"), snake("deathtouch"))
    }

    // Haste.

    @Test
    fun hasteForAGroup() {
        val plain = with(aura(""), beast())
        faster(plain, with(aura("Creatures you control have haste."), beast()))
        assertTrue(with(aura("Creature tokens you control have haste."), beast()) <= plain)
        val tokens = beast("When this creature enters, create two 3/3 green Elephant creature tokens.", "0/1")
        faster(with(aura(""), tokens), with(aura("Creature tokens you control have haste."), tokens))
    }

    @Test
    fun hasteForItself() {
        val big = "6/6"
        faster(with(beast("", big)), with(beast("{B}: This creature gains haste until end of turn.", big)))
        assertEquals(with(beast("", big)), with(beast("{9}{B}{B}{B}{B}{B}: This creature gains haste until end of turn.", big)))
    }

    // Counters of ours.

    @Test
    fun energyPaysForAbilities() {
        val pay = "{T}, Pay {E}{E}: Draw a card."
        val none = with(gadget(pay), giants())
        faster(none, with(gadget("At the beginning of your upkeep, you get {E}{E}.\n$pay"), giants()))
        assertTrue(with(gadget(""), giants()) + 20 >= none)
        val gives = read(gadget("When this artifact enters, you get {E}{E}{E}.\n$pay"))
        assertEquals(3, gives.onEnter.energy)
        assertEquals(2, gives.taps.single().payEnergy)
    }

    @Test
    fun experienceCounters() {
        val grows = "This creature gets +1/+1 for each experience counter you have."
        val none = with(beast(grows, "1/1"))
        faster(none, with(beast("Whenever you attack, you get an experience counter.\n$grows", "1/1")))
        val meren = "At the beginning of your end step, choose target creature card in your graveyard. If that card's mana value is less than or equal to the number of experience counters you have, return it to the battlefield. Otherwise, put it into your hand."
        val mill = gadget("{T}: Mill two cards.", 10)
        faster(with(beast("Whenever a creature you control enters, you get an experience counter."), mill, giants()), with(beast("Whenever a creature you control enters, you get an experience counter.\n$meren"), mill, giants()))
    }

    // Creatures that come back.

    @Test
    fun creaturesComeBackWhenTheyDie() {
        val drain = aura("Whenever a creature you control dies, each opponent loses 1 life.", 10)
        fun wolf(text: String) = speed(drain, gadget("{T}, Sacrifice a creature: Draw a card.", 10), swamps(), beast(text, "1/1"))
        faster(wolf(""), wolf("Undying"))
        faster(wolf(""), wolf("Persist"))
        assertEquals(WinOddsCalc.BackHow.UNDYING, read(beast("Undying")).dieBack)
        assertEquals(WinOddsCalc.BackHow.PERSIST, read(beast("Haste, persist")).dieBack)
    }

    @Test
    fun othersComeBackToo() {
        val out = gadget("{T}, Sacrifice a creature: Draw a card.", 10)
        fun moth(kind: String) = speed(aura("Whenever a creature you control dies, each opponent loses 1 life.", 10), out, swamps(), beast(kind, "1/1"), goats(20))
        val plain = moth("")
        faster(plain, moth("Whenever a creature you control without flying dies, return it to the battlefield under its owner's control with a flying counter on it."))
        faster(plain, moth("Whenever another nontoken creature you control dies, return that card to the battlefield under your control at the beginning of the next end step."))
        assertTrue(moth("Whenever a Dragon you control without flying dies, return it to the battlefield under its owner's control with a flying counter on it.") <= plain + 30)
    }

    // Mana for something else.

    @Test
    fun manaForLifeAndCards() {
        val plain = with(beast(), giants())
        faster(plain, with(beast("Pay 2 life: Add {B}."), giants()))
        assertTrue(with(beast("Pay 30 life: Add {B}."), giants()) <= plain)
        faster(plain, with(beast("Discard a card: Add {B}{B}."), giants()))
    }

    @Test
    fun manaForCountersAndTappedPermanents() {
        val plain = with(beast("", "1/1"), giants())
        faster(plain, with(beast("This creature enters with three +1/+1 counters on it.\nRemove a +1/+1 counter from this creature: Add {B}{B}.", "1/1"), giants()))
        assertTrue(plain >= with(beast("Remove a +1/+1 counter from this creature: Add {B}{B}.", "1/1"), giants()))
        faster(speed(gadget(""), swamps(), goats(), giants()), speed(gadget("Tap two untapped Goats you control: Add {B}{B}."), swamps(), goats(), giants()))
        assertTrue(speed(gadget(""), swamps(), goats(), giants()) >= speed(gadget("Tap two untapped Elves you control: Add {B}{B}."), swamps(), goats(), giants()))
    }

    @Test
    fun untappingWhatMakesMostMana() {
        val titans = card("Titan", "Creature — Giant", "{10}", 10, "", "20/20", qty = 20)
        fun key(rock: String) = speed(gadget("{1}, {T}: Untap target artifact."), card("Rock", "Artifact", "{2}", 2, "{T}: Add $rock.", qty = 16, produced = "C"), swamps(30), titans)
        fun none(rock: String) = speed(gadget(""), card("Rock", "Artifact", "{2}", 2, "{T}: Add $rock.", qty = 16, produced = "C"), swamps(30), titans)
        faster(none("{C}{C}{C}"), key("{C}{C}{C}"))
        assertTrue(key("{C}") <= none("{C}"))
    }

    // Lands.

    @Test
    fun landsThatWorkTogether() {
        fun part(name: String, a: String, b: String, n: Int, text: Boolean = true) = card(name, "Land — Urza's ${name.removePrefix("Urza's ")}", "", 0,
            "{T}: Add {C}." + if (text) " If you control an Urza's $a and an Urza's $b, add ${"{C}".repeat(n)} instead." else "", qty = 13, produced = "C")
        fun deck(text: Boolean, all: Boolean) = speed(part("Urza's Mine", "Power-Plant", "Tower", 2, text), part("Urza's Power-Plant", "Mine", "Tower", 2, text),
            if (all) part("Urza's Tower", "Mine", "Power-Plant", 3, text) else card("Wastes", "Basic Land", "", 0, "{T}: Add {C}.", qty = 13, produced = "C"), giants(30))
        faster(deck(false, true), deck(true, true))
        assertEquals(deck(false, false), deck(true, false))
    }

    @Test
    fun aLandThatBecomesACreature() {
        fun depths(n: String, qty: Int = 8) = speed(card("Cold Hole", "Legendary Land", "", 0, "Cold Hole enters with $n ice counters on it.\n{3}: Remove an ice counter from Cold Hole.\nWhen Cold Hole has no ice counters on it, sacrifice it. If you do, create Marit Lage, a legendary 20/20 black Avatar creature token with flying and indestructible.", qty = qty, produced = ""), swamps(32), goats())
        faster(depths("ten"), depths("two"))
        val copy = land("{T}: Add {B}.\n{2}, {T}: This land becomes a copy of target land, except it has this ability.", 10)
        val hole = card("Cold Hole", "Legendary Land", "", 0, "Cold Hole enters with ten ice counters on it.\n{3}: Remove an ice counter from Cold Hole.\nWhen Cold Hole has no ice counters on it, sacrifice it. If you do, create Marit Lage, a legendary 20/20 black Avatar creature token with flying and indestructible.", qty = 8)
        faster(speed(hole, land("{T}: Add {B}.", 10), swamps(22), goats()), speed(hole, copy, swamps(22), goats()))
    }

    // Copies.

    @Test
    fun copyingASpell() {
        fun fork(text: String) = speed(gadget(text), swamps(), spell("Each opponent loses 4 life.", 20, "{2}", 2))
        faster(fork(""), fork("{2}, {T}: Copy target instant or sorcery spell you control. You may choose new targets for the copy."))
        assertTrue(fork("") + 5 >= fork("{9}{B}{B}{B}{B}{B}, {T}: Copy target instant or sorcery spell you control."))
    }

    // Free and cheaper spells.

    @Test
    fun spellsForASacrifice() {
        fun flare(kind: String) = with(spell("You may sacrifice a $kind rather than pay this spell's mana cost.\nDraw three cards.", 12, "{5}{B}", 6), goats(20), giants())
        faster(flare("Dragon"), flare("Goat"))
    }

    @Test
    fun spellsWithXInTheCost() {
        fun x(text: String) = with(card("Trick", "Sorcery", "{X}{B}", 1, text, qty = 14))
        faster(x("Create X 0/1 white Goat creature tokens."), x("Create X 2/2 black Zombie creature tokens."))
        assertTrue(read(card("Trick", "Sorcery", "{X}{B}", 1, "Return target creature card with mana value X or less from your graveyard to the battlefield.")).xDoes.isNotEmpty())
    }

    @Test
    fun drawingXPaysForEachX() {
        assertTrue(read(gadget("{X}, {T}: Draw X cards.")).taps.single().drawX)
        val twice = read(gadget("{X}{X}, {T}: Draw X cards.")).taps
        assertTrue(twice.none { it.drawX } && twice.all { it.cost.generic == 2 * it.draw })
    }

    // Exile, the graveyard and the library.

    @Test
    fun everythingFromTheGraveyard() {
        val mill = gadget("{T}: Mill three cards.", 12)
        fun will(text: String) = with(spell(text, 8, "{2}", 2), mill, beast(cost = "{1}"))
        faster(will(""), will("Until end of turn, you may play lands and cast spells from your graveyard."))
    }

    @Test
    fun theWholeHandButOne() {
        fun deal(more: String) = read(spell("Each player discards all the cards in their hand, then draws that many cards$more.")).onEnter
        assertEquals(-1, deal(" minus one").wheelDraw)
        assertTrue(deal("").wheel > 0)
    }

    @Test
    fun damageWhenACardIsDrawn() {
        val plain = with(aura(""), beast())
        faster(plain, with(aura("Whenever a player draws a card, this enchantment deals 1 damage to that player."), beast()))
        faster(plain, with(aura("At the beginning of each opponent's upkeep, this enchantment deals 2 damage to that player."), beast()))
    }

    @Test
    fun theDrawAfterLifeLost() {
        fun end(n: Int) = with(aura("At the beginning of each end step, if a player lost $n or more life this turn, you draw a card."), beast("", "4/4"), giants())
        faster(end(60), end(3))
    }

    @Test
    fun biggerForEachLegend() {
        fun lord(kind: String) = with(aura("$kind creatures you control get +X/+X, where X is the number of $kind creatures you control."), beast())
        faster(lord("Legendary"), lord("Beast"))
    }

    // Cheaper by what we have, and the second spell.

    @Test
    fun cheaperForEachCreature() {
        fun less(power: Int) = with(aura("Spells you cast cost {1} less to cast for each creature you control with power $power or greater."), beast(), giants())
        faster(less(20), less(4))
    }

    @Test
    fun theSecondSpellIsCheaper() {
        fun less(n: Int) = with(aura("The second spell you cast each turn costs {$n} less to cast.", 10), beast(), giants())
        faster(with(aura("", 10), beast(), giants()), less(4))
    }

    // From exile.

    @Test
    fun spellsCastFromExile() {
        val exile = beast("Whenever this creature attacks, exile the top card of your library. You may play that card this turn.", "2/2")
        fun prize(from: String) = with(aura("Whenever you cast a spell from $from, each opponent loses 5 life."), exile, goats(20))
        faster(with(aura("At the beginning of your upkeep, you gain 1 life."), exile, goats(20)), prize("exile"))
        assertTrue(prize("your graveyard") <= prize("exile"))
    }

    // From the library.

    @Test
    fun creaturesFromTheLibraryWhenItDies() {
        fun hulk(most: Int) = with(beast("When this creature dies, search your library for any number of creature cards with total mana value $most or less and put them onto the battlefield. Then shuffle.", "2/2", 8), gadget("{T}, Sacrifice a creature: Draw a card.", 10), giants())
        faster(hulk(1), hulk(12))
    }

    @Test
    fun everyoneFlickers() {
        val visitor = beast("When this creature enters, each opponent loses 2 life.", "1/1")
        fun king(text: String) = with(card("Regent", "Creature — Spirit", "{3}", 3, text, "2/4", qty = 10), visitor)
        faster(king(""), king("Whenever this creature deals combat damage to a player, exile any number of target nonland permanents you control, then return those cards to the battlefield under their owner's control."))
    }

    // Double power, and lands from the top.

    @Test
    fun powerTwice() {
        fun double(kind: String) = with(aura("At the beginning of combat on your turn, double the power of each $kind you control until end of turn."), beast())
        faster(double("Dragon"), double("creature"))
    }

    @Test
    fun aLandTurnedIntoACreatureIsNoToken() {
        val bend = beast("When this creature enters, earthbend 2.", "1/1")
        val plain = with(aura(""), bend)
        faster(with(aura(""), beast("", "1/1")), plain)
        // Nothing enters, no token is made, and no Elemental comes.
        val ping = "each opponent loses 1 life."
        val one = with(aura("Whenever a Beast you control enters, $ping"), bend)
        assertEquals(one, with(aura("Whenever a creature you control enters, $ping"), bend))
        // A land that dies is no nonland creature.
        val out = gadget("Sacrifice a creature: You gain 1 life.", 10)
        fun loop(kind: String) = with(aura("Whenever a $kind you control dies, earthbend X, where X is that creature's power."), out, beast())
        assertTrue(loop("nonland creature") <= loop("creature"))
    }
}
