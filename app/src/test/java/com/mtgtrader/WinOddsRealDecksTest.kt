package com.mtgtrader

import com.mtgtrader.data.SaltCard
import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Golden masters on fixed copies of four of the owner's real decks (review point 8, 2026-12-20): Quintorius
 * (planeswalker commander, commander tax), Auntie Plague (eleven Commander Spellbook combos), Poly Jace
 * (planeswalker commander) and Terra. The card data and combo salts were copied from the app's own deck data
 * (`real-decks.json`); the "before" numbers in the comments come from the simulator on main (version 19) at the
 * same game count, run through the website's JavaScript build of the same code. The seed is fixed, so the numbers
 * are deterministic: any behaviour change must update the expected lists here on purpose. WinOdds exposes
 * cumulative rounded percentages, not raw win counts (its shape is an upload/sync contract), so the exact
 * deterministic arrays are pinned instead of counts.
 */
class WinOddsRealDecksTest {

    @Serializable
    private data class Row(
        val name: String, val scryfallId: String, val quantity: Int, val cmc: Double, val types: String,
        val commander: Boolean, val typeLine: String?, val manaCost: String?, val producedMana: String?,
        val oracleText: String?, val tokens: String?, val powerToughness: String?, val loyalty: String?,
    )

    @Serializable
    private data class DeckFix(val id: String, val name: String, val colours: String, val cards: List<Row>, val saltCard: String?)

    private fun decks(): List<DeckFix> {
        val text = javaClass.classLoader!!.getResourceAsStream("real-decks.json")!!.bufferedReader().readText()
        return json.decodeFromString<List<DeckFix>>(text)
    }

    private fun stats(r: Row) = StatsCard(r.name, r.scryfallId, r.quantity, r.cmc, r.types, r.commander,
        r.typeLine, r.manaCost, r.producedMana, r.oracleText, r.tokens, r.powerToughness, r.loyalty)

    private fun run(name: String) {
        val d = decks().first { it.name == name }
        val combos = d.saltCard?.let { SaltCard.decode(it)!!.combos }.orEmpty()
        val start = System.nanoTime()
        val o = WinOddsCalc.calculate(d.cards.map(::stats), d.colours, combos, games = GAMES)!!
        val ms = (System.nanoTime() - start) / 1_000_000
        println("REAL $name: $GAMES games in $ms ms; byTurn=${o.byTurn} byCombo=${o.byCombo} damage=${o.damage} knockouts=${o.commanderKnockouts}")
        assertEquals(GAMES, o.games)
        assertEquals(TURNS, o.byTurn.size)
        // Measured on the owner's PC (2026-12-20): 0.6–1.1 s per deck per 1000 games. The limit catches real
        // slowdowns, not noise (CI machines are slower).
        assertTrue("real deck $name got slower: $ms ms", ms < SPEED_LIMIT_MS)
        val expected = PINS.getValue(name)
        assertEquals("$name byTurn", expected.first, o.byTurn)
        assertEquals("$name byCombo", expected.second, o.byCombo)
        assertEquals("$name damage", expected.third, o.damage)
    }

    // Before (main, version 19, 1000 games): byTurn=[0,0,0,0,0,0,3,25,59,86,97,99,99,99,100]. Quintorius is a
    // planeswalker commander; returning to the command zone instead of staying in the graveyard (with the tax on
    // recasts) wins about half a turn sooner. Since version 21 also Patchwork Banner's chosen type,
    // since 22 the triggers on casting and attacking (before: [0,0,0,0,0,0,4,29,66,88,98,99,99,99,100]).
    // Version 23 (Archaeomancer's Map finds lands, among others) moves a point here and there.
    @Test fun quintorius() = run("Quintorius (upgraded precon)")

    // Before: byTurn=[0,0,0,0,0,2,5,9,17,33,61,82,92,96,98], byCombo=[0,0,0,0,0,2,5,9,14,21,29,34,36,37,37].
    // The combo check after the main phase moves a point here and there, nothing more. Since version 22 deaths and
    // sacrifices give more on the way, so a few games end before the combo does.
    // Version 23 moves a point here and there again. Version 27: Yawgmoth's life is paid (a few games end with the combo instead of its drains).
    // Version 32 (energy, cards that come back, mana for life) moves one point.
    @Test fun auntiePlague() = run("Auntie Plague")

    // Before: identical arrays — this planeswalker commander's abilities never reach 0 loyalty in these games.
    // Since version 21 Gisela doubles the damage: byTurn was [0,0,0,0,0,0,0,1,6,24,53,83,96,98,99].
    // Since version 23 The Theorist's counters for the cards in hand and Song of Totentanz's haste count
    // (before: [0,0,0,0,0,0,0,1,10,32,62,87,96,98,99]).
    // Since version 25 Overlord of the Mistmoors is cast for its impending cost (before: [0,0,0,0,0,0,1,4,17,40,68,89,96,99,99]).
    // Since version 28 Stormtide Leviathan keeps the creatures without flying home (before: [0,0,0,0,0,0,1,4,17,41,69,89,97,99,99]).
    @Test fun polyJace() = run("Poly Jace")

    // Before (version 20): byTurn=[0,0,0,0,0,0,3,20,57,88,97,99,99,99,100]. Fear of Missing Out's extra combat was for every
    // creature and without delirium, and Alesha's reanimation didn't need an attack.
    // Since version 23 General Leo Cristophe's counters are counted (before: [0,0,0,0,0,0,1,14,51,85,97,99,99,99,99]).
    // Since version 28 extra combats are played, with what attacking sets off (before: [0,0,0,0,0,0,1,16,55,88,97,99,99,99,100]).
    // Version 32 moves one point. Version 34: Mog's token needs a creature card discarded (before: one every turn).
    @Test fun terra() = run("Terra")

    private companion object {
        const val GAMES = 1000
        const val TURNS = 15
        const val SPEED_LIMIT_MS = 20_000L
        val json = Json { ignoreUnknownKeys = true }
        // Version 29: Quintorius, Auntie Plague and Terra moved a percent or two by the main phase after combat (cards drawn
        // and mana made in it are used the same turn) and the seven cards kept at the end of the turn.
        // Terra's damage also varied from run to run until then: a tie for the creature to untap (Fear of Missing Out) was
        // settled by memory order, now by the board's.
        // Version 30: opening hands are judged as a whole, a point or three sooner for each deck.
        // Version 31 (several hundred more lines read): Quintorius' graveyard cards and lands, Poly Jace's Archfiend of
        // Despair (what an opponent lost, once more), Terra and Auntie Plague a point here and there.
        // Version 33: opponents play their own game: Auntie Plague's Persistent Constrictor and Ammit Eternal see their upkeeps
        // and spells; Terra's Accursed Marauder costs a creature of its own too; Poly Jace a point here and there.
        val PINS = mapOf(
            "Quintorius (upgraded precon)" to Triple(
                listOf(0, 0, 0, 0, 0, 1, 8, 42, 82, 95, 99, 99, 99, 100, 100),
                List(TURNS) { 0 },
                mapOf("combat" to 98, "drain" to 2)),
            "Auntie Plague" to Triple(
                listOf(0, 0, 0, 0, 0, 2, 5, 10, 19, 44, 70, 86, 94, 97, 99),
                listOf(0, 0, 0, 0, 0, 2, 5, 9, 15, 23, 28, 33, 34, 35, 35),
                mapOf("combat" to 59, "commander" to 26, "drain" to 15)),
            "Poly Jace" to Triple(
                listOf(0, 0, 0, 0, 0, 0, 1, 4, 19, 45, 74, 91, 98, 99, 99),
                List(TURNS) { 0 },
                mapOf("combat" to 87, "drain" to 13)),
            "Terra" to Triple(
                listOf(0, 0, 0, 0, 0, 0, 2, 21, 59, 89, 98, 99, 99, 100, 100),
                List(TURNS) { 0 },
                mapOf("combat" to 76, "commander" to 18, "drain" to 6)),
        )
    }
}
