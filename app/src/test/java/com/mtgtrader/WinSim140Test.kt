package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import com.mtgtrader.data.WinOddsCalc.Check
import com.mtgtrader.data.WinOddsCalc.Need
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.140's reading and playing of conditions, kickers, one creature attacking again and the effects added after them. Made-up
 * cards, so nothing depends on a card's name: each effect with its condition met (faster than without it) and not met (exactly
 * as fast as a card without the text).
 */
class WinSim140Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "") =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")

    /** The chances to have won by each turn, all together: higher is faster. */
    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200)!!.byTurn.sum()

    /** A deck of [text] on a cheap 1/1 (or [type]), with 40 lands and [extra] cards. */
    private fun with(text: String, type: String = "Creature — Goat", cost: String = "{2}", cmc: Int = 2, extra: List<StatsCard> = emptyList()) =
        speed(card("Subject", type, cost, cmc, text, pt = if ("Creature" in type) "1/1" else null, qty = 20), mountains(40), *extra.toTypedArray())

    private fun gate(met: String, unmet: String, plain: String = "", type: String = "Creature — Goat", cost: String = "{2}", cmc: Int = 2, extra: List<StatsCard> = emptyList()) {
        val blank = with(plain, type, cost, cmc, extra)
        assertEquals("Not met does nothing: $unmet", blank, with(unmet, type, cost, cmc, extra))
        val faster = with(met, type, cost, cmc, extra)
        assertTrue("Met helps: $met ($faster against $blank)", faster > blank)
    }

    private fun need(words: String) = WinOddsCalc.needOf(words)

    @Test
    fun conditionsAreRead() {
        assertEquals(Need(Check.CONTROL, 6, "land"), need("you control six or more lands"))
        assertEquals(Need(Check.CONTROL, 1, "artifact"), need("you control an artifact"))
        assertEquals(Need(Check.CONTROL, 1, "elf", other = true), need("you control another Elf"))
        assertEquals(Need(Check.CONTROL, 3, "elf"), need("you control three or more Elves"))
        assertEquals(Need(Check.CONTROL, 2, "artifact&creature"), need("you control two or more artifact creatures"))
        assertEquals(Need(Check.CONTROL, 1, "forest|plains"), need("you control a Forest or a Plains"))
        assertEquals(Need(Check.CONTROL, 1, "creature&decayed", none = true), need("you control no creatures with decayed"))
        assertEquals(Need(Check.POWER, 1, power = 4), need("you control a creature with power 4 or greater"))
        assertEquals(Need(Check.GRAVEYARD_TYPES, 4), need("there are four or more card types among cards in your graveyard"))
        assertEquals(Need(Check.GRAVEYARD, 7), need("there are seven or more cards in your graveyard"))
        assertEquals(Need(Check.GRAVEYARD, 4, "creature"), need("you have four or more creature cards in your graveyard"))
        assertEquals(Need(Check.DRAWN, 2), need("you've drawn more than one card this turn"))
        assertEquals(Need(Check.GAINED, 3), need("you gained 3 or more life this turn"))
        assertEquals(Need(Check.HAND_MOST, 1), need("you have one or fewer cards in hand"))
        // Since 1.152.
        assertEquals(Check.CONTROL, need("you control seven or more lands with different names")?.check)
        // Since 1.154.
        assertEquals(Check.MORE_LANDS, need("an opponent controls more lands than you")?.check)
        // What it can't tell stays as it was: the opponents' side, and kinds the battlefield doesn't know.
        listOf(
            "you control a snow permanent",
            "you control the creature with the greatest power", "you do", "able",
        ).forEach { assertNull(it, need(it)) }
    }

    @Test
    fun upkeepCombatAndEndStepConditions() {
        val dragon = "create a 5/5 red Dragon creature token with flying."
        gate("At the beginning of your upkeep, if you control three or more lands, $dragon", "At the beginning of your upkeep, if you control 30 or more lands, $dragon")
        gate("At the beginning of combat on your turn, if you control your commander, $dragon", "At the beginning of combat on your turn, if you control a Gate, $dragon")
        gate("At the beginning of your end step, if you attacked this turn, $dragon", "At the beginning of your end step, if you attacked with 30 or more creatures this turn, $dragon")
        gate("At the beginning of your end step, if you control no Gates, $dragon", "At the beginning of your end step, if you control no lands, $dragon")
        // The more lands it asks for, the later it helps.
        assertTrue(with("At the beginning of your upkeep, if you control two or more lands, $dragon") > with("At the beginning of your upkeep, if you control eight or more lands, $dragon"))
        // At the end of the sentence, and as a second sentence.
        gate("At the beginning of your end step, $dragon".removeSuffix(".") + " if you control a creature.", "At the beginning of your end step, ${dragon.removeSuffix(".")} if you control a Gate.")
    }

    @Test
    fun enteringSpellsAndLordsWithAConditon() {
        gate("When Subject enters, if you control a creature with power 1 or greater, create a 4/4 green Beast creature token.", "When Subject enters, if you control a creature with power 40 or greater, create a 4/4 green Beast creature token.")
        val burn = "Subject deals 15 damage to each opponent."
        gate("If you control two or more lands, $burn", "If you control a Gate, $burn", type = "Sorcery")
        gate("As long as you control three or more lands, creatures you control get +2/+2.", "As long as you control 30 or more lands, creatures you control get +2/+2.")
        gate("This creature gets +5/+5 as long as you control three or more lands.", "This creature gets +5/+5 as long as you control 30 or more lands.")
        // "Instead" replaces: three cards, not two and three.
        val instead = WinOddsCalc.classify(card("Subject", "Sorcery", "{2}", 2, "Draw two cards. If you control an artifact, draw three cards instead."), setOf('R'), emptyList(), emptySet())
        assertEquals(2, instead.drawOnce)
        assertEquals(1, instead.onEnter.parts.single().draw)
    }

    @Test
    fun kickerIsPaid() {
        val burn = "If this spell was kicked, Subject deals 20 damage to each opponent."
        val cheap = with("Kicker {1}\n$burn", "Sorcery")
        val dear = with("Kicker {5}\n$burn", "Sorcery")
        assertTrue("A dearer kicker is slower: $cheap, $dear", cheap > dear)
        assertEquals("Never paid does nothing", with("", "Sorcery"), with("Kicker {25}\n$burn", "Sorcery"))
        assertEquals("Colours the deck hasn't got", with("", "Sorcery"), with("Kicker {U}\n$burn", "Sorcery"))
        // Without its kicker the rest still happens, and a permanent's kicker works on entering.
        assertTrue(with("Kicker {25}\nSubject deals 9 damage to each opponent. $burn", "Sorcery") > with("", "Sorcery"))
        val beast = "When Subject enters, if it was kicked, create a 6/6 green Beast creature token."
        assertTrue(with("Kicker {1}\n$beast") > with("Kicker {25}\n$beast"))
        assertEquals(with(""), with("Kicker {25}\n$beast"))
    }

    @Test
    fun oneCreatureAttacksAgain() {
        val big = listOf(card("Ox", "Creature — Ox", "{2}", 2, pt = "4/4", qty = 10))
        val after = "After this phase, there is an additional combat phase."
        val none = with("", extra = big)
        val one = with("Whenever this creature attacks, untap target creature. $after", extra = big)
        val itself = with("Whenever this creature attacks, untap it. $after", extra = big)
        val all = with("Whenever this creature attacks, untap all creatures you control. $after", extra = big)
        assertTrue("All $all, the best $one, itself $itself, none $none", all > one && all > itself && minOf(one, itself) > none)
        // Delirium (four card types in the graveyard) doesn't happen in a deck of creatures.
        val delirium = "Delirium — Whenever this creature attacks for the first time each turn, if there are four or more card types among cards in your graveyard, untap target creature. $after"
        assertEquals(none, with(delirium, extra = big))
    }

    @Test
    fun optionalPaymentsCostMana() {
        val after = "untap all attacking creatures and after this phase, there is an additional combat phase."
        val free = with("Whenever this creature attacks, $after")
        val paid = with("Whenever this creature attacks, you may pay {5}{R}{R}. If you do, $after")
        val never = with("Whenever this creature attacks, you may pay {5}{U}{U}. If you do, $after")
        assertTrue("$free, $paid, $never", free > paid && paid > never)
        assertEquals(with(""), never)
    }

    // Step 2: the effects that were missing. [better]: the text helps, compared with the same card without it.
    private fun better(text: String, type: String = "Enchantment", extra: List<StatsCard> = emptyList(), plain: String = "", cost: String = "{2}", cmc: Int = 2) {
        val a = with(text, type, cost, cmc, extra)
        val b = with(plain, type, cost, cmc, extra)
        assertTrue("$text: $a, without it $b", a > b)
    }

    /** No faster than a card without the text; it can be slower, for the mana it cost. */
    private fun same(text: String, type: String = "Enchantment", extra: List<StatsCard> = emptyList(), plain: String = "", cost: String = "{2}", cmc: Int = 2) {
        val a = with(text, type, cost, cmc, extra)
        val b = with(plain, type, cost, cmc, extra)
        assertTrue("$text shouldn't help: $a, without it $b", a <= b)
    }

    private fun read(text: String, type: String = "Enchantment") = WinOddsCalc.classify(card("Subject", type, "{2}{R}", 3, text), setOf('R'), emptyList(), emptySet())

    private val makers = listOf(card("Maker", "Sorcery", "{2}", 2, "Create two 2/2 white Knight creature tokens.", qty = 12))
    private val oxen = listOf(card("Ox", "Creature — Ox", "{2}", 2, pt = "3/3", qty = 12))
    private val growers = listOf(card("Grower", "Creature — Plant", "{2}", 2, "At the beginning of your upkeep, put a +1/+1 counter on Grower.", pt = "1/1", qty = 12))

    @Test
    fun tokenDoublers() {
        val twice = "If an effect would create one or more tokens under your control, it creates twice that many of those tokens instead."
        better(twice, extra = makers)
        same(twice, extra = oxen)
        val thrice = "If one or more creature tokens would be created under your control, three times that many of those tokens are created instead."
        assertTrue(with(thrice, "Enchantment", extra = makers) > with(twice, "Enchantment", extra = makers))
        better("If one or more tokens would be created under your control, those tokens plus that many 1/1 green Squirrel creature tokens are created instead.", extra = makers)
        // Only creature tokens: Treasures aren't tripled.
        assertTrue(read(thrice).tokenTimesCreature)
        assertFalse(read(twice).tokenTimesCreature)
        val soldiers = read("If one or more creature tokens would be created under your control, those tokens plus that many 1/1 white Soldier creature tokens are created instead.")
        assertTrue(soldiers.tokenPlus != null && soldiers.tokenTimesCreature)
        // An opponent's tokens aren't ours.
        assertEquals(1, read("If one or more tokens would be created under an opponent's control, that player creates half that many instead.").tokenTimes)
    }

    @Test
    fun counterDoublers() {
        val twice = "If one or more +1/+1 counters would be put on a creature you control, twice that many +1/+1 counters are put on that creature instead."
        better(twice, extra = growers)
        same(twice, extra = oxen)
        better("If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.", extra = growers)
        assertFalse("Only +1/+1 counters, so not loyalty", read(twice).loyaltyTimes)
        assertTrue(read("If an effect would put one or more counters on a permanent you control, it puts twice that many of those counters on that permanent instead.").loyaltyTimes)
        better("Whenever Subject attacks, double the number of +1/+1 counters on each creature you control.", "Creature — Goat", growers)
        same("Whenever Subject attacks, double the number of +1/+1 counters on each creature you control.", "Creature — Goat", oxen)
    }

    @Test
    fun damageDoublers() {
        val twice = "If a source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead."
        val creatures = "If a creature you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead."
        val noncombat = "If a source you control would deal noncombat damage to an opponent or a permanent an opponent controls, it deals double that damage to that player or permanent instead."
        val burn = listOf(card("Burn", "Sorcery", "{2}", 2, "Burn deals 4 damage to each opponent.", qty = 12))
        val drain = listOf(card("Drain", "Sorcery", "{2}", 2, "Each opponent loses 4 life.", qty = 12))
        better(twice, extra = oxen)
        better(creatures, extra = oxen)
        better(noncombat, extra = burn)
        // Losing life isn't damage.
        same(noncombat, extra = drain)
        assertTrue(with(creatures, "Enchantment", extra = burn) < with(twice, "Enchantment", extra = burn))
        val red = "If a red source you control would deal damage to an opponent or a permanent an opponent controls, it deals that much damage plus 2 instead."
        better(red, extra = listOf(card("Imp", "Creature — Imp", "{R}", 1, pt = "1/1", qty = 12)))
        same(red, extra = listOf(card("Myr", "Artifact Creature — Myr", "{1}", 1, pt = "1/1", qty = 12)))
    }

    @Test
    fun extraTurns() {
        better("Take an extra turn after this one.", "Sorcery", oxen)
        better("Target player takes two extra turns after this one.", "Sorcery", oxen)
        better("Whenever Subject deals combat damage to a player, take an extra turn after this one.", "Creature — Goat", oxen)
        // Since 1.149 the turn that loses the game is taken when it wins (see WinSim149Test).
        same("Target opponent takes an extra turn after this one.", "Sorcery", oxen)
        assertEquals("Its own cost line doesn't matter", 1, read("Buyback—Sacrifice three Islands.\nTarget player takes an extra turn after this one.", "Sorcery").onEnter.extraTurns)
        assertTrue(read("Subject can't attack during extra turns.", "Creature — Goat").noExtraAttack)
    }

    @Test
    fun lifeGainAndItsPayoffs() {
        val healers = listOf(card("Healer", "Creature — Cleric", "{1}", 1, "Whenever another creature you control enters, you gain 1 life.", pt = "1/1", qty = 12))
        val linked = listOf(card("Bat", "Creature — Bat", "{2}", 2, "Lifelink", pt = "3/3", qty = 12))
        val drain = "Whenever you gain life, each opponent loses 2 life."
        better(drain, extra = healers)
        better(drain, extra = linked)
        // Nobody gains life here, and life without a payoff changes nothing.
        same(drain, extra = oxen)
        assertEquals(with("", extra = oxen), with("When Subject enters, you gain 5 life.", extra = oxen))
        better("Whenever you gain life, target opponent loses that much life.", extra = linked)
        better("Whenever you gain life, put a +1/+1 counter on Subject.", "Creature — Goat", healers)
        better("Whenever you gain life, put a +1/+1 counter on each creature you control.", extra = healers)
        better("Creatures you control have lifelink.", extra = oxen + card("Bond", "Enchantment", "{2}", 2, "Whenever you gain life, target opponent loses that much life.", qty = 6))
        better("If you would gain life, you gain twice that much life instead.", extra = linked + card("Bond", "Enchantment", "{2}", 2, "Whenever you gain life, target opponent loses that much life.", qty = 6))
        // The two halves of the loop finish the table; each alone doesn't.
        val loop = "Whenever an opponent loses life, you gain that much life."
        val bond = listOf(card("Bond", "Enchantment", "{2}", 2, "Whenever you gain life, target opponent loses that much life.", qty = 12))
        better(loop, extra = bond + oxen)
        same(loop, extra = oxen)
        gate("At the beginning of your end step, if you gained 3 or more life this turn, create a 5/5 red Dragon creature token.", "At the beginning of your end step, if you gained 30 or more life this turn, create a 5/5 red Dragon creature token.", extra = linked)
        // "Once each turn" triggers.
        assertTrue(read("Whenever you gain life for the first time each turn, draw a card.").onGain.oncePerTurn)
    }

    @Test
    fun theGreatestPower() {
        val big = listOf(card("Giant", "Creature — Giant", "{2}", 2, pt = "6/6", qty = 12))
        better("Draw cards equal to the greatest power among creatures you control.", "Sorcery", big)
        better("Until end of turn, creatures you control gain trample and get +X/+X, where X is the greatest power among creatures you control.", "Sorcery", big)
        same("Draw cards equal to the greatest power among creatures you control.", "Sorcery", emptyList())
    }

    @Test
    fun infectIsPoison() {
        val plain = listOf(card("Myr", "Artifact Creature — Myr", "{2}", 2, pt = "3/3", qty = 14))
        val infect = listOf(card("Myr", "Artifact Creature — Myr", "{2}", 2, "Infect (This creature deals damage to creatures in the form of -1/-1 counters and to players in the form of poison counters.)", pt = "3/3", qty = 14))
        assertTrue(with("", extra = infect) > with("", extra = plain))
        better("Until end of turn, creatures you control get +1/+1 and gain trample and infect.", "Sorcery", plain)
        better("Equipped creature has infect.\nEquip {1}", "Artifact — Equipment", listOf(card("Giant", "Creature — Giant", "{2}", 2, pt = "10/10", qty = 12)))
    }

    @Test
    fun cheaperSpells() {
        val beasts = listOf(card("Beast", "Creature — Beast", "{4}{R}", 5, pt = "5/5", qty = 14))
        better("Creature spells with power 4 or greater you cast cost {2} less to cast.".replace("Creature spells with power 4 or greater you cast", "Creature spells you cast with power 4 or greater"), extra = beasts)
        same("Creature spells you cast with power 6 or greater cost {2} less to cast.", extra = beasts)
        better("Red creature spells you cast cost {1} less to cast.", extra = beasts)
        same("Blue creature spells you cast cost {1} less to cast.", extra = beasts)
        better("Creature spells of the chosen type you cast cost {2} less to cast.".replace("Creature spells of the chosen type you cast", "Creature spells you cast of the chosen type"), extra = beasts)
        better("Each spell you cast that's red or green costs {1} less to cast.", extra = beasts)
        better("Spells cost {1} less to cast.", extra = beasts)
        val burn = "Subject deals 25 damage to each opponent."
        gate("This spell costs {6} less to cast if you control three or more lands.\n$burn", "This spell costs {6} less to cast if you control a Gate.\n$burn", plain = burn, type = "Sorcery", cost = "{8}{R}", cmc = 9)
        better("This spell costs {X} less to cast, where X is the greatest power among creatures you control.\n$burn", "Sorcery", oxen, burn, "{8}{R}", 9)
        better("This spell costs {X} less to cast, where X is the total power of creatures you control.\n$burn", "Sorcery", oxen, burn, "{8}{R}", 9)
    }

    @Test
    fun creaturesEnteringAndChosenTypes() {
        better("Whenever a creature you control enters, put a +1/+1 counter on each creature you control.", extra = oxen)
        better("Whenever a creature you control with power 3 or greater enters, draw a card.", extra = oxen)
        same("Whenever a creature you control with power 4 or greater enters, draw a card.", extra = oxen)
        better("As Subject enters, choose a creature type.\nCreatures you control of the chosen type get +2/+2.", extra = oxen)
        better("Whenever you cast a creature spell, put a +1/+1 counter on Subject.", "Creature — Goat", oxen)
        same("Whenever you cast an artifact spell, put a +1/+1 counter on Subject.", "Creature — Goat", oxen)
        better("Landfall — Whenever a land you control enters, put a +1/+1 counter on target creature.", extra = oxen)
        // "For each charge counter" isn't a plain +1/+1.
        assertTrue(read("Creatures you control of the chosen type get +1/+1 for each charge counter on this artifact.", "Artifact").lords.single().per?.tally == WinOddsCalc.Tally.COUNTERS)
        assertEquals("pegasus", read("Whenever another Pegasus you control enters, you gain 1 life.").gains.single().kinds?.single())
    }
}
