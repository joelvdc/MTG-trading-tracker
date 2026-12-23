package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOdds
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The win-turn simulator's baseline (the first step of the simulator improvement plan): golden masters on
 * three small decks of real cards (names, costs, types, power/toughness and Oracle text from Scryfall) and a
 * speed benchmark of the production workload. The default seed is fixed, so the numbers are deterministic:
 * any behaviour change must update the expected lists here on purpose, and [benchmark] shows when the
 * simulator gets slower. This file changes no simulator behaviour.
 */
class WinOddsBaselineTest {

    private fun card(name: String, type: String, cost: String, cmc: Double, text: String = "", pt: String? = null,
        quantity: Int = 1, commander: Boolean = false, produced: String = "", loyalty: String? = null) =
        StatsCard(name, name, quantity, cmc, type, commander, type, cost, produced, text, null, pt, loyalty)

    private fun basic(name: String, colour: Char, n: Int) =
        card(name, "Basic Land — $name", "", 0.0, "({T}: Add {$colour}.)", produced = colour.toString(), quantity = n)

    /** Green elves: mana dorks, a lord and a big finisher. Commander: Marwyn, the Nurturer. */
    private val elves = listOf(
        card("Marwyn, the Nurturer", "Legendary Creature — Elf Druid", "{2}{G}", 3.0,
            "Whenever another Elf you control enters, put a +1/+1 counter on Marwyn.\n{T}: Add an amount of {G} equal to Marwyn's power.",
            pt = "1/1", commander = true),
        basic("Forest", 'G', 20),
        card("Llanowar Elves", "Creature — Elf Druid", "{G}", 1.0, "{T}: Add {G}.", pt = "1/1", quantity = 2),
        card("Elvish Mystic", "Creature — Elf Druid", "{G}", 1.0, "{T}: Add {G}.", pt = "1/1", quantity = 2),
        card("Elvish Archdruid", "Creature — Elf Druid", "{1}{G}{G}", 3.0,
            "Other Elf creatures you control get +1/+1.\n{T}: Add {G} for each Elf you control.", pt = "2/2"),
        card("Bloom Tender", "Creature — Elf Druid", "{1}{G}", 2.0,
            "Vivid — {T}: For each color among permanents you control, add one mana of that color.", pt = "1/1"),
        card("Craterhoof Behemoth", "Creature — Beast", "{5}{G}{G}{G}", 8.0,
            "Haste\nWhen this creature enters, creatures you control gain trample and get +X/+X until end of turn, where X is the number of creatures you control.",
            pt = "5/5"),
    )

    /** White tokens: a planeswalker commander and token makers. Commander: Elspeth, Sun's Champion. */
    private val tokens = listOf(
        card("Elspeth, Sun's Champion", "Legendary Planeswalker — Elspeth", "{4}{W}{W}", 6.0,
            "+1: Create three 1/1 white Soldier creature tokens.\n−3: Destroy all creatures with power 4 or greater.\n−7: You get an emblem with \"Creatures you control get +2/+2 and have flying.\"",
            commander = true, loyalty = "4"),
        basic("Plains", 'W', 20),
        card("Spectral Procession", "Sorcery", "{2/W}{2/W}{2/W}", 6.0, "Create three 1/1 white Spirit creature tokens with flying."),
        card("Raise the Alarm", "Instant", "{1}{W}", 2.0, "Create two 1/1 white Soldier creature tokens.", quantity = 2),
        card("Intangible Virtue", "Enchantment", "{1}{W}", 2.0, "Creature tokens you control get +1/+1 and have vigilance."),
        card("Secure the Wastes", "Instant", "{X}{W}", 1.0, "Create X 1/1 white Warrior creature tokens."),
    )

    /** Black card draw with self-damage (not modelled yet), a death drain and two finishers. Commander: Liliana of the Veil. */
    private val blackDraw = listOf(
        card("Liliana of the Veil", "Legendary Planeswalker — Liliana", "{1}{B}{B}", 3.0,
            "+1: Each player discards a card.\n−2: Target player sacrifices a creature.\n−6: Separate all permanents target player controls into two piles. That player sacrifices all permanents in the pile of their choice.",
            commander = true, loyalty = "3"),
        basic("Swamp", 'B', 20),
        card("Dark Confidant", "Creature — Human Wizard", "{1}{B}", 2.0,
            "At the beginning of your upkeep, reveal the top card of your library and put that card into your hand. You lose life equal to its mana value.",
            pt = "2/1"),
        card("Phyrexian Arena", "Enchantment", "{1}{B}{B}", 3.0, "At the beginning of your upkeep, you draw a card and lose 1 life."),
        card("Sign in Blood", "Sorcery", "{B}{B}", 2.0, "Target player draws two cards and loses 2 life."),
        card("Night's Whisper", "Sorcery", "{1}{B}", 2.0, "You draw two cards and lose 2 life."),
        card("Zulaport Cutthroat", "Creature — Human Rogue Ally", "{1}{B}", 2.0,
            "Whenever this creature or another creature you control dies, each opponent loses 1 life and you gain 1 life.",
            pt = "1/1"),
        card("Exsanguinate", "Sorcery", "{X}{B}{B}", 2.0, "Each opponent loses X life. You gain life equal to the life lost this way."),
        card("Gray Merchant of Asphodel", "Creature — Zombie", "{3}{B}{B}", 5.0,
            "When this creature enters, each opponent loses X life, where X is your devotion to black. You gain life equal to the life lost this way. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
            pt = "2/4"),
        card("Phyrexian Obliterator", "Creature — Phyrexian Horror", "{B}{B}{B}{B}", 4.0,
            "Trample\nWhenever a source deals damage to this creature, that source's controller sacrifices that many permanents of their choice.",
            pt = "5/5"),
    )

    private fun odds(cards: List<StatsCard>, identity: String, games: Int): WinOdds =
        WinOddsCalc.calculate(cards, identity, emptyList(), games = games)!!

    @Test fun elvesGoldenMaster() {
        val o = odds(elves, "G", GOLDEN_GAMES)
        println("GOLDEN elves byTurn=${o.byTurn} byCombo=${o.byCombo} knockouts=${o.commanderKnockouts} damage=${o.damage}")
        assertEquals(GOLDEN_GAMES, o.games)
        assertEquals(TURNS, o.byTurn.size)
        // Version 22 had 11, 23, 34, 48, 60, 73 from turn 10: since 23 mana as much as a creature's power counts its bonuses.
        // Version 30 judges opening hands for real decks: this one (20 lands in 27 cards) had 24, 35, 49, 62, 76 from turn 11.
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 4, 12, 23, 32, 45, 58, 72), o.byTurn)
        assertEquals(List(TURNS) { 0 }, o.byCombo)
        assertEquals(0, o.commanderKnockouts)
        assertEquals(mapOf("combat" to 83, "commander" to 17), o.damage)
    }

    @Test fun tokensGoldenMaster() {
        val o = odds(tokens, "W", GOLDEN_GAMES)
        println("GOLDEN tokens byTurn=${o.byTurn} byCombo=${o.byCombo} knockouts=${o.commanderKnockouts} damage=${o.damage}")
        assertEquals(GOLDEN_GAMES, o.games)
        assertEquals(TURNS, o.byTurn.size)
        // Main (version 19) had 99 at turn 10; the one-point move is the intended planeswalker-commander return
        // (Elspeth recast from the command zone, P2/P2b), not the reverted decking loss.
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 44, 91, 100, 100, 100, 100, 100), o.byTurn)
        assertEquals(List(TURNS) { 0 }, o.byCombo)
        assertEquals(0, o.commanderKnockouts)
        assertEquals(mapOf("combat" to 100), o.damage)
    }

    @Test fun blackDrawGoldenMaster() {
        val o = odds(blackDraw, "B", GOLDEN_GAMES)
        println("GOLDEN blackDraw byTurn=${o.byTurn} byCombo=${o.byCombo} knockouts=${o.commanderKnockouts} damage=${o.damage}")
        assertEquals(GOLDEN_GAMES, o.games)
        assertEquals(TURNS, o.byTurn.size)
        // Identical to main (version 19) again now that the decking loss is reverted; the phase-1 fixes that
        // remain (combo re-check, commander return + tax, toxic, myriad) do not touch this deck's lines.
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 13, 35, 56), o.byTurn)
        assertEquals(List(TURNS) { 0 }, o.byCombo)
        assertEquals(0, o.commanderKnockouts)
        assertEquals(mapOf("combat" to 66, "drain" to 34), o.damage)
    }

    /** The production workload (10,000 games x 15 turns) on each deck, timed. Time scales roughly linearly with games. */
    @Test fun benchmark() {
        for ((name, deck, identity) in listOf(
            Triple("elves", elves, "G"), Triple("tokens", tokens, "W"), Triple("blackDraw", blackDraw, "B")
        )) {
            val start = System.nanoTime()
            val o = odds(deck, identity, BENCH_GAMES)
            val ms = (System.nanoTime() - start) / 1_000_000
            println("BENCH $name: $BENCH_GAMES games x $TURNS turns in $ms ms; byTurn=${o.byTurn}")
            // Measured on the owner's PC (2026-12-20, phase-1 code): elves 3.9 s, tokens 2.7 s, blackDraw 3.5 s
            // per 10,000 games. The limit is much tighter than the original 60 s (review point 8) but still leaves
            // CI machines headroom; it catches real slowdowns, not noise.
            assertTrue("benchmark $name got slower: ${ms} ms", ms < BENCH_LIMIT_MS)
        }
    }

    private companion object {
        const val GOLDEN_GAMES = 1500
        const val BENCH_GAMES = 10_000
        const val BENCH_LIMIT_MS = 20_000L
        const val TURNS = 15
    }
}
