package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.152's cards the win turn couldn't read before: counters with a name, pumps, draws and discards, digging, the graveyard,
 * cards put in from the hand, free spells, life lost, cheaper spells and abilities, X. Made-up cards, each with its
 * condition met and not met.
 */
class WinSim152Test {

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

    // Counters with a name, and mana.

    @Test
    fun countersWithANamePayForAbilities() {
        val ability = "{T}, Remove a brick counter from this artifact: Draw two cards."
        val none = with(gadget(ability), giants())
        faster(none, with(gadget("This artifact enters with three brick counters on it.\n$ability"), giants()))
        assertEquals(3, read(gadget("This artifact enters with three brick counters on it.\n$ability")).marksStart)
    }

    @Test
    fun moreManaWhenTheConditionHolds() {
        fun hill(need: String) = speed(land("{T}: Add {B}.\n{T}: Add {B}{B}{B}{B}. Activate only if $need."), swamps(30), giants())
        val plain = speed(land("{T}: Add {B}."), swamps(30), giants())
        faster(plain, hill("you control three or more lands"))
        faster(hill("you control seven or more lands"), hill("you control three or more lands"))
        assertEquals(plain, hill("you control a Dragon"))
    }

    @Test
    fun extraManaOnlyForColourlessMana() {
        val text = "Whenever you tap a permanent for {C}, add an additional {C}."
        val waste = land("{T}: Add {C}.", 40, "C")
        faster(speed(gadget(""), waste, giants()), speed(gadget(text), waste, giants()))
        assertTrue(with(gadget(text), giants()) <= with(gadget(""), giants()))
    }

    @Test
    fun aRitualMakesMoreWithAFullGraveyard() {
        fun ritual(n: String) = read(spell("Add {B}{B}{B}.\nThreshold — Add {B}{B}{B}{B}{B} instead if there are $n or more cards in your graveyard."))
        assertEquals(7, ritual("seven").ritualMore!!.first.n)
        assertEquals(5, ritual("seven").ritualMore!!.second.sumOf { it.second })
        val deck = arrayOf(giants(), swamps(), gadget("{T}: Mill two cards.", 10))
        fun run(n: String) = speed(spell("Add {B}{B}{B}.\nThreshold — Add {B}{B}{B}{B}{B} instead if there are $n or more cards in your graveyard.", 10, "{B}{B}", 2), *deck)
        assertTrue(run("two") >= run("ten"))
    }

    // Pumps, counters, equipment.

    @Test
    fun cardsWhenTheEquippedCreatureDies() {
        val gear = "Equipped creature gets +1/-1.\nEquip {1}"
        fun clamp(text: String) = speed(card("Clamp", "Artifact — Equipment", "{1}", 1, text, qty = 8), swamps(), goats(25), giants())
        faster(clamp(gear), clamp("Equipped creature gets +1/-1.\nWhenever equipped creature dies, draw two cards.\nEquip {1}"))
    }

    @Test
    fun severalKindsGetBigger() {
        val plain = with(aura(""), beast())
        faster(plain, with(aura("Bats, Beasts, and Snakes you control get +2/+2."), beast()))
        assertTrue(with(aura("Bats, Spiders, and Snakes you control get +2/+2."), beast()) <= plain)
        faster(plain, with(aura("Non-Human creatures you control get +2/+2."), beast()))
    }

    @Test
    fun attackingTokensThatLeaveAfterCombat() {
        val token = "Whenever this creature attacks, create a 2/2 white Cat creature token that's tapped and attacking."
        val plain = with(beast(), swamps(1))
        val short = with(beast("$token Exile that token at end of combat."), swamps(1))
        faster(plain, short)
        faster(short, with(beast(token), swamps(1)))
    }

    // Cards drawn and discarded.

    @Test
    fun damageForEachCardDrawn() {
        val draw = gadget("{T}: Draw a card.", 10)
        val plain = with(aura(""), draw, goats())
        faster(plain, with(aura("Whenever you draw a card, each opponent loses 1 life."), draw, goats()))
    }

    @Test
    fun lootingIsntDrawing() {
        fun hits(text: String) = with(beast("Whenever this creature deals combat damage to a player, $text", "2/2"), giants())
        val loot = hits("draw a card, then discard a card.")
        faster(loot, hits("draw a card."))
        assertEquals(0, read(beast("Whenever this creature deals combat damage to a player, draw a card, then discard a card.")).combatDraw)
        assertEquals(1, read(beast("Whenever this creature deals combat damage to a player, draw a card, then discard a card.")).onHit.lootDraw)
    }

    @Test
    fun cardsForTheDamageDone() {
        val burn = gadget("{T}: This artifact deals 2 damage to any target.", 10)
        val plain = speed(aura(""), burn, swamps(), giants())
        faster(plain, speed(aura("Whenever a source you control deals noncombat damage to an opponent, you draw that many cards."), burn, swamps(), giants()))
        faster(plain, speed(aura("Whenever an opponent loses life during your turn, you draw that many cards."), burn, swamps(), giants()))
        // Combat damage isn't noncombat damage.
        val fight = with(aura(""), beast())
        assertTrue(fight >= with(aura("Whenever a source you control deals noncombat damage to an opponent, you draw that many cards."), beast()))
        faster(fight, with(aura("Whenever an opponent loses life during your turn, you draw that many cards."), beast()))
    }

    @Test
    fun aHandFilledUpToSeven() {
        val text = "At the beginning of your upkeep, if you have fewer than seven cards in hand, draw cards equal to the difference."
        assertEquals(7, read(aura(text)).eachTurn.fillTo)
        faster(with(aura(""), beast()), with(aura(text), beast()))
    }

    // The library.

    @Test
    fun theBestOfTheTopCards() {
        fun dig(kind: String) = with(spell("Look at the top seven cards of your library. You may put a $kind card from among them onto the battlefield. Put the rest on the bottom of your library in a random order.", cost = "{3}", cmc = 3), giants())
        val plain = with(spell("", cost = "{3}", cmc = 3), giants())
        faster(plain, dig("creature"))
        assertTrue(dig("creature") > dig("Dragon"))
    }

    @Test
    fun spellsOffTheTopForFree() {
        fun top(words: String) = with(beast("Whenever this creature attacks, $words"), giants())
        val plain = with(beast(), giants())
        faster(plain, top("exile the top card of each player's library, then you may cast any number of spells from among those cards without paying their mana costs."))
        // A mana value it can't work out isn't free.
        assertEquals(null, read(beast("Whenever this creature attacks, exile the top card of your library. You may cast that card without paying its mana cost if that spell's mana value is less than the number of lands you control.")).onAttack.freeTop)
    }

    @Test
    fun aHiddenCardWaitsForItsCondition() {
        fun hide(need: String) = speed(land("Hideaway 4\nThis land enters tapped.\n{T}: Add {B}.\n{B}, {T}: You may play the exiled card without paying its mana cost if $need."), swamps(30), giants(), goats(20))
        val easy = hide("creatures you control have total power 2 or greater")
        val hard = hide("creatures you control have total power 200 or greater")
        faster(hard, easy)
    }

    // The graveyard.

    @Test
    fun cardsThatComeBackByThemselves() {
        val mill = gadget("{T}: Mill three cards.", 10)
        fun rise(text: String) = speed(beast(text, cost = "{4}"), mill, swamps())
        val plain = rise("")
        faster(plain, rise("{1}{B}: Return this card from your graveyard to the battlefield."))
        faster(plain, rise("Landfall — Whenever a land you control enters, you may return this card from your graveyard to the battlefield."))
        faster(plain, rise("Escape—{B}{B}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)"))
    }

    @Test
    fun aCreatureBroughtBack() {
        val mill = gadget("{T}: Mill three cards.", 10)
        fun back(kind: String) = speed(spell("Return target $kind card from your graveyard to the battlefield.", 10, "{2}", 2), mill, swamps(), giants())
        faster(speed(spell("", 10, "{2}", 2), mill, swamps(), giants()), back("creature"))
        assertTrue(back("creature") > back("enchantment"))
    }

    // From the hand, and by sacrificing.

    @Test
    fun creaturesPutInFromTheHand() {
        fun hand(words: String) = with(spell("Put $words from your hand onto the battlefield.", 10, "{2}", 2), giants())
        val plain = with(spell("", 10, "{2}", 2), giants())
        faster(plain, hand("a creature card"))
        faster(hand("a creature card"), hand("any number of creature cards"))
        assertTrue(hand("a creature card") > hand("a Dragon creature card"))
        assertTrue(hand("a creature card") > hand("a creature card with mana value 3 or less"))
    }

    @Test
    fun aBiggerCreatureForASmallerOne() {
        fun pod(plus: Int) = speed(gadget("{1}, {T}, Sacrifice a creature: Search your library for a creature card with mana value equal to $plus plus the sacrificed creature's mana value, put that card onto the battlefield, then shuffle. Activate only as a sorcery."), swamps(), goats(20), giants())
        // From a Goat (1) to a Colossus (6), and to nothing at all.
        faster(pod(3), pod(5))
        assertEquals(5, read(gadget("{1}, {T}, Sacrifice a creature: Search your library for a creature card with mana value equal to 5 plus the sacrificed creature's mana value, put that card onto the battlefield, then shuffle.")).taps.single().pod!!.plus)
    }

    @Test
    fun severalPermanentsSacrificedForOneThing() {
        fun hoard(n: String) = speed(card("Dwarf", "Creature — Dwarf", "{1}", 1, "Sacrifice $n Treasures: Search your library for a Giant card, put that card onto the battlefield, then shuffle.", "1/1", 10),
            gadget("At the beginning of your upkeep, create a Treasure token.", 10), swamps(), giants())
        faster(hoard("five"), hoard("two"))
    }

    @Test
    fun othersTappedForAnAbility() {
        fun tap(kind: String) = speed(aura("Tap three untapped $kind you control: You draw a card and lose 1 life."), card("Billy", "Creature — Goat", "{1}", 1, "Defender", "1/1", 30), swamps(), giants())
        faster(tap("Dragons"), tap("Goats"))
    }

    @Test
    fun itsOwnCountersFinishAnOpponent() {
        val text = "This creature enters with four +1/+1 counters on it."
        val a = read(beast("$text\nRemove a +1/+1 counter from this creature: It deals 1 damage to any target.", "0/0")).activated.single()
        assertEquals(1, a.ownCounters)
        assertEquals(1, a.drainOne)
        assertTrue(with(beast("$text\nRemove a +1/+1 counter from this creature: It deals 1 damage to any target.", "0/0")) >= with(beast(text, "0/0")))
    }

    // Life the opponents lose.

    @Test
    fun halfOfTheirLife() {
        val plain = with(beast())
        faster(plain, with(beast("Whenever this creature deals combat damage to a player, that player loses half their life, rounded up.")))
    }

    @Test
    fun whatTheyLostOnceMore() {
        val text = "At the beginning of each end step, each opponent loses life equal to the life that player lost this turn."
        faster(with(aura(""), beast()), with(aura(text), beast()))
    }

    // Costs.

    @Test
    fun cheaperSpells() {
        val plain = with(aura(""), giants())
        faster(plain, with(aura("The first creature spell you cast each turn costs {2} less to cast."), giants()))
        assertTrue(plain >= with(aura("The first artifact spell you cast each turn costs {2} less to cast."), giants()))
        // Two lines about two colours both count.
        assertEquals(2, read(aura("White spells you cast cost {1} less to cast.\nBlue spells you cast cost {1} less to cast.")).reducers.size)
    }

    @Test
    fun cheaperAbilities() {
        faster(with(aura(""), beast("{4}: Each opponent loses 1 life.")), with(aura("Activated abilities of creatures you control cost {2} less to activate."), beast("{4}: Each opponent loses 1 life.")))
        assertTrue(with(aura(""), beast("{4}: Each opponent loses 1 life.")) >= with(aura("Activated abilities of artifacts you control cost {2} less to activate."), beast("{4}: Each opponent loses 1 life.")))
    }

    // X.

    @Test
    fun whatXGives() {
        fun x(text: String) = with(spell(text, 10, "{X}{B}", 1), beast())
        val plain = x("")
        faster(plain, x("Draw X cards."))
        faster(plain, x("Reveal the top X cards of your library. You may put any number of permanent cards with mana value X or less from among them onto the battlefield. Then put all cards revealed this way that weren't put onto the battlefield into your graveyard."))
        assertTrue(read(spell("Reveal cards from the top of your library until you reveal X land cards. Put those land cards onto the battlefield tapped and the rest on the bottom of your library in a random order.", cost = "{X}{G}{G}", cmc = 2)).xLands)
        // X counted from something else isn't paid with mana.
        assertEquals(0, read(spell("Draw X cards, where X is the number of creatures you control.", cost = "{3}{B}", cmc = 4)).xDraw)
    }

    @Test
    fun xDamageForAPlayerOrThree() {
        fun x(text: String, cost: String = "{X}{B}") = with(spell(text, 10, cost, 1), beast())
        val plain = x("")
        val one = x("Trick deals X damage to any target.")
        faster(plain, one)
        faster(one, x("Trick deals X damage to each of up to three targets."))
        faster(one, x("Trick deals five times X damage to each of up to X targets."))
        // {X}{X}{X} asks for three mana for each.
        faster(x("Trick deals X damage to any target.", "{X}{X}{X}{B}"), one)
        assertEquals(3, read(spell("Trick deals five times X damage to each of up to X targets.", cost = "{X}{X}{X}{B}")).xs)
        // Creatures only: nothing for the players.
        assertEquals(0, read(spell("Trick deals X damage to each creature.", cost = "{X}{B}")).xOne)
        assertEquals(0, read(spell("Trick deals X damage to target creature.", cost = "{X}{B}")).xOne)
    }

    @Test
    fun cardsLeavingTheGraveyard() {
        val text = "Whenever one or more cards leave your graveyard, this enchantment deals 2 damage to each opponent."
        assertEquals(2, read(aura(text)).onLeaveYard.drainEach)
        val raise = spell("Return target creature card from your graveyard to the battlefield.", 12)
        val mill = gadget("{T}: Mill two cards.", 8)
        faster(speed(aura("Whenever you gain life, each opponent loses 2 life."), raise, mill, swamps(30), giants()), speed(aura(text), raise, mill, swamps(30), giants()))
    }

    @Test
    fun theSameDeckGivesTheSameAnswer() {
        val cards = arrayOf(gadget("{1}, {T}, Sacrifice a creature: Search your library for a creature card with mana value equal to 5 plus the sacrificed creature's mana value, put that card onto the battlefield, then shuffle."), swamps(), goats(), giants())
        assertEquals(result(*cards), result(*cards))
    }
}
