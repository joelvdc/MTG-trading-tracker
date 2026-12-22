package com.mtgtrader

import com.mtgtrader.data.ManaOddsCalc
import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOdds
import com.mtgtrader.data.WinOddsCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.134: the win turn reads the Terra deck's cards: power and mana value limits on what comes back from the graveyard,
 * Terra's {2}, Priest of Fell Rites, Liliana the Repentant's exhaust, Serra Paragon, Banon, Gau, Celes, Siegfried, Braids,
 * Shadow, The Warring Triad and Gogo.
 */
class Release1134SimTest {
    private fun card(name: String, type: String, cost: String, text: String = "", pt: String? = null, quantity: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, quantity, ManaOddsCalc.cost(cost).manaValue.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val swamp = card("Swamp", "Basic Land — Swamp", "", "({T}: Add {B}.)", produced = "B", quantity = 19)
    private val plains = card("Plains", "Basic Land — Plains", "", "({T}: Add {W}.)", produced = "W", quantity = 18)
    private val plainLeader = card("Leader", "Legendary Creature — Human", "{8}{W}{B}", "", "0/1", commander = true)

    private fun odds(cards: List<StatsCard>, commander: StatsCard = plainLeader, games: Int = 1500): WinOdds =
        WinOddsCalc.calculate(listOf(commander, swamp, plains) + cards, "WB", emptyList(), games = games)!!

    private fun classify(c: StatsCard) = WinOddsCalc.classify(c, setOf('W', 'B', 'R'), emptyList(), emptySet())

    private fun WinOdds.by(turn: Int) = byTurn[turn - 1]

    private val terraText = "Trance — At the beginning of combat on your turn, mill two cards. Terra gains flying until end of turn.\n" +
        "Whenever Terra deals combat damage to a player, you may pay {2}. When you do, return target creature card with power 3 or less from your graveyard to the battlefield tapped."

    @Test fun terraReadsItsPowerLimitAndPayment() {
        val terra = classify(card("Terra, Herald of Hope", "Legendary Creature — Human Wizard Warrior", "{R}{W}{B}", terraText, "3/3"))
        assertEquals(2, terra.eachTurn.mill)
        assertEquals(1, terra.onHit.reanimate)
        assertEquals(3, terra.onHit.reanimateMaxPower)
        assertEquals(2, terra.onHit.payFirst)
    }

    @Test fun manaValueLimitsAreRead() {
        val leo = classify(card("General Leo Cristophe", "Legendary Creature — Human Soldier", "{4}{W}",
            "When General Leo Cristophe enters, return up to one target creature card with mana value 3 or less from your graveyard to the battlefield. Then put a +1/+1 counter on General Leo Cristophe for each creature you control.", "2/2"))
        assertEquals(3, leo.onEnter.reanimateMaxValue)
        val alesha = classify(card("Alesha, Who Laughs at Fate", "Legendary Creature — Human Warrior", "{1}{B}{R}",
            "First strike\nWhenever Alesha attacks, put a +1/+1 counter on it.\nRaid — At the beginning of your end step, if you attacked this turn, return target creature card with mana value less than or equal to Alesha's power from your graveyard to the battlefield.", "2/2"))
        // Behind its condition since 1.140.
        assertTrue(alesha.onEndStep.parts.single().reanimateUpToPower)
        assertEquals(WinOddsCalc.Check.ATTACKED, alesha.onEndStep.parts.single().need?.check)
        assertEquals(1, alesha.onAttack.selfCounters)
    }

    @Test fun aPowerLimitKeepsBigCreaturesInTheGraveyard() {
        val big = card("Big", "Creature — Giant", "{9}{B}{B}{B}", "", "8/8", quantity = 14)
        val miller = card("Miller", "Enchantment", "{1}{B}", "At the beginning of your first main phase, mill three cards.", quantity = 10)
        fun back(limit: String) = card("Back", "Sorcery", "{1}{B}", "Return target creature card ${limit}from your graveyard to the battlefield.", quantity = 12)
        val free = odds(listOf(big, miller, back("")))
        val limited = odds(listOf(big, miller, back("with power 3 or less ")))
        assertTrue("${free.byTurn} vs ${limited.byTurn}", free.by(12) > limited.by(12) + 20)
    }

    @Test fun priestSacrificesItselfAndUnearths() {
        val priest = classify(card("Priest of Fell Rites", "Creature — Human Warlock", "{W}{B}",
            "{T}, Pay 3 life, Sacrifice this creature: Return target creature card from your graveyard to the battlefield. Activate only as a sorcery.\nUnearth {3}{W}{B}", "2/2"))
        assertEquals(1, priest.taps.size)
        assertTrue(priest.taps[0].sacrificeSelf)
        assertEquals(1, priest.taps[0].reanimate)
        assertEquals(5, priest.unearthCost!!.manaValue)
        // Sacrificing itself for a card or a land is read since 1.141, for something the win turn doesn't count it isn't.
        assertTrue(classify(card("Elder", "Creature — Snake", "{1}{G}", "Sacrifice this creature: You gain 3 life.", "1/1")).activated.isEmpty())
        assertTrue(classify(card("Elder", "Creature — Snake", "{1}{G}", "Sacrifice this creature: Draw a card.", "1/1")).activated.single().sacrificeSelf)
    }

    @Test fun lilianaMillsAndExhaustsOnce() {
        val liliana = classify(card("Liliana the Repentant", "Legendary Creature — Human Warlock", "{2}{B}{B}",
            "Whenever another creature or planeswalker you control enters, mill two cards.\nExhaust — {5}{B}: Return target creature or planeswalker card from your graveyard to the battlefield. Put a +1/+1 counter on Liliana. Activate only as a sorcery.", "2/2"))
        assertEquals(2, liliana.onCreatureEnter.mill)
        assertTrue(liliana.creatureEnterAnother)
        assertEquals(1, liliana.activated.size)
        assertTrue(liliana.activated[0].exhaust)
        assertEquals(1, liliana.activated[0].reanimate)
    }

    @Test fun paragonAndBanonCastFromTheGraveyard() {
        val paragon = classify(card("Serra Paragon", "Creature — Angel", "{3}{W}",
            "Flying\nOnce during each of your turns, you may play a land from your graveyard or cast a permanent spell with mana value 3 or less from your graveyard. If you do, it gains \"When this permanent is put into a graveyard from the battlefield, exile it and you gain 2 life.\"", "3/4"))
        assertEquals("permanent:3", paragon.castFromGraveyard)
        val banon = classify(card("Banon, the Returners' Leader", "Legendary Creature — Human Cleric Rebel", "{1}{W}",
            "Pray — Once during each of your turns, you may cast a creature spell from among cards in your graveyard that were put there from anywhere other than the battlefield this turn.", "1/3"))
        assertEquals("fresh", banon.castFromGraveyard)
    }

    @Test fun paragonRecastsSmallCreatures() {
        val bear = card("Bear", "Creature — Bear", "{1}{W}", "", "3/2", quantity = 16)
        val looter = card("Looter", "Sorcery", "{B}", "Draw two cards, then discard two cards.", quantity = 8)
        val paragon = card("Serra Paragon", "Creature — Angel", "{3}{W}", "Flying\nOnce during each of your turns, you may play a land from your graveyard or cast a permanent spell with mana value 3 or less from your graveyard.", "3/4", quantity = 4)
        val plainParagon = card("Serra Paragon", "Creature — Angel", "{3}{W}", "Flying", "3/4", quantity = 4)
        val with = odds(listOf(bear, looter, paragon), games = 3000)
        val without = odds(listOf(bear, looter, plainParagon), games = 3000)
        assertTrue("${with.byTurn} vs ${without.byTurn}", with.by(11) > without.by(11) + 3)
    }

    @Test fun gauCelesAndSiegfriedAreRead() {
        val gau = classify(card("Gau, Feral Youth", "Legendary Creature — Human Berserker", "{1}{R}",
            "Rage — Whenever Gau attacks, put a +1/+1 counter on it.\nAt the beginning of each end step, if a card left your graveyard this turn, Gau deals damage equal to its power to each opponent.", "2/2"))
        assertEquals(1, gau.onAttack.selfCounters)
        assertTrue(gau.endPowerDamage)
        val celes = classify(card("Celes, Rune Knight", "Legendary Creature — Human Wizard Knight", "{1}{R}{W}{B}",
            "When Celes enters, discard any number of cards, then draw that many cards plus one.\nWhenever one or more other creatures you control enter, if one or more of them entered from a graveyard or was cast from a graveyard, put a +1/+1 counter on each creature you control.", "4/4"))
        assertEquals(1, celes.graveyardEnterCounters)
        val siegfried = classify(card("Siegfried, Famed Swordsman", "Legendary Creature — Human Warrior Rogue", "{1}{B}",
            "Menace\nWhen Siegfried enters, mill three cards. Then put X +1/+1 counters on Siegfried, where X is twice the number of creature cards in your graveyard.", "2/2"))
        assertEquals(3, siegfried.onEnter.mill)
        assertEquals(2, siegfried.onEnter.countersPerGraveyardCreature)
        assertEquals(0, siegfried.onEnter.selfCounters)
    }

    @Test fun gauBurnsWhenCardsLeaveTheGraveyard() {
        val gauText = "At the beginning of each end step, if a card left your graveyard this turn, Gau deals damage equal to its power to each opponent."
        val gau = card("Gau", "Creature — Human Berserker", "{1}{B}", gauText, "4/2", quantity = 6)
        val plainGau = card("Gau", "Creature — Human Berserker", "{1}{B}", "", "4/2", quantity = 6)
        val raiser = card("Raiser", "Enchantment", "{1}{W}", "At the beginning of your first main phase, mill two cards.\nAt the beginning of your end step, return target creature card from your graveyard to the battlefield.", quantity = 8)
        val bear = card("Bear", "Creature — Bear", "{1}{W}", "", "2/2", quantity = 12)
        val with = odds(listOf(gau, raiser, bear))
        val without = odds(listOf(plainGau, raiser, bear))
        assertTrue("${with.damage} vs ${without.damage}", (with.damage[WinOddsCalc.DRAIN] ?: 0) > (without.damage[WinOddsCalc.DRAIN] ?: 0))
    }

    @Test fun braidsShadowTriadAndGogoAreRead() {
        assertTrue(classify(card("Braids, Arisen Nightmare", "Legendary Creature — Nightmare", "{1}{B}{B}",
            "At the beginning of your end step, you may sacrifice an artifact, creature, enchantment, land, or planeswalker. If you do, each opponent may sacrifice a permanent of their choice that shares a card type with it. For each opponent who doesn't, that player loses 2 life and you draw a card.", "3/3")).braids)
        val shadow = classify(card("Shadow, Mysterious Assassin", "Legendary Creature — Human Assassin", "{2}{B}",
            "Deathtouch\nThrow — Whenever Shadow deals combat damage to a player, you may sacrifice another nonland permanent. If you do, draw two cards and each opponent loses life equal to the mana value of the sacrificed permanent.", "3/3"))
        assertTrue(shadow.onHit.sacrificeForMv)
        assertEquals(2, shadow.onHit.draw)
        assertEquals(8, classify(card("The Warring Triad", "Legendary Artifact Creature — God", "{3}{R}{W}{B}",
            "Flying, trample, haste\nAs long as there are fewer than eight cards in your graveyard, The Warring Triad isn't a creature.\n{T}, Mill a card: Target player adds one mana of any color. (Activate only as an instant.)", "5/5")).creatureFromGraveyard)
        assertTrue(classify(card("Gogo, Mysterious Mime", "Legendary Creature — Wizard", "{1}{R}",
            "At the beginning of combat on your turn, you may have Gogo become a copy of another target creature you control until end of turn, except its name is Gogo, Mysterious Mime. If you do, Gogo and that creature each get +2/+0 and gain haste until end of turn and attack this turn if able.", "2/2")).gogo)
    }

    @Test fun theTriadWaitsForAFullGraveyard() {
        val triad = card("Triad", "Artifact Creature — God", "{3}{W}", "Flying, trample, haste\nAs long as there are fewer than eight cards in your graveyard, Triad isn't a creature.", "5/5", quantity = 12)
        val plainTriad = card("Triad", "Artifact Creature — God", "{3}{W}", "Flying, trample, haste", "5/5", quantity = 12)
        val bear = card("Bear", "Creature — Bear", "{1}{W}", "", "2/2", quantity = 12)
        val with = odds(listOf(triad, bear))
        val without = odds(listOf(plainTriad, bear))
        assertTrue("${with.byTurn} vs ${without.byTurn}", without.by(10) > with.by(10) + 20)
        assertFalse(with.byTurn == without.byTurn)
    }
}
