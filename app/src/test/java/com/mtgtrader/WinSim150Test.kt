package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 1.150's opening hands: which are kept, what goes to the bottom, and cards that begin the game on the battlefield. */
class WinSim150Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, null)

    private fun read(c: StatsCard, combo: Boolean = false) = WinOddsCalc.classify(c, setOf('B', 'G'), emptyList(), emptySet()).also { if (combo) it.combo = true }

    private val swamp = read(card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", produced = "B"))
    private val forest = read(card("Forest", "Basic Land — Forest", "", 0, "({T}: Add {G}.)", produced = "G"))
    private val gate = read(card("Old Gate", "Land", "", 0, "This land enters tapped.\n{T}: Add {B} or {G}.", produced = "BG"))
    private val ring = read(card("Ring", "Artifact", "{1}", 1, "{T}: Add {C}{C}.", produced = "C"))
    private val elf = read(card("Elf", "Creature — Elf Druid", "{G}", 1, "{T}: Add {G}.", "1/1", produced = "G"))
    private val goat = read(card("Billy", "Creature — Goat", "{1}{B}", 2, "", "2/2"))
    private val beast = read(card("Brute", "Creature — Beast", "{2}{G}{G}", 4, "", "4/4"))
    private val giant = read(card("Colossus", "Creature — Giant", "{5}{B}{B}", 7, "", "7/7"))
    private val piece = read(card("Odd Relic", "Artifact", "{6}", 6), combo = true)
    private val leader = read(card("Figurehead", "Legendary Creature — Human", "{1}{B}{G}", 3, "", "3/3", commander = true))

    private fun times(n: Int, c: WinOddsCalc.WinCard) = List(n) { c }
    private val deck = times(17, swamp) + times(17, forest) + times(3, gate) + times(1, ring) + times(6, elf) + times(20, goat) + times(20, beast) + times(14, giant) + times(1, piece)
    private val openings = WinOddsCalc.Openings(deck, listOf(leader))
    private fun keeps(vararg hand: WinOddsCalc.WinCard, attempt: Int = 0): Boolean {
        assertEquals(7, hand.size)
        return openings.worth(hand.toList()) >= openings.bars[attempt]
    }

    @Test
    fun landsAloneDontDecide() {
        assertTrue(keeps(swamp, forest, swamp, goat, goat, beast, beast))
        assertFalse(keeps(goat, goat, goat, beast, beast, beast, giant))
        assertFalse(keeps(swamp, goat, goat, beast, beast, giant, giant))
        assertFalse(keeps(swamp, swamp, forest, forest, forest, swamp, giant))
    }

    @Test
    fun cheapManaCarriesTwoLands() {
        assertTrue(keeps(swamp, forest, ring, elf, goat, beast, beast))
        assertFalse(keeps(swamp, forest, goat, beast, giant, giant, giant))
        // An Elf that no land can pay for doesn't help.
        assertTrue(openings.worth(listOf(swamp, forest, elf, goat, goat, beast, giant)) > openings.worth(listOf(swamp, swamp, elf, goat, goat, beast, giant)))
    }

    @Test
    fun coloursCount() {
        val right = listOf(swamp, swamp, forest, forest, goat, beast, beast)
        val wrong = listOf(swamp, swamp, swamp, swamp, elf, beast, beast)
        assertTrue(openings.worth(right) > openings.worth(wrong))
        assertTrue(openings.worth(right) >= openings.bars[0])
        assertTrue(openings.worth(wrong) < openings.bars[0])
    }

    @Test
    fun eachMulliganAsksLess() {
        val (first, second, third) = openings.bars.toList()
        assertTrue("$first $second $third", first > second && second > third && third > 0)
    }

    @Test
    fun theLeastUsefulCardsGoToTheBottom() {
        // Spare lands from a hand full of them, and the last source of a colour stays.
        val flood = openings.bottom(listOf(swamp, swamp, swamp, swamp, swamp, forest, beast), 2)
        assertEquals(listOf(swamp, swamp), flood)
        // With few lands it's the card that costs far too much.
        assertEquals(listOf(giant), openings.bottom(listOf(swamp, swamp, forest, goat, goat, elf, giant), 1))
        assertEquals(emptyList<Any>(), openings.bottom(listOf(swamp, swamp, forest, goat, goat, elf, giant), 0))
        // A piece of a combo stays, however expensive.
        assertFalse(piece in openings.bottom(listOf(swamp, swamp, forest, piece, goat, giant, giant), 2))
    }

    @Test
    fun noCardIsLost() {
        val random = Random(3)
        val all = deck.groupingBy { it }.eachCount()
        val sizes = HashSet<Int>()
        repeat(500) {
            val (hand, rest) = openings.deal(random)
            sizes += hand.size
            assertEquals(all, (hand + rest).groupingBy { it }.eachCount())
        }
        assertEquals(setOf(5, 6, 7), sizes)
    }

    // Cards that begin the game on the battlefield.

    private fun result(vararg cards: StatsCard) = WinOddsCalc.calculate(
        listOf(card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)) + cards +
            card("Swamp", "Basic Land — Swamp", "", 0, "({T}: Add {B}.)", qty = 40, produced = "B") + card("Billy", "Creature — Goat", "{1}", 1, "", "1/1", 15),
        "B", emptyList(), games = 300,
    )!!

    private fun line(start: String) = result(card("Ley", "Enchantment", "{7}", 7, start + "At the beginning of your upkeep, each opponent loses 2 life.", qty = 30)).byTurn.sum()

    @Test
    fun beginsTheGameOnTheBattlefield() {
        val plain = line("")
        val now = line("If this card is in your opening hand, you may begin the game with it on the battlefield.\n")
        assertTrue("$now against $plain", now > plain + 100)
        // Who starts isn't known.
        assertEquals(plain, line("If this card is in your opening hand and you're not the starting player, you may begin the game with it on the battlefield.\n"))
    }

    @Test
    fun theSameDeckGivesTheSameAnswer() {
        val beasts = card("Brute", "Creature — Beast", "{2}{B}", 3, "", "3/3", 30)
        assertEquals(result(beasts), result(beasts))
    }
}
