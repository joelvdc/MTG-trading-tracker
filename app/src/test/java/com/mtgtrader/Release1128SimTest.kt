package com.mtgtrader

import com.mtgtrader.data.ManaOddsCalc
import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOdds
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.128: the win turn reads melee, Skyhunter Strike Force's lieutenant, battle cry, myriad after another keyword, Niko's
 * Shards and its copy ability (with Nesting Dovehawk and Skyhunter Strike Force), Panharmonicon and Flickerwisp.
 */
class Release1128SimTest {
    private fun card(name: String, type: String, cost: String, text: String = "", pt: String? = null, quantity: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, quantity, ManaOddsCalc.cost(cost).manaValue.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val plains = card("Plains", "Basic Land — Plains", "", "({T}: Add {W}.)", produced = "W", quantity = 19)
    private val island = card("Island", "Basic Land — Island", "", "({T}: Add {U}.)", produced = "U", quantity = 18)
    private val plainLeader = card("Leader", "Legendary Creature — Human", "{8}{W}{U}", "", "0/1", commander = true)
    private fun bears(n: Int) = card("Bear", "Creature — Bear", "{1}{W}", "", "2/2", quantity = n)

    private val nikoText = "When Niko enters, create two Shard tokens. (They're enchantments with \"{2}, Sacrifice this token: Scry 1, then draw a card.\")\n" +
        "{2}, {T}: Exile target nonlegendary creature you control. Shards you control become copies of it until the next end step. " +
        "Return it to the battlefield under its owner's control at the beginning of the next end step."
    private val niko = card("Niko, Light of Hope", "Legendary Creature — Human Wizard", "{1}{W}{U}", nikoText, "3/4", commander = true)
    private val plainNiko = card("Niko, Light of Hope", "Legendary Creature — Human Wizard", "{1}{W}{U}",
        "When Niko enters, create two Shard tokens. (They're enchantments with \"{2}, Sacrifice this token: Scry 1, then draw a card.\")", "3/4", commander = true)

    private val skyhunterText = "Flying\nMelee (Whenever this creature attacks, it gets +1/+1 until end of turn for each opponent you attacked this combat.)\n" +
        "Lieutenant — As long as you control your commander, other creatures you control have melee."
    private val dovehawkText = "Flying\nAt the beginning of combat on your turn, populate. (Create a token that's a copy of a creature token you control.)\n" +
        "Whenever a creature token you control enters, put a +1/+1 counter on this creature."

    private fun odds(cards: List<StatsCard>, commander: StatsCard = plainLeader, games: Int = 1500): WinOdds =
        WinOddsCalc.calculate(listOf(commander, plains, island) + cards, "WU", emptyList(), games = games)!!

    private fun classify(c: StatsCard) = WinOddsCalc.classify(c, setOf('W', 'U'), emptyList(), emptySet())

    /** The share of games won by the end of [turn]. */
    private fun WinOdds.by(turn: Int) = byTurn[turn - 1]

    @Test fun myriadAfterAnotherKeywordIsRead() {
        val angels = card("Battle Angels of Tyr", "Creature — Angel Knight", "{2}{W}{W}", "Flying, myriad\nWhenever this creature deals combat damage to a player, draw a card if that player has more cards in hand than each other player.", "4/4")
        assertTrue(classify(angels).myriad)
        val hammers = card("Hammers of Moradin", "Creature — Dwarf Cleric", "{4}{W}{W}", "Myriad (Whenever this creature attacks, for each opponent other than defending player, you may create a token copy that's tapped and attacking that player or a planeswalker they control. Exile the tokens at end of combat.)", "3/3")
        assertTrue(classify(hammers).myriad)
        // Not a keyword: a card that only talks about myriad.
        assertTrue(!classify(card("Squad", "Creature — Human", "{3}", "Nonlegendary artifact creatures you control have myriad.", "2/2")).myriad)
    }

    @Test fun meleeLieutenantAndBattleCryAreRead() {
        val sky = classify(card("Skyhunter Strike Force", "Creature — Cat Knight", "{2}{W}", skyhunterText, "2/2"))
        assertTrue(sky.melee && sky.meleeOthers && sky.meleeNeedsCommander)
        val hero = classify(card("Hero of Bladehold", "Creature — Human Knight", "{2}{W}{W}", "Battle cry (Whenever this creature attacks, each other attacking creature gets +1/+0 until end of turn.)\nWhenever this creature attacks, create two 1/1 white Soldier creature tokens that are tapped and attacking.", "3/4"))
        assertTrue(hero.battleCry)
        assertEquals(2, hero.onAttack.tokens)
        assertTrue(classify(card("Wee Knight", "Creature — Human Knight", "{W}", "First strike, melee", "1/1")).melee)
        // "Battle cry" in a sentence is not the keyword.
        assertTrue(!classify(card("Horn", "Artifact", "{2}", "Creatures you control with battle cry get +1/+1.")).battleCry)
    }

    @Test fun battleCryMakesAttackersHitHarder() {
        val crier = card("Crier", "Creature — Goblin", "{1}{W}", "Battle cry", "2/2", quantity = 12)
        val plain = card("Crier", "Creature — Goblin", "{1}{W}", "", "2/2", quantity = 12)
        val with = odds(listOf(crier, bears(14)))
        val without = odds(listOf(plain, bears(14)))
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(9) > without.by(9) + 10)
    }

    @Test fun lieutenantMeleeStacksWhileTheCommanderIsOut() {
        val leader = card("Leader", "Legendary Creature — Human", "{W}", "", "1/1", commander = true)
        val sky = card("Skyhunter Strike Force", "Creature — Cat Knight", "{2}{W}", skyhunterText, "2/2", quantity = 6)
        val plainSky = card("Skyhunter Strike Force", "Creature — Cat Knight", "{2}{W}", "Flying", "2/2", quantity = 6)
        val with = odds(listOf(sky, bears(20)), leader)
        val without = odds(listOf(plainSky, bears(20)), leader)
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(8) > without.by(8) + 20)
    }

    @Test fun nikoCopiesHeroOfBladehold() {
        val hero = card("Hero of Bladehold", "Creature — Human Knight", "{2}{W}{W}", "Battle cry (Whenever this creature attacks, each other attacking creature gets +1/+0 until end of turn.)\nWhenever this creature attacks, create two 1/1 white Soldier creature tokens that are tapped and attacking.", "3/4", quantity = 4)
        val with = odds(listOf(hero, bears(20)), niko)
        val without = odds(listOf(hero, bears(20)), plainNiko)
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(9) > without.by(9))
    }

    @Test fun nikoTurnsShardsIntoDovehawksThatPopulateForGood() {
        // The owner's example: four Shards become Nesting Dovehawks; each populates, copying a Shard copy, so real
        // Dovehawk tokens stay and populate again every turn.
        val shardMaker = card("Shard Maker", "Creature — Human", "{1}{W}", "When this creature enters, create two Shard tokens.", "1/1", quantity = 8)
        val dovehawk = card("Nesting Dovehawk", "Creature — Bird", "{3}{W}", dovehawkText, "2/2", quantity = 4)
        val with = odds(listOf(shardMaker, dovehawk, bears(14)), niko)
        val without = odds(listOf(shardMaker, dovehawk, bears(14)), plainNiko)
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(10) > without.by(10) + 10)
    }

    @Test fun nikoTurnsShardsIntoSkyhunters() {
        val shardMaker = card("Shard Maker", "Creature — Human", "{1}{W}", "When this creature enters, create two Shard tokens.", "1/1", quantity = 8)
        val sky = card("Skyhunter Strike Force", "Creature — Cat Knight", "{2}{W}", skyhunterText, "2/2", quantity = 3)
        val with = odds(listOf(shardMaker, sky, bears(15)), niko)
        val without = odds(listOf(shardMaker, sky, bears(15)), plainNiko)
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(9) > without.by(9) + 10)
    }

    @Test fun shardsSetOffConstellation() {
        val archonText = "Flying\nLifelink\nPegasus creatures you control have lifelink.\nConstellation — Whenever an enchantment you control enters, create a 2/2 white Pegasus creature token with flying."
        val archon = card("Archon of Sun's Grace", "Enchantment Creature — Archon", "{2}{W}{W}", archonText, "3/4", quantity = 6)
        val shardMaker = card("Shard Maker", "Creature — Human", "{1}{W}", "When this creature enters, create two Shard tokens.", "1/1", quantity = 12)
        val plainMaker = card("Shard Maker", "Creature — Human", "{1}{W}", "", "1/1", quantity = 12)
        val with = odds(listOf(archon, shardMaker, bears(8)))
        val without = odds(listOf(archon, plainMaker, bears(8)))
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(9) > without.by(9))
    }

    @Test fun panharmoniconDoublesEnterTriggers() {
        val panText = "If an artifact or creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time."
        assertTrue(classify(card("Panharmonicon", "Artifact", "{4}", panText)).panharmonicon)
        val pan = card("Panharmonicon", "Artifact", "{2}", panText, quantity = 6)
        val drainer = card("Drainer", "Creature — Human", "{2}{W}", "When this creature enters, each opponent loses 2 life.", "1/1", quantity = 20)
        val with = odds(listOf(pan, drainer, bears(4)))
        val without = odds(listOf(card("Rock", "Artifact", "{2}", "", quantity = 6), drainer, bears(4)))
        assertTrue("${with.damage} vs ${without.damage}", (with.damage[WinOddsCalc.DRAIN] ?: 0) > (without.damage[WinOddsCalc.DRAIN] ?: 0))
    }

    @Test fun flickerwispBlinks() {
        val wisp = classify(card("Flickerwisp", "Creature — Elemental", "{1}{W}{W}", "Flying\nWhen this creature enters, exile another target permanent. Return that card to the battlefield under its owner's control at the beginning of the next end step.", "3/1"))
        assertEquals(1, wisp.onEnter.flicker)
    }
}
