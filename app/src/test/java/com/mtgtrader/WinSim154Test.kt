package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.154's cards the win turn couldn't read before: dice, coin flips, mana with a condition, the leftovers of 1.153 and cards
 * that need opponents who play their own game. Made-up cards, each with its condition met and not met.
 */
class WinSim154Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun swamps(n: Int = 40) = card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun forests(n: Int = 20) = card("Forest", "Basic Land — Forest", "", 0, "({T}: Add {G}.)", qty = n, produced = "G")
    private fun goats(n: Int = 15, pt: String = "1/1") = card("Billy", "Creature — Goat", "{1}", 1, "", pt, n)
    private fun beast(text: String = "", pt: String = "4/4", qty: Int = 20, cost: String = "{2}") = card("Brute", "Creature — Beast", cost, 2, text, pt, qty)
    private fun giants(qty: Int = 20) = card("Colossus", "Creature — Giant", "{6}", 6, "", "7/7", qty)
    private fun aura(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Banner", "Enchantment", cost, cmc, text, qty = qty)
    private fun gadget(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Widget", "Artifact", cost, cmc, text, qty = qty)
    private fun spell(text: String, qty: Int = 8, cost: String = "{1}", cmc: Int = 1) = card("Trick", "Sorcery", cost, cmc, text, qty = qty)

    private fun result(vararg cards: StatsCard, own: String = "B") = WinOddsCalc.calculate(listOf(leader) + cards, own, emptyList(), games = 200)!!
    private fun speed(vararg cards: StatsCard): Int = result(*cards).byTurn.sum()
    private fun with(subject: StatsCard, vararg extra: StatsCard) = speed(subject, swamps(), *(if (extra.isEmpty()) arrayOf(goats()) else extra))
    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('B'), emptyList(), emptySet())
    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    // Dice.

    @Test
    fun aDieForAsMany() {
        val dragon = "Whenever this creature deals combat damage to a player, roll a d20. You create a number of Treasure tokens equal to the result."
        faster(with(beast()), with(beast(dragon), giants()))
        val roll = read(beast(dragon)).effects().firstNotNullOf { it.roll }
        assertEquals(20, roll.sides)
        assertEquals(1, roll.does[0].sumOf { it.treasures })
        assertEquals(7, roll.does[6].sumOf { it.treasures })
        assertEquals(20, roll.does[19].sumOf { it.treasures })
        val draws = read(beast("Whenever this creature deals combat damage to a player, roll a d20. Draw cards equal to the result. You have no maximum hand size for the rest of the game.")).effects().firstNotNullOf { it.roll }
        assertEquals(13, draws.does[12].sumOf { it.draw })
        val tokens = read(beast("Whenever this creature deals combat damage to a player, roll a d20. You create a number of 1/1 blue Faerie Dragon creature tokens with flying equal to the result.")).effects().firstNotNullOf { it.roll }
        assertEquals(15, tokens.does[14].sumOf { it.tokens })
    }

    @Test
    fun aTableOfResults() {
        val ogre = "Whenever this creature attacks, roll a d20.\n1—9 | Create a Treasure token.\n10—19 | Create two Treasure tokens.\n20 | Create three Treasure tokens."
        val roll = read(beast(ogre)).effects().firstNotNullOf { it.roll }
        assertEquals(listOf(1, 1, 2, 2, 3), listOf(1, 9, 10, 19, 20).map { r -> roll.does[r - 1].sumOf { it.treasures } })
        faster(with(beast(), giants()), with(beast(ogre), giants()))
        // The best result of a spell isn't taken as certain.
        val certain = with(spell("Draw seven cards."))
        val luck = with(spell("Roll a d20.\n1—19 | You gain 1 life.\n20 | Draw seven cards."))
        faster(luck, certain)
    }

    @Test
    fun whatRollingSetsOff() {
        val dwarf = aura("Whenever you roll one or more dice, this creature deals 1 damage to each opponent.")
        val die = gadget("{1}, {T}: Roll a d6. You gain 1 life.\n", 10)
        faster(speed(aura(""), die, swamps(), goats()), speed(dwarf, die, swamps(), goats()))
        // Without dice it does nothing.
        assertEquals(with(aura("")), with(dwarf))
    }

    // Coins.

    @Test
    fun aFlipIsWonHalfTheTime() {
        val none = with(spell("", 30))
        val half = with(spell("Flip a coin. If you win the flip, each opponent loses 12 life.", 30))
        val sure = with(spell("Each opponent loses 12 life.", 30))
        faster(none, half)
        faster(half, sure)
        val thumb = gadget("If you would flip a coin, instead flip two coins and ignore one.")
        val flips = spell("Flip a coin. If you win the flip, each opponent loses 12 life.", 30)
        faster(speed(flips, gadget(""), swamps(), goats()), speed(flips, thumb, swamps(), goats()))
    }

    @Test
    fun krarkReturnsOrCopies() {
        val krark = beast("Whenever you cast an instant or sorcery spell, flip a coin. If you lose the flip, return that spell to its owner's hand. If you win the flip, copy that spell, and you may choose new targets for the copy.", "2/2", 8)
        assertTrue(read(krark).krark)
        val bolts = spell("Each opponent loses 3 life.", 25)
        faster(speed(beast("", "2/2", 8), bolts, swamps()), speed(krark, bolts, swamps()))
    }

    // Mana with a condition.

    private fun verge(text: String) = card("Old Hill", "Land", "", 0, text, qty = 20, produced = "BG")

    @Test
    fun aVergeNeedsItsLand() {
        val text = "{T}: Add {G}.\n{T}: Add {B}. Activate only if you control a Swamp or a Forest."
        val black = beast("", "4/4", 40, "{B}{B}")
        fun won(land: StatsCard, basic: StatsCard) = result(land, basic, black, own = "BG").byTurn.sum()
        val always = verge("{T}: Add {G} or {B}.")
        val island = card("Island", "Basic Land — Island", "", 0, "({T}: Add {U}.)", qty = 20, produced = "U")
        faster(won(verge(text), island), won(always, island))
        assertTrue("${won(verge(text), forests())} against ${won(always, forests())}, ${won(verge(text), island)} with islands", won(verge(text), forests()) + 150 >= won(always, forests()))
    }

    @Test
    fun aRockThatNeedsArtifacts() {
        val mox = "Metalcraft — {T}: Add one mana of any color. Activate only if you control three or more artifacts."
        fun won(text: String, vararg more: StatsCard) = speed(card("Bauble", "Artifact", "{0}", 0, text, qty = 10, produced = "WUBRG"), swamps(30), giants(), *more)
        faster(won(mox), won("{T}: Add one mana of any color."))
    }

    // Opponents who play their own game.

    /** Against the same enchantment without the line. */
    private fun helps(line: String, vararg extra: StatsCard) = faster(with(aura(""), *extra), with(aura(line), *extra))

    @Test
    fun theirSpellsCardsAndLands() {
        helps("Whenever an opponent casts a spell, that player loses 2 life.")
        helps("Whenever an opponent casts a noncreature spell, create a 1/1 white Soldier creature token.")
        helps("Whenever an opponent draws a card, this enchantment deals 1 damage to that player.")
        helps("Whenever a land an opponent controls enters, this enchantment deals 1 damage to that player.")
        helps("At the beginning of each opponent's upkeep, this enchantment deals 1 damage to that player.")
        helps("Whenever a creature an opponent controls enters, that player loses 3 life.")
        // Never on their own second spell, and counting ours only as ours.
        assertTrue(read(aura("Whenever you cast a noncreature spell, draw a card.")).onFoe.isEmpty())
    }

    @Test
    fun theyPayHalfTheTime() {
        val free = "Whenever an opponent casts a spell, draw a card."
        val taxed = "Whenever an opponent casts a spell, you may draw a card unless that player pays {1}."
        val it = read(aura(taxed)).onFoe.single()
        assertTrue(it.tax)
        assertEquals(1, it.does.draw)
        assertTrue(!read(aura(free)).onFoe.single().tax)
        val rest = arrayOf(beast("", "3/3", 30))
        faster(with(aura("", 12), *rest), with(aura(taxed, 12), *rest))
        faster(with(aura(taxed, 12), *rest), with(aura(free, 12), *rest))
        assertTrue(read(aura("Whenever an opponent draws a card except the first one they draw in each of their draw steps, create a 1/1 black Zombie creature token.")).onFoe.single().notFirst)
    }

    @Test
    fun theirCreatures() {
        // From turn 4 on each has one: taking it is worth a card, losing it sets off what waits for it.
        faster(with(spell("", 20, "{3}", 3)), with(spell("Gain control of target creature.", 20, "{3}", 3)))
        faster(with(spell("", 20), giants()), with(spell("Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.", 20), giants()))
        val edict = spell("Each opponent sacrifices a creature.", 20)
        val sad = "Whenever a creature an opponent controls dies, that player loses 4 life."
        faster(speed(aura(""), edict, swamps(), goats()), speed(aura(sad), edict, swamps(), goats()))
        // Nothing of theirs dies by itself.
        assertEquals(with(aura("")), with(aura(sad)))
    }

    @Test
    fun theyDiscard() {
        val caress = "Whenever an opponent discards a card, that player loses 2 life."
        val shred = spell("Each opponent discards two cards.", 20)
        faster(speed(aura(""), shred, swamps(), goats()), speed(aura(caress), shred, swamps(), goats()))
        assertEquals(with(aura("")), with(aura(caress)))
    }

    // The leftovers of 1.153.

    @Test
    fun cyclingAndChannel() {
        val dead = card("Fossil", "Creature — Beast", "{9}{U}{U}", 11, "", "1/1", 20)
        val cycled = card("Fossil", "Creature — Beast", "{9}{U}{U}", 11, "Cycling {1}", "1/1", 20)
        faster(with(dead, giants()), with(cycled, giants()))
        val bolt = card("Fossil", "Creature — Beast", "{9}{U}{U}", 11, "Channel — {2}, Discard this card: Each opponent loses 3 life.", "1/1", 20)
        assertEquals(1, read(bolt).handDoes.size)
        faster(with(dead, giants()), with(bolt, giants()))
        assertTrue(read(card("Fossil", "Creature — Beast", "{9}{U}{U}", 11, "Swampcycling {2}", "1/1")).cycleLand)
        assertEquals(2, read(card("Fossil", "Sorcery", "{4}", 4, "Cycling {2}\nWhen you cycle this card, each opponent loses 2 life.")).cycleDoes.drainEach)
    }

    @Test
    fun countersThatStay() {
        val ozolith = "Whenever a creature you control leaves the battlefield, if it had counters on it, put those counters on this artifact.\nAt the beginning of combat on your turn, if this artifact has counters on it, you may move all counters from this artifact onto target creature."
        assertTrue(read(gadget(ozolith)).keepsCounters)
        // A creature with four counters given up each turn leaves them for the next one.
        val grown = beast("This creature enters with four +1/+1 counters on it.", "0/0", 20, "{1}")
        val sad = aura("Whenever a creature an opponent controls dies, you gain 1 life.", 10)
        val both = spell("Each player sacrifices a creature.", 20)
        faster(speed(gadget(""), sad, both, grown, swamps()), speed(gadget(ozolith), sad, both, grown, swamps()))
    }

    @Test
    fun oneCopyMore() {
        val staff = "If you would copy a spell one or more times, instead copy it that many times plus an additional time. You may choose new targets for the additional copy."
        val storm = spell("Each opponent loses 2 life.\nWhen you cast this spell, copy it. You may choose new targets for the copy.", 25)
        val plain = spell("Each opponent loses 2 life.", 25)
        assertTrue(read(gadget(staff)).copyPlus)
        assertEquals(speed(gadget(""), plain, swamps(), goats()), speed(gadget(staff), plain, swamps(), goats()))
        assertTrue(speed(gadget(staff), storm, swamps(), goats()) >= speed(gadget(""), storm, swamps(), goats()))
        val next = spell("When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.", 10)
        faster(speed(spell("", 10), card("Blast", "Sorcery", "{2}", 2, "Each opponent loses 6 life.", qty = 20), swamps()), speed(next, card("Blast", "Sorcery", "{2}", 2, "Each opponent loses 6 life.", qty = 20), swamps()))
    }

    @Test
    fun landsSwappedAndFoods() {
        val shift = spell("Sacrifice any number of lands. Search your library for up to that many land cards, put them onto the battlefield tapped, then shuffle.", 12, "{2}", 2)
        val falls = aura("Landfall — Whenever a land you control enters, each opponent loses 2 life.", 12)
        assertTrue(read(shift).onEnter.landSwap)
        faster(speed(spell("", 12, "{2}", 2), falls, swamps(), goats()), speed(shift, falls, swamps(), goats()))
        val cooks = beast("When this creature enters, create two Food tokens.", "1/1", 25, "{1}")
        faster(speed(aura(""), cooks, swamps(30), giants()), speed(aura("Foods you control have \"{T}: Add {G}.\""), cooks, swamps(30), giants()))
    }

    @Test
    fun aStationWaitsForItsCounters() {
        fun planet(line: String) = card("Outpost", "Land — Planet", "", 0, "This land enters tapped.\n{T}: Add {B}.\nStation (Tap another creature you control: Put charge counters equal to its power on this Planet. Station only as a sorcery.)\n$line", qty = 10, produced = "B")
        val far = speed(planet("99+ | {1}, {T}: Each opponent loses 5 life."), swamps(30), beast(qty = 30))
        val near = speed(planet("4+ | {1}, {T}: Each opponent loses 5 life."), swamps(30), beast(qty = 30))
        faster(far, near)
    }

    @Test
    fun itComesBackThisTurn() {
        val malice = spell("Until end of turn, target creature gains \"When this creature dies, return it to the battlefield tapped under its owner's control with a +1/+1 counter on it.\"")
        assertTrue(read(malice).onEnter.backOnce)
    }

    @Test
    fun rolesAreACounter() {
        faster(with(beast()), with(beast("When this creature enters, create a Monster Role token attached to target creature you control.")))
    }

    @Test
    fun anEmptyLibraryLoses() {
        // Ninety-two cards after the opening hand: milled away, they're out as they draw.
        val mill = spell("Each opponent mills twelve cards.", 30)
        faster(with(spell("", 30)), with(mill))
        val half = read(spell("Target opponent mills half their library, rounded down.")).onEnter
        assertEquals(-1 to 1, half.foeMill to half.foeMills)
        assertEquals(with(spell("", 30)), with(spell("Each opponent mills a card.", 1), goats(), card("Trick", "Sorcery", "{1}", 1, "", qty = 29)))
    }

    @Test
    fun severalKindsAtOnce() {
        val band = "Other Goats, Bats, and Mice you control get +1/+1."
        val others = "Other Bears, Bats, and Mice you control get +1/+1."
        val chief = { text: String -> card("Chief", "Creature — Goat", "{2}", 2, text, "1/1", 10) }
        faster(speed(chief(others), goats(30), swamps()), speed(chief(band), goats(30), swamps()))
        assertEquals(speed(chief(""), goats(30), swamps()), speed(chief(others), goats(30), swamps()))
        assertEquals(1, read(chief("Each other creature you control that's a Goat or Beast gets +1/+1.")).lords.size)
        val birds = card("Finch", "Creature — Bird", "{1}", 1, "Flying", "1/1", 30)
        faster(speed(aura(""), birds, swamps()), speed(aura("Creatures you control with flying get +1/+1."), birds, swamps()))
        assertEquals(speed(aura(""), goats(30), swamps()), speed(aura("Creatures you control with flying get +1/+1."), goats(30), swamps()))
    }

    @Test
    fun manaAsAnEffect() {
        val priest = card("Priest", "Creature — Human", "{3}", 3, "When this creature enters, add {B}{B}{B}.", "2/2", 20)
        faster(speed(card("Priest", "Creature — Human", "{3}", 3, "", "2/2", 20), giants(), swamps()), speed(priest, giants(), swamps()))
    }

    @Test
    fun wellKnownCards() {
        // Grave Pact.
        assertEquals(3, read(aura("Whenever a creature you control dies, each other player sacrifices a creature of their choice.")).effects().maxOf { it.edict })
        // Cabal Stronghold.
        fun won(line: String) = speed(card("Stronghold", "Land", "", 0, "{T}: Add {C}.$line", qty = 8, produced = "BC"), swamps(32), giants())
        faster(won(""), won("\n{3}, {T}: Add {B} for each basic Swamp you control."))
    }
}
