package com.mtgtrader

import com.mtgtrader.data.CardInfo
import com.mtgtrader.data.ScryCard
import com.mtgtrader.data.ScryFace
import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import com.mtgtrader.data.toInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.145's cards that can be played from either side: double-faced and split cards, adventures, omens, prepared spells,
 * Rooms, aftermath, disturb, craft and battles. Made-up cards: each with a cost that can be paid (faster than without it)
 * and with one that can't (exactly as fast).
 */
class WinSim145Test {

    private fun card(name: String, type: String, cost: String, cmc: Int, text: String = "", pt: String? = null, qty: Int = 1, commander: Boolean = false, produced: String = "", back: String? = null) =
        StatsCard(name, name, qty, cmc.toDouble(), type, commander, type, cost, produced, text, null, pt, null, back)

    private val leader = card("Figurehead", "Legendary Creature — Human", "{1}", 1, pt = "1/1", commander = true)
    private fun mountains(n: Int) = card("Mountain", "Basic Land — Mountain", "", 0, "({T}: Add {R}.)", qty = n, produced = "R")
    private fun goats(n: Int) = card("Billy", "Creature — Goat", "{1}", 1, "", "1/1", n)
    private fun mill(n: Int) = card("Sluice", "Sorcery", "{R}", 1, "Mill four cards.", qty = n)

    private fun speed(vararg cards: StatsCard): Int = WinOddsCalc.calculate(listOf(leader) + cards, "R", emptyList(), games = 200, keep = WinOddsCalc.KEEP_ALL)!!.byTurn.sum()

    private fun faces(
        types: Pair<String, String>, costs: Pair<String, String>, cmc: Int, front: String = "", behind: String = "", pt: String? = null, back: String? = "", qty: Int = 20, produced: String = "",
    ) = card("Upside // Downside", "${types.first} // ${types.second}", "${costs.first} // ${costs.second}", cmc, front + CardInfo.FACE_BREAK + behind, pt, qty, back = back, produced = produced)

    private fun with(subject: StatsCard, extra: StatsCard = goats(15)) = speed(subject, mountains(40), extra)

    private fun read(subject: StatsCard) = WinOddsCalc.classify(subject, setOf('R'), emptyList(), emptySet())

    /** [make] with a cost of [low] is faster than with one of {40}, which is exactly as fast as [without] it. */
    private fun gate(without: StatsCard, extra: StatsCard = goats(15), low: String = "{3}", make: (String) -> StatsCard) {
        val blank = with(without, extra)
        assertEquals("Can't be paid", blank, with(make("{40}"), extra))
        val now = with(make(low), extra)
        assertTrue("Can be paid ($now against $blank)", now > blank)
    }

    private fun faster(than: Int, now: Int) = assertTrue("$now against $than", now > than)

    private val burn = "Upside deals 4 damage to each opponent."
    private val beast = "Creature — Beast"

    // Either side.

    @Test
    fun doubleFaced() {
        gate(card("Upside", beast, "{9}", 9, "", "9/9", 20)) { faces(beast to "Sorcery", "{9}" to it, 9, "", "Downside deals 4 damage to each opponent.", "9/9") }
        // The better side, whichever that is.
        gate(card("Upside", "Sorcery", "{9}", 9, "", null, 20)) { faces("Sorcery" to beast, "{9}" to it, 9, back = "6/6") }
        // A creature on the back whose size isn't known isn't played.
        val unknown = read(faces(beast to beast, "{9}" to "{3}", 9, pt = "9/9", back = null))
        assertNull(unknown.other)
        assertEquals(6, read(faces(beast to beast, "{9}" to "{3}", 9, pt = "9/9", back = "6/6")).other!!.power)
    }

    @Test
    fun split() {
        gate(card("Upside", "Sorcery", "{9}", 9, burn, null, 20)) { faces("Sorcery" to "Instant", "{9}" to it, 12, burn, "Downside deals 3 damage to each opponent.") }
        // The smaller half isn't wasted while a much better one is nearly payable.
        faster(with(faces("Sorcery" to "Sorcery", "{40}" to "{1}", 41, burn, "Downside deals 1 damage to each opponent.")), with(faces("Sorcery" to "Sorcery", "{5}" to "{1}", 6, "Upside deals 6 damage to each opponent.", "Downside deals 1 damage to each opponent.")))
        val both = read(faces("Sorcery" to "Instant", "{1}{R}" to "{4}{R}", 7, burn, "Draw three cards."))
        assertEquals("Each half has its own cost", listOf(2, 5), listOf(both.cost.manaValue, both.other!!.cost.manaValue))
        assertNull(both.fused)
    }

    @Test
    fun fuse() {
        fun halves(text: String) = faces("Sorcery" to "Sorcery", "{2}{R}" to "{2}{R}", 6, burn + text, burn.replace("Upside", "Downside") + text)
        val card = read(halves("\nFuse (You may cast one or both halves of this card from your hand.)"))
        assertEquals(6, card.fused!!.cost.manaValue)
        assertNull(read(halves("")).fused)
        faster(with(halves("")), with(halves("\nFuse (You may cast one or both halves of this card from your hand.)")))
    }

    // A spell first.

    @Test
    fun adventure() {
        val creature = card("Upside", beast, "{4}", 4, "", "4/4", 20)
        gate(creature, low = "{1}") { faces(beast to "Sorcery — Adventure", "{4}" to it, 4, "", "Downside deals 2 damage to each opponent. (Then exile this card. You may cast the creature later from exile.)", "4/4") }
        // It comes back from exile, which an omen doesn't.
        fun spell(kind: String) = with(faces(beast to "Sorcery — $kind", "{5}" to "{1}", 5, "", "Downside deals 2 damage to each opponent.", "7/7"))
        assertTrue("${spell("Adventure")} against ${spell("Omen")}", spell("Adventure") > spell("Omen"))
    }

    @Test
    fun omen() = gate(card("Upside", beast, "{9}", 9, "", "9/9", 20)) { faces(beast to "Sorcery — Omen", "{9}" to it, 9, "", "Downside deals 4 damage to each opponent. (Then shuffle this card into its owner's library.)", "9/9") }

    /** The land is played after its adventure; Scryfall gives the card the adventure's cost. */
    @Test
    fun landWithAdventure() {
        fun town(cost: String) = card("Upside // Downside", "Land — Town // Sorcery — Adventure", cost, 0, "{T}: Add {R}." + CardInfo.FACE_BREAK + burn.replace("Upside", "Downside"), qty = 20, produced = "R")
        assertNotNull(read(town("{2}{R}")).other)
        assertNotNull(read(town("{2}{R}")).alone)
        assertTrue(read(town("{2}{R}")).land)
        faster(with(town("{40}")), with(town("{2}{R}")))
    }

    @Test
    fun prepared() {
        val text = "This creature enters prepared. (While it's prepared, you may cast a copy of its spell. Doing so unprepares it.)"
        gate(card("Upside", beast, "{2}", 2, "", "2/2", 20)) { faces(beast to "Sorcery", "{2}" to it, 2, text, "Downside deals 3 damage to each opponent.", "2/2") }
        val again = "At the beginning of your upkeep, if this creature isn't prepared, it becomes prepared."
        fun known(front: String) = faces(beast to "Sorcery", "{2}" to "{2}", 2, front, "Downside deals 1 damage to each opponent.", "2/2")
        faster(with(known(text)), with(known("$text\nWhenever this creature attacks, it becomes prepared.")))
        assertTrue(read(known(text)).entersPrepared)
        val later = read(known("Whenever this creature attacks, it becomes prepared."))
        assertFalse(later.entersPrepared)
        assertTrue(later.onAttack.prepare)
        assertNotNull(read(known(again)).prepared)
    }

    // Rooms.

    private val room = "Enchantment — Room"
    private val door = "When you unlock this door, this Room deals 4 damage to each opponent."

    @Test
    fun rooms() {
        // The other door, first or later.
        gate(card("Upside", "Enchantment", "{2}", 2, "", null, 20)) { faces(room to room, "{2}" to it, 2, "", door) }
        // Both doors do what they do when unlocked, the second one for its cost.
        val both = faces(room to room, "{2}" to "{3}", 5, door, door)
        faster(with(faces(room to room, "{2}" to "{40}", 42, door, door)), with(both))
        val card = read(both)
        assertEquals(2, card.cost.manaValue)
        assertEquals(3, card.other!!.cost.manaValue)
        assertEquals(4, card.onUnlock.drainEach + card.onUnlock.drainOne)
        assertNotNull(card.whole)
        assertNull("Not again when both are open", card.whole!!.onEnter.takeIf { it.any })
    }

    @Test
    fun roomsKeepWhatBothDoorsDo() {
        val upkeep = "At the beginning of your upkeep, this Room deals 1 damage to each opponent."
        faster(with(faces(room to room, "{2}" to "{40}", 42, upkeep, upkeep)), with(faces(room to room, "{2}" to "{2}", 4, upkeep, upkeep)))
    }

    @Test
    fun whenARoomIsFullyUnlocked() {
        val plain = faces(room to room, "{2}" to "{2}", 4, "", "At the beginning of your upkeep, draw a card.")
        fun watcher(text: String) = card("Watcher", beast, "{2}", 2, text, "1/1", 15)
        faster(with(plain, watcher("Whenever an enchantment you control enters, this creature deals 3 damage to each opponent.")),
            with(plain, watcher("Eerie — Whenever an enchantment you control enters and whenever you fully unlock a Room, this creature deals 3 damage to each opponent.")))
        val dear = faces(room to room, "{2}" to "{40}", 42, "At the beginning of your upkeep, draw a card.")
        faster(with(dear, watcher("")), with(dear, watcher("When this creature enters, unlock a locked door of a Room you control.\nWhenever you fully unlock a Room, this creature deals 3 damage to each opponent.")))
    }

    // From the graveyard.

    @Test
    fun aftermath() {
        fun spell(cost: String) = faces("Sorcery" to "Sorcery", "{R}" to cost, 4, "Mill four cards.", "Aftermath (Cast this spell only from your graveyard. Then exile it.)\nDownside deals 3 damage to each opponent.")
        gate(mill(20).copy(name = "Upside")) { spell(it) }
        assertNull("Never from the hand", read(spell("{3}")).other)
    }

    @Test
    fun disturb() {
        fun ghost(cost: String) = faces(beast to "Creature — Spirit", "{40}" to "", 40, "Disturb $cost (You may cast this card from your graveyard transformed for its disturb cost.)", "Flying\nIf Downside would be put into a graveyard from anywhere, exile it instead.", "1/1", "5/5")
        gate(card("Upside", beast, "{40}", 40, "", "1/1", 20), mill(15)) { ghost(it) }
        // As an Aura it needs a creature to go on.
        val aura = read(faces(beast to "Enchantment — Aura", "{2}" to "", 2, "Disturb {2}", "Enchant creature\nEnchanted creature gets +2/+2.", "1/1"))
        assertEquals(2, aura.disturb!!.manaValue)
        assertTrue(aura.back!!.aura)
    }

    @Test
    fun craft() {
        fun made(cost: String, of: String = "artifact") = faces("Artifact" to "Artifact Creature — Golem", "{2}" to "", 2, "Craft with $of $cost ({3}, Exile this artifact, Exile another: Return this card transformed under its owner's control. Craft only as a sorcery.)", "", null, "8/8")
        val idle = card("Upside", "Artifact", "{2}", 2, "", null, 20)
        gate(idle) { made(it) }
        // Without the materials it stays as it is.
        assertEquals(with(idle), with(made("{3}", "one or more Dinosaurs")))
        // Materials that aren't known here aren't guessed.
        assertNull(read(made("{3}", "two that share a card type")).craft)
        val two = read(made("{3}", "two creatures")).craft!!
        assertEquals(2 to listOf("creature"), two.n to two.kinds)
    }

    // Battles.

    @Test
    fun battles() {
        fun siege(defense: String) = faces("Battle — Siege" to "Sorcery", "{2}" to "", 2, "(As a Siege enters, choose an opponent to protect it.)", "Downside deals 9 damage to each opponent.", back = "|$defense")
        gate(card("Upside", "Enchantment", "{2}", 2, "", null, 20), low = "3") { siege(it.trim('{', '}')) }
        faster(with(siege("9")), with(siege("2")))
        // Its defense isn't known: only what the front does.
        assertEquals(0, read(siege("3").copy(backStats = "")).defense)
        assertEquals(3, read(siege("3")).defense)
    }

    @Test
    fun aBattleThatIsntWorthItIsLeftAlone() {
        fun siege(defense: String) = faces("Battle — Siege" to beast, "{2}" to "", 2, "When this Siege enters, it deals 2 damage to each opponent.", "", back = "1/1|$defense")
        assertEquals(with(siege("40")), with(siege("8")))
    }

    @Test
    fun theDefenseIsKept() {
        fun card(vararg f: ScryFace) = ScryCard(id = "x", name = "X", set = "tst", typeLine = f.joinToString(" // ") { it.typeLine }, cardFaces = f.toList()).toInfo().backStats
        assertEquals("4/4|5", card(ScryFace(typeLine = "Battle — Siege", defense = "5"), ScryFace(typeLine = "Creature — Beast", power = "4", toughness = "4")))
        assertEquals("|3", card(ScryFace(typeLine = "Battle — Siege", defense = "3"), ScryFace(typeLine = "Sorcery")))
        assertEquals("Not asked for again", "|", card(ScryFace(typeLine = "Battle — Siege"), ScryFace(typeLine = "Sorcery")))
    }

    /** A cascade or a "mana value" looks at the whole card; what's paid is the half's own. */
    @Test
    fun commandersWithTwoSides() {
        fun leading(cost: String) = StatsCard("Upside // Downside", "x", 1, 9.0, "Legendary Creature — God // Legendary Creature — God", true, "Legendary Creature — God // Legendary Creature — God", "{9} // $cost", "", CardInfo.FACE_BREAK, null, "9/9", null, "7/7")
        fun game(cost: String) = WinOddsCalc.calculate(listOf(leading(cost), mountains(50), card("Idle", "Artifact", "{1}", 1, "", null, 49)), "R", emptyList(), games = 200, keep = WinOddsCalc.KEEP_ALL)!!.byTurn.sum()
        faster(game("{40}"), game("{3}"))
    }
}
