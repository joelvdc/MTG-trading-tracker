package com.mtgtrader

import com.mtgtrader.data.SaltCard
import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOdds
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phase-1 simulator fixes, one scenario per fix (all synthetic cards; the combo salt is the app's own format):
 * P1 a combo completed during the main phase counts that turn; P2/P2b a planeswalker commander that dies returns to
 * the command zone and its recasts pay the commander tax; P3b toxic works for commanders; P3c legendary myriad
 * copies enter (ETB fires) and die to the legend rule (death triggers fire) without dealing damage, while the
 * original still deals its own; P3c-2 a legendary myriad creature that is not the commander wins by attacking.
 * (Review 2026-12-20: the exact-0 loyalty change and the decking loss were tried and reverted; the latter is on
 * TODO.md until optional draws can be declined.)
 */
class WinSimPhase1Test {

    private fun card(name: String, type: String, cost: String, cmc: Double, text: String = "", pt: String? = null,
        qty: Int = 1, commander: Boolean = false, produced: String = "", loyalty: String? = null) =
        StatsCard(name, name, qty, cmc, type, commander, type, cost, produced, text, null, pt, loyalty)

    private fun swamp(n: Int) = card("Swamp", "Basic Land — Swamp", "", 0.0, "({T}: Add {B}.)", qty = n, produced = "B")
    private fun island(n: Int) = card("Island", "Basic Land — Island", "", 0.0, "({T}: Add {U}.)", qty = n, produced = "U")
    private fun plains(n: Int) = card("Plains", "Basic Land — Plains", "", 0.0, "({T}: Add {W}.)", qty = n, produced = "W")

    private fun odds(cards: List<StatsCard>, identity: String, salt: String? = null, games: Int = GAMES): WinOdds =
        WinOddsCalc.calculate(cards, identity, salt?.let { SaltCard.decode(it)!!.combos }.orEmpty(), games = games)!!

    // P1: Research draws PieceA during the main phase and the casting loop puts it onto the battlefield;
    // the combo (PieceA on the battlefield + PieceB in hand) must be noticed the same turn.
    private val s1 = listOf(
        card("Figurehead", "Legendary Creature — Human", "{B}", 1.0, "", pt = "1/1", commander = true),
        card("PieceA", "Creature — Beast", "{B}", 1.0, "", pt = "1/1"),
        card("PieceB", "Sorcery", "{B}", 1.0, ""),
        card("Research", "Sorcery", "{2}{B}", 3.0, "Draw two cards.", qty = 2),
        swamp(10))
    private val salt1 = """{"version":4,"source":"app","combos":[{"cards":["PieceA","PieceB"],"counts":true,"results":["infinite-damage"],"needsBoard":false,"prerequisites":[],"wins":true,"zones":["B","H"]}]}"""

    // P2+P2b: the only ability is an ultimate (−6), which may use the last loyalty (the ≤ −6 exception) and takes the
    // walker to exactly 0. Pre-fix a walker at 0 loyalty could not use any ability again (the options filter needs
    // loyalty + cost ≥ 0) and never died, so the drain fired once and never won. Post-fix it dies, returns to the
    // command zone and is recast (paying the tax) for repeated drains.
    private val s2 = listOf(
        card("Walker", "Legendary Planeswalker — Walker", "{2}{B}{B}", 4.0, "−6: Each opponent loses 15 life.", commander = true, loyalty = "6"),
        swamp(20))

    // P3b: a 1-power commander can never deal 21 commander damage in 15 turns; only toxic can win this.
    private val s3 = listOf(
        card("Viper", "Legendary Creature — Snake", "{B}", 1.0, "Toxic 10", pt = "1/1", commander = true),
        swamp(20))

    // P3c: legendary myriad — the copies must enter (their ETB drain fires) and die to the legend rule
    // (Requiem's death drain fires), dealing no combat damage themselves; the originals still deal their own.
    private val s4 = listOf(
        card("Herald", "Legendary Creature — Herald", "{2}{W}", 3.0, "Myriad\nWhen Herald enters, each opponent loses 1 life.", pt = "2/2", commander = true),
        card("Echo", "Legendary Creature — Spirit", "{1}{W}", 2.0, "Myriad\nWhen Echo enters, each opponent loses 1 life.", pt = "1/1"),
        card("Requiem", "Enchantment", "{1}{W}", 2.0, "Whenever a creature dies, each opponent loses 1 life."),
        plains(18))

    // P3c-2 (review point 3): a legendary myriad creature that is NOT the commander must still win by attacking.
    // Its copies enter and die to the legend rule (no damage), but the original deals its own 4 damage every combat.
    // (The simulator applies the legend rule to myriad copies only, not to legendaries generally.)
    private val s6 = listOf(
        card("Figurehead", "Legendary Creature — Human", "{W}", 1.0, "", pt = "1/1", commander = true),
        card("Champion", "Legendary Creature — Soldier", "{W}", 1.0, "Myriad", pt = "4/4", qty = 8),
        plains(24))

    @Test fun p1MainPhaseCombo() {
        val o = odds(s1, "B", salt1)
        println("P1 byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage}")
        // Pre-fix (main) the same scenario reached its plateau a turn later: main-phase completions were only
        // noticed at the next turn's check.
        assertEquals(listOf(0, 53, 62, 96, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100), o.byTurn)
        assertEquals(o.byTurn, o.byCombo)
        assertEquals(mapOf("combat" to 22, "commander" to 78), o.damage)
    }

    @Test fun p2WalkerCommander() {
        val o = odds(s2, "B")
        println("P2 byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage}")
        // Pre-fix (main): all zeros — the ultimate fires once, the walker is stuck at 0 loyalty and never dies.
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 100, 100, 100, 100, 100, 100, 100, 100), o.byTurn)
        assertEquals(mapOf("drain" to 100), o.damage)
    }

    @Test fun p3ToxicCommander() {
        val o = odds(s3, "B")
        println("P3b byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage}")
        // Pre-fix: all zeros — 1 power never reaches 21 commander damage in 15 turns and toxic was ignored for
        // commanders. Post-fix each hit poisons its target (10 counters), so all three opponents die by turn 4.
        assertEquals(listOf(0, 0, 0, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100), o.byTurn)
        assertEquals(mapOf("commander" to 100), o.damage)
    }

    @Test fun p3LegendaryMyriad() {
        val o = odds(s4, "W")
        println("P3c byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage}")
        // Pre-fix (main): all zeros — myriad copies of legendaries were not modelled at all. Post-fix the copies
        // enter and die to the legend rule (the drains fire) and the originals deal their own damage too.
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 25, 28, 56, 69, 81, 86, 96, 99), o.byTurn)
        assertEquals(mapOf("combat" to 5, "commander" to 13, "drain" to 83), o.damage)
    }

    @Test fun p3LegendaryMyriadAttacks() {
        val o = odds(s6, "W")
        println("P3c-2 byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage}")
        // With the review's bug (the legendary branch never added the original's own hit) this deck never won:
        // all zeros. The originals must deal their damage like any other attacker.
        assertTrue("a non-commander legendary myriad creature must win by attacking", o.byTurn.last() > 0)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 4, 18, 43, 64, 85, 92, 97, 99), o.byTurn)
        assertEquals(mapOf("combat" to 92, "commander" to 8), o.damage)
    }

    private companion object {
        const val GAMES = 500
    }
}
