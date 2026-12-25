package com.mtgtrader.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random

/**
 * When the deck can win (since 1.52), from [games] games played alone against three players at 40 life.
 * [byTurn] is the share of games (whole percent) won by each turn, turn 1 first; [byCombo] the share won with a
 * combo by then, and [byMaze] with Maze's End (since 1.54). [damage] is each [WinOddsCalc] damage source's share of
 * the damage dealt in the games won, and [commanderKnockouts] the share of games won where commander damage knocked out
 * at least one player.
 */
@Serializable
data class WinOdds(
    val games: Int,
    val byTurn: List<Int>,
    val byCombo: List<Int>,
    val damage: Map<String, Int>,
    val commanderKnockouts: Int,
    val counted: WinCounted,
    val byMaze: List<Int> = emptyList(),
) {
    val turns get() = byTurn.size

    /** The first turn by which [percent] of the games are won, or null when not by the last turn. */
    fun turnFor(percent: Int): Int? = byTurn.indexOfFirst { it >= percent }.takeIf { it >= 0 }?.plus(1)

    /** The turn 4 in 10 games are won by: the one the bracket cards show (since 1.54; half the games before). */
    val fourInTen get() = turnFor(40)
    /** The turn the deck usually wins by (half the games or more). */
    val usual get() = turnFor(50)
    val nineInTen get() = turnFor(90)

    /** The first turn the deck wins at all: 1% of the games or more (since 1.54). */
    val firstWin get() = turnFor(1)

    /** "T11", or "T15+" when not 4 in 10 games by the last turn. */
    val label get() = fourInTen?.let { "T$it" } ?: "T$turns+"

    /** From the first win to 9 in 10 games: 8 to 10 turns (since 1.54). */
    val window: IntRange
        get() {
            val start = (firstWin ?: (turns - 7)).coerceIn(1, maxOf(1, turns - 7))
            val end = (nineInTen ?: turns).coerceIn(minOf(start + 7, turns), minOf(turns, start + 9))
            return start..end
        }

    /** "Combat 53%, commander damage 46%." (the sources doing at least 3% of the damage). */
    val damageText: String
        get() = damage.entries.filter { it.value >= 3 }.sortedByDescending { it.value }
            .joinToString(", ") { (k, v) -> "${WinOddsCalc.sourceLabel(k)} $v%" }
            .replaceFirstChar(Char::uppercase).let { if (it.isEmpty()) it else "$it." }

    /** The share of games won with a combo (by the last turn). */
    val comboShare get() = byCombo.lastOrNull() ?: 0

    /** The share of games won with Maze's End (by the last turn). Since 1.54. */
    val mazeShare get() = byMaze.lastOrNull() ?: 0
}

/** What the win turn counted in the deck, for its "How?". */
@Serializable
data class WinCounted(
    val creatures: Int = 0,
    val tokenMakers: Int = 0,
    val triggers: Int = 0,
    val drains: Int = 0,
    val gear: Int = 0,
    val pumps: Int = 0,
    /** The combos that can win, each as "A + B", with what else they need ("with Obelisk Spider"). */
    val combos: List<String> = emptyList(),
    /** Tutors that fetch a missing combo piece (since 1.53). */
    val tutors: Int = 0,
    /** Cards counting what's on the battlefield or triggering on a kind entering ("for each Shrine", since 1.54). */
    val counting: Int = 0,
    /** Cards that make sacrifices pay (untaps, Marionette Master, Titania…) and X spells (since 1.54). */
    val sacrifice: Int = 0,
    val xSpells: Int = 0,
    /** The deck has Maze's End (since 1.54). */
    val mazeEnd: Boolean = false,
    /** Cards that fill or use the graveyard: mill, looting, reanimation, casting from it (since 1.55). */
    val graveyard: Int = 0,
    /** Cards that copy or flicker creatures, or cheat them in (polymorph, Sneak Attack) (since 1.55). */
    val copies: Int = 0,
    /** Planeswalkers, with the loyalty abilities the win turn reads (since 1.55). */
    val planeswalkers: Int = 0,
    /** Cascade, discover and paradigm cards (since 1.55). */
    val cascade: Int = 0,
)

/**
 * Plays a Commander deck alone many times ("goldfishing") to see by which turn it wins: all three opponents
 * from 40 to 0, 21 commander damage from one commander knocking a player out, or a combo that wins on its own.
 * The mana works as for the commander odds ([ManaOddsCalc]: a land a turn, mana rocks, creatures
 * and land ramp); which opening hands are kept is its own rule since 1.150 ([Openings]). Then each turn the deck:
 * - casts its commander, creatures, token makers, equipment, auras and the cards that deal damage, the most
 *   expensive it can pay for first (with a "first spell each turn" trigger, the biggest spell leads);
 * - puts equipment and auras on its commander (or else its biggest creature) and keeps pump spells for combat;
 * - attacks with everything that can (no blockers: it plays alone), creatures from the turn after they came in
 *   unless they have haste; each attacker hits one opponent (since 1.56);
 * - counts damage triggers read from the cards' rules text: casting spells (Vial Smasher, The Lord of Pain),
 *   creatures or lands entering (Purphoros, landfall), the start of the turn, attacking, and tap abilities.
 * Combos (since 1.53, see [plan]): those that win the game or deal infinite damage; endless loops of deaths,
 * creatures entering or -1/-1 counters when the deck has a card that turns them into life loss (Obelisk Spider,
 * Blood Artist, Purphoros); endless tokens, winning the turn after. Their cards must be in hand, on the battlefield
 * or in the command zone with the mana to cast the missing ones, and what Commander Spellbook lists as needed
 * first must be there (other creatures, a card that can start the loop, an opponent's creature from turn 4).
 * Tutors fetch a missing combo piece. Since 1.54 also:
 * - effects that count permanents ("for each Shrine you control", "where X is the number of Gates…") and triggers on a
 *   kind of permanent entering ("whenever another Shrine you control enters"), with tokens keeping their types;
 * - Maze's End: ten Gates with different names win; Gate searches bring real Gates, and lands may enter untapped;
 * - sacrifice abilities (Baba Lysaga) used at once and again with untaps and Marvin, Liquimetal, and their payoffs;
 * - X spells draining each opponent, and Double Vision copying the first instant or sorcery.
 * Since 1.55 also:
 * - mana: ramp spells' every land, Treasures as one-use mana (Ganax, Goldspan, Xorn), cost reducers ("Dragon spells
 *   you cast cost {2} less", affinity), mana creatures with haste; lands and rocks pay first, and a creature that taps
 *   for mana or for an ability (Vohar, Tawnos) doesn't attack;
 * - pumps: team pumps from creatures entering or attacking, +X/+X for the creatures you control (Craterhoof), lords of
 *   a creature type, pumps paid with the mana left, an attacker's own pump (Ruby), Haunted One, haste for many,
 *   myriad;
 * - life loss inside longer sentences, "enters or attacks", X for the number of Dragons, devotion, Terror of the Peaks,
 *   landfall tokens and counters, token and death drains, attack triggers only when the creature attacks (Cloud);
 * - a graveyard: mill, looting (the discard picked by rules: a creature to bring back in a deck that reanimates,
 *   then spare lands), surveil; reanimation (the creature worth most, mass reanimation when it's worth it), casting
 *   from the graveyard, flashback, "whenever cards leave your graveyard" (Teval, Quintorius), discard payoffs;
 * - copies and flicker of the creature worth most on entering, Tawnos's abilities, polymorph (Jace), Sneak Attack,
 *   X spells making tokens; planeswalkers using one loyalty ability a turn;
 * - cascade and discover (the spell found cast for free, with its own triggers), Improvisation Capstone, paradigm (a
 *   free copy every turn after).
 * Since 1.61 also:
 * - with Mirkwood Bats or Marionette Master out, leftover Treasures, Food and Maps are sacrificed (Sai's draw too),
 *   and Nuka-Cola Vending Machine's Treasures; Worldwalker Helm's Maps;
 * - "whenever a creature you control enters" damage (Impact Tremors); populate and Nesting Dovehawk's counters;
 * - a card making several tokens makes them one by one (Whirler Rogue's two Thopters); token copies count as tokens made;
 * - lords that need the city's blessing (Illustrious Wanderglyph); creatures without power cast when a lord pumps
 *   them; Urza, Prince of Kroog's artifact copies.
 * Since 1.62 also:
 * - triggers at the beginning of combat or of the end step also go the turn the card comes in, upkeep ones only from
 *   the turn after; "each end step" and "each combat" too; tokens that gain haste attack at once (Legion Warboss);
 * - rituals (Dark Ritual) when their mana casts something more, lands that tap for each of a kind (Gaea's Cradle,
 *   Cabal Coffers), "spells you cast cost {1} less" and commander or "other than your hand" reducers;
 * - extra land drops (Azusa, Exploration, Explore), and a fetch land setting off landfall twice;
 * - "choose one" and "choose two" read as the best modes only (before, every mode added up); spell // land cards cast
 *   as the spell once the deck has lands enough.
 * Since 1.63 also:
 * - battles: what a Siege does when it enters (Invasion of Zendikar's two lands; Invasion of Ikoria's creature with mana
 *   value X or less, X the mana left); they're never attacked to flip them;
 * - planeswalker ultimates when they do something here (Elspeth's emblem, Lord Windgrace's Cats, Vraska's poison);
 * - proliferate: loyalty, +1/+1 counters and poison counters; ten poison counters knock a player out.
 * Since 1.64 also:
 * - creatures dying: "whenever a creature (you control) dies" drains and draws (Blood Artist, The Meathook Massacre,
 *   Midnight Reaper), and free sacrifice outlets (Ashnod's Altar, Carrion Feeder, Yawgmoth) used after combat when
 *   the deaths are worth more than the creatures;
 * - -1/-1 counters: put on our creatures (blight, Channeler Initiate, Harbinger of Night), with toughness, so they can
 *   die, or on an opponent's creature (taken as there from turn 4, as for the combos), and their payoffs (Nest of
 *   Scarabs, Hapatra, Obelisk Spider, Flourishing Defenses, Auntie Ool, Blowfly Infestation, The Scorpion God);
 *   All Will Be One's damage for every counter put;
 * - Animate Dead and the like; "for each Shrine you control" in tap abilities; amass (Dreadhorde Invasion); Mana
 *   Geyser (half the opponents' lands taken as tapped); Sunbird's Invocation; Approach of the Second Sun.
 * Since 1.69 also:
 * - lands making more than one mana (Lotus Field, sacrificing two lands; the depletion lands' two for two turns; Crypt of
 *   Agadeem's black creature cards in the graveyard);
 * - abilities that cost a sacrifice, blight or a counter (Cauldron of Essence, Alquist Proft's X draws, Fain, Dawnhand
 *   Dissident), used when what they do is worth more than what they cost;
 * - Akroma's Will's double strike for every attacker, Jeska's Will (an opponent's hand taken as five cards), Soul
 *   Immolation's blight X for X damage to each opponent, Mizzix's Mastery; Storm of Souls bringing creatures back as 1/1s;
 * - Saga chapters (Maximum Carnage, Urza's Saga), Vehicles crewed, toxic, Twenty-Toed Toad's win.
 * Since 1.120, combos follow Commander Spellbook's starting zones: a piece it lists as in hand has to enter during the
 * combo (one already on the battlefield doesn't count, and it waits in hand while the rest of its combo is in sight),
 * and the combo needs the mana Commander Spellbook says it needs as well as the mana to cast its missing pieces. Since
 * 1.121 every starting zone counts (hand or command zone, battlefield, graveyard, library, a card exiled by another
 * piece), and a must-enter piece already out can start the combo again when a blink card makes it re-enter (its
 * enter trigger, not a new cast), when the combo starts with it entering.
 * Since 1.70 also:
 * - Currency Converter's Rogues and Treasures only for the cards exiled with it (discarded ones); Renewed Solidarity copying
 *   the tokens of the chosen type (the one the deck's tokens share most) that entered this turn, and their +1/+0;
 * - spree: the modes worth their extra mana, paid for; "when this creature dies" (the best mode of a "choose one"), token
 *   copies of dying creatures (Vaultborn Tyrant), Wilhelt's decayed Zombies (sacrificed after they attack);
 * - Wilderness Reclamation's lands untapping at the end step for Clues and abilities without {T}; lands' token abilities
 *   (Mirrex, Castle Ardenvale).
 * Since 1.128 also:
 * - melee (+1/+1 for each opponent attacked, the attackers spread over the opponents) and lieutenants giving the other
 *   creatures melee (Skyhunter Strike Force; several stack), battle cry, myriad after another keyword ("Flying, myriad");
 * - Niko, Light of Hope: its Shard tokens (enchantments, so constellation counts them) and its ability making them copies
 *   of a creature until the end step (attacking as copies; Nesting Dovehawk copies populating, which can copy a Shard
 *   copy for good); a Dovehawk token sees itself enter; Panharmonicon's second trigger; Flickerwisp's blink.
 * Since 1.134 also (the Terra deck):
 * - limits on what comes back from the graveyard ("with power 3 or less", "with mana value 3 or less", "less than or equal
 *   to Alesha's power"), and Terra's "you may pay {2}. When you do" paid from the mana left after combat;
 * - Priest of Fell Rites sacrificing itself to bring a creature back, unearth (one turn with haste, then exiled), exhaust
 *   abilities once a game (Liliana the Repentant), "whenever another creature or planeswalker enters, mill two";
 * - Serra Paragon casting permanents with mana value 3 or less from the graveyard, Banon casting creatures put there this
 *   turn; Celes's counters (and Twilight Diviner's copy) also for creatures cast from the graveyard;
 * - "put a +1/+1 counter on it" on attacking (Gau, Alesha), Gau's end step damage, Siegfried's counters for each creature
 *   card in the graveyard, Braids sacrificing a spare token (or land) to drain, Shadow's sacrifice for its mana value,
 *   The Warring Triad a creature only with eight cards in the graveyard, Gogo copying the best attacker.
 * Nothing else is counted: no opponents, removal or abilities the text patterns don't recognise, so it's a best case
 * to compare decks by, not a promise. Since 1.52.
 */
object WinOddsCalc {
    const val GAMES = 10_000
    const val TURNS = 15

    /**
     * Raised when the rules change, so results kept on the phone are worked out again. 2: combos and tutors (1.53).
     * 3: counting Shrines and Gates, Maze's End, sacrifice decks and X spells (1.54). 4: ramp, Treasures, pumps, the
     * graveyard, copies and planeswalkers (1.55). 5: each attacker hits one opponent (1.56). 6: sacrifice payoffs,
     * populate, tokens one by one, ascend, Urza (1.61). 7: trigger timing, rituals, land drops, modes, spell // land (1.62).
     * 8: battles, planeswalker ultimates, proliferate and poison (1.63). 9: deaths, sacrifice outlets, -1/-1 counters (1.64).
     * 10: lands making more mana, ability costs, finishers, Sagas, Vehicles, toxic (1.69). 11: Currency Converter, Renewed
     * Solidarity, spree, "when this dies", Wilderness Reclamation, lands' token abilities (1.70). 12: which land is played,
     * "enters tapped unless …" conditions (1.71). 13: mana sinks when picking the land, more "unless …" conditions, a ramp
     * spell's basic of one colour (1.77). 14: Commander Spock's top card cast for free or put in as a land (1.117).
     * 15: combo pieces' starting zones and the mana a combo needs (1.120). 16: every starting zone, blinking a must-enter
     * piece, graveyard prerequisites; "exile target creature you control, then return it" and "up to one other target"
     * read as flicker (1.121). 17: landfall choose-one, Landers, station, creature lands and the other 1.124 reading
     * fixes (1.124). 18: melee, lieutenant, battle cry, myriad after another keyword, Niko's Shards, Panharmonicon,
     * Flickerwisp (1.128). 19: graveyard limits, Terra's {2}, Priest, unearth, exhaust, Serra Paragon, Banon, Celes, Gau,
     * Siegfried, Braids, Shadow, The Warring Triad, Gogo (1.134). 20: combo check after the main phase, commander tax,
     * planeswalker commanders back to the command zone, toxic for commanders and myriad, legendary myriad copies enter
     * and die to the legend rule while the original still hits (1.139). 21: conditions, kickers and one creature's extra
     * combat are checked instead of free; token, counter and damage doublers, extra turns, life gain and lifelink with what
     * they set off, cards for the greatest power, infect, more lower costs, chosen-type lords (1.140). 22: triggers on dying, being sacrificed, casting, attacking and hitting for
     * any kind of permanent or spell, sacrifices as a cost and by choice, amounts as big as a power, a mana value or the
     * damage, triggers that happen twice per kind (1.141). 23: amounts that count, the best mode when it's played, tutors
     * for the best card, copies of any permanent or spell, pumps and haste for the turn, free spells, ninjutsu (1.142). 24: cards
     * that turn over: on a trigger, an ability or a condition, Sagas, into a land, day and night (1.143). 25: cards
     * played face down (morph, disguise, manifest, cloak), cheaper now or later (evoke, warp, impending, suspend, foretell,
     * plot, prototype) and with extra mana or from the graveyard (offspring, bestow, mutate, level up, embalm, eternalize,
     * encore) (1.144). 26: cards that can be played from either side: double-faced and split cards, fuse, adventures, omens,
     * prepared spells, Rooms, aftermath, disturb, craft and battles (1.145). 27: our own life: what our cards cost of it, what
     * looks at it and what losing it sets off (1.146). 28: combat: who may attack, every extra combat played, triple strike,
     * damage by toughness, attacking alone or with many, vigilance, exert, and drawing a whole new hand (1.148). 29: the
     * turn: a second main phase after combat, seven cards in hand at its end, the monarch, the initiative and dungeons,
     * extra upkeeps, beginning phases and end steps, and an extra turn that loses the game only when it wins (1.149). 30:
     * opening hands are judged by lands, cheap mana, colours and what they can cast, the least useful cards go to the bottom
     * of the library, and cards that begin the game on the battlefield (1.150). 31:
     * several hundred more lines read: counters on artifacts and lands, conditional and once-only mana, equipment and Classes,
     * triggers that draw only when their condition is met (they drew every turn before), looting that also discards, free
     * cards from the top or the hand, sacrificing for a better creature, X spells, Backgrounds, halved life totals, loss
     * that happens again and cheaper abilities (1.152). 32:
     * hundreds more: free and cheaper spells, cards played from exile and the graveyard, creatures from the library, X spells
     * for each X, haste for a group, energy and experience counters, creatures that come back, mana for life or cards,
     * untappers, copied spells, Urza's lands and Dark Depths (1.153).
     */
    const val VERSION = 32

    private const val OPPONENTS = 3
    private const val LIFE = 40
    /** A cost nothing can pay. */
    private val OUT_OF_REACH = ManaOddsCalc.Cost(9_999, emptyList())
    private const val COMMANDER_LETHAL = 21
    private const val MANA_VALUE = -1
    /** Damage equal to the entering creature's power (Terror of the Peaks). Since 1.55. */
    private const val POWER = -2
    /** A life gain as big as the creature's toughness (since 1.140; [POWER]: its power). */
    private const val TOUGHNESS = -990
    /** Words for the chosen type (creatures), the card type most spells have, and what a cost reduction counts (since 1.140). */
    private const val CHOSEN = "chosen type"
    private const val CHOSEN_CARDS = "chosen cards"
    private const val GREATEST = "greatest power"
    private const val TOTAL_POWER = "total power"
    private const val ARTIFACT_VALUE = "artifact value"
    private const val GRAVEYARD_TYPES = "graveyard types"
    /** Doublers stop adding tokens at this many permanents; the extra turns a game can have. */
    private const val MAX_BOARD = 150
    private const val MAX_EXTRA = 30
    /** Every one (Living Death, Mass Polymorph, Zombie Apocalypse). Since 1.55. */
    const val ALL = 99
    private const val LAND_NAMES = "lands with different names"
    private const val MAX_COMBAT_DRAW = 10
    /** Cost reducers for spells cast from anywhere other than the hand, and from the graveyard (since 1.62). */
    /** Poison counters that knock a player out (since 1.63). */
    private const val POISON = 10
    private const val NOT_FROM_HAND = "\u0000not from hand"
    private const val FROM_GRAVEYARD = "\u0000graveyard"
    /** A mana-per-kind ability counting creature cards of a colour in the graveyard (Crypt of Agadeem; since 1.69). */
    private const val GRAVEYARD_KIND = "\u0000graveyard "
    private val COLOUR_LETTERS = mapOf("white" to 'W', "blue" to 'U', "black" to 'B', "red" to 'R', "green" to 'G')

    const val COMBAT = "combat"
    const val COMMANDER = "commander"
    const val TRIGGERS = "triggers"
    const val DRAIN = "drain"
    private val SOURCES = listOf(COMBAT, COMMANDER, TRIGGERS, DRAIN)

    fun sourceLabel(key: String) = when (key) {
        COMMANDER -> "commander damage"
        TRIGGERS -> "damage triggers"
        DRAIN -> "drain and burn"
        else -> key
    }

    /** How a combo wins (since 1.53). */
    enum class ComboKind {
        /** It wins the game or deals infinite damage. */
        WINS,
        /** Endless deaths, creatures entering or leaving, or -1/-1 counters: it wins with a card that turns them into life loss. */
        LOOP,
        /** Endless tokens: they attack and win the turn after. */
        TOKENS,
    }

    /** What an endless loop repeats, for the cards that turn it into life loss. */
    enum class LoopEvent { DEATH, ENTER, COUNTER }

    /**
     * A combo as the win turn reads it: whether it [wins] outright, what it [loops], whether it makes endless
     * [tokens]; and what it needs besides its cards: [creatures] other creatures on the battlefield, an opponent's
     * creature ([opponentCreature], taken as there from turn 4), and for each "you have a way to …" another card of
     * the deck on the battlefield whose text has one of the [enablers] words. [zones] are where each piece may start,
     * in Commander Spellbook's letters ("H" hand, "B" battlefield, "C" command zone, "G" graveyard, "L" library, "E"
     * exile), by key; a piece without them may start anywhere it could before 1.120. [handKeys] are the pieces that
     * have to be cast during the combo (hand or command zone, not the battlefield; since 1.120). [reenterKeys] start the
     * combo by entering, so a blink works too; [exiledBy] is the piece another piece has to exile (Dramatic Reversal on
     * Isochron Scepter); [graveyardCards] the other cards the graveyard needs (since 1.121). [manaNeeded] is the mana the
     * whole combo needs (since 1.120). [kind] and [payoffs] are settled per deck ([settle]).
     */
    class ComboPlan(
        val names: List<String>,
        val wins: Boolean,
        val loops: Set<LoopEvent> = emptySet(),
        val tokens: Boolean = false,
        val creatures: Int = 0,
        val opponentCreature: Boolean = false,
        val enablers: List<List<String>> = emptyList(),
        val zones: Map<String, String> = emptyMap(),
        val manaNeeded: ManaOddsCalc.Cost? = null,
        val reenterKeys: Set<String> = emptySet(),
        val exiledBy: Map<String, String> = emptyMap(),
        val graveyardCards: Int = 0,
    ) {
        val handKeys = zones.filterValues { z -> 'B' !in z && ('H' in z || 'C' in z) }.keys

        /** Whether a piece only starts in the graveyard, library or exile, never in hand or on the battlefield. */
        fun offHand(key: String) = zones[key]?.let { z -> z.isNotEmpty() && z.none { it in "HBC" } } == true
        val keys = names.map(SaltCard::key).toSet()
        var kind = if (wins) ComboKind.WINS else ComboKind.TOKENS
        /** The deck's cards that turn this loop into life loss. */
        var payoffs: Set<String> = emptySet()
    }

    private val loopResults = mapOf("infinite-ltb" to LoopEvent.DEATH, "infinite-etb" to LoopEvent.ENTER, "infinite-counters" to LoopEvent.COUNTER)
    private val putsCounters = Regex("\\bput (?:a|one or more) -1/-1 counters? on", RegexOption.IGNORE_CASE)
    private val atLeastCreatures = Regex("you control at least (\\w+) (?:other |additional )?creatures?", RegexOption.IGNORE_CASE)
    private val wayTo = Regex("you have a way to (.*)", RegexOption.IGNORE_CASE)
    private val graveyardAtLeast = Regex("at least (\\w+) (?:other )?cards? in your graveyard", RegexOption.IGNORE_CASE)

    /** How the win turn reads a combo of Commander Salt's (since 1.53), or null when it can't win. */
    fun plan(combo: SaltCombo): ComboPlan? {
        val wins = combo.results.any { it == "win-game" || it == "infinite-damage" }
        val loops = combo.results.mapNotNull { loopResults[it] }.toSet()
        val tokens = "infinite-tokens" in combo.results
        if (!wins && loops.isEmpty() && !tokens) return null
        var creatures = 0
        var opponent = false
        var graveyard = 0
        val enablers = ArrayList<List<String>>()
        for (line in combo.prerequisites.map { it.lowercase() }) {
            atLeastCreatures.find(line)?.let { creatures = maxOf(creatures, number(it.groupValues[1])) }
            if ("opponent controls" in line || "opponents control" in line) opponent = true
            graveyardAtLeast.find(line)?.let { graveyard = maxOf(graveyard, number(it.groupValues[1])) }
            wayTo.find(line)?.let { m ->
                val what = m.groupValues[1]
                enablers += when {
                    "-1/-1 counter" in what -> listOf("-1/-1 counter", "blight", "wither")
                    "+1/+1 counter" in what -> listOf("+1/+1 counter")
                    "damage" in what -> listOf("damage")
                    "sacrifice" in what -> listOf("sacrifice")
                    "untap" in what -> listOf("untap")
                    else -> listOf("")
                }
            }
        }
        // Where each piece may start (Ondu Spiritdancer "H": cast with Secret Arcade "B" already unlocked).
        val zones = combo.cards.mapIndexedNotNull { i, n -> combo.zones.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let { SaltCard.key(n) to it.uppercase() } }.toMap()
        val exiledBy = combo.cards.mapIndexedNotNull { i, n -> combo.exiledBy.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { SaltCard.key(n) to SaltCard.key(it) } }.toMap()
        val mana = combo.manaNeeded?.takeIf { it.isNotBlank() }?.let(ManaOddsCalc::cost)?.takeIf { it.manaValue > 0 }
        return ComboPlan(
            combo.cards, wins, loops, tokens, creatures, opponent, enablers, zones, mana,
            combo.reenters.map(SaltCard::key).toSet(), exiledBy, graveyard,
        )
    }

    /**
     * Settles how a combo wins in this deck: outright; as a loop when the deck has a card for what it repeats (a
     * death, a creature entering, a -1/-1 counter you put: a loop whose pieces put -1/-1 counters also works with
     * Obelisk Spider); else with endless tokens the turn after. False when it can't win in this deck.
     */
    internal fun settle(p: ComboPlan, cards: List<WinCard>): Boolean {
        if (p.wins) return true
        val pieces = cards.filter { it.key in p.keys }
        // Reminder text in brackets says what others do ("They each put a -1/-1 counter…"): left out.
        val own = pieces.any { putsCounters.containsMatchIn(it.text.replace(Regex("\\([^)]*\\)"), "")) }
        val loops = p.loops + if (p.loops.isNotEmpty() && own) setOf(LoopEvent.COUNTER) else emptySet()
        p.payoffs = cards.filter { c ->
            LoopEvent.DEATH in loops && c.deathPayoff || LoopEvent.ENTER in loops && c.enterPayoff || LoopEvent.COUNTER in loops && c.counterPayoff
        }.map { it.key }.toSet()
        p.kind = when {
            p.payoffs.isNotEmpty() -> ComboKind.LOOP
            p.tokens -> ComboKind.TOKENS
            else -> return false
        }
        return true
    }

    private val numbers = mapOf(
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fifteen" to 15, "twenty" to 20,
    )
    internal fun number(s: String?) = s?.lowercase()?.let { numbers[it] ?: it.toIntOrNull() } ?: 0

    private const val N = "(\\d+|x|a|an|one|two|three|four|five|six|seven|eight|nine|ten|twelve|thirteen)"
    private val I = RegexOption.IGNORE_CASE
    private val create = Regex("create $N (?:tapped )?(?:[\\w-]+ ){0,4}?(\\d+)/(\\d+)", RegexOption.IGNORE_CASE)
    private val drawCards = Regex("draws? $N cards?", RegexOption.IGNORE_CASE)
    // "Each opponent discards a card and loses 2 life", "target opponent sacrifices …, discards a card, and loses 3
    // life" (since 1.55: the life loss inside a longer sentence).
    private const val ALSO = "(?:(?:sacrifices|discards|exiles|mills)[^,.]*?(?:, and |, | and ))*"
    private val eachOpponent = Regex("each opponent ${ALSO}loses (\\d+|x) life|deals? (\\d+|x) damage to each opponent", RegexOption.IGNORE_CASE)
    private val oneOpponent = Regex(
        "deals? (\\d+|x) damage to (?:any target|target (?:player|opponent)|that player|target opponent or planeswalker|target player or planeswalker|the chosen player|" +
            "the player or planeswalker (?:it's|that creature is) attacking|defending player\\b(?! equal))" +
            "|(?:target (?:player|opponent)|defending player) ${ALSO}loses (\\d+|x) life",
        RegexOption.IGNORE_CASE,
    )
    /**
     * "Any number of target opponents each sacrifice … and lose 3 life" (Will of the Abzan): each opponent, not one; the
     * life loss can sit anywhere in the sentence. Since 1.124.
     */
    private val targetOpponentsEach = Regex("target opponents each [^.]*?\\blose (\\d+|x) life", RegexOption.IGNORE_CASE)
    private val manaValueDamage = Regex("(?:deals? damage|loses life) equal to (?:that spell's|its) mana value", RegexOption.IGNORE_CASE)
    private val castTrigger = Regex(
        "whenever (you|a player) casts? (your first spell each turn|their first spell each turn|a spell|an instant or sorcery spell|a noncreature spell|a creature spell)",
        RegexOption.IGNORE_CASE,
    )
    // "Whenever a creature you control enters" (Impact Tremors) since 1.61, when it deals damage.
    private val enterTrigger = Regex("^whenever (another |a )?(nontoken )?(creature|land)( card)? (you control )?enters(?! the battlefield under an opponent)", RegexOption.IGNORE_CASE)
    private val keywordLine = Regex("^[a-z ,'-]+$")
    private val discoverPower = Regex("^whenever you cast a creature spell with power (\\d+) or greater, discover x, where x is that spell's mana value")
    private val discoverEnter = Regex("^when [^,]*enters[^,]*, discover (\\d+)\\.?$")
    private val capstone = Regex("^exile cards from the top of your library until you exile cards with total mana value (\\d+) or greater\\. you may cast any number of spells from among them")
    private val newCounters = Regex("^when [^,]*enters, put (\\w+) \\+1/\\+1 counters on each of any number of target creatures that entered this turn")
    private val gearGets = Regex("(?:equipped|enchanted) creature gets \\+(\\d+)/\\+\\d+(?! for each)", RegexOption.IGNORE_CASE)
    private val gearForEach = Regex("(?:equipped|enchanted) creature gets \\+1/\\+\\d+ for each ([^.]*)", RegexOption.IGNORE_CASE)
    private val gearBase = Regex("(?:equipped|enchanted) creature has base power and toughness (\\d+)/\\d+", RegexOption.IGNORE_CASE)
    private val gearDouble = Regex("(?:equipped|enchanted) creature has [^.]*double strike", RegexOption.IGNORE_CASE)
    private val gearHaste = Regex("(?:equipped|enchanted) creature has [^.]*haste", RegexOption.IGNORE_CASE)
    private val equipCost = Regex("^equip(?: legendary creature)? \\{(\\d+)\\}", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val pumpText = Regex("target creature(?: you control)? gets \\+(\\d+|x)/\\+(?:\\d+|x)", RegexOption.IGNORE_CASE)
    private val pumpDouble = Regex("target (?:attacking )?creature(?: you control)? gains double strike until end of turn", RegexOption.IGNORE_CASE)
    private val attackDouble = Regex("whenever [^.]*attack[^.]*double strike", RegexOption.IGNORE_CASE)
    private val targetedBonus = Regex("becomes the target of an? (?:instant or sorcery )?spell[^.]*gets \\+(\\d+)/\\+\\d+", RegexOption.IGNORE_CASE)
    private val sacrificeAbility = Regex(
        "^\\{t\\}, sacrifice up to $N permanents: if there were $N or more card types among the sacrificed permanents, each opponent loses (\\d+) life(?:[^.]*?draw $N cards?)?",
        RegexOption.IGNORE_CASE,
    )
    private val artifactToken = Regex("create $N (?:tapped )?(food|treasure|clue|blood|map|powerstone|gold|junk|lander|incubator|mutagen) tokens?", RegexOption.IGNORE_CASE)
    private val cardTypes = listOf("Artifact", "Creature", "Enchantment", "Land", "Planeswalker", "Battle", "Instant", "Sorcery")
    private val deathPayoff = Regex(
        "whenever (?:a|another|one or more)[^.]*creatures?[^.]*(?:dies|die|is put into a graveyard)[^.]*(?:each opponent loses|target (?:player|opponent) loses|deals? \\d+ damage to each opponent)",
        RegexOption.IGNORE_CASE,
    )
    private val counterPayoff = Regex("whenever you put [^.]*counters? on [^.]*each opponent loses", RegexOption.IGNORE_CASE)
    private val enterPayoff = Regex("whenever (?:a|another)[^.]*creature[^.]*enters[^.]*(?:each opponent loses|damage to each opponent)", RegexOption.IGNORE_CASE)
    private val tutorText = Regex("search your library for (?:a|an|up to one) ((?:[a-z]+ )*?)card", RegexOption.IGNORE_CASE)
    private val tutorTypes = listOf("creature", "artifact", "enchantment", "instant", "sorcery", "planeswalker")
    private val tapAbility = Regex("^\\{t\\}(, \\{\\d+\\})?:")
    // Since 1.54: effects that count what's on the battlefield ("for each Shrine you control"), triggers on a kind of
    // permanent entering ("whenever another Shrine you control enters"), Maze's End and the Gates.
    private val countOf = Regex("(?:where x is (twice )?the number of|for each|equal to the number of) ([a-z]+?)s? you control", RegexOption.IGNORE_CASE)
    private val abilityWord = Regex("^[a-z]+(?: [a-z]+)? — ", RegexOption.IGNORE_CASE)
    private val kindEnter = Regex("^whenever (?:[^,]*? or )?(another |an? )(nontoken )?([a-z]+) you control enters", RegexOption.IGNORE_CASE)
    private val tokenWords = Regex("(\\d+)/(\\d+) ([a-z ]*?)tokens?\\b", RegexOption.IGNORE_CASE)
    private val putKind = Regex("(?:search your library[^.]*? for|until you reveal) an? ([a-z]+) card[^.]*?(?:\\. [^.]*?)?onto the battlefield", RegexOption.IGNORE_CASE)
    private val colourWords = setOf("white", "blue", "black", "red", "green", "colorless", "legendary", "tapped", "creature", "and")
    private val combatDraw = Regex("deals combat damage to a player, [^.]*?draws? (a card|that many cards)", RegexOption.IGNORE_CASE)

    // Since 1.55.
    private val perKindX = Regex("where x is the number of ([a-z]+?)s? you control", I)
    private val devotionText = Regex("each opponent loses x life, where x is your devotion to (white|blue|black|red|green)", I)
    private val powerDamage = Regex("deals damage equal to that creature's power to (?:any target|target (?:player|opponent)|each opponent)", I)
    private val lordText = Regex("^(other )?((?:[a-z]+ )*?)(creatures|[a-z]+s)(?: you control)?(?: that are ([a-z]+)s(?: and/or tokens)?)? get \\+(\\d+)/\\+\\d+", I)
    private val twoLords = Regex("^([a-z]+)s you control and other ([a-z]+)s you control get \\+(\\d+)/\\+\\d+", I)
    private val pumpPerCreature = Regex("creatures you control [^.]*?get \\+x/\\+x until end of turn, where x is the number of creatures you control", I)
    private val activatedPump = Regex(
        "^((?:\\{[^}]+\\})+): (?:(other )?((?:[a-z]+ )*?)(creatures|[a-z]+s)(?: you control)?|(this creature|[a-z ,'-]+?)) gets? \\+(\\d+)/\\+\\d+(?: and gains? [a-z ,]+?)? until end of turn\\.?$",
        I,
    )
    private val hasteFor = Regex("^(?:other )?([a-z]+?)s? you control (?:get [^.]*? and )?(?:have|gain) (?:[a-z]+, )*(?:[a-z]+ and )?haste(?! until)", I)
    private val backgroundPump = Regex(
        "commander creatures you own have \"whenever this creature becomes tapped, it and other creatures you control that share a creature type with it each get \\+(\\d+)/",
        I,
    )
    // The kind of spell is optional since 1.62 ("Spells you cast cost {1} less"), and so is where they're cast from.
    private val reducer = Regex(
        "^(?:((?:[a-z]+ (?:and |and/or ))*[a-z]+) )?spells you cast( from anywhere other than your hand| from your graveyard| from exile)? cost \\{(\\d+)\\} less to cast",
        I,
    )
    private val affinity = Regex("affinity for ([a-z]+?)s?\\b|this spell costs \\{1\\} less to cast for each ([a-z ]+?) you control", I)
    private val manaDraw = Regex("when you spend this mana to cast a spell with mana value (\\d+) or greater, draw a card", I)
    private val tokenDrain = Regex("^whenever you create or sacrifice a token, each opponent loses (\\d+) life", I)
    private val tokenBatchDrain = Regex("^whenever one or more tokens you control enter, each opponent loses (\\d+) life", I)
    private val dieDrain = Regex("^whenever another creature or artifact you control is put into a graveyard from the battlefield, each opponent loses (\\d+) life", I)
    private val attackKindToken = Regex("^whenever (?:a|another) ([a-z]+) you control attacks, create (?:a|an) (\\d+)/(\\d+)", I)
    private val equippedAttack = Regex("^whenever (?:equipped|enchanted) creature attacks", I)
    private val youAttack = Regex("^whenever you attack(?: with one or more ([a-z]+?)s?)?(?: a player)?,", I)
    private val landfallCounters = Regex("put a \\+1/\\+1 counter on each ([a-z]+) (?:creature )?you control", I)
    /** Amanda Grayson, Syndicate Liquidators: "put two +1/+1 counters on target creature you control". Since 1.124. */
    private val landfallTargetCounters = Regex("put (\\w+) \\+1/\\+1 counters? on target creature(?: you control)?(?! an opponent)", I)
    /** Lotus Cobra: "add one mana of any color". Since 1.124. */
    private val landfallMana = Regex("add (\\w+) mana of any colou?r", I)
    /** Starship Enterprise: charge counters for each land entering. Since 1.124. */
    private val landfallChargeText = Regex("put (\\w+) charge counters? on", I)
    /** U.S.S. Farragut: a creature card from the hand with haste for the turn, then a card. Since 1.124. */
    private val landfallSneakText = Regex(
        "you may put a creature card from your hand onto the battlefield\\. that creature gains haste\\. " +
            "at the beginning of the next end step, put it on the bottom of your library",
        I,
    )
    /** A Spacecraft's threshold: "It's an artifact creature at 8+". Since 1.124. */
    private val stationCreatureText = Regex("it's an artifact creature at (\\d+)\\+", I)
    /** A Station card's gated line, "8+ | Flying" or just "8+". Since 1.124. */
    private val stationGate = Regex("^(\\d+)\\+\\s*(?:\\|\\s*(.*))?$", I)
    private val attachOnEnter = Regex("when [^,]+ enters, attach (?:up to one )?target equipment you control to it", I)
    private val attachEntering = Regex("whenever [^,]* or another equipment you control enters, you may attach that equipment", I)
    private val equipLess = Regex("equip abilities you activate of other equipment cost \\{(\\d)\\} less", I)
    private val loyaltyLine = Regex("^([+−-]?)(\\d+|x): (.*)$", I)
    private val sneak = Regex("^((?:\\{[^}]+\\})+): you may put a creature card from your hand onto the battlefield\\. that creature gains haste\\. sacrifice", I)
    private val xTokens = Regex("creates? x (?:[\\w-]+ ){0,4}?(\\d+)/(\\d+)", I)
    private val leaveToken = Regex("^whenever one or more cards leave your graveyard(?: during your turn)?, create (?:a|an) (\\d+)/(\\d+)", I)
    private val leaveDraw = Regex("^whenever (?:a card|one or more cards) leaves? your graveyard(?: during your turn)?, (?:you )?draw a card", I)
    private val endStepExile = Regex("^at the beginning of your end step, exile target ([a-z, ]+?) card from your graveyard\\. create", I)
    private val castFromGraveyard = Regex("you may cast (?:an? |target )?([a-z]+ )?creature (?:spell|card) from your graveyard", I)
    private val selfFromGraveyard = Regex("you may cast this card from your graveyard as long as you control an? ([a-z]+)", I)
    private val flashback = Regex("^(?:flashback ((?:\\{[^}]+\\})+)|flashback—((?:\\{[^}]+\\})+, pay \\d+ life)|jump-start)", setOf(I, RegexOption.MULTILINE))
    private val discardCreatureToken = Regex("^whenever you discard a creature card, create (?:a|an) (\\d+)/", I)
    private val danse = Regex("each player sacrifices a nontoken creature[^/]*?return a creature card put into a graveyard this way to the battlefield", setOf(I, RegexOption.DOT_MATCHES_ALL))
    private val enterCopy = Regex("enter as a copy of (?:any|an?|another) (?:artifact or )?creature", I)
    private val copyReanimated = Regex("if they entered or were cast from a graveyard, create a token that's a copy of one of them", I)
    // What an ability, a spell or a trigger does with the graveyard, copies and cheating (see [Ability]).
    private val lootText = Regex("draws? (\\w+) cards?(?:(?:,|\\.)? then|\\. if you do,) discards? (\\w+) cards?", I)
    private val discardThenDraw = Regex("discard (\\w+) cards?\\. if you do, draw (\\w+) cards?", I)
    private val lootThatMany = Regex("draw that many cards, then discard that many cards", I)
    private val millText = Regex("(?:^|[.,:—] |then |and |you )(?:each player )?mills? (\\w+) cards?", I)
    private val surveilText = Regex("surveil (\\d+)", I)
    private val reanimateText = Regex(
        "(?:return|put) (?:up to (\\w+) )?target ((?:non-)?[a-z]+ )?((?:creature|permanent)(?: or planeswalker)? )?cards? (?:(with [^,.]+?) )?from (?:your|a) graveyard (?:to|onto) the battlefield",
        I,
    )
    private val reanimateSome = Regex("return (a|two) creature cards? from your graveyard to the battlefield", I)
    private val reanimateChosen = Regex("choose (two|a) target creature cards? in your graveyard\\. sacrifice a creature\\. if you do, return the chosen cards to the battlefield", I)
    private val reanimateEach = Regex("choose a creature (?:or planeswalker )?card in that player's graveyard\\. put those cards onto the battlefield", I)
    private val reanimateAll = Regex(
        "(?:return|returns) all (?:([a-z]+) )?creature cards (of a type chosen this way )?from (?:your|their) graveyard to the battlefield" +
            "|(exiles all creature cards from their graveyard, then sacrifices all creatures they control, then puts all cards they exiled this way onto the battlefield)",
        I,
    )
    private val toHandText = Regex("return (?:up to (\\w+) )?target ([a-z ]*?)cards? from your graveyard to your hand", I)
    // "Exile target creature you control, then return it" (Ephemerate) and "up to one other target" (Thassa) since 1.121.
    /** A keyword on a keyword line, first or after others ("Flying, myriad"; since 1.128). */
    private fun keyword(name: String) = Regex("^(?:[a-z][a-z' -]*, )*${Regex.escape(name)}\\b", setOf(I, RegexOption.MULTILINE))

    /** Flickerwisp: another permanent exiled, back at the next end step (since 1.128). */
    private val flickerEndStep = Regex("exile another target (?:creature|permanent|nonland permanent)[^.]*\\. return (?:that card|it) to the battlefield", I)

    private val flickerText = Regex("exile (?:up to )?(?:(\\w+) )?(?:other )?target [^.]*?you control, then return (?:those cards|them|that card|it) to the battlefield", I)
    private val copyText = Regex(
        "create (a|two) tokens? that(?:'s| are) (?:a )?cop(?:y|ies) of (?:up to one )?(?:target )?(?:(?:nonlegendary |another )?(?:artifact or creature|creature|permanent)(?: you control)?|it)\\b",
        I,
    )
    private val copyArtifactToken = Regex("create a token that's a copy of (?:up to one )?target artifact token you control", I)
    private val copyExiled = Regex("create a token that's a copy of the exiled card", I)
    /** Coiling Rebirth: the gift promised, a 1/1 copy of the creature it brought back. Since 1.124. */
    private val reanimateCopyText = Regex("if the gift was promised and that creature isn't legendary, create a token that's a copy of that creature", I)
    /** Saw in Half: the creature's controller makes two half copies of it. Since 1.124. */
    private val sawInHalfText = Regex("destroy target creature\\. if that creature dies this way, its controller creates two tokens that are copies of that creature", I)
    /** Planar Genesis: the top cards looked at, a land of them onto the battlefield tapped. Since 1.124. */
    private val digLandText = Regex("look at the top (\\w+) cards of your library\\. you may put a land card from among them onto the battlefield tapped", I)
    private val topFreeText = Regex("reveal the top card of your library\\. you may cast that card without paying its mana cost if that spell's mana value is equal to or less than the number of differently named lands you control")
    private val polymorph = Regex("reveals? cards from the top of (?:your|their) library until (?:you|they) reveal (a creature|that many creature)", I)
    private val doubleStrikeFor = Regex("([a-z]+?)s? you control gain double strike", I)
    private val sacrificeForToken = Regex("target creature's controller sacrifices it, then that player creates a (\\d+)/\\d+", I)
    private val exileFromGraveyard = Regex("exile target (?:creature )?card from a graveyard|target player exiles a card from their graveyard", I)
    private val landBack = Regex("return a land card from your graveyard to the battlefield", I)
    private val landRamp = Regex("search your library for (?:a|up to (one|two|three)) basic land cards?, put (?:it|that card|them|those cards) onto the battlefield", I)
    private val powerCondition = Regex("if [^,]+ has power (\\d+) or greater, create (\\w+) treasure", I)
    private val whileCondition = Regex("while you control a creature with power (\\d+) or greater", I)
    // Items 9–11 of 1.55: cards drawn each turn, Clues, +1/+1 counters, opponents' draw steps.
    private val reminder = Regex("\\s*\\([^)]*\\)")
    private val secondDraw = Regex("^whenever (you|a player|an opponent) draws? (?:your|their) second card (?:each turn|during their turn), (.*)$", I)
    private val oppSecondDrawDraws = Regex("^whenever an opponent [^.]*draws their second card each turn[^.]*, you draw a card", I)
    private val oppDrawDrain = Regex("^whenever an opponent draws a card, that player loses (\\d+) life", I)
    private val oppDrawTreasure = Regex("^whenever an opponent draws a card, if it isn't that player's turn, create a tapped treasure", I)
    private val eachDrawStep = Regex("^at the beginning of each player's draw step, (?:if [^,]+, )?that player draws an additional card", I)
    private val eachUpkeepDraw = Regex("^at the beginning of each player's upkeep, that player draws a card for each \\+1/\\+1 counter", I)
    private val secondSpell = Regex("^whenever (?:a player|you) casts? (?:their|your) second spell (?:during their turn|each turn), (.*)$", I)
    private val castMakes = Regex("^whenever you cast an? (?:([a-z]+) )?spell, (.*)$", I)
    private val creatureEnterDoes = Regex("^whenever (another )?(nontoken )?creature (?:or planeswalker )?you control enters, (.*)$", I)
    private val anyHit = Regex("^whenever one or more (?:([a-z, /]+?) )?(?:creatures )?you control deal combat damage to a player, (.*)$", I)
    private val clueSac = Regex("^whenever you sacrifice a clue, (.*)$", I)
    private val entersWith = Regex("enters with (a|an|one|two|three|four|five) \\+1/\\+1 counters? on it", I)
    // Since 1.62.
    private val lateTriggerText = Regex("^at the beginning of (?:combat on your turn|each combat|your end step|each end step|the end step)", I)
    private val ritualText = Regex("^add ((?:\\{[wubrgc]\\})+)(?:\\.|,|$)", I)
    private val ritualAny = Regex("^add (two|three|four|five) mana (?:of any one color|in any combination of colors)", I)
    private val extraLandText = Regex("you may play (an|two|three) additional lands? (on each of your turns|this turn)", I)
    private val landManaPer = Regex("^(?:((?:\\{\\d+\\})+), )?\\{t\\}: add \\{([wubrgc])\\} for each ([a-z]+?)s? (?:you control|on the battlefield)", I)
    private val landManaGraveyard = Regex("^((?:\\{\\d+\\})+), \\{t\\}: add \\{([wubrgc])\\} for each (white|blue|black|red|green) creature card in your graveyard", I)
    private val proliferateText = Regex("\\bproliferate(?: (twice))?\\b", I)
    private val chapterLine = Regex("^((?:I|II|III|IV|V|VI)(?:, (?:I|II|III|IV|V|VI))*) — (.*)$")
    private val romans = mapOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6)
    /** The opponents' hand size taken for Jeska's Will (since 1.69). */
    private const val OPPONENT_HAND = 5
    private val sacrificeCostText = Regex("sacrifice (a|an|another) (creature|artifact|clue|food|treasure)\\b", I)
    private val xCreatureText = Regex(
        "search your library( and/or graveyard)? for an? ((?:non-?)?[a-z]+ )?creature card with mana value x or less and put it onto the battlefield", I,
    )
    private val modeHeader = Regex("(?:^|, )choose (one|two) —$", I)
    /** A "choose one" (or two, or more) under a trigger, its ability word ("Landfall — ") kept. Since 1.124. */
    private val triggerModes = Regex("^((?:landfall — )?(?:when|whenever|at the beginning of)[^,]*, )choose (one|two|one or more) —$", I)
    private val eachUpkeepLine = Regex("^at the beginning of each upkeep, (.*)$", I)
    // Since 1.64: deaths, sacrifice outlets, -1/-1 counters and the rest of the 1.64 cards.
    private val deathLine = Regex("^whenever (this creature or |[^,]{1,40}? or )?(another |a |an )(nontoken |nonland )?(?:([a-z]+) )?(creature|[a-z]+?)( you control)? dies, (.*)$", I)
    private val freeSacText = Regex("^(?:pay (\\d+) life, )?sacrifice (another|a) creature: (.*)$", I)
    private val minusOwnText = Regex("put (a|one|two|three|four|x) -1/-1 counters? on (?:up to one )?target creature you control|\\bblight (\\d+|x)\\b", I)
    private val minusTargetText = Regex("put (a|one|two|three|four|x) -1/-1 counters? on (?:up to one |each of up to (two|three) )?(?:another )?target creatures?", I)
    private val minusEachText = Regex("put (a|one|two|three|x) -1/-1 counters? on each (?:other )?creature(?! your opponents)(?! an opponent)", I)
    private val minusOppText = Regex("put (a|one|two) -1/-1 counters? on each creature (?:your opponents control|an opponent controls)", I)
    private val entersMinus = Regex("enters with (a|one|two|three) -1/-1 counters? on it", I)
    private val amassText = Regex("\\bamass (?:[a-z]+ )?(\\d+|x)\\b", I)
    private val drainPerText = Regex("loses (\\d+) life for each ([a-z]+?)s? you control", I)

    enum class Filter { ANY, CREATURE, NONCREATURE, SPELL }
    enum class ForEach { COLOURS, HAND, ARTIFACTS_ENCHANTMENTS, ENCHANTMENTS, ONE }

    /** Damage when a spell is cast: [amount] or the spell's mana value ([MANA_VALUE]), to each opponent or one. */
    data class CastTrigger(val firstOnly: Boolean, val filter: Filter, val each: Boolean, val amount: Int)

    /**
     * "{T}, Sacrifice up to [count] permanents: if there were [types] or more card types among them, each opponent loses
     * [drain] life … and you draw [draw] cards" (Baba Lysaga, Night Witch). Since 1.52.
     */
    data class SacrificeAbility(val count: Int, val types: Int, val drain: Int, val draw: Int)

    /**
     * Damage when a creature or land of the deck enters: [amount], or the creature's power ([POWER], since 1.55).
     * [nontoken]: tokens don't set it off (since 1.61).
     */
    data class EnterTrigger(val land: Boolean, val another: Boolean, val each: Boolean, val amount: Int, val nontoken: Boolean = false)

    /**
     * A token's card types and subtypes ("Shrine enchantment creature"), so it counts as a Shrine. Since 1.54. Since 1.55
     * also whether it flies, and what it gets +1/+1 for ("for each artifact you control": Urza's Construct).
     */
    data class TokenKind(
        val power: Int,
        val types: Set<String>,
        val subtypes: Set<String>,
        val flying: Boolean = false,
        val per: String? = null,
        /** It has or gains haste (Legion Warboss's Goblin attacks the turn it's made). Since 1.62. */
        val haste: Boolean = false,
        /** Its toughness (-1: as its power, at least 1), for -1/-1 counters. Since 1.64. */
        val toughness: Int = -1,
        /** Toxic (Phyrexian Mites). Since 1.69. */
        val toxic: Int = 0,
        /** Since 1.140. */
        val lifelink: Boolean = false,
        /** Since 1.148. */
        val vigilance: Boolean = false, val defender: Boolean = false, val double: Boolean = false,
    )

    enum class Effect { DRAIN, TOKENS, DRAW, COUNTERS, PUMP }

    /**
     * An effect that counts permanents of a kind ([per]: "shrine", "gate", "creature"…) times [factor]: once when the
     * card comes in, or each turn ([turn]). Since 1.54.
     */
    data class Scaled(val what: Effect, val turn: Boolean, val per: String, val factor: Int = 1, val each: Boolean = true, val token: TokenKind? = null)

    /**
     * "Whenever (this or) another [kind] you control enters": what it does (since 1.54). [self]: the card itself counts;
     * [nontoken]: tokens don't. Since 1.55 also Treasures, and damage for the number of a kind ([perOne], [perEach]:
     * Dragon Tempest, Scourge of Valkas).
     */
    data class KindTrigger(
        val kind: String,
        val self: Boolean,
        val nontoken: Boolean,
        val drainEach: Int = 0,
        val drainOne: Int = 0,
        val token: TokenKind? = null,
        val tokens: Int = 0,
        val draw: Int = 0,
        val counters: Int = 0,
        val land: Boolean = false,
        val treasures: Int = 0,
        val perOne: String? = null,
        val perEach: String? = null,
        val made: Map<String, Int> = emptyMap(),
        val selfCounters: Int = 0,
        val oncePerTurn: Boolean = false,
    )

    /**
     * "Other Zombies you control get +1/+1": [kind] null for all creatures, "a|b" for either. Since 1.55.
     */
    data class Lord(
        val kind: String?, val amount: Int, val other: Boolean,
        /** Since 1.140: only while this holds ("as long as you control eight or more lands"); only the creature itself. */
        val need: Need? = null, val self: Boolean = false,
        /** Since 1.142: so much for each of these; the creatures it's about, when a word or two can't say it. */
        val per: Count? = null, val who: Who? = null,
    )

    /** "{1}{R}: Dragons you control get +1/+0 until end of turn" ([kind]), or the creature itself ([kind] null). Since 1.55. */
    data class ActivatedPump(val cost: ManaOddsCalc.Cost, val kind: String?, val amount: Int)

    /**
     * "Whenever (this creature or) another [kind] (you control) dies": [amount] life lost by each opponent ([each]) or
     * one, and cards drawn ([draw]). [self]: its own death counts too; [nontoken]: tokens don't. Since 1.64.
     */
    data class DeathDrain(val each: Boolean, val amount: Int, val draw: Int, val self: Boolean, val another: Boolean, val nontoken: Boolean, val kind: String?)

    /** What a condition looks at ([Need]). Since 1.140. */
    enum class Check {
        /** At least (or [Need.none]) so many permanents of a kind; creatures with a power; the commander on the battlefield. */
        CONTROL, POWER, COMMANDER, BLESSING, ATTACKED, DRAWN, SPELLS, TOKEN, DIED, GAINED, LIFE, LEFT_GRAVEYARD,
        /** Since 1.146: so much life or less; life lost this turn. */
        LIFE_MOST, LOST,
        /** Cards (of a kind) and card types in the graveyard; cards in hand, at least or at most. */
        GRAVEYARD, GRAVEYARD_TYPES, HAND, HAND_MOST,
        /** The kicker was paid; the card was cast, not put onto the battlefield. */
        KICKED, CAST,
        /** Since 1.143: its own counters with a name, its +1/+1 counters (or any creature's), how often it did this in the turn. */
        MARKS, COUNTERS, COUNTERED, TIMES,
        /** Spells cast in the turn before (none; two or more), day and night. */
        QUIET, BUSY, DAY, NIGHT,
        /** The library's top card, looked at. */
        TOP,
        /** Since 1.148: the first combat of the turn, the attackers' total power, its own power. */
        FIRST_COMBAT, ATTACK_POWER, OWN_POWER,
        /** Since 1.149: we're the monarch ([Need.none]: nobody is), have the initiative, completed a dungeon; it's tapped. */
        MONARCH, INITIATIVE, DUNGEON, TAPPED,
        /** An opponent lost so much life this turn; one was dealt combat damage this turn. */
        THEY_LOST, THEY_HIT,
        /** Since 1.152: our creatures' power together, fewer +1/+1 counters on it. */
        TOTAL_POWER, FEWER_COUNTERS,
        /** One opponent has more life than another. */
        UNEVEN,
    }

    /**
     * "If you control six or more lands", "if there are four or more card types among cards in your graveyard": a condition
     * the game checks before the effect behind it happens. [kind]: "a|b" for either, "a&b" for both; [power]: at least so
     * much; [other]: not the card itself. Since 1.140 (before, the effect always happened).
     */
    data class Need(val check: Check, val n: Int = 1, val kind: String = "", val none: Boolean = false, val other: Boolean = false, val power: Int = 0)

    /** What sets off a [Reaction] or is doubled by a [Twice] (since 1.141); [OWN]: any trigger of some permanents. */
    enum class On { DIE, SACRIFICE, ATTACK, HIT, ENTER, CAST, OWN, UP, UNLOCK, ALONE, /** Since 1.152: +1/+1 counters put on it. */ COUNTERS }

    /**
     * Which permanents a trigger or a cost is about: one of [kinds], each a list of words that all have to fit ("nontoken",
     * "creature"); [other]: not the card itself; [self]: the card itself too ("this creature or another Zombie"). Since 1.141.
     */
    data class Who(
        val kinds: List<List<String>>, val other: Boolean = false, val self: Boolean = false,
        val minPower: Int = 0, val maxPower: Int = -1, val countered: Boolean = false,
        /** The creature the Equipment or Aura is on (since 1.148). */
        val attached: Boolean = false,
        /** Its mana value (since 1.152). */
        val minValue: Int = 0, val maxValue: Int = -1,
    )

    /**
     * What a card gives creatures as long as it's there: double and triple strike, vigilance, exalted, combat damage by
     * toughness (always, or when it's more than the power), attacking in spite of defender, and not attacking. Since 1.148.
     */
    enum class Word { DOUBLE, TRIPLE, VIGILANCE, EXALTED, TOUGHNESS, TOUGHER, ATTACKS, STAYS }

    /** [word] for [who] (null: the card itself, or with [gear] the creature it's on), as long as [need] holds. Since 1.148. */
    class Give(val word: Word, val who: Who?, val need: Need? = null, val gear: Boolean = false)

    /** "Whenever you attack with [n] or more creatures", [who] they are; [self]: with this creature among them. Since 1.148. */
    class Many(val n: Int, val who: Who?, val self: Boolean, val does: Ability)

    /** "Whenever another creature you control dies, …": what it does, for each of them or [once] for "one or more". Since 1.141. */
    class Reaction(val on: On, val who: Who, val once: Boolean, val does: Ability)

    /**
     * "If a creature dying causes a triggered ability … to trigger, that ability triggers an additional time": the event, and
     * what it's about; for [On.OWN] whose triggers ([attached]: its own and its Equipment's while equipped). Since 1.141.
     */
    class Twice(val on: On, val who: Who?, val need: Need? = null, val attached: Boolean = false)

    /** What an effect counts ([Count]). Since 1.142. */
    enum class Tally {
        /** Counters with a name on it (since 1.152). */
        MARKS,
        /** Permanents of ours; cards in hand and in the graveyard, and the card types there; Auras and Equipment on it. */
        PERMANENTS, HAND, GRAVEYARD, GRAVEYARD_TYPES, GEAR,
        /** Its +1/+1 counters and its power; colours; opponents (and those attacked); attackers; spells cast and cards drawn this turn. */
        COUNTERS, OWN_POWER, COLOURS, OPPONENTS, ATTACKED, ATTACKERS, SPELLS, DRAWN, DIED,
        /** The greatest power among our creatures; devotion; a commander's mana value; lands with different names; basic land types; creatures sharing a type with it. */
        GREATEST, DEVOTION, COMMANDER_VALUE, LAND_NAMES, DOMAIN, SHARED,
        /** Always one (since 1.152). */
        FIXED,
        /** The greatest toughness; power, toughness and mana value together (since 1.152). */
        TOUGHEST, TOTAL_POWER, TOTAL_TOUGHNESS, TOTAL_VALUE,
        /** The power of the attackers together; what set the trigger off, as its amount (since 1.153). */
        ATTACK_POWER, THAT, EXPERIENCE, GREATEST_VALUE,
        /** How often it mutated (since 1.144). */
        MUTATED,
        /** Our life, and what of it was lost and gained this turn (since 1.146). */
        LIFE, LIFE_LOST, LIFE_GAINED,
        /** What the opponents lost this turn, how many of them lost life, and how many were dealt combat damage (since 1.149). */
        THEIR_LOSS, LOSERS, HIT,
    }

    /** What [WinCard.events] wait for. Since 1.149. */
    enum class Event { CROWN, INITIATIVE, VENTURE, DUNGEON }

    /** What a way of playing a card costs: mana, and a card to discard or one of a colour to show from the hand. Since 1.144. */
    data class WayCost(val mana: ManaOddsCalc.Cost, val discard: Int = 0, val show: Char? = null, val life: Int = 0)

    /**
     * "For each artifact you control", "equal to twice the number of cards in your hand": [times] what's counted and [plus].
     * [who]: which permanents; [kind]: which cards or colour; [other]: not the one it's about. Since 1.142.
     */
    data class Count(val tally: Tally, val who: Who? = null, val kind: String = "", val other: Boolean = false, val times: Int = 1, val plus: Int = 0)

    /** "This creature gets +2/+0 for each …": [power] for each. Since 1.142. */
    class Grow(val count: Count, val power: Int)

    /** "{T}: Add {G} for each …": of which colours, and the mana it costs. Since 1.142. */
    /**
     * "Look at the top seven cards of your library. Put two of them into your hand" (since 1.152): how many cards
     * ([count] when the number depends on something), how many of [kinds] go to the hand or onto the [field], and whether
     * the rest goes to the graveyard ([grave]) or the bottom. [lands]: mana value up to the lands there are.
     */
    class Dig(
        val top: Int, val count: Count?, val take: Int, val kinds: List<String>, val field: Boolean, val grave: Boolean,
        val maxValue: Int, val minPower: Int, val lands: Boolean, val tapped: Boolean, val attacking: Boolean,
    )

    /**
     * Cards that come back from the graveyard (since 1.152): how many of [kinds], onto the battlefield, into the hand or on
     * top of the library, with at most a mana value or power, each or ([total]) together.
     */
    class Back(
        val n: Int, val kinds: List<String>, val to: To, val maxValue: Int, val maxPower: Int, val total: Boolean, val tapped: Boolean, val haste: Boolean, val other: Boolean,
    )

    /** What a permanent lets us cast from the graveyard (since 1.152), what each costs more, and how often in a turn (0: always). */
    class YardCast(val kinds: List<String>, val exile: Int = 0, val discardLand: Boolean = false, val sacLand: Boolean = false, val perTurn: Int = 0, val perType: Boolean = false, val need: Need? = null)

    /** A card that comes back from the graveyard by itself (since 1.152): for [cost], or when something happens. */
    class Rise(val cost: Ability?, val on: On152, val hand: Boolean, val need: Need?)
    enum class On152 { PAY, LAND, UPKEEP, COMBAT, END }

    /**
     * What casting a spell from exile ([exile]) or the graveyard ([yard]) sets off, with both from anywhere but the hand;
     * [lands]: playing a land from there too; [copies]: the spell comes twice. Since 1.153.
     */
    class Elsewhere(val exile: Boolean, val yard: Boolean, val lands: Boolean, val copies: Boolean, val does: Ability)

    /** "Spells you cast cost {1} less to cast for each creature you control with power 4 or greater" (since 1.153). */
    class LessPer(val kind: String, val count: Count)

    /** Cards put into the graveyard from the library (since 1.152): [field] of them onto the battlefield, or what it does. */
    class Milled(val kind: String?, val anywhere: Boolean, val field: Int, val tapped: Boolean, val does: Ability?)

    /** Cards that may be played from the top of the library (since 1.152): lands of a kind, spells of these kinds. */
    class FromTop(val lands: String?, val spells: List<String>, val need: Need?)

    class Discards(val kinds: List<String>, val once: Boolean, val does: Ability)

    /** Creatures that tap for mana because a card says so; [now]: also the turn they come in ("Tap an untapped creature"). Since 1.152. */
    class GrantMana(val who: Who, val colours: Set<Char>, val amount: Int, val now: Boolean)

    class ManaCount(val count: Count, val colours: Set<Char>, val cost: Int, val need: Need? = null)

    /** Cards from the hand onto the battlefield: [n] of the [kinds] (any of them). Since 1.152. */
    class FromHand(val n: Int, val kinds: List<String>, val tapped: Boolean, val maxValue: Int)

    /** A search for what costs [plus] more than the creature that was sacrificed, exactly ([exact]) or at most (since 1.152). */
    class Pod(val plus: Int, val exact: Boolean, val kinds: List<String>)

    /** Cards from the top of the library cast without paying: of [n], or the first of the [kinds] ([until]), [take] of them (since 1.152). */
    class FreeTop(val n: Int, val until: Boolean, val take: Int, val kinds: List<String>, val maxValue: Int, val lands: Boolean,
        /** Since 1.153: as many as this counts; less than what set it off ([LESSER]) or at most our greatest power ([STRONGEST]); what isn't cast goes to the hand. */
        val count: Count? = null, val limit: Int = 0, val toHand: Boolean = false)

    private const val LESSER = 1
    private const val STRONGEST = 2

    /** How a creature comes back when it dies: undying, persist, once with flying, once (tapped), at the end step. Since 1.153. */
    enum class BackHow { UNDYING, PERSIST, FLYING, ONCE, LATER }
    /** Creatures from the library with so much mana value together (Protean Hulk). Since 1.153. */
    class Hulk(val kinds: List<String>, val total: Int)

    /** Cards of a kind onto the battlefield, looked for from the top of the library. Since 1.153. */
    class Until(val kind: String, val count: Count?, val attacking: Boolean)

    /** Instants and sorceries cast from the graveyard for free, with so much mana value (together). Since 1.153. */
    class YardFree(val kind: String, val n: Int, val most: Int)

    enum class To { HAND, TOP, FIELD }

    /** "Search your library for up to two Dragon cards …": [kinds] as for a spell cast, [maxValue] -1 for any. Since 1.142. */
    class Search(val kinds: List<String>, val maxValue: Int, val to: To, val n: Int)

    /** "Whenever you cast an instant or sorcery spell, copy it": for each spell cast before it too ([storm]), after paying. Since 1.142. */
    class SpellCopy(val kind: String, val pay: ManaOddsCalc.Cost?, val storm: Boolean, val once: Boolean)

    /** What an amount is as much as: the permanent's own, or the creature that was sacrificed, died or attacked. Since 1.141. */
    enum class Of { OWN_POWER, OWN_COUNTERS, POWER, TOUGHNESS, VALUE, DAMAGE, SPELL, COUNT }
    enum class Gives { EACH, OTHERS, ONE, DRAW, TOKENS, SIZE, TREASURES, COUNTERS, COUNTERS_ALL, COUNTERS_BEST, PUMP, PUMP_ALL, PUMP_BEST, LIFE, LANDS, MANA, UPKEEPS }

    /** "Create that many Treasures", "draw cards equal to the sacrificed creature's power" (since 1.141). */
    class Amount(val of: Of, val gives: Gives, val token: TokenKind?, val count: Count? = null, val times: Int = 1, val mana: Set<Char> = emptySet())

    /**
     * What a spell, a trigger or an ability does with the graveyard, copies and cheating, and for abilities (tap,
     * loyalty, attack triggers…, [full]) also cards, damage and tokens. Since 1.55.
     */
    class Ability {
        var cost = ManaOddsCalc.Cost(0, emptyList())
        var draw = 0
        var drainEach = 0
        var drainOne = 0
        var tokens = 0
        var token: TokenKind? = null
        var artifacts = 0
        var treasures = 0
        var mill = 0
        var surveil = 0
        var lootDraw = 0
        var lootDiscard = 0
        /** "Draw that many cards, then discard that many cards" (Varina): one per attacker of [perKind]. */
        var thatMany = false
        /** Vohar: each opponent loses this much if an instant or sorcery was discarded. */
        var lootDrain = 0
        /** Jace's +1: cards put from the hand on the bottom of the library. */
        var toBottom = 0
        var reanimate = 0
        var reanimateKind: String? = null
        var reanimateSacrifice = false
        var reanimateEverything = false
        /** Storm of Souls: each comes back as a 1/1 (since 1.69). */
        var reanimateAsOne = false
        /** Since 1.134: "with power 3 or less" (Terra), "with mana value 3 or less" (General Leo, Squall); -1 for no limit. */
        var reanimateMaxPower = -1
        var reanimateMaxValue = -1
        /** "With mana value less than or equal to Alesha's power" (since 1.134). */
        var reanimateUpToPower = false
        /** "You may pay {2}. When you do, …" (Terra; since 1.134): generic mana paid from what's left, or nothing happens. */
        var payFirst = 0
        /** Since 1.134: "sacrifice this creature" as part of the cost (Priest of Fell Rites); exhaust: once a game (Liliana). */
        var sacrificeSelf = false
        var exhaust = false
        /** Siegfried (since 1.134): +1/+1 counters on itself for each creature card in the graveyard, this many each. */
        var countersPerGraveyardCreature = 0
        /** Shadow (since 1.134): sacrifices another nonland permanent; each opponent loses its mana value, and the draws follow. */
        var sacrificeForMv = false
        var toHand = 0
        var toHandKind: String? = null
        var flicker = 0
        var copies = 0
        var copyArtifactToken = false
        var copyExiled = false
        var exileGraveyard = 0
        var polymorph = 0
        var doubleStrikeFor: String? = null
        var sacrificeForToken = 0
        var landBack = false
        var landRamp = 0
        var perKind: String? = null
        var drawPerEquipped = false
        var selfPump = 0
        var teamPump = 0
        var needsPower = 0
        var powerAtLeast = 0
        var discardCost = 0
        // Items 9–11: Clues, Mutagens and other artifact tokens by kind; +1/+1 counters; group draw; extra combats.
        val made = HashMap<String, Int>()
        var selfCounters = 0
        var countersAll = 0
        var countersTarget = 0
        var countersHit = 0
        var hitKinds: String? = null
        var doubleCounters = false
        var drawPerCounters = false
        var copySelf = false
        var landFromHand = false
        var oncePerTurn = false
        var attackingTokens = false
        var eachPlayerDraws = 0
        var oppDraws = 0
        var extraCombat = false
        var copyFromGraveyard = false
        /** "Create X tokens, where X is the number of Soldiers you control" (Myrel). */
        var tokensPer: String? = null
        // Since 1.61.
        /** Urza, Prince of Kroog: a token copy of an artifact, as a 1/1 creature. */
        var copyArtifact = false
        /** Populate: a copy of a creature token (Nesting Dovehawk). */
        var populate = 0
        // Since 1.63.
        /** Proliferate (twice: 2); poison counters to one opponent, or up to [poisonTo] (Vraska's −9). */
        var proliferate = 0
        var poison = 0
        var poisonTo = 0
        /** An emblem: creatures you control get +N/+N for the rest of the game (Elspeth, Sun's Champion's −7). */
        var emblemAnthem = 0
        // Since 1.64.
        /** -1/-1 counters: on a creature of ours (blight; [minusMay]: "you may"), on a target creature (an opponent's when
         *  there is one), on each creature; amass; a drain for each permanent of a kind ("for each Shrine you control"). */
        var minusOwn = 0
        var minusMay = false
        var minusTarget = 0
        var minusEach = 0
        var minusOpp = 0
        var amass = 0
        var drainPer: String? = null
        // Since 1.69: an activated ability's costs besides mana and {T}.
        /** "Sacrifice a creature / an artifact / a Clue": the kind; [sacrificeAnother]: not the permanent using it. */
        var sacrificeCost: String? = null
        var sacrificeAnother = false
        /** Blight N: N -1/-1 counters on a creature of ours (Dawnhand Dissident). */
        var blightCost = 0
        /** "Remove a counter from a creature you control" (Fain). */
        var counterCost = 0
        /** "{X}…: draw X cards" (Alquist Proft): X is the mana left. */
        var drawX = false
        /** Mana it adds (a Saga's "Add {R}{R}{R}"), for this turn. */
        var addMana: List<Pair<Set<Char>, Int>> = emptyList()
        /** An ability a Saga chapter grants ("{2}, {T}: Create a Construct"): used once that turn, paid with [cost] and the Saga's tap. */
        var granted = false
        /** Urza's Saga: an artifact with mana cost {0} or {1} from the library onto the battlefield. */
        var cheapArtifact = false
        /** Currency Converter's "put a card exiled with this into its owner's graveyard": a Treasure or a Rogue (since 1.70). */
        var fromExiled = false
        /**
         * Commander Spock (since 1.117): the top card is cast for free when its mana value is at most the number of
         * differently named lands, put onto the battlefield tapped when it's a land, and else drawn.
         */
        var topFree = false
        /** Planar Genesis (since 1.124): the number of top cards looked at, a land of them onto the battlefield tapped. */
        var digLand = 0
        /** Saw in Half (since 1.124): our nontoken creature dies and its controller makes two copies of it. */
        var sawInHalf = false
        /** Coiling Rebirth (since 1.124): a 1/1 token copy of the creature it brought back, unless it's legendary. */
        var reanimateCopy = false
        // Since 1.140.
        /** Only when this holds; "… instead" ([instead]: it holds the difference with what happens otherwise). */
        var need: Need? = null
        var instead = false
        /** "Create five of those tokens instead" (Rite of Replication). */
        var ofThose = 0
        /** The effects behind a condition, each with its own [need]. */
        val parts = ArrayList<Ability>()
        /** Life gained: [gainPer] for each permanent of a kind; [gainLost]: as much as this made the opponents lose. */
        var gainLife = 0
        var gainPer: String? = null
        var gainLost = false
        /** The greatest power among our creatures: that many cards, or +X/+X for each creature this turn. */
        var drawGreatest = false
        var pumpGreatest = false
        /** Turns to take after this one. */
        var extraTurns = 0
        /** "Double the number of +1/+1 counters on each creature you control" (Kalonian Hydra). */
        var doubleAll = false
        /** "You may pay {5}{R}{R}. If you do, …": paid from the mana left, or nothing happens. */
        var pay: ManaOddsCalc.Cost? = null
        /** Its tokens have decayed: sacrificed after they attack (Jadar). */
        var decayed = false

        // Since 1.141.
        /** An amount that depends on something ([Amount]). */
        var amount: Amount? = null
        /** On the creature that set it off: +1/+1 counters, +N/+0 this turn. */
        var itCounters = 0
        var itPump = 0
        /** On each attacking creature ([attackersOther]: not on itself; only from [attackersPower] on). */
        var attackersCounters = 0
        var attackersPump = 0
        var attackersOther = false
        var attackersPower = 0
        /** [countersOn] +1/+1 counters on each of [countersWho] ("on each Vampire you control"). */
        var countersOn = 0
        var countersWho: Who? = null
        /** Sacrificed as part of a cost: which, and how many. */
        var sacWho: Who? = null
        var sacCount = 1
        /** "(You may) sacrifice another creature. If you do, …": nothing without it. */
        var sacFirst: Who? = null
        var sacMay = false

        // Since 1.142.
        /** "Choose one" (or [choose]): the best for the board; [chooseNew]: one not chosen yet this turn (1) or ever (2). */
        val choices = ArrayList<Ability>()
        var choose = 1
        var chooseNew = 0
        var search: Search? = null
        var landsToHand = 0
        /** A token copy of one of these; of the creature that set it off; of the creature it's attached to. */
        var copyWho: Who? = null
        var copyIt = false
        var copyOn = false
        /** One of each of [copyWho]. */
        var copyAll = false
        /** How many copies of itself. */
        var copyTimes = 1
        /** The copy has haste, and goes at the end of the turn. */
        var copyHaste = false
        var copyEnd = false
        /** For the turn: +N/+0 (or X, the mana left) and haste for the best attacker, haste for all or for what set it off. */
        var bestPump = 0
        var bestPumpX = false
        var bestHaste = false
        var teamHaste = false
        var itHaste = false
        /** A spell from the hand cast for free, with at most this mana value. */
        var freeCast = 0
        var freeKind: String? = null
        /** "Copy target triggered ability you control". */
        var copyTrigger = false
        val any142: Boolean get() = choices.isNotEmpty() || search != null || landsToHand > 0 || copyWho != null || copyIt || copyOn || bestPump > 0 || bestPumpX || bestHaste || teamHaste ||
            itHaste || freeCast > 0 || copyTrigger

        // Since 1.143: turning over.
        /** Turns its card over ([TURN]), or exiles it and brings it back turned over as a new permanent ([RETURN]). */
        var turn = 0
        /** Only when the other side is worth more; the untapped permanents or cards from the hand it costs. */
        var turnMay = false
        var turnTap = 0
        var turnTapWho: Who? = null
        var turnDiscard = 0
        /** Cards from the graveyard exiled for it. */
        var turnExile = 0
        var turnUntap = false
        var turnTapped = false
        /** Counters with a name put on it (or taken off), and all of them taken off. */
        var marks = 0
        var clearMarks = false
        /** It becomes day or night. */
        var becomes = 0
        /** An effect of it asks how often it did this in the turn. */
        val timed by lazy { parts.any { it.need?.check == Check.TIMES } }
        val any143: Boolean get() = turn > 0 || marks != 0 || becomes > 0
        // Since 1.144.
        /** Cards from the library ([manifestHand]: from the hand) put face down onto the battlefield; [dread]: the best of two each. */
        var manifest = 0
        var manifestHand = 0
        var dread = false
        /** The +1/+1 counters each gets, and whether the Equipment or Aura goes onto it. */
        var manifestCounters = 0
        var manifestGear = false
        /** "Turn a face-down creature you control face up". */
        var turnUp = false
        val any144: Boolean get() = manifest + manifestHand > 0 || turnUp
        // Since 1.145.
        /** It becomes prepared: a copy of its spell can be cast once. "Unlock a locked door". */
        var prepare = false
        var unlock = false
        val any145: Boolean get() = prepare || unlock
        // Since 1.146: our own life.
        /** Life it costs, and life paid for it when it happens ("you may pay 2 life. If you do"). */
        var payLife = 0
        var payLifeFirst = 0
        /** What it takes from us: so much (for each [loseAs]), half, or the mana value of the card it brought; [loseDamage]: as damage. */
        var loseLife = 0
        var loseAs: Count? = null
        var loseHalf = false
        var loseValue = false
        var loseDamage = false
        val loses: Boolean get() = loseLife > 0 || loseHalf || loseValue
        /** Our life doubled, become [lifeTo], or swapped with the opponent who has most. */
        var doubleLife = false
        var lifeTo = 0
        var swapLife = false
        /** Cards from the top into the hand, for their mana value in life, as long as that can be paid (Ad Nauseam). */
        var digLife = false
        val any146: Boolean get() = digLife || doubleLife || lifeTo > 0 || swapLife

        // Since 1.148: combat.
        /** So many extra combats ([extraCombat]), and what untaps for it: one of the ON_ values, [untapWho] for a kind. */
        var extraTimes = 0
        var untap = 0
        var untapWho: Who? = null
        /** Only the first time it attacks or hits in the turn. */
        var firstTime = false
        /** Double ([strikes] 2) or triple strike for the turn, for whom (ON_IT, ON_BEST, ON_ALL). */
        var strike = 0
        var strikes = 0
        /** Power doubled for the turn, and defender ignored, for whom. */
        var powerTimes = 0
        var freeDefender = 0
        /** An amount given to the creature that set it off, not to the card itself. */
        var amountIt = false
        /** The hand away, then so many cards ([AS_MANY]: as many as it was): discarded, or shuffled in, with the graveyard or without. */
        var wheel = 0
        var wheelDraw = 0
        var wheelMay = false
        var wheelAll = false
        val any148: Boolean get() = extraCombat || strike > 0 || powerTimes > 0 || freeDefender > 0 || wheel > 0
        // Since 1.149: the turn.
        /** We become the monarch; an opponent does ([crownLate]: and we can't this turn). */
        var crown = false
        var crownThem = false
        var crownLate = false
        var initiative = false
        var venture = 0
        /** Beginning phases, and upkeeps, that come after this phase. */
        var beginMore = 0
        var upkeepMore = 0
        /** No maximum hand size for the rest of the game (1) or until the next turn (2). */
        var handFree = 0
        /** The game is lost at the end of the extra turn it gives. */
        var doom = false
        /** Mana of an attack that's still there after combat; a payment of life that can be declined. */
        var keepMana = false
        var mayPay = false
        val any149: Boolean get() = crown || crownThem || initiative || venture + beginMore + upkeepMore + handFree > 0
        // Since 1.152.
        /** Lands untapped (Peregrine Drake: 5, or [ALL]); counters with a name it costs. */
        var untapLands = 0
        var marksCost = 0
        /** Some creatures' pump for the turn ("Zombies you control get +2/+0"); [eachCounters] counters on each of [eachCreatures]. */
        var kindPump: Pair<Who, Int>? = null
        /** "Draw that many cards" for counters put. */
        var thatDraws = false
        var eachCreatures = 0
        var eachCounters = 0
        /** Creatures get a power for the turn, instead of their own: a number, or what's counted. */
        var baseWho: Who? = null
        var basePower = 0
        var baseCount: Count? = null
        var dig: Dig? = null
        var back: Back? = null
        /** Instants and sorceries in the graveyard that have flashback for their own cost this turn. */
        var yardFlash = 0
        /** Cards from the library into the graveyard, of a kind. */
        var entomb = 0
        var entombKind: String? = null
        /** Cards exiled from the library that may be played: [impulseLast] turns after this one too. */
        var impulse = 0
        var impulseCount: Count? = null
        var impulseLast = 0
        /** Only spells, no lands. */
        var impulseCast = false
        /** The top card onto the battlefield when it's of this kind ("" a permanent), else into the hand. */
        var topOnto: String? = null
        /** The kind of card [discardCost] asks for. */
        var discardKind: String? = null
        var fromHand: FromHand? = null
        var pod: Pod? = null
        var freeTop: FreeTop? = null
        /** The land's hidden card, played for free. */
        var hidden = false
        // Since 1.153.
        /** Spells (and [yardLands] lands) can be played from the graveyard this turn (Yawgmoth's Will). */
        var yardAll = false
        var yardLands = false
        /** The commander cast from the command zone for free; the instant or sorcery exiled with it, copied and cast. */
        var freeLeader = false
        var imprinted = false
        var hulk: Hulk? = null
        var untilOut: Until? = null
        /** The top card, when it's a land; every permanent worth it leaves and comes back; the power of these doubles. */
        var topLand = false
        var flickerAll = false
        var doublePower: Who? = null
        /** Permanents sacrificed for as many creatures from the graveyard; a spell from the library or the graveyard for free. */
        var tradeBack = false
        var searchCast: Pair<String, Int>? = null
        var yardFree: YardFree? = null
        /** An instant or sorcery from the graveyard exiled, and all of them copied (Arcane Bombardment). */
        var bombard = false
        /** Poison for every opponent; a permanent from the hand that costs less than what set it off. */
        var poisonAll = 0
        var handLesser = false
        val any153: Boolean get() = yardAll || freeLeader || imprinted || hulk != null || untilOut != null || topLand || flickerAll || doublePower != null || tradeBack || searchCast != null || yardFree != null || bombard ||
            poisonAll > 0 || handLesser || energy + experience > 0 || selfHaste || merenBack
        /** Energy and experience counters it gives; energy it asks for first (the energy it gives comes anyway). */
        var energy = 0
        var payEnergy = 0
        var experience = 0
        /** It gains haste itself; a creature card from the graveyard to the battlefield, or to the hand when we've too little experience. */
        var selfHaste = false
        var merenBack = false
        /** One opponent loses half their life; half the library drawn; the top card into the hand and its mana value lost by each opponent. */
        var halfLife = false
        var drawHalf = false
        var topDrain = false
        var topDrainGain = false
        /** Cards drawn until the hand holds so many; as many as what's sacrificed for them. */
        var fillTo = 0
        var sacDraw: Who? = null
        /** What it costs: +1/+1 counters of its own, untapped permanents tapped. */
        var ownCounters = 0
        var tapSome: Pair<Int, Who>? = null
        val any152: Boolean get() = fromHand != null || pod != null || freeTop != null || hidden || halfLife || drawHalf || topDrain || fillTo > 0 || sacDraw != null || dig != null || back != null || yardFlash + entomb > 0 || topOnto != null || impulse > 0 || untapLands + eachCreatures > 0 || kindPump != null || baseWho != null
        /** Only good for an attack still to come. */
        val passing by lazy { selfHaste || kindPump != null || baseWho != null || teamPump + bestPump + itPump + selfPump + strike + powerTimes + freeDefender > 0 || bestPumpX || teamHaste || bestHaste || itHaste || doubleStrikeFor != null || amount?.gives in setOf(Gives.PUMP, Gives.PUMP_ALL, Gives.PUMP_BEST) }
        /** Does something for this turn's attack, so it's used before it. */
        val forCombat by lazy {
            kindPump != null || baseWho != null || teamPump + bestPump + itPump + selfPump + strike + powerTimes + freeDefender + countersAll + eachCreatures + countersTarget + selfCounters > 0 || bestPumpX || teamHaste || bestHaste || itHaste ||
                doubleStrikeFor != null || extraCombat || addMana.isNotEmpty() || amount?.gives in setOf(Gives.PUMP, Gives.PUMP_ALL, Gives.PUMP_BEST, Gives.COUNTERS, Gives.COUNTERS_ALL, Gives.COUNTERS_BEST)
        }

        /** This and the effects behind conditions. */
        fun all(): List<Ability> = if (parts.isEmpty() && choices.isEmpty()) listOf(this) else (parts + choices).flatMap { it.all() } + this

        val graveyard get() = mill + surveil + lootDiscard + reanimate + toHand + exileGraveyard + flicker > 0 || copyExiled || landBack || thatMany
        val copying get() = copies + polymorph + populate > 0 || copyWho != null || copyIt || copyOn || copyArtifactToken || copyExiled || copyFromGraveyard || copyArtifact
        /** Set once the card is read ([freeze]), as [any] is asked a lot during the games. */
        private var frozen: Boolean? = null
        fun freeze() { frozen = null; frozen = any }
        val any: Boolean get() = frozen ?: anything()
        /** The same while the card is still being read. */
        fun anyNow(): Boolean = anything()
        private fun anything(): Boolean = any153 || any152 || any149 || any148 || any143 || any144 || any145 || any146 || draw + drainEach + drainOne + tokens + artifacts + treasures + selfPump + teamPump + landRamp + sacrificeForToken + digLand > 0 ||
                graveyard || copying || doubleStrikeFor != null || drawPerEquipped || toBottom > 0 || made.isNotEmpty() ||
                selfCounters + countersAll + countersTarget + countersHit + eachPlayerDraws + oppDraws > 0 || doubleCounters || tokensPer != null ||
                drawPerCounters || copySelf || landFromHand || extraCombat || copyFromGraveyard || copyArtifact || populate > 0 ||
                proliferate + poison + poisonTo + emblemAnthem > 0 || minusOwn + minusTarget + minusEach + minusOpp + amass > 0 || drawX ||
                addMana.isNotEmpty() || cheapArtifact || topFree || sawInHalf || reanimateCopy || extraTurns + gainLife > 0 || gainLost ||
                drawGreatest || pumpGreatest || doubleAll || parts.any { it.any } ||
                amount != null || itCounters + itPump + attackersCounters + attackersPump + countersOn > 0 ||
                any142 && (choices.isEmpty() || choices.any { it.anyNow() })
    }

    /** Since 1.140: "deals double that damage instead" and "that much damage plus 2", and which damage it's about. */
    class DamageMod(val times: Int, val plus: Int, val creature: Boolean, val noncombat: Boolean, val red: Boolean)

    /** The words for artifact tokens worth sacrificing when a card pays for it (since 1.141). */
    private const val EARTHLAND = "Earthland"
    private val sparePieces = setOf("token", "artifact", "permanent", "treasure", "food", "map", "nonland", "noncreature")

    /** What sets off a life gain (since 1.140). */
    enum class GainOn { ENTER, DIE, CAST }

    /**
     * "Whenever another creature you control enters, you gain 1 life" (since 1.140): [kinds] null for any spell; [amount]
     * [POWER] or [TOUGHNESS] for as much as the creature has; [self]: also when it's the card itself.
     */
    class GainTrigger(val on: GainOn, val kinds: List<String>?, val self: Boolean, val nontoken: Boolean, val amount: Int)

    /** "Whenever a creature with power 4 or greater enters, draw a card", Cathars' Crusade's counters (since 1.140). */
    class EnterDoes(val power: Int, val another: Boolean, val nontoken: Boolean, val does: Ability)

    /** "This spell costs {3} less to cast if …", or as much less as [per] counts (since 1.140). */
    class Cheaper(val need: Need?, val amount: Int, val per: String?, val count: Count? = null)

    /** What a card does in the game, read once per card from its type, power and rules text. */
    internal class WinCard(val name: String, val mana: ManaOddsCalc.Card, val cost: ManaOddsCalc.Cost, val manaValue: Int) {
        val key = SaltCard.key(name)
        var permanent = true
        var creature = false
        /** The deck has one colour, so "the chosen color" is its own (since 1.140). */
        var oneColour = false
        var artifactOrEnchantment = false
        var enchantment = false
        var power = 0
        var haste = false
        var double = false
        /** The power of the tokens it makes once or each turn, all together; since 1.61 also how many ([tokensOnceCount]). */
        var tokensOnce = 0
        var tokensTurn = 0
        var tokensOnceCount = 0
        var tokensTurnCount = 0
        var drainOnce = 0
        var drainTurn = 0
        var oneOnce = 0
        var oneTurn = 0
        var anthem = 0
        var overrun = 0
        var drawOnce = 0
        var drawTurn = 0
        val castTriggers = ArrayList<CastTrigger>()
        val enterTriggers = ArrayList<EnterTrigger>()
        var equipment = false
        var aura = false
        var bonus = 0
        var forEach: ForEach? = null
        var base: Int? = null
        var grantsDouble = false
        var grantsHaste = false
        var equip: Int? = null
        /** The token For Mirrodin! (2/2) or living weapon (0/0) makes and equips, by its power. */
        var equipsToken: Int? = null
        var pump = 0
        var pumpX = false
        var pumpDouble = false
        var attackDouble = false
        var targetedBonus = 0
        /** Cards drawn when it deals combat damage to a player: 1, or the damage ([MANA_VALUE]). */
        var combatDraw = 0
        var combo = false
        /** The card types of its front face (Artifact, Creature, Enchantment, Land…), for sacrifice abilities. */
        var types: Set<String> = emptySet()
        var sacrifice: SacrificeAbility? = null
        /** Food, Clue, Treasure… tokens it makes once, each turn, or for each land entering; the Treasures among them (1.55). */
        var artifactsOnce = 0
        var artifactsTurn = 0
        var artifactsLandfall = 0
        var treasuresOnce = 0
        var treasuresTurn = 0
        var treasuresLandfall = 0
        /** Its rules text in lower case, for a combo's "you have a way to …". */
        var text = ""
        /** It turns endless deaths, creatures entering or -1/-1 counters you put into life loss (Blood Artist, Purphoros, Obelisk Spider). */
        var deathPayoff = false
        var enterPayoff = false
        var counterPayoff = false
        /** A combo piece with a {T} ability other than mana (Tree of Perdition): it has to have been out since last turn. */
        var tapPiece = false
        /** A tutor: the card types it can find (empty: any card), and whether the card goes on top of the library. */
        var tutor: Set<String>? = null
        var tutorToTop = false
        /** A tutor in a deck with combos to find pieces for. */
        var tutorUseful = false
        /** Its subtypes (Shrine, Gate, Elf…) and the kind of token it makes. Since 1.54. */
        var subtypes: Set<String> = emptySet()
        var token: TokenKind? = null
        val scaled = ArrayList<Scaled>()
        val kindTriggers = ArrayList<KindTrigger>()
        /** "This creature gets +1/+1 for each Gate you control". */
        var powerPer: String? = null
        /** Puts a card of a kind onto the battlefield: once (Hei Bai) or each turn (Sanctum of All). */
        var fetchKind: String? = null
        var fetchTurn = false
        /** Maze's End; Gates it puts onto the battlefield (Circuitous Route) or into the hand (Open the Gates). */
        var mazeEnd = false
        var gateRamp = 0
        var gateToHand = 0
        var landToHand = false
        /** Crackling Perimeter: tapping Gates deals damage. Basilisk Gate: a Gate's +X/+X. Sage of the Maze: a land becomes 2X/2X. */
        var gatePing = false
        var gatePump = false
        var animates: Scaled? = null
        /** 1: lands enter untapped (Amulet of Vigor, Spelunking); 2: Gates do (Gond Gate). */
        var untapsLands = 0
        /** Sacrifice decks (since 1.54): abilities usable at once (Thousand-Year Elixir); untapping the creature it
         *  enchants (Instill Energy) or another (Patriar's Seal, Tyvar); Marvin's copied abilities. */
        var abilityHaste = false
        var untapsOwn = false
        var untapsOther = false
        var copiesAbilities = false
        /** Marionette Master: an artifact going to the graveyard costs an opponent life equal to its power. */
        var artifactDrain = false
        var fabricate = 0
        /** Tokens when a land goes to the graveyard (Titania), when a land is sacrificed (Baloth Prime), or itself (Dunes of the Dead). */
        var landLeavesToken = 0
        var landSacToken = 0
        var leavesToken = 0
        /** Mazirek: each sacrifice puts a +1/+1 counter on each creature. */
        var sacCounters = false
        /** Liquimetal Coating: makes a permanent an artifact. */
        var liquimetal = false
        /** Stun counters it enters with (Baloth Prime). */
        var stun = 0
        /** An X spell draining each opponent (Exsanguinate, Jaya's Immolating Inferno). */
        var xEach = false
        /** Double Vision: the first instant or sorcery each turn is copied. */
        var copiesFirst = false

        // Since 1.55.
        var legendary = false
        var planeswalker = false
        var flying = false
        var myriad = false
        /**
         * Since 1.128: melee (+1/+1 for each opponent attacked, when it attacks); [meleeOthers] gives the other creatures
         * melee (Skyhunter Strike Force's lieutenant, [meleeNeedsCommander]); battle cry; Shard tokens made on entering
         * and Niko's "Shards you control become copies of it"; Panharmonicon.
         */
        var melee = false
        var meleeOthers = false
        var meleeNeedsCommander = false
        var battleCry = false
        var shardsOnce = 0
        var shardCopy = false
        var panharmonicon = false
        var loyalty = 0
        val loyalties = ArrayList<Pair<Int, Ability>>()
        // Since 1.152.
        /** Mana it makes once (Lotus Petal), sacrificed for it, or left tapped ([onceStays]: Mana Vault) until [onceUntap] is paid. */
        var onceMana: Pair<Set<Char>, Int>? = null
        var onceStays = false
        var onceUntap = 0
        /** A mana rock that needs a card from the hand: a nonland card exiled (Chrome Mox), a land discarded (Mox Diamond). */
        var imprintMana = false
        var landForMana = false
        /** Exiled from the hand for mana (Simian Spirit Guide). */
        var handMana: Pair<Set<Char>, Int>? = null
        /** A land that returns one to the hand (Simic Growth Chamber). */
        var bounce = false
        /** Lands make any colour (Chromatic Lantern), with a condition (The World Tree). */
        var anyLands = false
        var anyLandsNeed: Need? = null
        /** Creatures that can tap for mana (Cryptolith Rite), and what each mana creature or rock makes more (Kinnan). */
        var grantMana: GrantMana? = null
        var tapExtra: Pair<String, Set<Char>>? = null
        /** Cards discarded as an additional cost. */
        var castDiscard = 0
        /** Skullclamp: the cards drawn when the creature it's put on dies of it. */
        var clamp = 0
        /** What happens when its last counter of a kind is put on it (Midnight Clock: the twelfth). */
        var marksAt = 0
        val onMarks = Ability()
        /** Other creatures enter with more counters: whose, how many, for each of what. */
        var enterCounters: Triple<Who, Int, Count?>? = null
        /** "Equip commander {3}": cheaper for some creatures. */
        val equipFor = ArrayList<Pair<Who, Int>>()
        /** "{X}: creatures you control have base power and toughness X/X". */
        var baseX: Who? = null
        /** A Class's costs to go up a level, and what it does as it gets there. */
        val classCosts = ArrayList<Pair<Int, ManaOddsCalc.Cost>>()
        val classDoes = ArrayList<Pair<Int, Ability>>()
        /** "Whenever you draw a card" (but the first one of the draw step); "whenever you discard" a kind of card, [Discards.once] for "one or more". */
        val fromTop = ArrayList<FromTop>()
        /** What a land does as it enters (since 1.152). */
        val landEnter = Ability()
        /** Hideaway: how many cards it looks at (since 1.152). */
        var hideaway = 0
        /** Each opponent loses at the end step what they lost this turn; proliferating twice; lands that make Treasures. */
        /** "Whenever an opponent loses life during your turn, you draw that many cards"; only noncombat damage. */
        var lossDraw = false
        var burnDraw = false
        var lossAgain = false
        var proliferateTimes = false
        var landTreasures = false
        /** Activated abilities that cost less: whose, how much. */
        val abilityLess = ArrayList<Pair<Who, Int>>()
        /** "The first creature spell you cast each turn costs {2} less"; one mana of each colour less for the chosen type. */
        var firstLess: Pair<String, Int>? = null
        var pipsLess = false
        var yardCast: YardCast? = null
        var escape: Pair<ManaOddsCalc.Cost, Int>? = null
        var rise: Rise? = null
        val onMilled = ArrayList<Milled>()
        /** Our creatures have haste while it's in the graveyard and there's a land of this kind. */
        var yardHaste: String? = null
        /** It does its work from the graveyard. */
        val wantsYard get() = rise != null || yardHaste != null
        val onDraw = Ability()
        var drawNotFirst = false
        val onDiscard = ArrayList<Discards>()
        /** The cards the triggers that are read draw. */
        fun draws() = abilities().sumOf { a -> a.all().sumOf { it.draw + it.lootDraw + it.lootDiscard + (if (it.amount?.gives == Gives.DRAW || it.drawGreatest) 1 else 0) } } + (if (combatDraw != 0) 1 else 0) + (if (counterDraw) 1 else 0)
        /** How much the card does, to see whether a line was read. */
        fun known() = abilities().count { it.anyNow() } + reactions.size + gains.size + twice.size + kindTriggers.size + enterTriggers.size + castTriggers.size + grows.size + lords.size + gives.size +
            enterDoes.size + events.size + onMany.size + reducers.size + (if (counterDraw || counterDamage || drawCounter) 1 else 0)
        // Since 1.153.
        /** Spells of this kind are free; one of this kind is, once each turn; what's cheaper from the command zone too. */
        var freeKind: String? = null
        var freeEachKind: String? = null
        var zoneLess: Pair<String, Int>? = null
        val lessPer = ArrayList<LessPer>()
        /** Mana for life, cards, counters or tapped permanents, and what untaps something that makes mana (Voltaic Key). */
        val manaFor = ArrayList<Ability>()
        val untaps = ArrayList<Pair<Ability, Who>>()
        /** Creatures that come back when they die: its own way, and what it gives others. */
        var dieBack: BackHow? = null
        var dieBackAll: Pair<Who, BackHow>? = null
        /** Copies an instant or sorcery we cast; more mana with these lands too (Urza's Tower); a land that's a copy of another. */
        var copier: Ability? = null
        var landMore: Pair<List<String>, Int>? = null
        var landCopy = false
        /** Counters to take off, and the creature that comes then (Dark Depths). */
        var depths: Pair<ManaOddsCalc.Cost, TokenKind>? = null
        /** Its keywords; what an X spell does for each X from one on. */
        val keys = HashSet<String>()
        var xDoes: List<Ability> = emptyList()
        /** The second spell each turn costs this much less; ninjutsu does. */
        var secondLess = 0
        var ninjaLess = 0
        val elsewhere = ArrayList<Elsewhere>()
        /** Cast for a creature sacrificed instead of its mana (Flare of Fortitude). */
        var sacInstead: Who? = null
        /** An instant up to this mana value is exiled from the hand with it (Isochron Scepter). */
        var imprintSpell = 0
        val use153 get() = freeKind != null || freeEachKind != null || lessPer.isNotEmpty() || secondLess + ninjaLess > 0 || elsewhere.isNotEmpty() || manaFor.isNotEmpty() || untaps.isNotEmpty() ||
                dieBack != null || dieBackAll != null || copier != null || landMore != null || depths != null
        val use152 get() = onceMana != null || anyLands || grantMana != null || tapExtra != null || clamp > 0 || enterCounters != null || baseX != null || classCosts.isNotEmpty() || onDraw.any || onDiscard.isNotEmpty() || fromTop.isNotEmpty() ||
                landEnter.any || yardCast != null || escape != null || rise != null || onMilled.isNotEmpty() || yardHaste != null ||
                lossAgain || lossDraw || burnDraw || proliferateTimes || landTreasures || abilityLess.isNotEmpty() || firstLess != null || pipsLess || use153
        /** What it does when it enters or is cast besides the 1.52–1.54 effects; each turn; when it (or the creature it's
         *  equipped to) attacks; when you attack; when a creature of [kindAttack]'s kind attacks; when it deals combat damage. */
        val onEnter = Ability()
        val eachTurn = Ability()
        val onAttack = Ability()
        var onAttackEquipped = false
        val onYouAttack = Ability()
        var kindAttack: String? = null
        val onKindAttack = Ability()
        val onHit = Ability()
        val taps = ArrayList<Ability>()
        /** Abilities without {T} used with the mana left (Varina's Zombies). */
        val activated = ArrayList<Ability>()
        val lords = ArrayList<Lord>()
        val pumps = ArrayList<ActivatedPump>()
        var attackOverrun = 0
        var overrunPerCreature = false
        var hasteFor: String? = null
        var myriadFor: String? = null
        var background = 0
        var reducers: List<Pair<String, Int>> = emptyList()
        var affinityFor: String? = null
        var manaDrawAt = 0
        var treasureDouble = false
        var treasureExtra = false
        var devotion: Char? = null
        var landfallTokens = 0
        var landfallToken: TokenKind? = null
        var landfallCounters: String? = null
        /** Landfall counters on a creature of ours (Amanda Grayson: 2; since 1.124). */
        var landfallTargetCounters = 0
        /** Landfall mana of any colour (Lotus Cobra; since 1.124). */
        var landfallMana = 0
        /** Charge counters for each land entering (Starship Enterprise; since 1.124). */
        var landfallCharge = 0
        /** Landfall bringing a creature card from the hand with haste, for a card at the end (U.S.S. Farragut; since 1.124). */
        var landfallSneak = false
        /** The charge counters a Station needs to be an artifact creature (Exploration Broodship: 8; since 1.124). */
        var stationCreature: Int? = null
        /** The charge counters a Station needs for an extra land drop (Exploration Broodship: 3; since 1.124). */
        var stationLands: Int? = null
        /** A creature land's cost and the power it becomes (Mutavault: {1}, 2; since 1.124). */
        var manland: Pair<ManaOddsCalc.Cost, Int>? = null
        var tokenDrain = 0
        var tokenBatchDrain = 0
        var dieDrain = 0
        var attachOnEnter = false
        var attachEntering = false
        var equipZero = false
        var equipLess = 0
        var firstEquipFree = false
        var sneakCost: ManaOddsCalc.Cost? = null
        var xTokens = 0
        /** Since 1.152: X cards drawn (2: half of it, 3: a third), the permanents among the top X, X lands. */
        var xDraw = 0
        var xWave = false
        var xLands = false
        /** X damage to one player, so many times over, to so many players (Crackle with Power: five times, X of them). Since 1.152. */
        var xOne = 0
        var xTargets = 0
        /** Comet Storm: {1} for each other target. */
        var xKick = false
        /** How many {X} it costs. */
        var xs = 0
        val xBurn: Boolean get() = xEach || xOne > 0
        val xLast: Boolean get() = xTokens > 0 || xDraw > 0 || xWave || xLands || xDoes.isNotEmpty()
        var xToken: TokenKind? = null
        var xCap = 0
        var leaveToken: TokenKind? = null
        var leaveDraw = false
        /** Another effect of cards leaving our graveyard (since 1.152). */
        val onLeaveYard = Ability()
        var tokensNeed: String? = null
        /**
         * What it lets the deck cast from the graveyard once a turn: a creature type or "creature", "permanent:3" (Serra Paragon's
         * permanents with mana value 3 or less) or "fresh" (Banon: creatures put there this turn, not from the battlefield).
         */
        var castFromGraveyard: String? = null
        var selfFromGraveyard: String? = null
        /** Unearth (Priest of Fell Rites; since 1.134). */
        var unearthCost: ManaOddsCalc.Cost? = null
        var flashbackCost: ManaOddsCalc.Cost? = null
        var flashbackLife = 0
        var crucible = false
        var monument = false
        var discardToken = 0
        var entersAsCopy = false
        var copyReanimated = false
        /** Since 1.134: Celes's counters on each creature when another comes in from the graveyard; Gau's end step damage; */
        var graveyardEnterCounters = 0
        var endPowerDamage = false
        /** Braids, Arisen Nightmare's end step sacrifice; The Warring Triad's graveyard size to be a creature; Gogo's copy. */
        var braids = false
        var creatureFromGraveyard = 0
        var gogo = false
        var demonstrate = false
        /** Artifact tokens by kind ("clue", "treasure", "mutagen"…) it makes once, each turn, for each land entering. */
        val madeOnce = HashMap<String, Int>()
        val madeTurn = HashMap<String, Int>()
        val madeLandfall = HashMap<String, Int>()
        // Items 9–11 of 1.55.
        val onSecondDraw = Ability()
        val onOppSecondDraw = Ability()
        var oppSecondDrawTheirTurn = false
        var oppDrawDrain = 0
        var oppDrawTreasure = false
        var eachDrawStep = 0
        var eachUpkeepDraws = false
        val eachUpkeep = Ability()
        val onSecondSpell = Ability()
        val onCast = ArrayList<Pair<String?, Ability>>()
        val onCreatureEnter = Ability()
        var creatureEnterAnother = false
        var creatureEnterNontoken = false
        val onAnyHit = Ability()
        val onClueSac = Ability()
        val postCombat = Ability()
        // Since 1.149.
        val events = ArrayList<Pair<Event, Ability>>()
        /** No maximum hand size (as long as [noHandNeed] holds), another one, or so many more. */
        var noHandMax = false
        /** It may begin the game on the battlefield from the opening hand (the Leylines; since 1.150). */
        var startsOut = false
        var noHandNeed: Need? = null
        var handMax = 0
        var handMore = 0
        /** An upkeep more every turn, or when it untapped; an end step more; the rooms of dungeons work twice. */
        var upkeepsMore = 0
        var upkeepUntapped = false
        var endsMore = 0
        var roomsTwice = false
        /** The steps its turn-by-turn effects are for, one bit each ([UPKEEP], [DRAW_STEP], [END_STEP], else [OTHER_STEP]). */
        var steps = 0
        /** What it does on entering (or as a spell) asks what happened in combat, so it waits for that. */
        val waits by lazy { onEnter.amount?.count?.tally.let { it == Tally.HIT || it == Tally.LOSERS || it == Tally.THEIR_LOSS } || onEnter.parts.any { p -> p.need?.let { !it.none && (it.check == Check.THEY_LOST || it.check == Check.THEY_HIT || it.check == Check.ATTACKED && it.n > 0) } == true } }
        /** A spell that only helps an attack. */
        val attackOnly by lazy { !permanent && (pumpSpell || overrun > 0 || overrunPerCreature || onEnter.passing || onEnter.extraCombat || attackOverrun > 0) && drawOnce + tokensOnce + drainOnce + oneOnce == 0 }
        var animateClues = 0
        var mechanized = false
        var artifactWin = 0
        var manufactor = false
        var extraFood = false
        var extraMutagen = false
        var investigateExtra = false
        var manaPer: Pair<String, Char>? = null
        var improvise = false
        var foodMana = false
        var tapTwoDraw = false
        var drawnAnthem = false
        var combatCountersDrawn = false
        var drawDouble = false
        var endDrawIfToken = false
        var counterPlus = 0
        var counterTimes = false
        var counterDamage = false
        var counterDraw = false
        var drawCounter = false
        var doubleCountered = false
        var attackersDouble = false
        var entersWithCounters = 0
        var auraCounter = 0
        var counteredHitDraw = false
        var truce = false
        /** Cyberdrive Awakener: noncreature artifacts become 4/4s this turn. Rise and Shine: one becomes a creature with four counters. */
        var animateArtifacts = 0
        var riseAndShine = 0
        /**
         * Cascade (once for each), "the first spell you cast each turn has cascade" (Maelstrom Nexus), discover when it
         * enters, discover for a creature spell with this power or more (Monstrous Vortex), the mana value Improvisation
         * Capstone exiles, back to the hand when a cascade spell is cast (Aurora Phoenix), and counters on each creature
         * that entered this turn (Sweet-Gum Recluse). Paradigm: once it has resolved, a free copy each turn.
         */
        var cascade = 0
        var cascadeFirst = false
        var discover = 0
        var discoverPower = 0
        var capstone = 0
        var cascadeReturn = false
        var newCounters = 0
        var paradigm = false
        /** Nesting Dovehawk: a +1/+1 counter on it when a creature token of ours enters. Since 1.61. */
        var tokenEnterCounter = false
        /** Worldwalker Helm: a Map too whenever artifact tokens are made. Since 1.61. */
        var extraMap = false
        /** Nuka-Cola Vending Machine: a tapped Treasure for each Food sacrificed. Since 1.61. */
        var foodTreasure = false
        /** Sai: "{1}{U}, Sacrifice two artifacts: Draw a card" (its cost and how many). Since 1.61. */
        var sacArtifactsDraw: Pair<ManaOddsCalc.Cost, Int>? = null
        /** A creature without power that a lord in the deck pumps (Ornithopter with Urza, Prince of Kroog): cast too. Since 1.61. */
        var pumpable = false
        // Since 1.62.
        /**
         * Its "at the beginning of …" triggers: in the upkeep, draw step or first main phase ([earlyTrigger]: not the
         * turn it comes in), or at the beginning of combat or the end step ([lateTrigger]: that turn too), and the cards
         * the late ones draw. [tapTurn]: a {T} ability counted with them, usable at once.
         */
        var earlyTrigger = false
        var lateTrigger = false
        var tapTurn = false
        var drawLate = 0
        /** A ritual's mana (Dark Ritual: {B}{B}{B}), by colours. */
        var ritual: List<Pair<Set<Char>, Int>> = emptyList()
        /** Another amount when something holds (since 1.152). */
        var ritualMore: Pair<Need, List<Pair<Set<Char>, Int>>>? = null
        val ritualMana get() = ritual.sumOf { it.second }
        /** Extra land drops: each turn while it's out (Azusa: 2), or this turn (Explore). */
        var extraLands = 0
        var extraLandsNow = 0
        /** A fetch land: it and the land it finds set off landfall. */
        var fetchLand = false
        /** What a mana-per-kind ability costs besides {T} (Cabal Coffers: {2}). */
        var manaPerCost = 0
        /** A spell // land card's spell face (Malakir Rebirth), cast instead once the deck has lands enough. */
        var spellSide: WinCard? = null
        // Since 1.63.
        /** Proliferate for each land entering (Evolution Sage). */
        var landfallProliferate = 0
        /**
         * A Siege putting a creature card with mana value X or less onto the battlefield (Invasion of Ikoria): the kind
         * ("" for any creature, "non-human"), and whether it can come from the graveyard too.
         */
        var xCreature: String? = null
        var xCreatureGraveyard = false
        // Since 1.64.
        var toughness = 0
        val deathDrains = ArrayList<DeathDrain>()
        /** A sacrifice outlet costing no mana ("Sacrifice a creature: …", Yawgmoth's "Pay 1 life, …"): what it does. */
        var freeSac: Ability? = null
        var freeSacAnother = false
        /**
         * -1/-1 counter payoffs: tokens for each counter you put (Nest of Scarabs), a token each time (Hapatra), a drain each
         * time (Obelisk Spider), a token for every counter put on any creature (Flourishing Defenses), Auntie Ool's draw or
         * life loss; when a creature with one dies, another counter (Blowfly Infestation) or a card (The Scorpion God).
         */
        var minusTokens: TokenKind? = null
        var minusToken: TokenKind? = null
        var minusDrain = 0
        var minusEveryToken: TokenKind? = null
        var minusDraw = false
        var minusDeathSpread = false
        var minusDeathDraw = false
        /** It enters with -1/-1 counters (Carnifex Demon). */
        var entersMinus = 0
        /** All Will Be One: whenever you put counters on a permanent or player, that much damage to an opponent. */
        var counterBurn = false
        var sunbird = false
        var approach = false
        /** Mana Geyser: {R} for each tapped land the opponents have. */
        var ritualOppLands = false
        // Since 1.69.
        /** "Creatures you control gain … double strike until end of turn" (Akroma's Will): a pump spell for every attacker. */
        var teamDouble = false
        /** Soul Immolation: blight X as an extra cost, X damage to each opponent (X up to our greatest toughness). */
        var blightX = false
        /** Mizzix's Mastery: free copies of instants and sorceries from the graveyard; all of them for [overload]. */
        var mizzix = false
        var overload: ManaOddsCalc.Cost? = null
        /** A Saga's chapters, one ability each (I first); a chapter that grants an ability waits for the mana ([Ability.granted]). */
        var chapters: List<Ability> = emptyList()
        /** A Vehicle's crew cost. */
        var crew: Int? = null
        /** Toxic: poison counters for a player it deals combat damage to; [gearToxic] on the creature it's attached to. */
        var toxic = 0
        var gearToxic = 0
        /** Twenty-Toed Toad: attacking with twenty cards in hand or twenty counters on it wins. */
        var toadWin = false
        // Since 1.70.
        /** Currency Converter: discarded cards are exiled with it, for its "put a card exiled with this" ability. */
        var exilesDiscards = false
        /** Renewed Solidarity: at the end step a copy of each token of the chosen type that entered this turn; +[chosenPump]/+0. */
        var copyNewTokens = false
        var chosenPump = 0
        /** "When this creature dies" (the best mode of a "choose one"); [deathCopy]: a token copy of it unless it was one. */
        var onDeath = Ability()
        // Since 1.144.
        /** Face down: the 2/2 it is then, whether it can be cast that way, what turning it up costs and whether it gets a counter. */
        var down: WinCard? = null
        var downCast = false
        var up: WayCost? = null
        var megamorph = false
        /** Other costs, and the card as it is when it's played for them (each with this card as its [front]). */
        var evoke: ManaOddsCalc.Cost? = null
        var warp: ManaOddsCalc.Cost? = null
        var foretell: ManaOddsCalc.Cost? = null
        var plot: ManaOddsCalc.Cost? = null
        var impending: Pair<ManaOddsCalc.Cost, WinCard>? = null
        var impendingTime = 0
        var prototype: Pair<ManaOddsCalc.Cost, WinCard>? = null
        var bestow: Pair<ManaOddsCalc.Cost, WinCard>? = null
        var mutate: ManaOddsCalc.Cost? = null
        /** Time counters (0: X of them) and the cost to suspend it; a spell that suspends itself again. */
        var suspend: Pair<Int, ManaOddsCalc.Cost>? = null
        var suspendAgain = 0
        /** It has no mana cost, so it's only cast some other way. */
        var noCost = false
        /** The token copy its offspring cost makes. */
        var offspring: WinCard? = null
        var levelCost: ManaOddsCalc.Cost? = null
        /** From this level on it's this. */
        val levels = ArrayList<Pair<Int, WinCard>>()
        /** From the graveyard: the token copy it comes back as ([encore]: one for each opponent, for a turn). */
        var again: Pair<WayCost, WinCard>? = null
        var encore: ManaOddsCalc.Cost? = null
        /** "Whenever this creature mutates", "becomes plotted", "a time counter is removed from this card", "the last". */
        val onMutate = ArrayList<Ability>()
        val onPlot = Ability()
        val onTick = Ability()
        val onLastTick = Ability()
        /** Face-down spells cost less (the first each turn). */
        var downLess = 0
        var downLessFirst = false
        /** The card in the graveyard a manifest dread left goes to the hand. */
        var dreadToHand = false
        /** The card it was read from, to put two that mutate together. */
        var stats: StatsCard? = null
        /** The cards it can be besides itself. */
        fun others(): List<WinCard> = listOfNotNull(impending?.second, prototype?.second, bestow?.second, offspring, again?.second, other, fused, after, prepared, whole, alone) + levels.map { it.second }

        // Since 1.145.
        /** The other side it can be cast as from the hand, how the two go together, and both of them at once (fuse). */
        var other: WinCard? = null
        var half: Half? = null
        var fused: WinCard? = null
        /** For a side that isn't the card itself: what's cast is [front], which is what the hand or the graveyard holds. */
        var side2 = false
        /** Its side cast from the graveyard (aftermath), and its back for the disturb cost. */
        var after: WinCard? = null
        var disturb: ManaOddsCalc.Cost? = null
        /** The spell it can cast a copy of while it's prepared, and whether it enters that way. */
        var prepared: WinCard? = null
        var entersPrepared = false
        /** A Room with both doors unlocked, and what unlocking this door does. */
        var whole: WinCard? = null
        val onUnlock = Ability()
        // Since 1.146: our own life.
        /** Life paid to cast it; the pips life pays (Phyrexian mana); life a land asks to come in untapped, and to fetch. */
        var payLife = 0
        var phyrexian: List<Set<Char>> = emptyList()
        var enterLife = 0
        var fetchLife = 0
        /** What its mana costs us each time ("this land deals 1 damage to you"). */
        var pain = 0
        /** "Whenever you lose life": what it does, and what it gives for each life lost. */
        val onLose = Ability()
        var loseGives: Gives? = null
        /** We can't lose; our life can't change; damage leaves us at 1. */
        var noLose = false
        /** "You can't lose the game", whatever would make us (since 1.149). */
        var cantLose = false
        var lifeFixed = false
        var lifeFloored = false
        /** With this much life the game is won at the upkeep ([winEnd]: at the end step), or the player it attacked loses. */
        var winLife: Need? = null
        var winEnd = false
        var fellLife: Need? = null
        /** Pips of these colours can be paid with 2 life each: all of them, or one of a permanent spell. */
        var lifePips: Set<Char> = emptySet()
        var lifePipsOne = false
        /** Gets -X/-X for our life: only cast once it lives. */
        var minusLife = false
        /** At the end step cards for 1 life each, up to so many in hand; no draw at the draw step. */
        var lifeCards = 0
        /** Spells from the top of the library, for life instead of mana. */
        var topLife = 0
        var skipDraw = false
        /** What each death it sees takes from us. */
        var deathLife = 0
        private fun counts(): List<Count> = effects().flatMap { listOfNotNull(it.amount?.count, it.loseAs) } + grows.map { it.count } + listOfNotNull(gearGrow?.count) + cheaper.mapNotNull { it.count } + lords.mapNotNull { it.per }
        private fun needs(): List<Need> = effects().mapNotNull { it.need } + lords.mapNotNull { it.need } + cheaper.mapNotNull { it.need } + listOfNotNull(winLife, fellLife)
        /** The life totals it asks for. */
        val lifeKeeps: List<Int> by lazy { needs().filter { it.check == Check.LIFE && !it.none }.map { it.n }.distinct() }
        val looksAtLife: Boolean by lazy { needs().any { it.check == Check.LIFE || it.check == Check.LIFE_MOST } || counts().any { it.tally == Tally.LIFE } }
        val looksAtLoss: Boolean by lazy { onLose.any || loseGives != null || needs().any { it.check == Check.LOST } || counts().any { it.tally == Tally.LIFE_LOST } }
        /** It takes life from us at all; and again and again, by choice or not, so life gained is worth having. */
        val takesLife: Boolean by lazy { payLife + flashbackLife + topLife + enterLife + fetchLife + pain + deathLife + lifeCards > 0 || phyrexian.isNotEmpty() || lifePips.isNotEmpty() || effects().any { it.loses || it.digLife || it.payLife + it.payLifeFirst > 0 || it.swapLife } }
        val spendsLife: Boolean by lazy {
            lifePips.isNotEmpty() || lifeCards + topLife > 0 || looksAtLoss || (taps + activated + landTaps + listOfNotNull(freeSac)).any { it.payLife > 0 } || effects().any { it.digLife } ||
                (onUpkeep.all() + onEndStep.all()).sumOf { it.loseLife } >= 2 || onUpkeep.loseValue
        }
        /** A land without its adventure, once that has been cast. */
        var alone: WinCard? = null
        var craft: Craft? = null
        /** Its power is the total power of the cards it was crafted with. */
        var craftPower = false
        /** A Siege's defense counters. */
        var defense = 0
        val hasHalves get() = other != null || after != null || disturb != null || prepared != null || craft != null || defense > 0
        val hasWays get() = down != null || evoke != null || warp != null || foretell != null || plot != null || impending != null || prototype != null || bestow != null ||
            mutate != null || suspend != null || levelCost != null || again != null || encore != null

        // Since 1.143.
        /** The other side of a card that can turn over, and for that side the front it belongs to. */
        var back: WinCard? = null
        var front: WinCard? = null
        /** Turns over by itself when night (the front) or day (the back) comes; day begins with it. */
        var daybound = false
        var nightbound = false
        var startsDay = false
        /** "When this creature transforms into …", and "whenever day becomes night or night becomes day". */
        val turnDoes = Ability()
        val onDayNight = Ability()
        /** The counters a condition of its own asks for ("three or more bore counters"). */
        var markName: String? = null
        /** The counters with a name it enters with, and roughly what this side is worth on the battlefield. */
        var marksStart = 0
        var side = 0
        /** What entering with this side up adds to that. */
        var sideEnter = 0
        /** It can turn over by what it does itself. */
        val turns get() = daybound || turning
        var turning = false
        // Since 1.142.
        /** What it grows with ("gets +1/+0 for each …", "power is equal to the number of …"), and what gear gives for each. */
        val grows = ArrayList<Grow>()
        var gearGrow: Grow? = null
        var manaCount: ManaCount? = null
        var ritualCount: Count? = null
        /** +1/+1 counters it enters with. */
        var entersCount: Count? = null
        val onLandfall = Ability()
        /** Its modes as spells of their own, to choose from when it's cast; all of them ([w] itself) when [modeNeed] holds. */
        var modeCards: List<WinCard> = emptyList()
        var modeNeed: Need? = null
        /** What it can enter as a copy of (null: a creature). */
        var copyOf: Who? = null
        val spellCopies = ArrayList<SpellCopy>()
        /** "Copy target instant or sorcery spell"; "When you cast this spell, copy it" (for each of [selfCopyCount]). */
        var copiesSpell = false
        var selfCopy = false
        var selfCopyNeed: Need? = null
        var selfCopyCount: Count? = null
        /** "Whenever you activate an ability, you may pay {2}. If you do, copy it". */
        var copyAbilityPay: ManaOddsCalc.Cost? = null
        var ninjutsu: ManaOddsCalc.Cost? = null
        /** Creature tokens are made as these instead; an extra token with artifact tokens. */
        var tokenInto: TokenKind? = null
        var tokenExtra: TokenKind? = null
        /** Free: with this; all spells from the hand; one each turn up to a mana value ([freeGrows]: one more each turn). */
        var freeWith: Need? = null
        var freeHand = false
        var freeEach = 0
        var freeGrows = false
        /** Permanents make this many times the mana; one more for each land of a kind. */
        var manaTimes = 1
        /** Only for mana that's colourless or of the chosen colour (since 1.152). */
        var manaExtraOnly = ""
        var manaExtra: Pair<String, Set<Char>>? = null
        /** "Enters with X +1/+1 counters on it" (Walking Ballista), X the mana left; how many {X} it costs. */
        var xCounters = 0
        /** Lines read as an amount that counts, not to be read again. */
        val countedLines = HashSet<String>()
        var lossTimes = 1
        /** Does something since 1.142 that makes it worth casting. */
        val use142 get() = grows.isNotEmpty() || manaCount != null || entersCount != null || onLandfall.any || spellCopies.isNotEmpty() || copyAbilityPay != null ||
            tokenInto != null || tokenExtra != null || freeHand || freeEach > 0 || manaTimes > 1 || manaExtra != null || lossTimes > 1 || use152
        var deathCopy = false
        /** "Whenever another Zombie you control dies, … create" (Wilhelt): the kind that has to die, and the token. */
        var deathToken: Pair<String?, TokenKind>? = null
        var deathTokenDecayed = false
        /** A land's "{3}, {T}: Create …" (Mirrex, Castle Ardenvale): paid with its own mana and the cost. */
        val landTaps = ArrayList<Ability>()
        /** Wilderness Reclamation: the lands untap at the end step, for what can be done then. */
        var untapLandsEnd = false
        // Since 1.140.
        /** What happens behind a condition at the upkeep, at the beginning of combat and at the end step (only [Ability.parts]). */
        val onUpkeep = Ability()
        val onCombat = Ability()
        val onEndStep = Ability()
        /** Tokens: twice (three times) as many, for creature tokens only; "plus that many Squirrels" (Chatterfang). */
        var tokenTimes = 1
        var tokenTimesCreature = false
        var tokenPlus: TokenKind? = null
        /** Counters on any permanent are doubled, so a planeswalker enters with twice its loyalty (Doubling Season). */
        var loyaltyTimes = false
        var damageMod: DamageMod? = null
        /** It deals damage rather than making a player lose life, so damage doublers count. */
        var burn = false
        /** Life: lifelink (its own, its gear's, for a kind of our creatures), triggers, "twice that much", "plus 1". */
        var lifelink = false
        var gearLifelink = false
        var lifelinkFor: String? = null
        val gains = ArrayList<GainTrigger>()
        var lifeTimes = false
        var lifePlus = 0
        /** "Whenever you gain life": what it does; that much life lost by one opponent (1) or each (2); that many counters. */
        val onGain = Ability()
        var gainLoss = 0
        var gainCounters = false
        /** "Whenever an opponent loses life, you gain that much life" (Exquisite Blood). */
        var lossGain = false
        var infect = false
        var gearInfect = false
        /** Creatures you control gain infect this turn (Triumph of the Hordes). */
        var teamInfect = false
        /** It can't attack during extra turns (Medomai). */
        var noExtraAttack = false
        val enterDoes = ArrayList<EnterDoes>()
        // Since 1.148: combat.
        var defender = false
        var vigilance = false
        var islandwalk = false
        var triple = false
        var exalted = 0
        val gives = ArrayList<Give>()
        /** It never attacks here; only when this holds; only with so many others (or one with more power); not alone; not the turn after it did. */
        var noAttack = false
        var attackNeed: Need? = null
        var attackMates = 0
        var attackStronger = false
        var notAlone = false
        var restsAfter = false
        /** It attacks each player once a turn. */
        var newPlayers = false
        val onMany = ArrayList<Many>()
        /** What exerting it as it attacks does. */
        var exertDoes: Ability? = null
        /** The toughness its Equipment or Aura gives, and what its lords give creatures in toughness. */
        var gearToughness = 0
        val toughLords = ArrayList<Lord>()
        /** Vigilance it gives does something in this deck. */
        var vigilUse = false
        /** Its turn-by-turn effects are all at the beginning of combat. */
        var combatLines = false
        var otherLines = false
        val staysHome: Boolean get() = defender || noAttack || attackNeed != null || attackMates > 0 || attackStronger || notAlone || restsAfter || newPlayers
        // Since 1.141.
        val reactions = ArrayList<Reaction>()
        val twice = ArrayList<Twice>()
        /** "As an additional cost to cast this spell, sacrifice a creature"; [castSacOr]: or discard a card, or pay life. */
        var castSac: Who? = null
        var castSacCount = 1
        var castSacOr = false
        /** What [freeSac] sacrifices, when it isn't a creature. */
        var freeSacWho: Who? = null
        /** "Whenever a creature you control attacks, it gets +1/+0 for each other attacker that shares a type with it". */
        var sharedAttack = false
        val cheaper = ArrayList<Cheaper>()
        /** Landfall: doubles its own +1/+1 counters; copies itself with this many lands (Scute Swarm). */
        var landfallDouble = false
        var landfallCopyAt = 0
        /** Whether it does something with life gained, so gaining life matters in the deck. */
        val lifePayoff get() = onGain.any || gainLoss > 0 || gainCounters ||
            (effects().map { it.need } + lords.map { it.need } + cheaper.map { it.need } + winLife + fellLife).any { n -> n != null && (n.check == Check.GAINED || n.check == Check.LIFE && n.n > LIFE) } ||
            // Since 1.146.
            winLife != null || !minusLife && counts().any { it.tally == Tally.LIFE || it.tally == Tally.LIFE_GAINED }
        /** The kicker cost, when paying it does something here; [kickOnly]: without it the card does nothing here. */
        var kick: ManaOddsCalc.Cost? = null
        var kickOnly = false
        /** The kicker is what pumps (Vines of Vastwood). */
        var kickPump = false
        val minusPayoff get() = minusTokens != null || minusToken != null || minusDrain > 0 || minusEveryToken != null || minusDraw || counterBurn
        /** Mirkwood Bats, Marionette Master and Apprentice: sacrificing artifacts or tokens drains (since 1.61). */
        val sacrificePayoff get() = artifactDrain || dieDrain > 0 || tokenDrain > 0 ||
            reactions.any { r -> r.on == On.SACRIFICE && r.who.kinds.any { k -> k.all { it in sparePieces } } }

        val land get() = mana.kind == ManaOddsCalc.Kind.LAND
        val gearBonus get() = bonus > 0 || gearGrow != null || forEach != null || base != null || grantsDouble || grantsHaste || gearToxic > 0 || gearInfect || gearLifelink || gives.any { it.gear && it.word != Word.VIGILANCE && it.word != Word.STAYS }
        val pumpSpell get() = !permanent && (pump > 0 || pumpX || pumpDouble || teamDouble)
        val dealsDamage get() = drainOnce + drainTurn + oneOnce + oneTurn > 0 || sacrifice != null || xEach || artifactDrain || devotion != null || dieDrain + tokenDrain + tokenBatchDrain > 0 ||
            deathDrains.any { it.amount > 0 } || minusDrain > 0 || counterBurn

        /** It does one of the things the win turn reads since 1.54, so it's worth casting. */
        val newUse by lazy { scaled.isNotEmpty() || kindTriggers.any { it.drainEach + it.drainOne + it.tokens + it.draw + it.counters + it.treasures > 0 || it.land || it.perOne != null || it.perEach != null } ||
                powerPer != null || fetchKind != null || gateRamp + gateToHand > 0 || landToHand || gatePing || animates != null ||
                untapsLands > 0 || abilityHaste || untapsOwn || untapsOther || copiesAbilities || artifactDrain || liquimetal ||
                landLeavesToken + landSacToken > 0 || sacCounters || copiesFirst || use142 || downLess > 0 || dreadToHand
        }

        /** It does one of the things the win turn reads since 1.55. */
        val use55 by lazy { onEnter.any || eachTurn.any || onAttack.any || onYouAttack.any || onKindAttack.any || onHit.any || taps.any { it.any } ||
                activated.any { it.any } || (planeswalker && loyalties.isNotEmpty()) || lords.isNotEmpty() || pumps.isNotEmpty() ||
                attackOverrun > 0 || overrunPerCreature || hasteFor != null || myriadFor != null || background > 0 || reducers.isNotEmpty() ||
                treasuresOnce + treasuresTurn + treasuresLandfall > 0 || treasureDouble || treasureExtra || landfallTokens > 0 ||
                landfallCounters != null || landfallTargetCounters > 0 || landfallMana > 0 ||
                landfallCharge > 0 || landfallSneak || stationCreature != null || stationLands != null || manland != null ||
                attachEntering || equipZero || equipLess > 0 || firstEquipFree || sneakCost != null ||
                xTokens > 0 || leaveToken != null || leaveDraw || onLeaveYard.any || castFromGraveyard != null || crucible || monument || discardToken > 0 ||
                entersAsCopy || copyReanimated || onSecondDraw.any || onOppSecondDraw.any || oppDrawDrain > 0 || oppDrawTreasure ||
                eachDrawStep > 0 || eachUpkeepDraws || eachUpkeep.any || onSecondSpell.any || onCast.isNotEmpty() || onCreatureEnter.any ||
                onAnyHit.any || onClueSac.any || postCombat.any || animateClues > 0 || mechanized || artifactWin > 0 || manufactor ||
                extraFood || extraMutagen || investigateExtra || manaPer != null || improvise || foodMana || tapTwoDraw || drawnAnthem ||
                combatCountersDrawn || drawDouble || endDrawIfToken || counterPlus > 0 || counterTimes || counterDamage || counterDraw ||
                drawCounter || doubleCountered || attackersDouble || entersWithCounters > 0 || counteredHitDraw || madeOnce.isNotEmpty() ||
                madeTurn.isNotEmpty() || madeLandfall.isNotEmpty() || truce || animateArtifacts > 0 || riseAndShine > 0 || endsMore > 0 ||
                cascade > 0 || cascadeFirst || discover > 0 || discoverPower > 0 || capstone > 0 || newCounters > 0 || paradigm ||
                deathDrains.isNotEmpty() || freeSac != null || minusPayoff || minusDeathSpread || minusDeathDraw || sunbird || approach ||
                melee || meleeOthers || battleCry || shardsOnce > 0 || shardCopy || panharmonicon ||
                onUpkeep.any || onCombat.any || onEndStep.any || onLose.any || loseGives != null || lifePips.isNotEmpty() || lifeCards + topLife > 0 ||
                tokenTimes > 1 || tokenPlus != null || damageMod != null || lifePayoff || lossGain || enterDoes.isNotEmpty() || gearInfect || landfallDouble ||
                gains.isNotEmpty() || lifelinkFor != null || gearLifelink || lifeTimes || lifePlus > 0 ||
                reactions.isNotEmpty() || twice.isNotEmpty() || sharedAttack ||
                exalted > 0 || onMany.isNotEmpty() || exertDoes != null || gives.any { it.word != Word.VIGILANCE && it.word != Word.STAYS }
        }

        /** Every ability it has (to freeze them once it's read). */
        fun abilities(): List<Ability> = listOf(onEnter, eachTurn, onAttack, onYouAttack, onKindAttack, onHit, onSecondDraw, onOppSecondDraw,
            eachUpkeep, onSecondSpell, onCreatureEnter, onAnyHit, onClueSac, postCombat, onDeath, onLandfall) + taps + activated + loyalties.map { it.second } + onCast.map { it.second } +
            listOfNotNull(freeSac) + landTaps + listOf(onUpkeep, onCombat, onEndStep, onGain) + enterDoes.map { it.does } + reactions.map { it.does } + turnDoes + onDayNight +
            onMarks + landEnter + onLeaveYard + onMilled.mapNotNull { it.does } + onDraw + elsewhere.map { it.does } + onDiscard.map { it.does } + classDoes.map { it.second } + onMutate + onPlot + onTick + onLastTick + onUnlock + onLose + onMany.map { it.does } + listOfNotNull(exertDoes) + events.map { it.second }

        /** [abilities] with the effects behind conditions (since 1.140). */
        fun effects(): List<Ability> = abilities().flatMap { it.all() }

        /** Fills or uses the graveyard (for the "How?"). */
        val graveyardUse
            get() = onEnter.graveyard || eachTurn.graveyard || (onUpkeep.all() + onEndStep.all() + onCombat.all()).any { it.graveyard } || onAttack.graveyard || onYouAttack.graveyard || taps.any { it.graveyard } ||
                activated.any { it.graveyard } || loyalties.any { it.second.graveyard } || leaveToken != null || leaveDraw || onLeaveYard.any ||
                castFromGraveyard != null || selfFromGraveyard != null || flashbackCost != null || crucible || monument || discardToken > 0
        val copyUse
            get() = onEnter.copying || taps.any { it.copying } || loyalties.any { it.second.copying } || entersAsCopy || copyReanimated || sneakCost != null
    }

    internal fun classify(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>): WinCard {
        // Spree (since 1.70): read as one spell with the modes worth their extra cost, and those costs added.
        spree(c, own, lands, comboKeys)?.let { return classify(it, own, lands, comboKeys) }
        // Since 1.144: a card with other ways to play it is read without them, and once for each thing it can be.
        ways(c, own, lands, comboKeys)?.let { return it }
        // Since 1.145: "enters and whenever you fully unlock a Room" are two triggers.
        if (c.oracleText?.contains(" and whenever you fully unlock a Room, ") == true) c.oracleText.split('\n').joinToString("\n") { it.replace(fullyUnlock, "$1, $3\nWhenever you fully unlock a Room, $3") }
            .takeIf { it != c.oracleText }?.let { return classify(c.copy(oracleText = it), own, lands, comboKeys) }
        // Since 1.145: a card that can be cast from either side.
        halves(c, own, lands, comboKeys)?.let { return it }
        // Since 1.143: a card that turns over is read a side at a time.
        sides(c)?.let { return turned(it, own, lands, comboKeys) }
        val mana = mana152(c, own, ManaOddsCalc.classify(c, own, lands))
        val w = WinCard(c.name, mana, ManaOddsCalc.cost(c.manaCost).let { if (mana.kind == ManaOddsCalc.Kind.ROCK && mana.cost.manaValue > it.manaValue) mana.cost else it }, c.cmc.toInt())
        w.combo = w.key in comboKeys
        w.oneColour = own.size == 1
        val type = (c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types).substringBefore(" // ")
        w.types = cardTypes.filter { it in type.substringBefore(" — ").split(' ') }.toSet()
        w.subtypes = type.substringAfter(" — ", "").split(' ').filter { it.isNotBlank() }.toSet()
        w.legendary = "Legendary" in type
        val front = c.oracleText.orEmpty().split(CardInfo.FACE_BREAK).first()
        val lower = front.lowercase()
        w.untapsLands = when {
            "lands you control enter untapped" in lower || "whenever a permanent you control enters tapped, untap it" in lower ||
                "whenever a land you control enters tapped" in lower -> 1
            "gates you control enter untapped" in lower -> 2
            else -> 0
        }
        if (w.land) {
            // A spell // land card is read by its land face (since 1.62; before, by the spell's text).
            val landText = if (spellFace(c)) c.landFaces.firstOrNull()?.second.orEmpty() else front
            val landLower = landText.lowercase()
            // A land's own abilities can still make tokens to sacrifice (Treasure Vault aside).
            landText.split('\n').forEach { readArtifacts(w, it.trim()) }
            Regex("when (?:this land|[^,.]+) enters, you gain (\\d+) life").find(landLower)?.let { w.onEnter.gainLife = it.groupValues[1].toInt(); w.onEnter.freeze() }
            w.mazeEnd = "gates with different names, you win the game" in landLower
            w.leavesToken = leavesTokenText.find(landLower)?.groupValues?.get(1)?.toInt() ?: 0
            w.gatePump = Regex("target creature gets \\+x/\\+x[^.]*where x is the number of gates you control").containsMatchIn(landLower)
            // Since 1.62: fetch lands, Gaea's Cradle and Cabal Coffers, and the spell face of a spell // land card.
            w.fetchLand = Regex("sacrifice[^:]*: search your library for [^.]*?card[^.]*?put (?:it|them) onto the battlefield").containsMatchIn(landLower)
            for (line in landLower.split('\n')) landManaPer.find(line.trim())?.let { m ->
                w.manaPer = m.groupValues[3] to m.groupValues[2].uppercase()[0]
                w.manaPerCost = ManaOddsCalc.cost(m.groupValues[1]).manaValue
            }
            // Crypt of Agadeem (since 1.69): "for each black creature card in your graveyard".
            for (line in landLower.split('\n')) landManaGraveyard.find(line.trim())?.let { m ->
                w.manaPer = "$GRAVEYARD_KIND${COLOUR_LETTERS.getValue(m.groupValues[3].lowercase())}" to m.groupValues[2].uppercase()[0]
                w.manaPerCost = ManaOddsCalc.cost(m.groupValues[1]).manaValue
            }
            if ("Saga" in w.subtypes) w.chapters = readChapters(w, landText)
            // A creature land (Mutavault; since 1.124), and a Planet's Station thresholds.
            for (line in landText.split('\n')) manlandText.find(line.trim())?.let { m ->
                w.manland = ManaOddsCalc.cost(m.groupValues[1]) to m.groupValues[2].toInt()
            }
            readStation(w, landText)
            Regex("^hideaway (\\d+)", setOf(I, RegexOption.MULTILINE)).find(landText)?.let { w.hideaway = it.groupValues[1].toInt() }
            readHand149(w, landText.replace(reminder, ""))
            // A land's token ability (Mirrex, Castle Ardenvale; since 1.70).
            for (line in landLower.split('\n')) if (w.manaPer == null && w.manaCount == null) w.manaCount = manaCountOf(line.replace(reminder, "").trim(), own)
            for (line in landText.split('\n')) if (line.trim().startsWith("When") || " upkeep, " in line || " — When" in line) readLandTriggers(w, line)
            for (line in landText.split('\n')) if (landTapText.find(line.trim()) == null) readLandAbility(w, line.replace(reminder, "").trim())
            for (line in landText.split('\n')) landTapText.find(line.trim())?.let { m ->
                val a = Ability()
                readAbility(a, "Create " + m.groupValues[2], w, full = true)
                if (a.tokens == 0) a.tokens = 1
                if (a.token == null) a.token = tokenKind(line)
                a.cost = ManaOddsCalc.cost(m.groupValues[1])
                if (readCounted(a, "Create " + m.groupValues[2], w)) a.tokens = 0
                w.landTaps += a
            }
            if (spellFace(c)) {
                val type0 = (c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types).substringBefore(" // ")
                val spell = c.copy(
                    typeLine = type0, types = c.types.substringBefore(" // "), manaCost = c.manaCost?.substringBefore(" // "),
                    producedMana = "", oracleText = front,
                )
                w.spellSide = classify(spell, own, lands, comboKeys)
                // On the battlefield it's the land.
                val landType = c.landFaces.first().first
                w.types = cardTypes.filter { it in landType.substringBefore(" — ").split(' ') }.toSet()
                w.subtypes = landType.substringAfter(" — ", "").split(' ').filter { it.isNotBlank() }.toSet()
            }
            if (w.manaPer != null) w.manaCount = null
            readMana146(w, landLower)
            readLand152(w, landText.replace(reminder, ""), own)
            w.effects().forEach { it.freeze() }
            return w
        }
        w.permanent = "Instant" !in type && "Sorcery" !in type
        w.creature = "Creature" in type
        w.planeswalker = "Planeswalker" in type
        w.enchantment = "Enchantment" in type
        w.artifactOrEnchantment = w.permanent && !w.creature && ("Artifact" in type || "Enchantment" in type)
        w.equipment = "Equipment" in type
        w.power = c.powerToughness?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0
        w.toughness = c.powerToughness?.substringAfter('/', "")?.trim()?.toIntOrNull() ?: maxOf(1, w.power)
        if (w.planeswalker) w.loyalty = c.loyalty?.toIntOrNull() ?: (w.manaValue - 1).coerceAtLeast(1)
        // "Choose one" and "choose two": only the best modes (since 1.62; before, all of them added up).
        var text = chooseModes(c, own, lands, comboKeys, chooseSide(c, own, lands, comboKeys, front), w)
        text = namedCounters(w, text)
        text = readTurnLines(w, text)
        readMarks(w, text)
        if ("{X}" in c.manaCost.orEmpty()) text = readX(w, text)
        text = readText152(w, text, own)
        text = readLines149(w, text)
        text = readWhole142(w, text)
        // A Station card's "3+ | …" lines only count from that many charge counters on, so they're read apart and taken
        // out of the text the rest of the card is read from (since 1.124).
        readStation(w, text)?.let { kept -> text = kept.joinToString("\n") }
        readClass(w, c, text, own, lands, comboKeys)
        // Animate Dead's "enchant creature card in a graveyard" brings a creature back: no gear (since 1.64).
        // Effects behind a condition or a kicker are read apart and taken out of the text too (since 1.140).
        text = readConditions(w, text)
        w.aura = "Aura" in type && "enchant creature" in text.lowercase() && "enchant creature card in a graveyard" !in text.lowercase()
        w.text = text.lowercase()
        w.startsOut = startsOutText.containsMatchIn(w.text)
        // The modes under a trigger ("At the beginning of your first main phase, choose one or more — • …") are read with
        // the trigger; a Class's later levels aren't counted (they cost more). Since 1.55. A "choose one" reads only its
        // first mode that does something (since 1.124); the ability word ("Landfall — ") stays part of the trigger.
        var prefix = ""
        var oneMode = false
        var modesRead = 0
        val saga = "Saga" in w.subtypes
        var choice: Ability? = null
        for (raw in text.split('\n')) {
            val line = raw.trim()
            choice?.let { a ->
                if (line.startsWith("•")) {
                    val m = Ability()
                    val mode = line.removePrefix("•").trim().replace(Regex("^[^—:{]{1,40} — "), "")
                    if (!unsure(mode)) { readAbility(m, mode, w, full = true); readAmount(m, mode, w, null) }
                    if (m.anyNow()) a.choices += m
                } else choice = null
            }
            if (choice != null) continue
            if ("Class" in w.subtypes && Regex("^(?:\\{[^}]+\\})+: level \\d", I).containsMatchIn(line)) break
            if (line.startsWith("•") && prefix.isNotEmpty()) {
                if (oneMode && modesRead > 0) continue
                val before = readScore(w)
                readLine(w, prefix + line.removePrefix("•").trim().replace(Regex("^[^—:{]{1,40} — "), ""))
                if (readScore(w) > before) modesRead++
                continue
            }
            // A Saga's chapters are read apart (since 1.69).
            if (saga && chapterLine.containsMatchIn(line)) continue
            // Since 1.142 a trigger's or an ability's "choose one": the best mode when it happens.
            choice = choiceSlot(w, line)
            if (choice != null) { prefix = ""; continue }
            val header = triggerModes.find(line)
            prefix = header?.groupValues?.get(1) ?: ""
            oneMode = header?.groupValues?.get(2)?.equals("one", true) == true
            modesRead = 0
            // An instant's or sorcery's modes are read without their bullet (since 1.69: Akroma's Will, Jeska's Will).
            readLine(w, if (w.permanent) line else line.removePrefix("•").trim())
        }
        read69(w, text)
        readText140(w, text)
        if (w.equipment || w.aura) readGear(w, text)
        w.deathPayoff = deathPayoff.containsMatchIn(text)
        w.enterPayoff = enterPayoff.containsMatchIn(text) || w.enterTriggers.any { !it.land }
        w.counterPayoff = counterPayoff.containsMatchIn(text)
        w.tapPiece = text.split('\n').any { line -> line.trim().startsWith("{T}") && "Add {" !in line.substringBefore('.') }
        tutorText.find(text)?.let { m ->
            val what = m.groupValues[1].lowercase()
            val once = !w.permanent || Regex("when [^.]*enters[^.]*search your library", RegexOption.IGNORE_CASE).containsMatchIn(text)
            val landish = listOf("land", "basic", "plains", "island", "swamp", "mountain", "forest").any { it in what }
            if (once && !landish && w.mana.kind != ManaOddsCalc.Kind.RAMP) {
                w.tutor = tutorTypes.filter { it in what }.map { it.replaceFirstChar(Char::uppercase) }.toSet()
                w.tutorToTop = "on top of your library" in text.lowercase() && "into your hand" !in text.lowercase()
            }
        }
        readSacrifice(w, c.manaCost.orEmpty())
        if (w.creature && Regex("enters with (?:x|twice x) \\+1/\\+1 counters on it\\.?$", setOf(I, RegexOption.MULTILINE)).containsMatchIn(text.replace(reminder, "").trim())) w.xCounters = Regex("\\{X\\}").findAll(c.manaCost.orEmpty()).count()
        w.landfallSneak = landfallSneakText.containsMatchIn(w.text)
        w.leavesToken = leavesTokenText.find(w.text)?.groupValues?.get(1)?.toInt() ?: 0
        if ("gate card" in w.text && "search your library" in w.text) {
            when {
                "onto the battlefield tapped and the other into your hand" in w.text -> { w.gateRamp = 1; w.gateToHand = 1 }
                "onto the battlefield" in w.text -> w.gateRamp = Regex("search your library for up to (\\w+)").find(w.text)?.let { number(it.groupValues[1]) } ?: 1
                "into your hand" in w.text -> w.gateToHand = 1
            }
        }
        if (Regex("search your library for a land card[^.]*into your hand").containsMatchIn(w.text)) w.landToHand = true
        if ("tap an untapped gate you control:" in w.text && "damage to each opponent" in w.text) w.gatePing = true
        putKind.find(text)?.let { m ->
            val kind = m.groupValues[1].lowercase()
            if (kind !in setOf("land", "basic", "creature", "artifact", "enchantment", "gate") && w.mana.kind != ManaOddsCalc.Kind.RAMP && w.effects().none { it.search?.to == To.FIELD }) {
                w.fetchKind = kind
                w.fetchTurn = "at the beginning of your" in m.value.lowercase() || Regex("at the beginning of your [^.]*search your library").containsMatchIn(w.text)
            }
        }
        read55(w, text)
        read62(w, text, own)
        // Soul Immolation's blight is its cost, paid in the game (since 1.69).
        if (w.blightX) w.onEnter.minusOwn = 0
        settleInstead(w)
        readText146(w, text, c.manaCost.orEmpty())
        readText148(w, text)
        w.effects().forEach { it.freeze() }
        if (w.kick != null && !w.kickPump && w.effects().none { it.need?.check == Check.KICKED && it.any }) w.kick = null
        if (w.kick != null && !w.permanent && !w.kickPump && w.mana.kind != ManaOddsCalc.Kind.RAMP) {
            val plain = classify(c.copy(oracleText = text), own, lands, comboKeys)
            w.kickOnly = !useful(plain, spellTriggers = false, creatureTriggers = false, fodder = false)
        }
        if (w.manaPer != null) w.manaCount = null
        w.reactions.removeAll { !it.does.anyNow() && it.does.all().none { a -> a.untap > 0 } }
        // Since 1.142: the modes to choose from; a ritual's or a pump's keep what they're cast for.
        w.modeCards = w.modeCards.filter { m -> modeScore(m) > 0 && m.pumpSpell == w.pumpSpell && m.ritual.isNotEmpty() == w.ritual.isNotEmpty() && !m.xBurn && !m.xLast }
        if (w.modeNeed == null && w.modeCards.size < 2 || w.xBurn || w.xLast) w.modeCards = emptyList()
        return w
    }

    private operator fun ManaOddsCalc.Cost.plus(other: ManaOddsCalc.Cost) = ManaOddsCalc.Cost(generic + other.generic, pips + other.pips)

    // Conditions (since 1.140).
    private const val COUNT = "(\\d+|an?|one|two|three|four|five|six|seven|eight|nine|ten)"
    private val marksText = Regex("^(there are|it has|this [a-z]+ has|that creature has) (no|$COUNT or more) named (\\+1/\\+1|[a-z]+) counters on (?:it|this [a-z]+)$")
    private val ORDINALS = listOf("second", "third", "fourth", "fifth")
    private val timesText = Regex("^this is the (second|third|fourth|fifth) time this ability has resolved this turn$")
    private val controlText = Regex("^you control (no|another|$COUNT or more|an?) (other )?((?:[a-z]+ ){0,2}[a-z]+)$")
    private val powerText = Regex("^you control (?:an?|$COUNT or more) creatures? with power (\\d+) or greater$")
    private val attackedText = Regex("^you attacked(?: with (?:a creature|$COUNT or more creatures))? this turn$")
    private val drawnText = Regex("^you've drawn (?:(more than one)|$COUNT or more) cards? this turn$")
    private val castText = Regex("^you've cast (?:(another)|$COUNT or more) spells? this turn$")
    private val gainedText = Regex("^you(?:'ve)? gained (?:$COUNT or more )?life this turn$")
    private val lifeText = Regex("^you have (?:$COUNT or more life|at least (\\d+) life more than your starting life total)$")
    private val diedText = Regex("^(?:an? |$COUNT or more )?(?:nontoken )?creatures? died (?:under your control )?this turn$")
    private val graveyardTypes = Regex("^there are $COUNT or more card types among cards in your graveyard$")
    private val graveyardCards = Regex("^(?:there are |you have )?$COUNT or more (?:([a-z]+) )?cards (?:are )?in your graveyard$")
    private val handText = Regex("^you have (?:(no)|$COUNT or (more|fewer)) cards in hand$")
    /** Words in "if you control …" the battlefield here doesn't know about, so the condition isn't read. */
    private val unknownKinds = setOf(
        "with", "that", "the", "tapped", "untapped", "attacking", "blocking", "snow", "basic", "nonbasic", "nonland", "noncreature", "modified",
        "multicolored", "monocolored", "colorless", "white", "blue", "black", "red", "green", "outlaw", "face", "enchanted", "equipped",
        "greater", "different", "named", "and", "or", "as",
    )
    private val ifFirst = Regex("^(?:then )?(?:if|as long as) ([^,]+), (.+)$", I)
    private val ifLast = Regex("^(?:then )?(.+?) (?:only )?if ([^,.]+)\\.?$", I)
    private val gateHead = Regex(
        "^(at the beginning of (?:your upkeep|your draw step|your (?:precombat|first) main phase|combat on your turn|each combat|(?:your|each|the) end step)" +
            "|when (?:you cast this spell|.{1,60}? enters(?: the battlefield)?)), (.+)$", I,
    )
    private val staticFirst = Regex("^as long as ([^,]+), (.+)$", I)
    private val staticLast = Regex("^(.+?) as long as ([^,.]+)\\.?$", I)
    private val kickerLine = Regex("^kicker ((?:\\{[^}x]+\\})+)\\.?$", I)
    private val followUp = Regex("^(?:they|it|those|that|you may choose new)\\b", I)
    private val anyAbilityWord = Regex("^[^—:{•\"]{1,40} — ")
    private val onlyIf = Regex("activate only (?:as a sorcery and only )?if ([^.]+)", I)

    // Since 1.141: triggers on creatures dying, being sacrificed, attacking and hitting, and on spells.
    private val whoRejects = unknownKinds - setOf("nonland", "noncreature", "white", "blue", "black", "red", "green", "colorless", "modified", "equipped") +
        setOf("opponent", "opponents", "player", "controls", "control", "your", "of", "to", "on", "each", "all", "chosen", "saddled", "this")
    private val spellRejects = setOf("your", "first", "second", "third", "kicked", "modified", "face", "that", "enchanted", "outlaw", "next", "the", "with", "this")
    private const val LEAD = "(another|an?|one or more(?: other)?)"
    private const val ITSELF = "(?:(this creature) or )?"
    private val dieText = Regex("^whenever $ITSELF$LEAD (.+?) (?:dies|die|leaves? the battlefield|(?:is|are) put into (?:a|your) graveyard from the battlefield), (.+)$", I)
    private val sacrificeText = Regex("^whenever (?:you|a player) sacrifices? $LEAD (.+?), (.+)$", I)
    private val attackText = Regex("^whenever $ITSELF$LEAD (.+?) attacks?(?: (?:a player|an opponent|one of your opponents|a player or planeswalker))?, (.+)$", I)
    private val hitText = Regex("^whenever $ITSELF$LEAD (.+?) deals? combat damage to (?:a player|an opponent|one of your opponents|one or more (?:players|of your opponents)|a player or planeswalker), (.+)$", I)
    private val upText = Regex("^whenever (?:(this [a-z]+) or )?$LEAD (.+?) is turned face up, (.+)$", I)
    private val castDoesText = Regex(
        "^whenever (?:you cast|a player casts)(?: or cop(?:y|ies))? an? (.*?)spell( of the chosen type)?(?: with (mana value|power) (\\d+) or greater)?, (.+)$", I,
    )
    private val grantedText = Regex("^(?:equipped|enchanted) creature (?:[^\"]*? )?ha(?:s|ve) (?:[^\"]*? )?\"whenever this creature (attacks|deals combat damage to a player), ([^\"]+)\"\\.?$", I)
    private val castSacText = Regex("^as an additional cost to cast this spell, sacrifice (another|an?|two|three) ([a-z /-]+?)(?:(,? or|,) (?:discard|pay)[^.]*)?\\.?$", I)
    private val sacFirstText = Regex(
        "^(when this creature enters?|whenever this creature attacks|at the beginning of (?:your upkeep|your end step|combat on your turn|your (?:precombat |first )?main phase)), " +
            "(you may )?sacrifice (another|an?) ([a-z /-]+?)\\. (?:(?:if|when) you do, )?(.+)$", I,
    )
    private val exploitText = Regex("^when this creature exploits a creature, (.+)$", I)
    private val twiceEvent = Regex("^if (?:an? |another |you )(.+?) (dying|entering|attacking|casting)(?: the battlefield)?(?: or copying)?(?: an? (.+?) spell)?(?: under your control)? causes a triggered ability of (?:a|another) permanent you control to trigger, (?:that ability|it) triggers an additional time", I)
    private val twiceCast = Regex("^if you casting (?:or copying )?an? (?:.+? )?spell causes a triggered ability of (?:a|another) permanent you control to trigger, (?:that ability|it) triggers an additional time", I)
    private val twiceOwn = Regex("^if a triggered ability of (another |an? )(.+?) triggers(?: while ([^,]+))?, (?:that ability|it) triggers an additional time", I)
    private val costSacrifice = Regex("sacrifice (another|an?|two|three|four|five(?! hundred))( other)? ([a-z /-]+?)(?= *(?:,|$))", I)

    /** A mana value below the one of what set it off, for [Back]. */
    private const val LESS = -5
    private val KEYS = setOf("flying", "deathtouch", "trample", "lifelink", "menace")
    /** The permanents some words are about, or null when the battlefield here can't tell. Since 1.141. */
    internal fun whoOf(words: String, other: Boolean = false, self: Boolean = false): Who? {
        var t = " " + words.trim().lowercase().replace(Regex(" (?:you control|you own|under your control)\\b"), "")
        var min = 0
        var max = -1
        var countered = false
        var minValue = 0
        var maxValue = -1
        var key: String? = null
        Regex(" with (.+)$").find(t)?.let { m ->
            val what = m.groupValues[1]
            val p = Regex("^power (\\d+) or (greater|less)$").find(what)
            Regex("^mana value (\\d+) or (greater|less)$").find(what)?.let { v ->
                if (v.groupValues[2] == "greater") minValue = v.groupValues[1].toInt() else maxValue = v.groupValues[1].toInt()
            }
            when {
                minValue > 0 || maxValue >= 0 -> Unit
                p != null -> if (p.groupValues[2] == "greater") min = p.groupValues[1].toInt() else max = p.groupValues[1].toInt()
                Regex("^(?:a|one or more) (?:\\+1/\\+1 )?counters? on (?:it|them)$").matches(what) -> countered = true
                // Since 1.153.
                what in KEYS -> key = what
                what == "toughness greater than its power" -> key = "tough"
                else -> return null
            }
            t = t.substring(0, m.range.first)
        }
        val chosen = " of the chosen type" in t
        t = t.replace(" of the chosen type", "").trim()
        val kinds = t.split(Regex(",? (?:and/or|or) (?:another |an? )?|, (?:another |an? )?")).map { part ->
            part.trim().split(' ').filter { it.isNotEmpty() && it != "other" }.map(::singular) + listOfNotNull(CHOSEN.takeIf { chosen }) + listOfNotNull(key)
        }
        if (kinds.any { k -> k.isEmpty() || k.size > 3 || k.any { it in whoRejects || it != CHOSEN && !Regex("[a-z'-]+").matches(it) } }) return null
        return Who(kinds, other, self, min, max, countered, minValue = minValue, maxValue = maxValue)
    }

    /** The card's own name in its text as "this creature", also a legend's first name. Since 1.141. */
    private fun ownName(w: WinCard, line: String): String {
        var t = line
        val first = w.name.substringBefore(' ').takeIf { w.legendary && it.length > 2 && it.lowercase() != "the" }
        for (n in listOfNotNull(w.name.substringBefore(" // "), w.name.substringBefore(" // ").substringBefore(','), first).distinct()) {
            t = t.replace(Regex("(?<![\\w'])${Regex.escape(n)}(?![\\w-])"), "this creature")
        }
        return t
    }

    /** Whether an effect depends on something the game can't check ("if that creature was …", "unless …"). Since 1.141. */
    private fun unsure(text: String): Boolean = " unless " in text.lowercase() || text.split(Regex("(?<=\\.) ")).any { said ->
        val low = " " + said.lowercase().replace(Regex("^(?:if|when) you do\\b"), "")
        " if " in low && gated(said) == null
    }

    /** What a trigger does, or null when it does nothing here or depends on something unknown. Since 1.141. */
    private fun reaction(w: WinCard, text: String, on: On): Ability? {
        if (unsure(text)) return null
        val low = text.lowercase()
        val a = Ability()
        Regex("^(you may )?sacrifice (another|an?) ([a-z /-]+?)\\. (?:if|when) you do, ", I).find(text)?.let { m ->
            a.sacFirst = whoOf(m.groupValues[3], m.groupValues[2] == "another") ?: return null
            a.sacMay = m.groupValues[1].isNotEmpty()
        }
        readAbility(a, text, w, full = true)
        readAmount(a, text, w, on)
        if (Regex("\\b(?:if|when) you do\\b").containsMatchIn(low) && a.pay == null && a.sacFirst == null && a.lootDiscard == 0 && !Regex("you may pay \\w+ life").containsMatchIn(low)) return null
        Regex("put (a|two|three) \\+1/\\+1 counters? on (?:it|that creature|that permanent)\\b").find(low)?.let { a.itCounters = number(it.groupValues[1]); a.selfCounters = 0 }
        Regex("\\b(?:it|that creature) gets \\+(\\d+)/").find(low)?.let { a.itPump = it.groupValues[1].toInt(); a.selfPump = 0 }
        if (on == On.CAST) {
            Regex("^(?:you may )?add ((?:\\{[wubrgc]\\})+)").find(low)?.let { m -> a.addMana = manaOf(m.groupValues[1]) }
            if (low.startsWith("add one mana of any color")) a.addMana = listOf(setOf('W', 'U', 'B', 'R', 'G') to 1)
        }
        if (a.amount?.gives == Gives.PUMP && Regex("\\b(?:it|that creature) (?:gains [^.]*? and )?gets \\+").containsMatchIn(low)) {
            a.amountIt = true
            a.itPump = 0
        }
        return a.takeIf { it.anyNow() || it.selfPump > 0 || it.untap > 0 }
    }

    private fun manaOf(symbols: String) = Regex("\\{([wubrgc])\\}", I).findAll(symbols).map { it.groupValues[1].uppercase()[0] }.groupingBy { it }.eachCount()
        .map { (colour, n) -> setOf(colour) to n }

    /** An effect as big as something else: a power, a mana value, the damage dealt ([on]: what set it off). Since 1.141. */
    private fun readAmount(a: Ability, text: String, w: WinCard, on: On?) {
        val low = ownName(w, text).lowercase()
        if (a.wheel > 0 || readCounted(a, text, w)) return
        if (a.sacrificeForMv || a.sacFirst == null && Regex("\\bsacrifice\\b").containsMatchIn(low)) return
        if (unsure(text) || Regex("\\bhalf\\b|\\bminus\\b|\\btwice\\b|for each|d20").containsMatchIn(low)) return
        val its = Regex("(?:where x is|equal to) (?:its|that creature's|that permanent's) (power|toughness|mana value)").find(low)?.groupValues?.get(1)
        val of = when {
            "sacrificed creature's power" in low || its == "power" && (on != null || a.sacFirst != null) -> Of.POWER
            "sacrificed creature's toughness" in low || its == "toughness" && (on != null || a.sacFirst != null) -> Of.TOUGHNESS
            Regex("sacrificed (?:creature|permanent|artifact|enchantment)'s mana value|mana value of the sacrificed").containsMatchIn(low) ||
                its == "mana value" && (on != null || a.sacFirst != null) -> Of.VALUE
            on == On.CAST && "that spell's mana value" in low -> Of.SPELL
            Regex("the number of \\+1/\\+1 counters on (?:it|this creature)").containsMatchIn(low) -> Of.OWN_COUNTERS
            its == "power" || Regex("(?:where x is|equal to) this creature's power").containsMatchIn(low) -> Of.OWN_POWER
            on == On.HIT && Regex("that (?:many|much)").containsMatchIn(low) -> Of.DAMAGE
            else -> return
        }
        val many = "(?:x|that many|a number of)"
        fun has(pattern: String) = Regex(pattern).containsMatchIn(low)
        val gives = when {
            has("you get that many additional upkeep steps") -> Gives.UPKEEPS
            has("(?:that much|x) damage to each other opponent") -> Gives.OTHERS
            has("each opponent loses (?:x life|that much life|life equal)|(?:x|that much) damage to each opponent|damage to each opponent equal|damage equal to [^.]*? to each opponent") -> Gives.EACH
            has("(?:target (?:player|opponent)|that player) loses (?:x life|that much life|life equal)|(?:x|that much) damage to (?:any|target (?:player|opponent))|damage to (?:any|target (?:player|opponent))[^.]* equal|damage equal to [^.]*? to (?:any (?:other )?target|target (?:player|opponent))") -> Gives.ONE
            has("draws? (?:x|that many) cards|draws? cards equal to") -> Gives.DRAW
            has("create $many (?:tapped )?treasure") -> Gives.TREASURES
            has("create an? (?:tapped )?(?:[a-z]+ )?x/x") -> Gives.SIZE
            has("create $many (?:tapped )?\\d+/\\d+") -> Gives.TOKENS
            has("put $many \\+1/\\+1 counters on each") -> Gives.COUNTERS_ALL
            has("put $many \\+1/\\+1 counters on (?:it\\b|this creature|equipped creature|enchanted creature)") -> Gives.COUNTERS
            has("put $many \\+1/\\+1 counters (?:equal to [^.]*? )?on (?:up to one )?(?:other )?target creature") -> Gives.COUNTERS_BEST
            else -> return
        }
        if (gives == Gives.COUNTERS) a.selfCounters = 0
        a.amount = Amount(of, gives, if (gives == Gives.SIZE || gives == Gives.TOKENS) tokenKind(low.replace("x/x", "0/0").substringAfter("create ")) else null)
    }

    /** The trigger and cost lines read since 1.141, before anything else of the line is. */
    private fun readFirst141(w: WinCard, line: String): Boolean {
        val own = ownName(w, line)
        castSacText.find(own)?.let { m ->
            // "Or pay 4 life" is what's paid (counted since 1.146).
            if ("life" in m.groupValues[3].lowercase() || Regex("\\bpay \\d+ life").containsMatchIn(own)) { w.payLife = lifePaid(own); return true }
            w.castSac = whoOf(m.groupValues[2], m.groupValues[1] == "another")
            w.castSacCount = number(m.groupValues[1]).coerceAtLeast(1)
            w.castSacOr = m.groupValues[3].isNotEmpty()
            return true
        }
        // Shadow's and Braids's have their own readers.
        if ("another nonland permanent" in own || "each opponent may sacrifice" in own) return false
        sacFirstText.find(own)?.let { m ->
            val who = whoOf(m.groupValues[4], m.groupValues[3] == "another") ?: return false
            val rest = m.groupValues[5]
            if (unsure(rest)) return false
            val a = Ability()
            a.sacFirst = who
            a.sacMay = m.groupValues[2].isNotEmpty()
            readAbility(a, rest, w, full = true)
            readAmount(a, rest, w, null)
            if (!a.anyNow()) return false
            val head = m.groupValues[1].lowercase()
            when {
                "creature enter" in head -> w.onEnter
                "attacks" in head -> w.onAttack
                "end step" in head -> w.onEndStep
                "combat" in head -> w.onCombat
                else -> w.onUpkeep
            }.parts += a
            return true
        }
        exploitText.find(own)?.let { m ->
            val a = reaction(w, m.groupValues[1], On.SACRIFICE) ?: return false
            a.sacFirst = Who(listOf(listOf("creature")))
            a.sacMay = true
            w.onEnter.parts += a
            return true
        }
        return false
    }

    /** Triggers on a kind of creature or spell, and what makes triggers happen twice. True when the line was read. Since 1.141. */
    private fun read141(w: WinCard, line: String): Boolean {
        val own = ownName(w, line)
        val low = own.lowercase()
        if (low.startsWith("if ")) {
            if ("artifact or creature entering causes" in low) return false
            if (twiceCast.containsMatchIn(low)) { w.twice += Twice(On.CAST, null); return true }
            twiceEvent.find(low)?.let { m ->
                val on = when (m.groupValues[2]) { "dying" -> On.DIE; "entering" -> On.ENTER; "attacking" -> On.ATTACK; else -> return false }
                w.twice += Twice(on, whoOf(m.groupValues[1]) ?: return false)
                return true
            }
            twiceOwn.find(low)?.let { m ->
                val need = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { needOf(it) ?: return false }
                w.twice += Twice(On.OWN, whoOf(m.groupValues[2], m.groupValues[1].startsWith("another")) ?: return false, need)
                return true
            }
        }
        if (Regex("^as long as this creature is equipped, if a triggered ability of this creature or an equipment attached to it triggers, that ability triggers an additional time").containsMatchIn(low)) {
            w.twice += Twice(On.OWN, null, attached = true)
            return true
        }
        grantedText.find(own)?.let { m ->
            val a = if (m.groupValues[1].lowercase() == "attacks") w.onAttack else w.onHit
            if (a.anyNow()) return false
            val rest = m.groupValues[2].trim()
            if (unsure(rest)) return false
            readAbility(a, rest, w, full = true)
            readAmount(a, rest, w, if (a === w.onHit) On.HIT else null)
            if (a === w.onAttack) w.onAttackEquipped = true
            return a.anyNow()
        }
        Regex("^when you cast this spell, (.+)$", I).find(own)?.let { m ->
            if (unsure(m.groupValues[1])) return false
            val a = part(w, Gated(Need(Check.CAST), m.groupValues[1], false))
            if (!a.anyNow()) return false
            w.onEnter.parts += a
            return true
        }
        Regex("^sacrifice this (?:creature|artifact|enchantment): (.+)$", I).find(own)?.let { m ->
            val a = Ability()
            readAbility(a, m.groupValues[1], w, full = true)
            readAmount(a, m.groupValues[1], w, null)
            if (a.landRamp + a.draw + a.drainEach + a.drainOne == 0 && a.amount == null) return false
            a.sacrificeSelf = true
            w.activated += a
            return true
        }
        if (w.freeSac == null) Regex("^sacrifice (another|an?) ([a-z /-]+?): (.+)$", I).find(own)?.let { m ->
            val who = whoOf(m.groupValues[2], m.groupValues[1] == "another") ?: return false
            val a = Ability()
            readOutlet(a, m.groupValues[3], w)
            if (!a.anyNow()) return false
            w.freeSac = a
            w.freeSacWho = who
            return true
        }
        if (Regex("^whenever a creature you control attacks, it gets \\+1/\\+0 until end of turn for each other attacking creature that shares a creature type").containsMatchIn(low)) {
            w.sharedAttack = true
            return true
        }
        fun react(on: On, lead: String, words: String, self: Boolean, rest: String): Boolean {
            if (" if " in " $words ") return false
            val who = whoOf(words, "other" in lead.lowercase(), self) ?: return false
            w.reactions += Reaction(on, who, lead.lowercase().startsWith("one or more") && (on == On.ATTACK || on == On.HIT), reaction(w, rest, on) ?: return false)
            return true
        }
        dieText.find(own)?.let { m -> return react(On.DIE, m.groupValues[2], m.groupValues[3], m.groupValues[1].isNotEmpty(), m.groupValues[4]) }
        sacrificeText.find(own)?.let { m -> return react(On.SACRIFICE, m.groupValues[1], m.groupValues[2], false, m.groupValues[3]) }
        hitText.find(own)?.let { m -> return react(On.HIT, m.groupValues[2], m.groupValues[3], m.groupValues[1].isNotEmpty(), m.groupValues[4]) }
        attackText.find(own)?.let { m -> return react(On.ATTACK, m.groupValues[2], m.groupValues[3], m.groupValues[1].isNotEmpty(), m.groupValues[4]) }
        // Since 1.145.
        unlockReaction.find(own)?.let { m -> return react(On.UNLOCK, "", "enchantment", false, m.groupValues[1]) }
        // Since 1.144; what turns up here is a creature.
        upText.find(own)?.let { m -> return react(On.UP, m.groupValues[2], m.groupValues[3], m.groupValues[1].isNotEmpty(), m.groupValues[4].replace(Regex("^if it's a creature, ", I), "")) }
        castDoesText.find(own)?.let { m ->
            val rest = m.groupValues[5]
            // Damage for each spell is [CastTrigger]'s.
            if (castTrigger.containsMatchIn(own) && (eachOpponent.containsMatchIn(rest) || oneOpponent.containsMatchIn(rest) || manaValueDamage.containsMatchIn(rest))) return false
            val words = m.groupValues[1].trim().lowercase()
            val kinds = if (words.isEmpty() || words == "instant or sorcery") listOfNotNull(words.ifEmpty { null }) else words.split(Regex(",? (?:and/or|or) |, ")).map { k ->
                val all = k.split(' ').filter { it.isNotEmpty() }
                if (all.isEmpty() || all.size > 2 || all.any { it in spellRejects || !Regex("[a-z-]+").matches(it) }) return false
                all.joinToString("&")
            }
            val limit = when {
                m.groupValues[2].isNotEmpty() -> CHOSEN
                m.groupValues[3].isNotEmpty() -> (if (m.groupValues[3].lowercase() == "power") "power:" else "mv:") + m.groupValues[4]
                else -> null
            }
            if (limit != null && words == "instant or sorcery") return false
            val a = reaction(w, rest, On.CAST) ?: return false
            w.onCast += (if (limit == null) kinds.joinToString("|").ifEmpty { null } else kinds.ifEmpty { listOf("") }.joinToString("|") { if (it.isEmpty()) limit else "$it&$limit" }) to a
            return true
        }
        return false
    }

    // Since 1.142: amounts that count, the best of several modes, searches, copies, pumps for the turn, free spells.
    private const val STOP = "(?=[.,;\"]|$)"
    private val abilityUntil = Regex("^((?:\\{[^}]+\\})+: )until end of turn, ([^.]+? gets? \\+\\d+/\\+\\d+)[^.]*\\.?$", I)
    private val gearCountText = Regex("(?:equipped|enchanted) creature gets \\+(\\d+)/\\+\\d+ for each ([^.]+?)(?= and has|[.]|$)")
    private val countNumber = Regex("(?:where x is|equal to) (?:(\\d+|one) plus )?(twice )?the number of (.+?)$STOP")
    private val countGreatest = Regex("(?:where x is|equal to) (the greatest (?:power|mana value) among .+?|the greatest toughness among creatures you control|the total (?:power|toughness) of (?:attacking )?creatures(?: you control)?|the total amount of noncombat damage dealt to your opponents this turn|that much|the total mana value of [a-z ]+? you control|the mana value of a commander you own|your devotion to .+?)$STOP")
    private val countEach = Regex("\\bfor each (.+?)$STOP")
    private val countTail = Regex(
        " (?:until end of turn|instead|and (?:gains?|has|have|gets?|you|draws?|its|puts?|creates?|that|target|each|it|is|are|loses?|deals?)|to (?:any|each|target|that|its))\\b.*$",
    )

    /** What some words count ("other creature you control", "card in your hand"), or null when the game can't tell. */
    internal fun tallyOf(words: String): Count? {
        val t = words.trim().lowercase().replace(countTail, "").removePrefix("the ").trim()
        fun has(pattern: String) = Regex("^(?:$pattern)$").matches(t)
        if (has("cards? in your hand")) return Count(Tally.HAND)
        if (has("card types? among cards in your graveyard")) return Count(Tally.GRAVEYARD_TYPES)
        Regex("^(.*?) ?cards? in your graveyard$").find(t)?.let { m ->
            val kind = m.groupValues[1].replace("instant and sorcery", "instant or sorcery").replace(Regex(" (?:and/or|or|and) "), "|").replace("instant|sorcery", "instant or sorcery").replace(' ', '&')
                .replace("instant&or&sorcery", "instant or sorcery")
            return if (Regex("[a-z|& ]*").matches(kind)) Count(Tally.GRAVEYARD, kind = kind) else null
        }
        if (has("colors? of mana spent to cast (?:it|this spell|this creature)|colors? among permanents you control")) return Count(Tally.COLOURS)
        if (has("opponents?(?: you have)?")) return Count(Tally.OPPONENTS)
        if (has("(?:opponents?|players?) (?:you attacked this turn|you're attacking|being attacked)")) return Count(Tally.ATTACKED)
        if (has("(?:other )?attacking creatures?(?: you control)?|(?:other )?creatures? (?:you control )?attacking(?! you).*")) return Count(Tally.ATTACKERS, other = t.startsWith("other"))
        if (has("(?:other )?(?:instant and sorcery )?spells? (?:you've )?cast (?:before it )?this turn")) return Count(Tally.SPELLS, other = t.startsWith("other") || "before it" in t)
        if (has("cards? you've drawn this turn")) return Count(Tally.DRAWN)
        if (has("(?:nontoken )?creatures? that died (?:under your control )?this turn")) return Count(Tally.DIED)
        if (has("differently named lands? you control")) return Count(Tally.LAND_NAMES)
        if (has("basic land types? among lands you control")) return Count(Tally.DOMAIN)
        if (has("(?:its|this creature's) power")) return Count(Tally.OWN_POWER)
        if (t.startsWith("greatest power among") && has("greatest power among (?:other )?(?:[a-z]+ )*creatures(?: you control)?")) return Count(Tally.GREATEST)
        if (has("greatest mana value among (?:your )?commanders.*")) return Count(Tally.COMMANDER_VALUE)
        if (has("mana value of a commander you own.*")) return Count(Tally.COMMANDER_VALUE)
        if (has("greatest toughness among creatures you control")) return Count(Tally.TOUGHEST)
        if (has("total power of creatures you control")) return Count(Tally.TOTAL_POWER)
        if (has("total power of attacking creatures(?: you control)?")) return Count(Tally.ATTACK_POWER)
        if (has("total amount of noncombat damage dealt to your opponents this turn")) return Count(Tally.THEIR_LOSS)
        if (has("that much")) return Count(Tally.THAT)
        if (has("experience counters? you have")) return Count(Tally.EXPERIENCE)
        if (has("total toughness of creatures you control")) return Count(Tally.TOTAL_TOUGHNESS)
        Regex("^(?:the )?greatest mana value among (?:other )?([a-z ]+?) you control$").find(t)?.let { m -> return whoOf(m.groupValues[1])?.let { Count(Tally.GREATEST_VALUE, it) } }
        Regex("^total mana value of ([a-z ]+?) you control$").find(t)?.let { m -> return whoOf(m.groupValues[1])?.let { Count(Tally.TOTAL_VALUE, it) } }
        Regex("^your devotion to (white|blue|black|red|green|that color)$").find(t)?.let { return Count(Tally.DEVOTION, kind = it.groupValues[1]) }
        Regex("^(auras?|equipment|auras? and equipment|equipment and auras?|auras? you control|equipment you control) attached to (?:it|this creature|enchanted creature|equipped creature)$").find(t)?.let {
            return Count(Tally.GEAR, other = t.endsWith(" it"), kind = if ("aura" !in it.groupValues[1]) "equipment" else if ("equipment" !in it.groupValues[1]) "aura" else "")
        }
        if (has("[a-z]+ counters? on this (?:artifact|enchantment|creature)") && "poison" !in t && "loyalty" !in t) return Count(Tally.MARKS)
        if (has("\\+1/\\+1 counters? on (?:it|this creature)")) return Count(Tally.COUNTERS)
        lifeTally(t)?.let { return it }
        // Since 1.149.
        if (has("(?:1 life |(?:total )?amount of life )?(?:your opponents|opponents) (?:have )?lost this turn|1 life your opponents have lost this turn")) return Count(Tally.THEIR_LOSS)
        if (has("(?:of your )?opponents? (?:who|that) lost life this turn")) return Count(Tally.LOSERS)
        if (has("(?:of your )?opponents? (?:who|that) (?:was|were) dealt combat damage this turn")) return Count(Tally.HIT)
        if (has("times? this creature has mutated")) return Count(Tally.MUTATED)
        if (has("other creature (?:on the battlefield|you control) that shares (?:at least one|a) creature type with it")) return Count(Tally.SHARED)
        if (" you control" !in t && " on the battlefield" !in t && " of the chosen type" !in t) return null
        val other = t.startsWith("other ")
        val who = whoOf(t.removePrefix("other ").replace(" on the battlefield", "").replace(Regex(",? and (?:other )?"), " or "), other) ?: return null
        return Count(Tally.PERMANENTS, who)
    }

    /** What a sentence counts, and whether it's "for each". */
    private fun countIn(low: String): Pair<Count, Boolean>? {
        if (Regex("\\bhalf\\b|\\bminus\\b|\\bbeyond\\b|\\bd20\\b|for each time").containsMatchIn(low)) return null
        countNumber.find(low)?.let { m ->
            val c = tallyOf(m.groupValues[3]) ?: return null
            return c.copy(times = if (m.groupValues[2].isEmpty()) 1 else 2, plus = number(m.groupValues[1])) to false
        }
        countGreatest.find(low)?.let { m -> return tallyOf(m.groupValues[1])?.let { it to false } }
        countLife.find(low)?.let { m -> return lifeTally(m.groupValues[1])?.let { it to false } }
        return countEach.find(low)?.let { m -> tallyOf(m.groupValues[1])?.let { it to true } }
    }

    private const val MANY = "(an?|one|two|three|four|five|x|\\d+|that many|a number of)"
    private val countGives = listOf(
        Gives.LANDS to "search your library for (?:up to )?(x) basic land cards?",
        Gives.EACH to "each opponent loses $MANY life|\\b$MANY damage to each opponent|each opponent loses life equal|damage to each opponent equal|damage equal to [^.]*? to each opponent",
        Gives.ONE to "(?:target (?:player|opponent)|that player) loses $MANY life|\\b$MANY damage to (?:any|target (?:player|opponent))|(?:target (?:player|opponent)|that player) loses life equal|" +
            "damage to (?:any|target (?:player|opponent))[^.]* equal|damage equal to [^.]*? to (?:any|target (?:player|opponent))",
        Gives.DRAW to "\\bdraws? $MANY cards?|\\bdraws? cards equal",
        Gives.TREASURES to "create $MANY (?:tapped )?treasure",
        Gives.SIZE to "create an? (?:[a-z]+ ){0,3}?(x)/x",
        Gives.TOKENS to "create $MANY (?:tapped )?(?:[a-z-]+ ){0,3}?\\d+/\\d+",
        Gives.COUNTERS_ALL to "put $MANY \\+1/\\+1 counters? on each (?:other )?creature you control",
        Gives.COUNTERS to "put $MANY \\+1/\\+1 counters? on (?:it\\b|this creature|equipped creature|enchanted creature)",
        Gives.COUNTERS_BEST to "put $MANY \\+1/\\+1 counters? (?:equal to [^.]*? )?on (?:up to one )?(?:other |another )?target creature",
        Gives.PUMP_ALL to "creatures you control (?:gain [^.]*? and )?get \\+(x|\\d+)/",
        Gives.PUMP_BEST to "target (?:attacking )?creature(?: you control)? (?:gains [^.]*? and )?gets \\+(x|\\d+)/",
        Gives.PUMP to "(?:this creature|that creature|\\bit) (?:gains [^.]*? and )?gets \\+(x|\\d+)/",
        Gives.LIFE to "you gain $MANY life|gain life equal",
    ).map { (g, p) -> g to Regex(p) }

    /** An amount that counts something: read into [Ability.amount], in place of what the other readers took for it. */
    private fun readCounted(a: Ability, text: String, w: WinCard): Boolean {
        // One kind of permanent is the older readers'.
        if (a.wheel > 0 || a.amount != null || a.drainPer != null || a.tokensPer != null || a.gainPer != null || unsure(text)) return false
        for (said in ownName(w, text).lowercase().replace(reminder, "").split(Regex("(?<=\\.) "))) {
            // What a token's own text counts isn't this effect's.
            val low = said.replace(Regex("\"[^\"]*\""), "")
            val (count, each) = countIn(low) ?: continue
            val (gives, times) = countGives.firstNotNullOfOrNull { (g, r) ->
                val m = r.find(low) ?: return@firstNotNullOfOrNull null
                val n = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
                if (each) number(n).takeIf { it > 0 }?.let { g to it } else if (n in setOf("", "x", "that many", "a number of")) g to 1 else null
            } ?: continue
            if (count.tally == Tally.DEVOTION && gives == Gives.EACH && w.permanent) return false
            when (gives) {
                Gives.EACH -> { a.drainEach = 0; a.drainPer = null }
                Gives.ONE -> { a.drainOne = 0; a.drainPer = null }
                Gives.DRAW -> { a.draw = 0; a.drawPerCounters = false; a.drawGreatest = false }
                Gives.TREASURES -> a.treasures = 0
                Gives.SIZE, Gives.TOKENS -> { a.tokens = 0; a.tokensPer = null }
                Gives.COUNTERS -> { a.selfCounters = 0; if (a.countersPerGraveyardCreature > 0) return false }
                Gives.COUNTERS_ALL -> a.countersAll = 0
                Gives.COUNTERS_BEST -> a.countersTarget = 0
                Gives.PUMP -> a.selfPump = 0
                Gives.PUMP_ALL -> { a.teamPump = 0; a.pumpGreatest = false }
                Gives.PUMP_BEST -> a.bestPump = 0
                Gives.LIFE -> { a.gainLife = 0; a.gainPer = null }
                Gives.LANDS -> a.landRamp = 0
                else -> Unit
            }
            val token = if (gives == Gives.SIZE || gives == Gives.TOKENS) tokenKind(low.replace("x/x", "0/0").substringAfter("create ")) else null
            a.amount = Amount(Of.COUNT, gives, token, count, times)
            return true
        }
        return false
    }

    /** A spell, an "enters" or a beginning-of-… line with an amount that counts, when the readers for one kind of permanent didn't take it. */
    private fun readCountedLine(w: WinCard, line: String, recurring: Boolean, once: Boolean): Boolean {
        val low = line.lowercase()
        if (!recurring && !once || countEach.find(low) == null && countNumber.find(low) == null && countGreatest.find(low) == null) return false
        val rest = if (!w.permanent) line else ownName(w, line).substringAfter(", ", "")
        val a = Ability()
        readAbility(a, rest, w, full = true)
        if (a.amount == null && !readCounted(a, rest, w) || a.amount?.of != Of.COUNT) return false
        beginning(w, low).let { to -> if (to.anyNow()) to.parts += a else { readAbility(to, rest, w, full = true); readAmount(to, rest, w, null) } }
        // A spell's text is read as a whole too: what this line says is read here.
        if (!w.permanent) w.countedLines += low
        return true
    }

    private fun beginning(w: WinCard, low: String) = when {
        !low.startsWith("at the beginning") -> w.onEnter
        "upkeep" in low.substringBefore(',') || "draw step" in low.substringBefore(',') || "main phase" in low.substringBefore(',') -> w.onUpkeep
        "combat" in low.substringBefore(',') -> w.onCombat
        else -> w.onEndStep
    }

    private val manaCountText = Regex(
        "^(?:((?:\\{[^}]+\\})+), )?\\{t\\}: (?:choose a color\\. )?add (?:\\{([wubrgc])\\} for each (.+?)|x mana [^.]*?where x is (?:the number of )?(.+?)|an amount of (?:\\{([wubrgc])\\}|mana of that color) equal to (?:the number of )?(.+?))\\.?$",
    )

    /** "{T}: Add {G} for each …", "add X mana of any one color, where X is …"; null when it isn't one or can't be counted. */
    private fun manaCountOf(line: String, own: Set<Char>): ManaCount? {
        // Since 1.152: "{T}: Add {G}{G}{G}{G}. Activate only if …".
        Regex("^(?:[a-z ]+ — )?\\{t\\}: add ((?:\\{[wubrgc]\\}){2,})\\. activate only if ([^.]+)\\.").find(line.lowercase())?.let { m ->
            val pips = Regex("[wubrgc]").findAll(m.groupValues[1]).map { it.value.uppercase()[0] }.toList()
            return ManaCount(Count(Tally.FIXED, times = pips.size), pips.toSet(), 0, needOf(m.groupValues[2]) ?: return null)
        }
        val m = manaCountText.find(line.lowercase()) ?: return null
        val words = listOf(3, 4, 6).map { m.groupValues[it] }.first { it.isNotEmpty() }
        val count = tallyOf(words) ?: tallyOf(words.replace(Regex("^[a-z ,']+?'s power$"), "its power")) ?: return null
        val colour = (m.groupValues[2] + m.groupValues[5]).uppercase()
        return ManaCount(count, if (colour.isEmpty()) own.ifEmpty { setOf('C') } else setOf(colour[0]), ManaOddsCalc.cost(m.groupValues[1]).manaValue)
    }

    /** "+1/+1 for each fellowship counter on it": counters with a name are kept as +1/+1 counters on a permanent that isn't a creature. */
    private fun namedCounters(w: WinCard, text: String): String {
        if (!w.permanent || w.creature || w.planeswalker || "Station" in text) return text
        val name = Regex("get \\+\\d+/\\+\\d+ for each ([a-z]+) counter on ", I).find(text)?.groupValues?.get(1) ?: return text
        return text.replace(Regex("\\b${Regex.escape(name)} counter", I), "+1/+1 counter").replace(Regex("\\bon this (?:artifact|enchantment)\\b", I), "on this creature")
    }

    /** "As this enchantment enters, choose Khans or Dragons": the side that does more. */
    private fun chooseSide(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>, text: String): String {
        val lines = text.split('\n')
        val i = lines.indexOfFirst { Regex("^as this [a-z]+ enters, choose [\\w']+ or [\\w']+\\.$", I).containsMatchIn(it.trim()) }
        if (i < 0) return text
        val sides = lines.filter { it.trim().startsWith("•") }
        if (sides.size < 2) return text
        val rest = lines.filterIndexed { k, l -> k != i && l !in sides }
        return sides.map { s -> (rest + s.trim().removePrefix("•").trim().replace(Regex("^[^—:{]{1,40} — "), "")).joinToString("\n") }
            .maxBy { readScore(classify(c.copy(oracleText = it), own, lands, comboKeys)) }
    }

    private val bothText = Regex("^choose one\\. if (.+?)(?: as you cast this spell)?, you may choose (both|two) instead\\.?$", I)

    /** "Choose one. If you control a commander as you cast this spell, you may choose both instead." */
    private fun chooseBoth(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>, lines: List<String>, w: WinCard): String? {
        val i = lines.indexOfFirst { bothText.containsMatchIn(it.trim()) }
        if (i < 0) return null
        val modes = lines.drop(i + 1).filter { it.trim().startsWith("•") }
        val rest = lines.filterIndexed { k, l -> k != i && l !in modes }
        fun with(kept: List<String>) = (rest + kept).joinToString("\n")
        val each = modes.associateWith { classify(c.copy(oracleText = with(listOf(it))), own, lands, comboKeys) }
        val order = modes.sortedByDescending { modeScore(each.getValue(it)) }
        val need = needOf(bothText.find(lines[i].trim())!!.groupValues[1]) ?: return with(order.take(1))
        w.modeNeed = need
        w.modeCards = order.map { each.getValue(it) }
        val best = order.take(2)
        return with(modes.filter { it in best })
    }

    private val choiceHead = Regex("^(.+?)(?:, |: )(?:you may )?choose (?:up to )?(one|two|any number)( that hasn't been chosen(?: this turn)?)? —$", I)

    /** Where a trigger's or an ability's "choose one —" goes: an [Ability] for its modes, or null when it isn't one. */
    private fun choiceSlot(w: WinCard, line: String): Ability? {
        val m = choiceHead.find(line) ?: return null
        val head = ownName(w, m.groupValues[1]).replace(anyAbilityWord, "")
        val a = Ability()
        a.choose = if (m.groupValues[2] == "any number") 9 else number(m.groupValues[2])
        a.chooseNew = if (m.groupValues[3].isEmpty()) 0 else if ("this turn" in m.groupValues[3]) 1 else 2
        if (line.startsWith("{") || Regex("^sacrifice ", I).containsMatchIn(head)) {
            if (": choose" !in line.lowercase()) return null
            val taps = abilityCost(head, a) ?: return null
            if (taps) w.taps += a else w.activated += a
            return a
        }
        val low = head.lowercase()
        if (low.startsWith("whenever a land you control enters")) { w.onLandfall.parts += a; return if ("tapped" in low) null else a }
        if (low.startsWith("at the beginning") || Regex("^when this [a-z]+ enters$").matches(low)) { beginning(w, "$low,").parts += a; return a }
        // The trigger is read with a line it knows; the modes go where that ended up.
        val s = WinCard(w.name, w.mana, w.cost, w.manaValue)
        s.creature = w.creature
        s.legendary = w.legendary
        readLine(s, "$head, put a +1/+1 counter on each creature you control.")
        fun List<Ability>.found() = any { it.all().any { x -> x.countersAll > 0 } }
        when {
            s.reactions.isNotEmpty() -> s.reactions.first().let { w.reactions += Reaction(it.on, it.who, it.once, a) }
            s.enterDoes.isNotEmpty() -> s.enterDoes.first().let { w.enterDoes += EnterDoes(it.power, it.another, it.nontoken, a) }
            s.onCast.isNotEmpty() -> w.onCast += s.onCast.first().first to a
            listOf(s.onAttack).found() -> { w.onAttack.parts += a; w.onAttackEquipped = s.onAttackEquipped }
            listOf(s.onYouAttack).found() -> { w.onYouAttack.parts += a; w.onYouAttack.perKind = s.onYouAttack.perKind }
            listOf(s.onHit).found() -> w.onHit.parts += a
            listOf(s.onAnyHit).found() -> { w.onAnyHit.parts += a; w.onAnyHit.hitKinds = s.onAnyHit.hitKinds }
            listOf(s.onDeath).found() -> w.onDeath.parts += a
            listOf(s.onCreatureEnter).found() -> { w.onCreatureEnter.parts += a; w.creatureEnterAnother = s.creatureEnterAnother; w.creatureEnterNontoken = s.creatureEnterNontoken }
            else -> return null
        }
        return a
    }

    private val searchText = Regex(
        "search your library for (an?|one|(?:up to )?(?:one|two|three|four|five|x)) ((?:[a-z/-]+,? )*?)cards?(?: with mana value (\\d+) or less)?\\b([^\"]*)$",
    )
    private val searchRejects = setOf("with", "that", "named", "aura's", "same", "different", "double-faced", "face", "snow", "historic", "nonland", "multicolored")

    /** What an effect does that's read since 1.142. */
    private fun readEffect142(a: Ability, text: String, w: WinCard, full: Boolean) {
        val low = ownName(w, text).replace(reminder, "").lowercase().replace(Regex("\"[^\"]*\""), "\"\"")
        if ("search your library" in low && "opponent" !in low.substringBefore("search your library").takeLast(40)) searchText.find(low)?.let { m ->
            val words = m.groupValues[2].trim()
            val rest = m.groupValues[4]
            val n = number(m.groupValues[1].removePrefix("up to ")).coerceAtLeast(1)
            val field = rest.indexOf("onto the battlefield").let { if (it < 0) Int.MAX_VALUE else it }
            val hand = rest.indexOf("into your hand").let { if (it < 0) Int.MAX_VALUE else it }
            // What the opponents have isn't known.
            if ("more lands" in low || Regex("if (?:an|target|that) (?:opponent|player)").containsMatchIn(low) || "opponent's control" in rest) return@let
            val exiled = "exile it face down" in rest && ("put the exiled card into your hand" in rest || "you may play it" in rest)
            if (" with " in rest.substringBefore(',') || " named " in rest.substringBefore(',') || "exile" in rest.substringBefore('.') && !exiled) return@let
            val land = Regex("\\b(?:land|plains|island|swamp|mountain|forest|gate|desert)\\b").containsMatchIn(words)
            if (land) {
                // Ramp spells and Gates have readers of their own.
                if (w.mana.kind == ManaOddsCalc.Kind.RAMP || "gate" in words || a.landRamp > 0 || w.fetchLand) return@let
                if (field < hand) { a.landRamp += if ("and the other into your hand" in rest || "one onto the battlefield" in rest) 1 else n; if (hand < Int.MAX_VALUE && n > 1) a.landsToHand += 1 }
                else if (hand < Int.MAX_VALUE) a.landsToHand += n
                return@let
            }
            val to = if (field < hand) To.FIELD else if (hand < Int.MAX_VALUE || exiled) To.HAND else if ("on top" in rest) To.TOP else return@let
            // "A Shrine card onto the battlefield" has its own reader when it happens on entering or each turn.
            if (to == To.FIELD && !full && w.permanent && ' ' !in words && words !in tutorTypes) return@let
            val kinds = words.split(Regex(",? (?:and/or|or) (?:an? )?|, ")).map { k -> k.trim().split(' ').filter { it.isNotEmpty() } }
            if (kinds.any { k -> k.size > 3 || k.any { it in searchRejects } }) return@let
            // "An instant or sorcery card": one kind of its own.
            val all = if (words == "instant or sorcery") listOf(words) else kinds.map { it.joinToString("&") }.filter { it.isNotEmpty() }
            a.search = Search(all, m.groupValues[3].toIntOrNull() ?: -1, to, if ("opponent chooses" in rest) 1 else n)
        }
        readCopies(a, low, w)
        if (Regex("creatures you control (?:get [^.]*? and )?gain (?:[a-z ]+, )*(?:[a-z ]+,? and )?haste(?:,? and [a-z ]+)? until end of turn").containsMatchIn(low) && "if x is" !in low) a.teamHaste = true
        if (full || w.permanent) {
            Regex("target (?:attacking )?creature(?: you control)? gets \\+(\\d+|x)/\\+\\d+").find(low)?.let { m -> if (m.groupValues[1] == "x") a.bestPumpX = "where x" !in low else a.bestPump += number(m.groupValues[1]) }
            if (Regex("target creature(?: you control)? (?:gets [^.]*? and )?gains (?:[a-z ]+, )*(?:[a-z ]+,? and )?haste").containsMatchIn(low)) a.bestHaste = true
        }
        if (Regex("\\b(?:it|that creature|they|those creatures) (?:gets? [^.]*? and )?gains? (?:[a-z ]+, )*(?:[a-z ]+ and )?haste").containsMatchIn(low) && !a.copyHaste && "gain control" !in low && "control of" !in low) {
            if (a.reanimate == 0 && "target creature" in low) a.bestHaste = true else if (a.reanimate > 0 || w.permanent) a.itHaste = true
        }
        if (a.reanimate > 0 && Regex("(?:sacrifice|exile) (?:it|that creature)[^.]* at the beginning of the (?:next )?end step|at the beginning of the (?:next )?end step, (?:sacrifice|exile) (?:it|that creature)").containsMatchIn(low)) a.copyEnd = true
        Regex("you may cast an? (?:(.+?) )?spell (?:with mana value (\\d+) or less )?from your hand (?:with mana value (\\d+) or less )?without paying its mana cost").find(low)?.let { m ->
            val kind = m.groupValues[1]
            if (kind.isNotEmpty() && !Regex("[a-z]+|instant or sorcery").matches(kind)) return@let
            a.freeCast = (m.groupValues[2] + m.groupValues[3]).toIntOrNull() ?: ALL
            a.freeKind = kind.ifEmpty { null }
        }
        if (Regex("copy target (?:activated or |activated ability, )?triggered ability you control").containsMatchIn(low)) a.copyTrigger = true
    }

    private val copyAny = Regex("create (an?|two|three) (?:tapped )?tokens? that(?:'s| are) (?:a )?cop(?:y|ies) of (.+?)(?=[.,]| except| tapped| and that's|$)")

    /** Token copies of any kind of permanent, with haste and gone at the end of the turn when the text says so. */
    private fun readCopies(a: Ability, low: String, w: WinCard) {
        val m = copyAny.find(low) ?: return
        val after = low.substring(m.range.first)
        val end = Regex("(?:sacrifice|exile) (?:it|them|that token|those tokens|the token)[^.]* at (?:the beginning of the (?:next )?end step|end of combat)|at the beginning of the (?:next )?end step, (?:sacrifice|exile) (?:it|them|that token|those tokens|this token)")
            .containsMatchIn(after) || "\"\"" in after && "haste" in after
        val haste = Regex("\\bhaste\\b").containsMatchIn(after)
        val what = m.groupValues[2].trim()
        fun flags() { a.copyHaste = haste; a.copyEnd = end }
        if (a.copies > 0) return flags()
        if (a.copyArtifactToken || a.copyExiled || a.copySelf || a.copyFromGraveyard || a.copyArtifact || a.reanimateCopy || a.sawInHalf || a.populate > 0) return
        Regex("for each (.+?) you control, create (?:a|x) (?:tapped )?tokens? that(?:'s| are) (?:a )?cop(?:y|ies) of (?:it|that)").find(low)?.let {
            a.copyWho = whoOf(it.groupValues[1], other = false) ?: return
            a.copyAll = true
            return flags()
        }
        if (Regex("^this (?:artifact|equipment|enchantment|vehicle|permanent|creature)$").matches(what)) { a.copySelf = true; a.copyTimes = number(m.groupValues[1]).coerceAtLeast(1); return flags() }
        if (!w.permanent && w.castSac == null && what == "that creature") { a.copyWho = Who(listOf(listOf("creature"))); return flags() }
        if ("opponent" in what || "graveyard" in low || "this creature" in what || "exiled" in what) return
        when (what) {
            "it", "that creature", "that permanent" -> a.copyIt = true
            "equipped creature", "enchanted creature" -> a.copyOn = true
            else -> {
                val words = what.replace(Regex("^(?:up to one )?(?:other |another )?(?:target )?(?:other )?"), "").replace("nonlegendary ", "")
                a.copyWho = whoOf(words, other = "another" in what || "other " in what) ?: return
                a.copyTimes = number(m.groupValues[1]).coerceAtLeast(1)
            }
        }
        flags()
    }

    /** "{2}, {T}: Draw a card" on a land: what isn't mana, a token or a cost it can't pay. */
    private fun readLandAbility(w: WinCard, line: String) {
        val head = say153(ownName(w, line.replace(Regex("^[A-Z][a-z ]+ — (?=\\{)"), "").substringBefore(':', "")) + ":").removeSuffix(":")
        val tail = line.substringAfter(':').replace(Regex("Target player draws (\\w+ cards?), then discards"), "Draw $1, then discard")
        // Since 1.152: "Activate only if …", and "you may play the exiled card … if …".
        val (does, need) = onlyIf(tail) ?: return
        if (!head.startsWith("{") || "{T}" !in head || Regex("\\badd\\b", I).containsMatchIn(does) || unsure(does)) return
        // Basilisk Gate has its own reader.
        if ("gates you control" in line.lowercase()) return
        val a = Ability()
        if (abilityCost(head, a) != true) return
        readAbility(a, does.trim(), w, full = true)
        a.need = a.need ?: need
        // Since 1.152: a land sacrificed for a card, late in the game.
        if (a.sacrificeSelf && a.draw + a.lootDraw + a.toHand == 0 && a.search == null && a.back == null) return
        readAmount(a, does.trim(), w, null)
        if (a.anyNow()) w.landTaps += a
    }

    /** What an ability does and what it needs ("Activate only if you control …"); null when the need can't be read. Since 1.152. */
    private fun onlyIf(text: String): Pair<String, Need?>? {
        val m = Regex(" ?Activate only if ([^.]+)\\.", I).find(text) ?: Regex("(?<=without paying its mana cost) if ([^.]+)", I).find(text) ?: return text to null
        return text.replace(m.value, "") to (needOf(m.groupValues[1]) ?: return null)
    }

    /** Lines about the card's own cost and casting, taken out of the text so no condition reader sees them. */
    private fun readWhole142(w: WinCard, text: String): String = text.split('\n').filterNot { raw ->
        val low = ownName(w, raw.replace(reminder, "").trim()).lowercase()
        Regex("^if (.+?), you may cast this spell without paying its mana cost\\.?$").find(low)?.let { m ->
            w.freeWith = needOf(m.groupValues[1])
            return@filterNot w.freeWith != null
        }
        if (low == "storm") { w.selfCopy = true; w.selfCopyCount = Count(Tally.SPELLS, other = true); return@filterNot true }
        Regex("^when you cast this spell,(?: if (.+?),)? (?:you may )?copy it(?: for each (.+?))?(?:\\.| if ([^.]+)\\.).*$").find(low)?.let { m ->
            val words = (m.groupValues[1] + m.groupValues[3])
            if (words.isNotEmpty()) w.selfCopyNeed = needOf(words) ?: return@filterNot false
            if (m.groupValues[2].isNotEmpty()) w.selfCopyCount = tallyOf(m.groupValues[2]) ?: return@filterNot false
            w.selfCopy = true
            return@filterNot true
        }
        Regex("^(?:commander )?ninjutsu ((?:\\{[^}]+\\})+)").find(low)?.let { w.ninjutsu = ManaOddsCalc.cost(it.groupValues[1].uppercase()); return@filterNot true }
        false
    }.joinToString("\n")

    private val growText = Regex("^this (?:creature|spacecraft|vehicle) gets \\+(\\d+)/\\+\\d+ for each (.+?)(?: and (?:has|gains?) [^.]*)?\\.?$")
    private val growEqual = Regex("^this creature's power (?:and toughness are each|is) (equal to [^.]*?)(?: and its toughness [^.]*)?\\.?$")
    private val teamGrow = Regex("^(other )?(.+?) gets? \\+(\\d+)/\\+\\d+ for each (.+?)\\.?$")
    private val eachLord = Regex("^each (other )?(.+?) you control gets \\+(\\d+)/\\+\\d+(?: and has [^.]*)?\\.?$")
    private val enterCount = Regex(
        "^this [a-z]+ enters with (?:(an?|two|three) \\+1/\\+1 counters? on it (for each .+?)|(?:a number of|x) \\+1/\\+1 counters on it(?:,)? ((?:equal to|where x is) .+?))\\.?$",
    )
    private val cheaperCount = Regex("^this spell costs \\{(\\d+|x)\\} less to cast,? (for each .+?|where x is .+?)\\.?$")
    private val enterReaction = Regex("^whenever ${ITSELF}$LEAD (.+?) enters?(?: the battlefield)?(?: under your control)?, (.+)$", I)
    private val spellCopy = Regex(
        "^whenever you cast (?:an? |your first )(.*?)spell( of the chosen type)?(?: each turn)?(?: with [^,]+)?, (?:you may pay ((?:\\{[^}]+\\})+)\\. if you do, |you may )?copy (?:that spell|it)\\b(.*)$",
    )

    /** The lines read whole since 1.142; true when nothing else is to be read from the line. */
    private fun read142(w: WinCard, line: String): Boolean {
        val own = ownName(w, line)
        val low = own.lowercase()
        if (!w.permanent) {
            if (Regex("^copy target (?:instant or sorcery |instant |sorcery )?spell(?: you control)?[.,]").containsMatchIn(low)) { w.copiesSpell = true; return true }
        } else {
            if (Regex("^when this creature enters, (?:you may )?copy target instant or sorcery spell").containsMatchIn(low)) { w.copiesSpell = true; return true }
            // The kinds the older reader counts stay with it.
            val simple = countOf.find(low) != null
            growText.find(low)?.let { m -> if (!(simple && m.groupValues[1] == "1")) tallyOf(m.groupValues[2])?.let { w.grows += Grow(it, m.groupValues[1].toInt()); return true } }
            Regex("^this creature gets \\+x/\\+(?:0|x), (where x is [^.]+)\\.?$").find(low)?.let { m -> countIn(m.groupValues[1])?.takeIf { it.first.tally in lifeTallies }?.let { w.grows += Grow(it.first, 1); return true } }
            growEqual.find(low)?.let { m -> countIn(m.groupValues[1])?.let { w.grows += Grow(it.first, 1); return true } }
            if (!low.startsWith("when") && !low.startsWith("this ") && "until end of turn" !in low && ':' !in low && "equipped creature" !in low && "enchanted creature" !in low && '"' !in low) {
                teamGrow.find(low)?.let { m ->
                    val shared = m.groupValues[2] == "each creature"
                    val per = tallyOf(m.groupValues[4]) ?: return@let
                    val who = if (shared) Who(listOf(listOf("creature"))) else whoOf(m.groupValues[2].removePrefix("each "), m.groupValues[1].isNotEmpty()) ?: return@let
                    w.lords += Lord(null, m.groupValues[3].toInt(), m.groupValues[1].isNotEmpty(), per = per, who = who)
                    w.anthem += m.groupValues[3].toInt()
                    return true
                }
                eachLord.find(low)?.let { m ->
                    val who = whoOf(m.groupValues[2], m.groupValues[1].isNotEmpty()) ?: return@let
                    w.lords += Lord(null, m.groupValues[3].toInt(), m.groupValues[1].isNotEmpty(), who = who)
                    w.anthem += m.groupValues[3].toInt()
                    return true
                }
            }
            enterCount.find(low)?.let { m ->
                val count = countIn((m.groupValues[2] + m.groupValues[3])) ?: return@let
                w.entersCount = count.first.let { if (count.second) it.copy(times = number(m.groupValues[1])) else it }
                return true
            }
            if (w.manaCount == null && countOf.find(low.substringBefore(" creature card")) == null) manaCountOf(low, setOf('W', 'U', 'B', 'R', 'G'))?.let { w.manaCount = it }
            if (low.startsWith("all creatures have haste")) { w.hasteFor = "creature"; return true }
            if (low.startsWith("you may cast spells from your hand without paying their mana costs")) { w.freeHand = true; return true }
            if (Regex("^once (?:each turn|during each of your turns), you may (?:cast a spell from your hand (?:or the top of your library )?without paying|pay \\{0\\} rather than pay the mana cost for a spell)").containsMatchIn(low)) {
                w.freeEach = ALL
                w.freeGrows = "number of time counters" in low
                return true
            }
            if (low.startsWith("if you tap a permanent for mana, it produces ")) { w.manaTimes = if ("three times" in low) 3 else 2; return true }
            Regex("^whenever you tap an? ([a-z]+) for mana, add (?:an additional \\{([wubrgc])\\}|(?:an additional )?one mana of any type that land produced)").find(low)?.let { m ->
                if (m.groupValues[1] == "creature") return@let
                w.manaExtra = m.groupValues[1] to (if (m.groupValues[2].isEmpty()) emptySet() else setOf(m.groupValues[2].uppercase()[0]))
                return true
            }
            if (Regex("^if an opponent would lose life(?: during your turn)?, (?:they lose|that player loses) twice that much life instead").containsMatchIn(low)) { w.lossTimes = 2; return true }
            Regex("^if one or more creature tokens would be created under your control, that many (.+?) are created instead").find(low)?.let { m ->
                w.tokenInto = tokenKind(m.groupValues[1]) ?: return@let
                return true
            }
            Regex("^if one or more artifact tokens would be created under your control, those tokens plus an additional (.+?) (?:are|is) created instead").find(low)?.let { m ->
                w.tokenExtra = tokenKind(own.substring(m.range.first + low.substring(m.range.first).indexOf(m.groupValues[1]))) ?: return@let
                return true
            }
            if (Regex("^whenever you activate an ability(?: that isn't a mana ability|, if it isn't a mana ability)?, you may pay \\{2\\}\\. if you do, copy that ability").containsMatchIn(low)) { w.copyAbilityPay = ManaOddsCalc.Cost(2, emptyList()); return true }
            spellCopy.find(low)?.let { m ->
                val words = m.groupValues[1].trim()
                if (words.isNotEmpty() && words != "instant or sorcery" && !Regex("[a-z]+").matches(words)) return@let
                val once = "your first" in low.substringBefore(", ") || "only once each turn" in m.groupValues[4]
                if ("your first instant or sorcery" in low) return@let
                w.spellCopies += SpellCopy(if (m.groupValues[2].isNotEmpty()) CHOSEN else words, m.groupValues[3].takeIf { it.isNotEmpty() }?.let { ManaOddsCalc.cost(it.uppercase()) }, "cast before it this turn" in m.groupValues[4], once)
                return true
            }
            // "Whenever another creature you control enters, it gets +2/+0 and gains haste", "…, create a token that's a copy of it".
            if (Regex("\\bhaste\\b|cop(?:y|ies) of (?:it|that)|for each|the number of|the greatest|search your library|^whenever an? $FACE_DOWN").containsMatchIn(low)) enterReaction.find(own)?.let { m ->
                val who = whoOf(m.groupValues[3], m.groupValues[2].lowercase().let { it == "another" || "other" in it }, m.groupValues[1].isNotEmpty()) ?: return@let
                val rest = m.groupValues[4].replace(Regex("\\b(?:that permanent|that token)\\b", I), "it")
                val a = reaction(w, rest, On.ENTER) ?: return@let
                if (!(a.itHaste || a.copyIt || a.search != null || a.teamHaste || a.amount?.of == Of.COUNT && countOf.find(rest) == null || FACE_DOWN in m.groupValues[3])) return@let
                a.oncePerTurn = a.oncePerTurn || m.groupValues[2].lowercase().startsWith("one or more")
                w.reactions += Reaction(On.ENTER, who, false, a)
                return true
            }
        }
        cheaperCount.find(low)?.let { m ->
            // "For each artifact you control" is affinity, read elsewhere.
            if (m.groupValues[1] == "1" && affinity.find(low)?.let { ' ' !in it.groupValues[2].trim() } == true) return@let
            val (count, each) = countIn(m.groupValues[2]) ?: return@let
            w.cheaper += Cheaper(null, 0, null, count.copy(times = count.times * (if (each) number(m.groupValues[1]) else 1)))
            return true
        }
        return false
    }

    /** What sacrificing to a free outlet gives, with mana (Ashnod's Altar) and amounts. Since 1.141. */
    private fun readOutlet(a: Ability, text: String, w: WinCard) {
        readAbility(a, text, w, full = true)
        readAmount(a, text, w, null)
        val low = text.lowercase()
        Regex("^add ((?:\\{[wubrgc]\\})+)").find(low)?.let { a.addMana = manaOf(it.groupValues[1]) }
        if (low.startsWith("add one mana of any color")) a.addMana = listOf(setOf('W', 'U', 'B', 'R', 'G') to 1)
    }

    private fun singular(noun: String) = when {
        noun.endsWith("elves") || noun.endsWith("dwarves") || noun.endsWith("wolves") -> noun.removeSuffix("ves") + "f"
        noun.endsWith("ies") && noun !in setOf("faeries", "zombies") -> noun.removeSuffix("ies") + "y"
        noun.endsWith("s") && !noun.endsWith("ss") && !noun.endsWith("us") && noun != "plains" -> noun.removeSuffix("s")
        else -> noun
    }

    // Since 1.140 (step 2): doublers, life, extra turns, the greatest power, infect, costs.
    private val tokenDoubler = Regex("^if (?:an effect would create one or more|one or more) (creature )?tokens?(?: would be created)?(?: under your control)?, .*?(twice|three times) that many", I)
    private val tokenAdder = Regex("^if one or more (creature )?tokens would be created under your control, those tokens plus that many (.+?) are created instead", I)
    private val counterDoubler = Regex("^if (?:an effect would put |you would put )?one or more (\\+1/\\+1 )?counters? (?:would be put )?on (.+?), .*?(?:(twice that many)|that many plus one)", I)
    private val damageText = Regex("^if (?:a |an )(red )?(?:or artifact )?(source|creature)(?: you control)? would deal (noncombat )?damage to [^,]*, (?:it|that source) deals (?:(double|triple) that damage|that much damage plus (\\d+))", I)
    private val damageOut = Regex("\\bdeals? [^.]*\\bdamage (?:divided [^.]*)?to (?:any (?:other )?target|each opponent|each of [^.]*opponents|target (?:opponent|player)|each player|that player|up to|one)", I)
    private val gainText = Regex("(?:,? and )?\\byou (?:may )?gain (\\w+) life\\b(?! for each| equal)(?: and )?", I)
    private val gainPerText = Regex("you gain (\\d+) life for each ([a-z]+?)s? you control", I)
    private val gainStat = Regex("you (?:may )?gain life equal to (?:that creature's|its) (toughness|power)", I)
    private val gainEnter = Regex(
        "^whenever (?:([^,]{1,40}?) or )?(another |an? |one or more (?:other )?)(nontoken )?([a-z]+)(?: or ([a-z]+))?(?: you control)? (enters|dies|enters or dies|enter|die)(?: the battlefield)?(?: under your control)?, ", I,
    )
    private val gainCast = Regex("^whenever you cast an? (?:([a-z]+|instant or sorcery) )?spell, ", I)
    private val onGainText = Regex("^whenever you gain life( for the first time each turn| during your turn)?, (.+)$", I)
    private val extraTurnText = Regex("\\btakes? (an|two|three) extra turns? after this one", I)
    private val greatestText = Regex("draw cards equal to (?:the greatest power among (?:[a-z-]+ )?creatures you control|the power of target creature you control|target creature's power)|draw x cards, where x is the greatest power among creatures you control", I)
    private val pumpGreatestText = Regex("creatures you control (?:gain [^.]*? and )?get \\+x/\\+x[^.]*where x is the greatest power among creatures you control", I)
    private val teamUntil = Regex("^until end of turn, ((?:other )?creatures you control (?:get|gain) [^.]+?)\\.?$", I)
    private val enterDoesText = Regex("^whenever (?:this creature or )?(another |a )(nontoken )?creature(?: you control)?(?: with power (\\d+) or greater)?(?: you control)? enters(?: under your control)?, (.+)$", I)
    private val castCounters = Regex("^whenever (?:you cast|a player casts) an? (?:(instant or sorcery|[a-z]+) )?(?:permanent )?spell, (?:you may )?(put (?:a|two|three) \\+1/\\+1 counters? on .+)$", I)
    private val cheaperIf = Regex("^this spell costs \\{(\\d+)\\} less to cast (?:if|as long as) ([^.]+)", I)
    private val cheaperX = Regex("^this spell costs \\{x\\} less to cast, where x is the (greatest power among creatures you control|total power of creatures you control|total mana value of noncreature artifacts you control)", I)
    private val spellReducer = Regex("^(?:((?:[a-z]+ )+?)spells (?:and ([a-z]+) spells )?|spells )you cast(?: (of the chosen type)| with power (\\d+) or greater)? cost \\{(\\d+)\\} less to cast", I)
    private val chosenSpells = Regex("^(creature )?spells (?:you cast )?of the chosen type (?:you cast )?cost \\{(\\d+)\\} less to cast", I)
    private val eachReducer = Regex("^each spell you cast that's ([a-z]+) or ([a-z]+) costs \\{(\\d+)\\} less to cast", I)
    private val chosenLord = Regex("^(other )?creatures (?:you control )?of the chosen (type|color) (?:you control )?get \\+([1-9])/\\+[1-9]\\d*(?! for each)", I)

    /**
     * A trigger's life gain, read apart and taken out of the line so nothing reads it twice; what's left of the line goes on.
     * Since 1.140.
     */
    private fun readGain(w: WinCard, line: String): String {
        val low = line.lowercase()
        if (!low.startsWith("whenever")) return line
        val stat = gainStat.find(low)
        val amount = gainText.find(low)
        val n = if (stat != null) (if (stat.groupValues[1] == "power") POWER else TOUGHNESS) else number(amount?.groupValues?.get(1))
        if (n == 0) return line
        val enter = gainEnter.find(low)
        val cast = if (enter == null) gainCast.find(low) else null
        if (enter != null) {
            val kinds = listOf(enter.groupValues[4], enter.groupValues[5]).filter { it.isNotEmpty() }.map(::singular)
            val self = enter.groupValues[1].isNotEmpty() || "other" !in enter.groupValues[2]
            val event = enter.groupValues[6]
            if ("enter" in event) w.gains += GainTrigger(GainOn.ENTER, kinds, self, enter.groupValues[3].isNotEmpty(), n)
            if ("die" in event) w.gains += GainTrigger(GainOn.DIE, kinds, self, enter.groupValues[3].isNotEmpty(), n)
        } else if (cast != null) {
            w.gains += GainTrigger(GainOn.CAST, cast.groupValues[1].takeIf { it.isNotEmpty() }?.let { listOf(it) }, true, false, n)
        } else return line
        val clause = if (stat != null) stat.value else amount!!.value
        return line.replaceFirst(Regex(Regex.escape(clause), I), if (clause.startsWith(",") || clause.startsWith(" and")) "" else " ").replace(Regex("\\s+"), " ").trim()
    }

    /** The lines read since 1.140 (step 2); true when nothing else is to be read from the line. */
    private fun read140(w: WinCard, line: String, low: String): Boolean {
        if (read146(w, ownName(w, line))) return true
        if (read148(w, line)) return true
        if (low.startsWith("if ")) {
            tokenAdder.find(line)?.let { w.tokenPlus = tokenKind(it.groupValues[2]); w.tokenTimesCreature = it.groupValues[1].isNotEmpty(); return w.tokenPlus != null }
            tokenDoubler.find(low)?.let {
                w.tokenTimes = if (it.groupValues[2] == "twice") 2 else 3
                w.tokenTimesCreature = it.groupValues[1].isNotEmpty()
                return true
            }
            counterDoubler.find(low)?.let { m ->
                val on = m.groupValues[2]
                if ("creature" !in on && "permanent" !in on) return@let
                if (m.groupValues[3].isNotEmpty()) w.counterTimes = true else w.counterPlus += 1
                if (m.groupValues[1].isEmpty() && m.groupValues[3].isNotEmpty() && "permanent" in on) w.loyaltyTimes = true
                return true
            }
            damageText.find(low)?.let { m ->
                val times = when (m.groupValues[4]) { "double" -> 2; "triple" -> 3; else -> 1 }
                w.damageMod = DamageMod(times, number(m.groupValues[5]), m.groupValues[2] == "creature", m.groupValues[3].isNotEmpty(), m.groupValues[1].isNotEmpty())
                return true
            }
            if ("you would gain life" in low) {
                if ("twice that much life instead" in low) { w.lifeTimes = true; return true }
                Regex("that much life plus (\\d+) instead").find(low)?.let { w.lifePlus = it.groupValues[1].toInt(); return true }
            }
        }
        if (Regex("^whenever an opponent loses life, you gain that much life").containsMatchIn(low)) { w.lossGain = true; return true }
        onGainText.find(line)?.let { m ->
            // "Put two +1/+1 counters on Karlov": a legend's first name.
            val rest = if (w.legendary) m.groupValues[2].replace(Regex("\\bon ${Regex.escape(w.name.substringBefore(' '))}\\b(?=[.,]|$)"), "on this creature") else m.groupValues[2]
            val does = rest.lowercase()
            when {
                Regex("(?:target opponent|target player) loses that much life|deals that much damage to (?:any target|target opponent|target player)").containsMatchIn(does) -> w.gainLoss = 1
                Regex("each opponent loses that much life|deals that much damage to each opponent").containsMatchIn(does) -> w.gainLoss = 2
                Regex("put that many \\+1/\\+1 counters on").containsMatchIn(does) -> w.gainCounters = true
                else -> readAbility(w.onGain, rest, w, full = true)
            }
            if ("first time" in m.groupValues[1]) w.onGain.oncePerTurn = true
            return true
        }
        if (w.permanent) Regex("^(?:other )?([a-z]+?)(?: creature)?s?(?: creatures| tokens)? you control have (?:[a-z ,]*)lifelink").find(low)?.let {
            w.lifelinkFor = if ("creature tokens" in low) "token" else singular(it.groupValues[1])
        }
        enterDoesText.find(line)?.let { m ->
            val rest = m.groupValues[4]
            val does = rest.lowercase()
            if (m.groupValues[3].isEmpty() && "+1/+1 counter on each creature you control" !in does) return@let
            if (eachOpponent.find(does) != null || oneOpponent.find(does) != null || "damage" in does || " if " in " $does") return@let
            val a = Ability()
            readAbility(a, rest, w, full = true)
            if (!a.anyNow()) return@let
            w.enterDoes += EnterDoes(number(m.groupValues[3]), m.groupValues[1].lowercase().startsWith("another"), m.groupValues[2].isNotEmpty(), a)
            return true
        }
        castCounters.find(line)?.let { m ->
            val a = Ability()
            readAbility(a, m.groupValues[2], w, full = true)
            // "If this creature has fewer than three", mana added as well: only the counters are read.
            if (a.anyNow() && " if " !in low) { w.onCast += m.groupValues[1].lowercase().ifEmpty { null } to a; return true }
        }
        chosenLord.find(low)?.let { m ->
            val n = m.groupValues[3].toInt()
            if (m.groupValues[2] == "color") { if (w.oneColour) { w.lords += Lord(null, n, false); w.anthem += n; return true } else return@let }
            w.lords += Lord(CHOSEN, n, m.groupValues[1].isNotEmpty())
            w.anthem += n
            return true
        }
        cheaperIf.find(low)?.let { m -> needOf(m.groupValues[2])?.let { w.cheaper += Cheaper(it, m.groupValues[1].toInt(), null); return true } }
        cheaperX.find(low)?.let { m ->
            w.cheaper += Cheaper(null, 0, when (m.groupValues[1].substringBefore(' ')) { "greatest" -> GREATEST; else -> if ("total power" in m.value) TOTAL_POWER else ARTIFACT_VALUE })
            return true
        }
        Regex("^this spell costs \\{x\\} less to cast, where x is ((?:the total|the greatest toughness) .+?)\\.?$").find(low)?.let { m -> tallyOf(m.groupValues[1])?.let { w.cheaper += Cheaper(null, 0, null, it); return true } }
        if (low.startsWith("this spell costs {1} less to cast for each card type among cards in your graveyard")) { w.cheaper += Cheaper(null, 0, GRAVEYARD_TYPES); return true }
        if (reducer.find(low) == null) {
            chosenSpells.find(low)?.let { m -> w.reducers += listOf((if (m.groupValues[1].isEmpty()) CHOSEN_CARDS else "creature&$CHOSEN") to m.groupValues[2].toInt()); return true }
            if (low.startsWith("spells cost {1} less to cast")) { w.reducers += listOf("spell" to 1); return true }
            eachReducer.find(low)?.let { m -> w.reducers += listOf("${m.groupValues[1]}|${m.groupValues[2]}" to m.groupValues[3].toInt()); return true }
            spellReducer.find(low)?.let { m ->
                val n = m.groupValues[5].toInt()
                val words = m.groupValues[1].trim().split(' ').filter { it.isNotEmpty() }
                if (m.groupValues[3].isNotEmpty()) { w.reducers += listOf(CHOSEN_CARDS to n); return true }
                val all = words + listOfNotNull(m.groupValues[4].takeIf { it.isNotEmpty() }?.let { "power:$it" })
                if (all.isEmpty() || "or" in all || "and" in all) return@let
                w.reducers += listOf(all.joinToString("&") + (if (m.groupValues[2].isEmpty()) "" else "|" + m.groupValues[2]) to n)
                return true
            }
        }
        // "Whenever a land you control enters, double the number of +1/+1 counters on this creature"; Scute Swarm.
        if (low.startsWith("landfall") || low.startsWith("whenever a land")) {
            if ("double the number of +1/+1 counters on" in low) { w.landfallDouble = true; return true }
            Regex("if you control (\\w+) or more lands, create a token that's a copy of this creature instead").find(low)?.let { w.landfallCopyAt = number(it.groupValues[1]) }
        }
        return false
    }

    // Our own life (since 1.146).
    private val lifeAmount = Regex("\\bpay (\\d+) life")
    private fun lifePaid(text: String): Int = lifeAmount.find(text.lowercase())?.groupValues?.get(1)?.toInt() ?: 0
    private val countLife = Regex("(?:where x is|equal to) (your life total|(?:the )?(?:amount of |total )?life you(?:'ve)? (?:lost|gained) this turn)$STOP")
    private val loseLine = Regex("^whenever you (?:gain or )?lose life( for the first time each turn| during your turn)?, (.+)$", I)
    private val lossWords = Regex("(?<!they )(?<!players )(?<!opponents )(?<!each )\\blose (\\d+) life\\b|\\beach player loses (\\d+) life|\\b(\\d+) damage to (?:you\\b(?! or)|each player|each creature(?: [^.,]*?)? and each player)")
    private val damageWords = Regex("damage to (?:you\\b|each)")
    private val winLine = Regex("^at the beginning of your (upkeep|end step), if ([^,]+), you win the game\\.?$")
    private val fellLine = Regex("^at the beginning of your end step, if ([^,]+), each player this creature attacked this turn loses the game\\.?$")

    /** "Your life total", "the amount of life you lost this turn". */
    private fun lifeTally(words: String): Count? = when {
        words == "your life total" -> Count(Tally.LIFE)
        Regex("^(?:the )?(?:amount of |total )?(?:1 )?life you(?:'ve)? lost this turn$").matches(words) -> Count(Tally.LIFE_LOST)
        Regex("^(?:the )?(?:amount of |total )?(?:1 )?life you(?:'ve)? gained this turn$").matches(words) -> Count(Tally.LIFE_GAINED)
        else -> null
    }

    private val lifeTallies = setOf(Tally.LIFE, Tally.LIFE_LOST, Tally.LIFE_GAINED)

    /** What a condition about our life total asks. */
    private fun lifeNeed(t: String): Need? {
        Regex("^you (?:have|'ve) (\\d+) or less life$|^your life total is (\\d+) or less$").find(t)?.let { return Need(Check.LIFE_MOST, (it.groupValues[1] + it.groupValues[2]).toInt()) }
        Regex("^you(?:'ve)? lost (\\d+) or more life this turn$").find(t)?.let { return Need(Check.LOST, it.groupValues[1].toInt()) }
        Regex("^your life total is at least (\\d+) greater than your starting life total$").find(t)?.let { return Need(Check.LIFE, LIFE + it.groupValues[1].toInt()) }
        Regex("^you have at least (\\d+) (?:more life|life more) than your starting life total$").find(t)?.let { return Need(Check.LIFE, LIFE + it.groupValues[1].toInt()) }
        return when (t) {
            "your life total is greater than your starting life total", "you have more life than your starting life total" -> Need(Check.LIFE, LIFE + 1)
            "your life total is greater than or equal to your starting life total" -> Need(Check.LIFE, LIFE)
            "your life total is less than your starting life total" -> Need(Check.LIFE_MOST, LIFE - 1)
            "your life total is less than or equal to half your starting life total" -> Need(Check.LIFE_MOST, LIFE / 2)
            else -> null
        }
    }

    /** The sentences of a text that can be read for our life: without reminders and quotes, and not behind an unknown condition. */
    private fun lifeSentences(text: String) = text.replace(reminder, "").replace(Regex("\"[^\"]*\""), "").lowercase().split(Regex("(?<=\\.) "))
        .filter { said -> " unless " !in " $said" && " would " !in said && "sacrifice this " !in said && " if " !in " " + said.trim().replace(Regex("^(?:if|when) you do\\b"), "") }

    /** What an effect takes from us, sets our life to or pays with it. */
    private fun readEffect146(a: Ability, text: String) {
        val low = text.lowercase()
        if ("life" !in low && "damage to" !in low) return
        Regex("^\\s*you may pay (\\d+) life\\. (?:if|when) you do\\b").find(low)?.let { a.payLifeFirst = it.groupValues[1].toInt() }
        if ("put that card into your hand. you lose life equal to its mana value. you may repeat this process any number of times" in low) { a.digLife = true; return }
        for (said in lifeSentences(text)) {
            lossWords.find(said)?.let { m ->
                a.loseLife = maxOf(a.loseLife, m.groupValues.drop(1).first { it.isNotEmpty() }.toInt())
                a.loseDamage = damageWords.containsMatchIn(m.value)
                if (" for each " in said.substring(m.range.last)) a.loseAs = countIn(said.substring(m.range.first))?.first
            }
            if (Regex("\\byou lose half your life\\b").containsMatchIn(said)) a.loseHalf = true
            if (Regex("\\byou lose life equal to (?:its|that card's|that creature's|the [a-z ]*card's) mana value").containsMatchIn(said)) a.loseValue = true
            if ("double your life total" in said) a.doubleLife = true
            Regex("\\byour life total becomes (?:(\\d+)|equal to your starting life total|(half your starting life total))").find(said)?.let { m ->
                a.lifeTo = m.groupValues[1].toIntOrNull() ?: if (m.groupValues[2].isNotEmpty()) LIFE / 2 else LIFE
            }
            if (Regex("exchange life totals with target (?:opponent|player)|two target players exchange life totals|you and target (?:opponent|player) exchange life totals").containsMatchIn(said)) a.swapLife = true
        }
    }

    /** Lines about our life read whole; true when nothing else is to be read from the line. */
    private fun read146(w: WinCard, line: String): Boolean {
        val low = line.lowercase()
        if ("life" !in low && "lose the game" !in low && "loses the game" !in low && "draw step" !in low) return false
        if (low.startsWith("as an additional cost to cast this spell, ") && lifePaid(low) > 0) { w.payLife = lifePaid(low); return true }
        if (!w.permanent) return false
        Regex("^for each \\{([wubrg])\\} in a cost, you may pay 2 life rather than pay that mana").find(low)?.let { w.lifePips = setOf(it.groupValues[1].uppercase()[0]); return true }
        Regex("^as an additional cost to cast [a-z]+ permanent spells, you may pay 2 life\\. those spells cost \\{([wubrg])\\} less").find(low)?.let {
            w.lifePips = setOf(it.groupValues[1].uppercase()[0])
            w.lifePipsOne = true
            return true
        }
        if (low.startsWith("when you have 20 or more life, you lose the game")) { w.noLose = false; w.minusLife = true; return true }
        if (Regex("^you (?:can't lose the game\\b(?! this turn)|(?:have no maximum hand size and )?don't lose the game for having 0 or less life)").containsMatchIn(low)) { w.noLose = true; w.cantLose = "can't lose" in low; return true }
        if (low.startsWith("your life total can't change")) { w.lifeFixed = true; return true }
        if (low.startsWith("damage that would reduce your life total to less than 1 reduces it to 1") || low.startsWith("if you control a creature, damage that would reduce your life total")) { w.lifeFloored = true; return true }
        winLine.find(low)?.let { m ->
            val need = needOf(m.groupValues[2])?.takeIf { it.check == Check.LIFE } ?: return false
            w.winLife = need
            w.winEnd = m.groupValues[1] != "upkeep"
            return true
        }
        fellLine.find(low)?.let { m -> w.fellLife = needOf(m.groupValues[1])?.takeIf { it.check == Check.LIFE } ?: return false; return true }
        if (Regex("^this creature gets -x/-x, where x is your life total").containsMatchIn(low)) {
            w.grows += Grow(Count(Tally.LIFE), -1)
            w.minusLife = true
            return true
        }
        if (Regex("^equipped creature has base power and toughness x/x, where x is your life total").containsMatchIn(low)) { w.gearGrow = Grow(Count(Tally.LIFE), 1); return true }
        if (Regex("^(?:you may play lands and cast spells from the top of your library\\. )?if you cast a spell this way, pay life equal to its mana value rather than pay its mana cost").containsMatchIn(low)) { w.topLife = 1; return true }
        // Cards for life, one each: into the hand at the end step.
        if (Regex("^skip your draw step\\.?$").matches(low)) { w.skipDraw = true; return true }
        if (Regex("^pay 1 life: exile the top card of your library face down\\. put that card into your hand at the beginning of your next end step").containsMatchIn(low)) { w.lifeCards = 7; return true }
        if (Regex("^at the beginning of your end step, you may pay any amount of life\\. if you do, draw that many cards").containsMatchIn(low)) { w.lifeCards = 7; return true }
        loseLine.find(line)?.let { m ->
            val does = m.groupValues[2].lowercase()
            // What it costs us for each life isn't read.
            if ("for each 1 life" in does || "discard" in does || unsure(m.groupValues[2])) return false
            w.loseGives = when {
                Regex("\\bdraw that many cards").containsMatchIn(does) -> Gives.DRAW
                Regex("put that many \\+1/\\+1 counters on this creature").containsMatchIn(does) -> Gives.COUNTERS
                Regex("each opponent loses that much life|that much damage to each opponent").containsMatchIn(does) -> Gives.EACH
                Regex("(?:target opponent|target player) loses that much life|that much damage to (?:any target|target opponent|target player)").containsMatchIn(does) -> Gives.ONE
                else -> null
            }
            val both = "gain or lose" in low
            if (w.loseGives == null) {
                if ("that many" in does || "that much" in does) return false
                readAbility(w.onLose, m.groupValues[2], w, full = true)
                if (!w.onLose.anyNow()) return false
                if (both) readAbility(w.onGain, m.groupValues[2], w, full = true)
            } else if (both) when (w.loseGives) { Gives.EACH -> w.gainLoss = 2; Gives.ONE -> w.gainLoss = 1; Gives.COUNTERS -> w.gainCounters = true; else -> Unit }
            if ("first time" in m.groupValues[1]) { w.onLose.oncePerTurn = true; if (both) w.onGain.oncePerTurn = true }
            return true
        }
        return false
    }

    /** What a permanent's mana costs us, and a land that comes in untapped or fetches for life. */
    private fun readMana146(w: WinCard, low: String) {
        Regex("you may pay (\\d+) life\\. if you don't, it enters (?:the battlefield )?tapped").find(low)?.let { w.enterLife = it.groupValues[1].toInt() }
        for (line in low.split('\n')) {
            val said = line.replace(reminder, "").trim()
            val colon = said.indexOf(": ")
            if (w.fetchLand && colon > 0 && "search your library" in said.substring(colon)) w.fetchLife = lifePaid(said.substring(0, colon))
            if (colon > 0 && "{t}" in said.substring(0, colon) && said.substring(colon + 2).startsWith("add ")) {
                val n = lifePaid(said.substring(0, colon)) + (Regex("deals (\\d+) damage to you\\b").find(said)?.groupValues?.get(1)?.toInt() ?: 0)
                w.pain = maxOf(w.pain, n)
            }
            Regex("^whenever this [a-z]+ becomes tapped, it deals (\\d+) damage to you|^whenever .{3,30} becomes tapped, it deals (\\d+) damage to you").find(said)?.let { w.pain = (it.groupValues[1] + it.groupValues[2]).toInt() }
        }
    }

    /** What the whole text says about our life: what each trigger, or the spell, takes from us when nothing read that yet. */
    private fun readText146(w: WinCard, text: String, cost: String) {
        val pips = Regex("\\{([wubrg])(?:/([wubrg]))?/p\\}", I).findAll(cost.substringBefore(" // ")).map { m -> m.groupValues.drop(1).filter { it.isNotEmpty() }.map { it.uppercase()[0] }.toSet() }.toList()
        if (pips.isNotEmpty()) w.phyrexian = pips
        val low = text.lowercase()
        if ("life" !in low && "damage to" !in low) return
        if (w.mana.kind == ManaOddsCalc.Kind.ROCK || w.mana.kind == ManaOddsCalc.Kind.CREATURE) readMana146(w, low)
        if (givenAway.containsMatchIn(low)) { w.effects().forEach { it.loseLife = 0; it.lifeTo = 0 }; return }
        for (raw in text.split('\n')) {
            val line = ownName(w, raw.replace(reminder, "").trim()).replace(anyAbilityWord, "").let { if (w.permanent) it else it.removePrefix("•").trim() }
            val said = line.lowercase()
            if ("as an additional cost" in said || line.startsWith("•")) continue
            fun into(a: Ability, does: String) { if (a.all().none { it.loses }) Ability().also { readEffect146(it, does) }.let { b ->
                if (b.loses) { a.loseLife = b.loseLife; a.loseAs = b.loseAs; a.loseHalf = b.loseHalf; a.loseValue = b.loseValue; a.loseDamage = b.loseDamage }
                if (b.digLife) a.digLife = true
                if (b.doubleLife) a.doubleLife = true
                if (b.swapLife) a.swapLife = true
                if (b.lifeTo > 0) a.lifeTo = b.lifeTo
            } }
            if (!w.permanent) {
                if (Regex("^[a-z- ]{4,20}(?:—| ?\\{)").containsMatchIn(said)) continue
                into(w.onEnter, line)
                continue
            }
            Regex("^when(?:ever)? this [a-z]+ enters[^,]*, (.+)$", I).find(line)?.let { into(w.onEnter, it.groupValues[1]) }
            Regex("^at the beginning of your (upkeep|draw step|first main phase|precombat main phase|end step), (.+)$", I).find(line)?.let { into(if (it.groupValues[1].lowercase() == "end step") w.onEndStep else w.onUpkeep, it.groupValues[2]) }
            Regex("^at the beginning of each player's upkeep, .*?(?:deals (\\d+) damage to that player|that player loses (\\d+) life)").find(said)?.let { w.onUpkeep.loseLife = (it.groupValues[1] + it.groupValues[2]).toInt() }
            Regex("^whenever this [a-z]+ attacks, (.+)$", I).find(line)?.let { into(w.onAttack, it.groupValues[1]) }
            Regex("^when this [a-z]+ dies, (.+)$", I).find(line)?.let { into(w.onDeath, it.groupValues[1]) }
            if (w.deathDrains.isNotEmpty() && Regex("^whenever .*?(?:creature|token)s?\\b.*? dies?, ").containsMatchIn(said)) Ability().also { readEffect146(it, line.substringAfter(", ")) }.let { w.deathLife = it.loseLife + it.payLifeFirst }
        }
    }

    private val givenAway = Regex("enters under the control of an opponent|target opponent gains control of (?:it|this)|exchange control of this")

    /** What the whole text says since 1.140 (step 2). */
    private fun readText140(w: WinCard, text: String) {
        val low = text.replace(reminder, "").lowercase()
        w.burn = damageOut.containsMatchIn(low) && !Regex("\\bloses? (?:\\d+|x|that much) life|loses life").containsMatchIn(low)
        w.noExtraAttack = "can't attack during extra turns" in low
        if (w.equipment || w.aura) {
            w.gearLifelink = Regex("(?:equipped|enchanted) creature [^.]*(?:has|and) [^.]*lifelink").containsMatchIn(low)
            w.gearInfect = Regex("(?:equipped|enchanted) creature [^.]*has [^.]*infect\\b").containsMatchIn(low)
        }
        if (!w.permanent) w.teamInfect = Regex("creatures you control [^.]*\\binfect\\b").containsMatchIn(low)
    }

    // Since 1.148: who attacks, extra combats, double and triple strike, attacking alone or with many, and a new hand.
    private const val ON_IT = 1
    private const val ON_BEST = 2
    private const val ON_ALL = 3
    private const val ON_OTHERS = 4
    private const val ON_ATTACKED = 5
    private const val ON_KIND = 6
    private const val AS_MANY = -1
    private const val DISCARDED = 1
    private const val SHUFFLED = 2
    private const val HAND_SHUFFLED = 3
    /** The most combats in a turn: a combo that never stops has won long before. */
    private const val MAX_COMBATS = 12
    private val extraCombats = Regex("\\b(?:there(?:'s| is| are)|you get) (an?|two|three) additional combat phases?\\b")
    private val untapAll = Regex("\\buntap (?:(?:all|each) (other )?(attacking )?creatures?( you control)?( that attacked this turn)?(?=[.,]| and )|those creatures\\b)")
    private val untapKind = Regex("\\buntap (?:this creature and |it and )?(?:all|each) ([a-z -]+?) you control\\b")
    private val untapIt = Regex("\\buntap (?:it|this creature|that creature|equipped creature|enchanted creature)\\b")
    private val untapBest = Regex("\\buntap (?:up to (?:one|two) )?(?:another |other |two )?target (?:attacking )?creatures?\\b")
    private const val STRIKES = "(?:gains?|has|have) (?:[^.\"]*? )?(double|triple) strike"
    private val strikeIt = Regex("(?:\\bit|this creature|that creature|equipped creature|enchanted creature) (?:gets [^.\"]*? and )?$STRIKES")
    private val strikeBest = Regex("target (?:attacking )?(?:[a-z]+ )?creature(?: you control)? (?:gets [^.\"]*? and )?$STRIKES")
    private val strikeAll = Regex("(?:^|, |\\. |and )(?:attacking |all )?creatures(?: you control)? (?:get [^.\"]*? and )?(?:gain|have) (?:[^.\"]*? )?(double|triple) strike")
    private val powerIt = Regex("double (?:its|this creature's|that creature's|equipped creature's) power|double the power (?:and toughness )?of (?:this creature|that creature|equipped creature)")
    private val powerBest = Regex("double (?:the power (?:and toughness )?of (?:up to one )?(?:another )?target (?:attacking )?creature|(?:up to one )?(?:another )?target (?:attacking )?creature(?: you control)?'s power)")
    private val powerAll = Regex("double the power (?:and toughness )?of each (?:other )?creature you control")
    private const val FREED = "can attack (?:this turn )?as though (?:it|they) didn't have defender"
    private val wheelText = Regex(
        "\\b(each player|you)?(?:,)? ?(may )?(?:discards? (?:their|your|all the cards in (?:their|your)) hands?|(shuffles?) (?:(?:their|your) hand( and graveyard)?|the cards from (?:their|your) hand) into (?:their|your) library)" +
            "(?:,? then|,? and|\\. if you do,) draws? (?:(\\w+) cards?\\b(?! for each)|(that many cards|cards equal to the greatest number|as many cards))(?! minus)",
    )

    /** What an effect does in combat, and a hand exchanged for a new one. */
    private fun readEffect148(a: Ability, text: String, w: WinCard) {
        val low = ownName(w, text).lowercase()
        // Not when it asks for something the game doesn't look at.
        if ("hand" in low && !low.startsWith("kinship") && "creature type with" !in low && "tapped creatures" !in low) wheelText.find(low)?.let { m ->
            val before = low.substring(0, m.range.first).substringAfterLast('.')
            if ("opponent" in before || "that player" in before || "each player" in before && m.groupValues[1].isEmpty() || "minus" in low.substring(m.range.last)) return@let
            val n = m.groupValues[5]
            a.wheelDraw = if (n.isEmpty() || n == "many") AS_MANY else number(n).takeIf { it > 0 } ?: return@let
            a.wheel = if (m.groupValues[3].isEmpty()) DISCARDED else if (m.groupValues[4].isNotEmpty()) SHUFFLED else HAND_SHUFFLED
            a.wheelMay = m.groupValues[2].isNotEmpty() || "solved" in low.substring(0, m.range.first)
            a.wheelAll = "each player" in m.groupValues[1]
        }
        if ("defender" in low) {
            if (Regex("(?:\\bit|this creature) (?:$FREED|loses defender)|this creature gets [^.]* and $FREED").containsMatchIn(low)) a.freeDefender = ON_IT
            else if (Regex("target [^.]*?creature[^.]*? (?:$FREED|loses defender)").containsMatchIn(low)) a.freeDefender = ON_BEST
            else if (Regex("creatures[^.]*? (?:$FREED|lose defender)").containsMatchIn(low)) a.freeDefender = ON_ALL
        }
        if (Regex("double [^.]*power").containsMatchIn(low)) a.powerTimes = when {
            powerAll.containsMatchIn(low) -> ON_ALL
            powerBest.containsMatchIn(low) -> ON_BEST
            powerIt.containsMatchIn(low) -> ON_IT
            else -> 0
        }
        if (" strike" in low && '"' !in low && !Regex("whenever [^,]* this turn,").containsMatchIn(low)) {
            val m = strikeBest.find(low)?.also { a.strike = ON_BEST } ?: strikeAll.find(low)?.also { a.strike = ON_ALL } ?: strikeIt.find(low)?.also { a.strike = ON_IT }
            if (m != null) a.strikes = if (m.groupValues[1] == "triple") 3 else 2
        }
        extraCombats.find(low)?.let { m ->
            a.extraCombat = true
            a.extraTimes = number(m.groupValues[1])
        }
        // An opponent's creature taken is not one of ours to untap.
        if ("untap" in low && "gain control" !in low && "gains control" !in low) {
            untapAll.find(low)?.let { m -> a.untap = if (m.groupValues[1].isNotEmpty()) ON_OTHERS else if (m.groupValues[2].isNotEmpty() || m.groupValues[4].isNotEmpty() || "those" in m.value) ON_ATTACKED else ON_ALL }
            if (a.untap == 0) untapKind.find(low)?.let { m -> whoWords(m.groupValues[1])?.takeIf { who -> who.kinds.none { k -> "land" in k || "lands" in k } }?.let { a.untap = ON_KIND; a.untapWho = it } }
            if (a.untap == 0 && untapBest.containsMatchIn(low)) a.untap = ON_BEST
            if (a.untap == 0 && untapIt.containsMatchIn(low)) a.untap = ON_IT
        }
    }

    /** [whoOf] with the words that only say something about creatures in combat. */
    private fun whoWords(words: String, other: Boolean = false): Who? {
        var t = words.trim().replace(" with defender", " defender").replace(" with flying", " flying").replace(" without flying or islandwalk", " nonflying nonislandwalk").replace(" without flying", " nonflying").removePrefix("each ").removePrefix("all ").removePrefix("attacking ")
        val another = t.startsWith("other ") || t.startsWith("another ") || other
        t = t.removePrefix("other ").removePrefix("another ")
        if (Regex("^enchanted creatures?(?: you control)?$").matches(t)) return Who(listOf(listOf("enchanted", "creature")), another)
        return whoOf(t, another)
    }

    // Since 1.149: the turn.
    private const val UPKEEP = 1
    private const val DRAW_STEP = 2
    private const val END_STEP = 4
    private const val OTHER_STEP = 8
    private const val HAND_SIZE = 7
    /** Who the monarch is, besides an opponent's number. */
    private const val NOBODY = -1
    private const val US = -2
    private const val LAST_MINE = 5
    private const val LAST_CITY = 8
    private val afterCombatText = Regex("^at the beginning of (?:your (?:second|postcombat) main phase|each (?:of (?:your|enchanted player's) )?postcombat main phases?)(?: each turn)?, (.+)$", I)
    private val stepText = Regex("^at the beginning of (?:your|each|the) (?:upkeep|draw step|end step), (.+)$", I)
    private val eventText = Regex("^whenever (you become the monarch|you take the initiative|you venture into the dungeon|you complete a dungeon), (.+)$", I)
    private val startsOutText = Regex("^if this card is in your opening hand, you may begin the game with (?:it|this card) on the battlefield\\b", RegexOption.MULTILINE)
    private val noHandText = Regex("(?:^|\\. |\\bas long as ([^,]+), )(?:you|players) have no maximum hand size(?! until| for the rest)\\b", I)
    private val moreDamage = Regex("(deals? \\d+ damage)( to (?:any target|each opponent|target opponent|target player))(\\. if [^,.]+, (?:it|this [a-z]+) deals \\d+ damage) instead", I)
    private val handMaxText = Regex("^your maximum hand size is (?:(increased|reduced) by )?([a-z]+)\\.?$", I)
    private val crownText = Regex("(?:^|[.,;:] |\\band |\\byou |target player )becomes? the monarch\\b", I)
    private val ventureText = Regex("(?<!you )(?<!can't )\\bventure into the dungeon\\b")
    private val laterMana = Regex("\\badd ((?:\\{[wubrgc]\\})+)(?: or \\{([wubrgc])\\})?(?! for each)[^.]*?(?: at the beginning of your next main phase|\\. until end of turn, you don't lose this mana)", I)

    /** Lines about the steps of the turn and the hand size, taken out of the text once they're read. */
    private fun readLines149(w: WinCard, given: String): String {
        // "It deals 7 damage instead": to what the damage before it was dealt to.
        val text = given.replace(moreDamage, "$1$2$3$2 instead")
        if (!Regex("main phase|maximum hand size|monarch|initiative|dungeon|additional (?:upkeep|end step)", I).containsMatchIn(text)) return text
        return text.split('\n').filterNot { raw ->
            val line = ownName(w, raw.replace(reminder, "").trim().replace(anyAbilityWord, ""))
            val low = line.lowercase()
            if (w.permanent || w.land) afterCombatText.find(line)?.let { m ->
                val a = Ability()
                if (readAfterCombat(a, m.groupValues[1], w)) w.postCombat.parts += a
                return@filterNot true
            }
            eventText.find(line)?.let { m ->
                val a = reaction(w, m.groupValues[2], On.OWN) ?: return@filterNot false
                w.events += (if ("monarch" in m.groupValues[1]) Event.CROWN else if ("initiative" in m.groupValues[1]) Event.INITIATIVE else if ("venture" in m.groupValues[1]) Event.VENTURE else Event.DUNGEON) to a
                return@filterNot true
            }
            if ("maximum hand size" in low) return@filterNot readHand149(w, low) && Regex("^(?:you|players) have no maximum hand size\\.?$|^your maximum").containsMatchIn(low)
            if (Regex("^at the beginning of (?:enchanted player's|your) first upkeep each turn, (?:that player gets|you get) an additional upkeep step after this step").containsMatchIn(low)) { w.upkeepsMore = 1; return@filterNot true }
            if (Regex("^whenever this creature becomes untapped during your untap step, you get an additional upkeep step").containsMatchIn(low)) { w.upkeepUntapped = true; return@filterNot true }
            if (low.startsWith("at the beginning of your end step") && Regex("if (?:it's|this is) the first end step of the turn, there is an additional end step after this step").containsMatchIn(low)) w.endsMore = 1
            if (Regex("^(?:commander creatures you own have \")?room abilities of dungeons you own trigger an additional time").containsMatchIn(low)) { w.roomsTwice = true; return@filterNot true }
            false
        }.joinToString("\n")
    }

    /** "You have no maximum hand size", "your maximum hand size is reduced by two" on a permanent. */
    private fun readHand149(w: WinCard, text: String): Boolean {
        var found = false
        for (line in text.lowercase().split('\n')) {
            if (!w.permanent && !w.land || '"' in line) continue
            noHandText.find(line)?.let { m ->
                if (m.groupValues[1].isNotEmpty()) w.noHandNeed = needOf(m.groupValues[1]) ?: return@let
                w.noHandMax = true
                found = true
            }
            handMaxText.find(line.trim())?.let { m ->
                val n = numberWord(m.groupValues[2]).takeIf { it > 0 } ?: return@let
                when (m.groupValues[1]) { "increased" -> w.handMore += n; "reduced" -> w.handMore -= n; else -> w.handMax = n }
                found = true
            }
        }
        return found
    }

    private fun numberWord(s: String) = mapOf("eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twenty" to 20)[s] ?: number(s)

    /** What a trigger of the second main phase does; false when it's nothing here, or depends on something unknown. */
    private fun readAfterCombat(a: Ability, text: String, w: WinCard): Boolean {
        val low = text.lowercase()
        // Tymna.
        if (low.startsWith("you may pay x life, where x is the number of opponents that were dealt combat damage this turn. if you do, draw x cards")) {
            a.amount = Amount(Of.COUNT, Gives.DRAW, null, Count(Tally.HIT))
            a.loseLife = 1
            a.loseAs = Count(Tally.HIT)
            a.mayPay = true
            return true
        }
        if (unsure(text) && ifFirst.find(text)?.let { needOf(it.groupValues[1]) } == null) return false
        readAbility(a, text, w, full = true)
        readAmount(a, text, w, null)
        Regex("\\badds? ((?:\\{([wubrgc])\\})+)( for each .+)$").find(low)?.let { m ->
            val (count, each) = countIn(m.groupValues[3]) ?: return@let
            if (each) a.amount = Amount(Of.COUNT, Gives.MANA, null, count, m.groupValues[1].count { it == '{' }, setOf(m.groupValues[2].uppercase()[0]))
        }
        return a.anyNow()
    }

    /** What an effect does about the monarch, the initiative, dungeons, the steps of the turn and the hand size. */
    private fun readEffect149(a: Ability, text: String, w: WinCard) {
        val low = ownName(w, text).lowercase()
        if ('"' in low) return
        if ("monarch" in low) {
            if (Regex("(?:target opponent|that player) becomes the monarch").containsMatchIn(low)) { a.crownThem = true; a.crownLate = "you can't become the monarch this turn" in low }
            // Not "whenever … this turn, you become the monarch", nor "until an opponent does".
            else crownText.find(low)?.let { m -> if (!Regex("\\b(?:when|whenever|until|opponent)\\b").containsMatchIn(low.substring(0, m.range.first + 1).substringAfterLast(". "))) a.crown = true }
        }
        if (Regex("\\btake the initiative").containsMatchIn(low) && "whenever you take" !in low) a.initiative = true
        if (ventureText.containsMatchIn(low)) a.venture = 1
        // "On target Vampire you control", on a Vampire.
        if (a.countersTarget == 0) Regex("put (a|two|three) \\+1/\\+1 counters? on (?:up to one )?target ([a-z]+) you control").find(low)?.let { m ->
            if (w.subtypes.any { it.equals(m.groupValues[2], true) }) a.countersTarget = number(m.groupValues[1])
        }
        if (Regex("there(?: is|'s) an additional beginning phase after this phase").containsMatchIn(low)) a.beginMore = 1
        if (Regex("you get an additional upkeep step after this").containsMatchIn(low)) a.upkeepMore = 1
        if (Regex("you have no maximum hand size for the rest of the game").containsMatchIn(low) && " if " !in " $low") a.handFree = 1
        if ("you have no maximum hand size until your next turn" in low) a.handFree = 2
        if (w.permanent) laterMana.find(low)?.let { m ->
            a.keepMana = true
            if (a.addMana.isEmpty()) a.addMana = if (m.groupValues[2].isEmpty()) manaOf(m.groupValues[1]) else listOf(setOf(m.groupValues[1].uppercase()[1], m.groupValues[2].uppercase()[0]) to 1)
        }
    }

    private val onlyAttack = Regex("^this creature can't attack(?:,? or block|, block, or crew [a-z]+)?(?: unless (.+?))?\\.?$")
    private val otherAttackers = Regex("^(?:at least )?(another|one|two|three|four) (?:other )?creatures?(?: also)? attacks?$")
    private val teamStays = Regex("^(.+?) can't attack(?: or block)?\\.?$")
    private val anyway = Regex("^(?:as long as (.+?), )?(.+?) $FREED(?: as long as (.+?))?\\.?$")
    private val byToughness = Regex("^(?:as long as (.+?), |during your turn, )?(.+?) assigns? combat damage equal to (?:its|their) toughness rather than (?:its|their) power(?: and $FREED)?(?: as long as (.+?))?\\.?$")
    private val statics = Regex("^(?:as long as (.+?), |during your turn, )?(.+?)(?: gets? [^.]*?,? and)? (?:ha(?:s|ve)) ([^.\":]+?)(?: as long as ([^.\"]+?)| during your turn)?\\.?$")
    private val aloneText = Regex("^whenever (this creature|equipped creature|enchanted creature|(?:an?|another) .+?) attacks alone, (.+)$", I)
    private val manyText = Regex("^whenever (?:(?:you attack|a player attacks) with $COUNT or more ([^,]+?)|$COUNT or more ([^,]+?) attack(?: a player)?), (.+)$", I)
    private val withOthers = Regex("^whenever this creature and at least (one|two|three|four) other creatures? attack, (.+)$", I)
    private val exertText = Regex("^(?:if this creature hasn't been exerted this turn, )?you may exert (?:this creature|it) as it attacks\\. when you do, (.+)$", I)
    private val firstEachTurn = Regex("^(whenever [^,]*(?:attacks?|combat damage)[^,]*?) for the first time each turn,", I)

    /** Lines about attacking; true when nothing else is to be read from the line. */
    private fun read148(w: WinCard, line: String): Boolean {
        if (!w.permanent) return false
        val own = ownName(w, line)
        val low = own.lowercase()
        if (low.startsWith("when") || low.startsWith("you may exert") || low.startsWith("if this creature hasn't been exerted")) {
            if ("first time each turn" in low) firstEachTurn.find(own)?.let { m ->
                val all = listOf(w.onAttack, w.onYouAttack, w.onKindAttack, w.onHit, w.onAnyHit)
                val had = all.filter { it.anyNow() }
                val (seen, many) = w.reactions.size to w.onMany.size
                readLine(w, own.replaceRange(m.range, m.groupValues[1] + ","))
                all.filter { it !in had && it.anyNow() }.forEach { it.firstTime = true }
                w.reactions.drop(seen).forEach { it.does.firstTime = true }
                w.onMany.drop(many).forEach { it.does.firstTime = true }
                return true
            }
            aloneText.find(own)?.let { m ->
                val words = m.groupValues[1].lowercase()
                val who = when (words) {
                    "this creature" -> Who(emptyList(), self = true)
                    "equipped creature", "enchanted creature" -> Who(emptyList(), attached = true)
                    else -> whoOf(words.substringAfter(' '), words.startsWith("another ")) ?: return false
                }
                w.reactions += Reaction(On.ALONE, who, false, reaction(w, m.groupValues[2], On.ALONE) ?: return false)
                return true
            }
            withOthers.find(own)?.let { m ->
                w.onMany += Many(number(m.groupValues[1]) + 1, null, true, manyDoes(w, m.groupValues[2]) ?: return false)
                return true
            }
            manyText.find(own)?.let { m ->
                val n = number(m.groupValues[1] + m.groupValues[3])
                val words = (m.groupValues[2] + m.groupValues[4]).lowercase()
                if (n < 2 && Regex("^[a-z]+$").matches(words)) return@let
                val who = whoWords(words) ?: return false
                w.onMany += Many(n, who, false, manyDoes(w, m.groupValues[5]) ?: return false)
                return true
            }
            exertText.find(own)?.let { m -> w.exertDoes = manyDoes(w, m.groupValues[1]) ?: return false; return true }
            return false
        }
        if (':' in low || '"' in low) return false
        if ("can't attack" in low) {
            onlyAttack.find(low)?.let { m ->
                val words = m.groupValues[1]
                val others = otherAttackers.find(words)
                when {
                    words.isEmpty() -> w.noAttack = true
                    others != null -> w.attackMates = if (others.groupValues[1] == "another") 1 else number(others.groupValues[1])
                    words == "a creature with greater power also attacks" -> w.attackStronger = true
                    // A side of the game nobody plays here, or a price nobody pays: it stays home.
                    else -> needOf(words)?.let { w.attackNeed = it } ?: run { w.noAttack = true }
                }
                return true
            }
            if (Regex("^this creature can't attack(?: or block)? alone\\.?$").matches(low)) { w.notAlone = true; return true }
            if (low.startsWith("this creature can't attack if it attacked during your last turn")) { w.restsAfter = true; return true }
            if (low.startsWith("this creature can't attack a player it has already attacked this turn")) { w.newPlayers = true; return true }
            if ("opponent" !in low && !low.startsWith("enchanted") && !low.startsWith("this ")) teamStays.find(low)?.let { m ->
                w.gives += Give(Word.STAYS, whoWords(m.groupValues[1]) ?: return false)
                return true
            }
            return false
        }
        if ("rather than" in low) byToughness.find(low)?.let { m ->
            var words = m.groupValues[2]
            val more = " with toughness greater than its power" in words
            words = words.replace(" with toughness greater than its power", "")
            val need = (m.groupValues[1] + m.groupValues[3]).takeIf { it.isNotEmpty() }?.let { needOf(it) ?: return false }
            val (who, gear) = subject(words) ?: return false
            w.gives += Give(if (more) Word.TOUGHER else Word.TOUGHNESS, who, need, gear)
            if ("as though" in low) w.gives += Give(Word.ATTACKS, who, need, gear)
            return true
        }
        if ("as though" in low) anyway.find(low)?.let { m ->
            val need = (m.groupValues[1] + m.groupValues[3]).takeIf { it.isNotEmpty() }?.let { needOf(it) ?: return false }
            // "This creature gets +2/+0 and can attack …": the rest of the line is read too.
            val both = Regex("^(.+?) gets? .+ and$").find(m.groupValues[2])
            val (who, gear) = subject(both?.groupValues?.get(1) ?: m.groupValues[2]) ?: return false
            w.gives += Give(Word.ATTACKS, who, need, gear)
            return both == null
        }
        if ("until end of turn" !in low && !low.startsWith("at the beginning") && (" strike" in low || "vigilance" in low || "exalted" in low)) for (said in low.split(Regex("(?<=\\.) "))) statics.find(said)?.let { m ->
            val words = m.groupValues[3]
            val asked = m.groupValues[1] + m.groupValues[4]
            val need = if (asked.isEmpty()) null else needOf(asked) ?: return@let
            if (Regex("\\b(?:if|unless|while)\\b").containsMatchIn(said)) return@let
            val (who, gear) = subject(m.groupValues[2]) ?: return@let
            if (Regex("\\bdouble strike\\b").containsMatchIn(words) && !(gear && need == null)) w.gives += Give(Word.DOUBLE, who, need, gear)
            if (Regex("\\btriple strike\\b").containsMatchIn(words)) w.gives += Give(Word.TRIPLE, who, need, gear)
            if (Regex("\\bvigilance\\b").containsMatchIn(words)) w.gives += Give(Word.VIGILANCE, who, need, gear)
            if (Regex("\\bexalted\\b").containsMatchIn(words)) w.gives += Give(Word.EXALTED, who, need, gear)
        }
        return false
    }

    /** Who a line gives something: a kind of creature, the card itself (null), or the creature it's on (true). */
    private fun subject(words: String): Pair<Who?, Boolean>? {
        val t = words.trim()
        if (t == "this creature" || t == "it") return null to false
        if (Regex("^(?:equipped|enchanted) creature$").matches(t)) return null to true
        if ("opponent" in t) return null
        return whoWords(t)?.let { it to false }
    }

    /** What an attack trigger that isn't one creature's does. */
    private fun manyDoes(w: WinCard, text: String): Ability? = reaction(w, text, On.ALONE)?.also { a ->
        // Nobody in particular set it off: "it" is the card itself.
        if (a.itPump > 0) { a.selfPump = a.itPump; a.itPump = 0 }
        if (a.itCounters > 0) { a.selfCounters = a.itCounters; a.itCounters = 0 }
        a.amountIt = false
    }

    /** Toughness given, for damage by toughness. */
    private fun readText148(w: WinCard, text: String) {
        if (!w.permanent || "/+" !in text) return
        val low = text.replace(reminder, "").lowercase()
        Regex("(?:equipped|enchanted) creature gets [+-]\\d+/\\+(\\d+)(?! for each)").find(low)?.let { w.gearToughness = it.groupValues[1].toInt() }
        val swapped = WinCard(w.name, w.mana, w.cost, w.manaValue)
        for (line in low.split('\n')) if (" get +" in line && ':' !in line) readLords(swapped, line.replace(Regex("\\+(\\d+)/\\+(\\d+)"), "+$2/+$1"))
        w.toughLords += swapped.lords.filter { it.amount > 0 }
    }

    /** What a condition's words ask, or null when the game can't tell (the opponents' side, words it doesn't know). */
    internal fun needOf(words: String): Need? {
        val t = words.trim().removeSuffix(".").lowercase()
        Regex("^you control ([a-z]+) or more lands with different names$").find(t)?.let { return Need(Check.CONTROL, number(it.groupValues[1]), LAND_NAMES) }
        Regex("^creatures you control have total power (\\d+) or greater$").find(t)?.let { return Need(Check.TOTAL_POWER, it.groupValues[1].toInt()) }
        if (t == "an opponent has more life than another opponent") return Need(Check.UNEVEN)
        Regex("^an opponent lost (\\d+) or more life this turn$").find(t)?.let { return Need(Check.THEY_LOST, it.groupValues[1].toInt()) }
        Regex("^an opponent was dealt (\\d+) or more damage this turn$").find(t)?.let { return Need(Check.THEY_LOST, it.groupValues[1].toInt()) }
        Regex("^this creature has fewer than (\\w+) \\+1/\\+1 counters on it$").find(t)?.let { return Need(Check.FEWER_COUNTERS, number(it.groupValues[1])) }
        when (t) {
            "you control your commander", "you control a commander", "you control a commander as you cast this spell" -> return Need(Check.COMMANDER)
            "you have the city's blessing" -> return Need(Check.BLESSING)
            // Since 1.148; the game only looks in our own turn.
            // Since 1.149.
            "you're the monarch" -> return Need(Check.MONARCH)
            "there is no monarch" -> return Need(Check.MONARCH, none = true)
            "you have the initiative" -> return Need(Check.INITIATIVE)
            "you've completed a dungeon" -> return Need(Check.DUNGEON)
            "this creature is tapped" -> return Need(Check.TAPPED)
            "an opponent lost life this turn", "a player other than you lost life this turn" -> return Need(Check.THEY_LOST)
            "an opponent was dealt combat damage this turn", "a player was dealt combat damage this turn" -> return Need(Check.THEY_HIT)
            "it's the first combat phase of the turn", "this is the first combat phase of the turn" -> return Need(Check.FIRST_COMBAT)
            "it's your turn", "it's your main phase" -> return Need(Check.ATTACKED, 0)
            "it was kicked", "this spell was kicked" -> return Need(Check.KICKED)
            "a card left your graveyard this turn" -> return Need(Check.LEFT_GRAVEYARD)
            "you cast it", "you cast it from your hand", "it was cast", "he was cast", "she was cast" -> return Need(Check.CAST)
            "you created a token this turn" -> return Need(Check.TOKEN)
            "no spells were cast last turn" -> return Need(Check.QUIET)
            "a player cast two or more spells last turn" -> return Need(Check.BUSY)
            "it's night" -> return Need(Check.NIGHT)
            "it's day" -> return Need(Check.DAY)
            "you lost life this turn", "you've lost life this turn" -> return Need(Check.LOST)
            "an instant or sorcery card is revealed this way", "an instant or sorcery card was milled this way" -> return Need(Check.TOP, kind = "instant|sorcery")
            "there are three or more instant and/or sorcery cards in your graveyard" -> return Need(Check.GRAVEYARD, 3, "instant|sorcery")
        }
        marksText.find(t)?.let { m ->
            val n = if (m.groupValues[2] == "no") 0 else number(m.groupValues[3])
            if (m.groupValues[4] != "+1/+1") return if (m.groupValues[1] == "that creature has") null else Need(Check.MARKS, n, none = n == 0)
            return if (n == 0) null else Need(if (m.groupValues[1] == "that creature has") Check.COUNTERED else Check.COUNTERS, n)
        }
        Regex("^an? ([a-z]+) card with mana value (\\d+) or greater is revealed this way$").find(t)?.let { return Need(Check.TOP, kind = it.groupValues[1], power = it.groupValues[2].toInt()) }
        Regex("^you attacked with creatures with total power (\\d+) or greater this (?:combat|turn)$").find(t)?.let { return Need(Check.ATTACK_POWER, it.groupValues[1].toInt()) }
        Regex("^(?:its|this creature's) power is (\\d+) or greater$").find(t)?.let { return Need(Check.OWN_POWER, power = it.groupValues[1].toInt()) }
        timesText.find(t)?.let { return Need(Check.TIMES, ORDINALS.indexOf(it.groupValues[1]) + 2) }
        fun n(s: String) = if (s.isEmpty()) 1 else number(s)
        attackedText.find(t)?.let { return Need(Check.ATTACKED, n(it.groupValues[1])) }
        drawnText.find(t)?.let { return Need(Check.DRAWN, if (it.groupValues[1].isNotEmpty()) 2 else n(it.groupValues[2])) }
        castText.find(t)?.let { return Need(Check.SPELLS, if (it.groupValues[1].isNotEmpty()) 2 else n(it.groupValues[2])) }
        gainedText.find(t)?.let { return Need(Check.GAINED, n(it.groupValues[1])) }
        lifeNeed(t)?.let { return it }
        lifeText.find(t)?.let { return Need(Check.LIFE, if (it.groupValues[2].isNotEmpty()) LIFE + it.groupValues[2].toInt() else n(it.groupValues[1])) }
        diedText.find(t)?.let { return Need(Check.DIED, n(it.groupValues[1])) }
        graveyardTypes.find(t)?.let { return Need(Check.GRAVEYARD_TYPES, n(it.groupValues[1])) }
        graveyardCards.find(t)?.let { m ->
            if (m.groupValues[2].isNotEmpty() && m.groupValues[2] !in setOf("creature", "land", "artifact", "enchantment", "permanent")) return null
            return Need(Check.GRAVEYARD, n(m.groupValues[1]), m.groupValues[2])
        }
        handText.find(t)?.let { m ->
            return if (m.groupValues[1].isNotEmpty()) Need(Check.HAND_MOST, 0) else Need(if (m.groupValues[3] == "more") Check.HAND else Check.HAND_MOST, n(m.groupValues[2]))
        }
        powerText.find(t)?.let { return Need(Check.POWER, n(it.groupValues[1]), power = it.groupValues[2].toInt()) }
        // "A Forest or a Plains": either kind.
        val either = Regex("^you control an? ([a-z]+) or (?:an? )?([a-z]+)$").find(t)
        val none = t.removeSuffix(" with decayed")
        val m = controlText.find(either?.let { "you control a ${it.groupValues[1]}" } ?: none) ?: return null
        if (none != t && m.groupValues[1] != "no") return null
        val nouns = m.groupValues[4].split(' ') + listOfNotNull(either?.groupValues?.get(2))
        if (nouns.any { it in unknownKinds }) return null
        val kind = if (either != null) nouns.joinToString("|") { singular(it) } else nouns.joinToString("&") { singular(it) }
        return Need(
            Check.CONTROL, if (m.groupValues[2].isNotEmpty()) number(m.groupValues[2]) else 1, kind + if (none != t) "&decayed" else "",
            none = m.groupValues[1] == "no", other = m.groupValues[1] == "another" || m.groupValues[3].isNotEmpty(),
        )
    }

    /** An effect behind a condition: its words, and whether it replaces what happens otherwise. Since 1.140. */
    private class Gated(val need: Need, val text: String, val instead: Boolean)

    private fun gated(sentence: String): Gated? {
        if ("win the game" in sentence.lowercase() || "loses the game" in sentence.lowercase() || " cost " in sentence || " costs " in sentence) return null
        val first = ifFirst.find(sentence)
        val (words, effect) = if (first != null) first.groupValues[1] to first.groupValues[2] else
            ifLast.find(sentence)?.let { it.groupValues[2] to it.groupValues[1] } ?: return null
        if ("activate" == effect.lowercase().trim()) return null
        val need = needOf(words) ?: return null
        val instead = Regex("\\binstead\\b", I)
        return Gated(need, effect.replace(instead, "").replace(Regex("\\s+([.,])"), "$1").trim(), instead.containsMatchIn(effect))
    }

    /** The sentences without the ones behind a condition, and those (with what follows on them: "They become …"). */
    private fun gates(text: String): Pair<String, List<Gated>> {
        if ('"' in text || " if " !in " " + text.lowercase()) return text to emptyList()
        val kept = ArrayList<String>()
        val out = ArrayList<Gated>()
        var following = false
        for (sentence in text.split(Regex("(?<=\\.) "))) {
            val g = gated(sentence)
            when {
                g != null -> { out += g; following = true }
                following && followUp.containsMatchIn(sentence) -> out[out.size - 1] = out.last().let { Gated(it.need, it.text + " " + sentence, it.instead) }
                else -> { kept += sentence; following = false }
            }
        }
        return kept.joinToString(" ") to out
    }

    private fun part(w: WinCard, g: Gated): Ability {
        val a = Ability()
        readAbility(a, g.text, w, full = true)
        // Since 1.149: "deals X damage to each opponent, where X is the number of creatures you control".
        if (!a.anyNow()) readCounted(a, g.text, w)
        a.need = g.need
        a.instead = g.instead
        Regex("create $COUNT of those tokens", I).find(g.text)?.let { a.ofThose = number(it.groupValues[1]) }
        return a
    }

    /**
     * The effects behind a condition the game can check, read into [Ability.parts]: at the upkeep, the beginning of combat
     * and the end step, on entering, of a spell, and lords "as long as …". Returns the text without them, so nothing else
     * reads them as always happening; a condition it doesn't know leaves the line as it was. Since 1.140.
     */
    private fun readConditions(w: WinCard, text: String): String {
        val lines = text.split('\n')
        lines.firstNotNullOfOrNull { kickerLine.find(it.replace(reminder, "").trim()) }?.let { w.kick = ManaOddsCalc.cost(it.groupValues[1]) }
        return lines.mapNotNull { raw ->
            val low = raw.lowercase()
            if (" if " !in " $low" && "as long as " !in low || "you've drawn this turn minus one" in low || "deals damage equal to its power to each opponent" in low || "win the game" in low || "loses the game" in low) return@mapNotNull raw
            val line = raw.replace(reminder, "").trim().replace(anyAbilityWord, "")
            val head = gateHead.find(line)
            if (head != null || !w.permanent) {
                val start = head?.groupValues?.get(1).orEmpty()
                val into = start.lowercase().let {
                    when {
                        "upkeep" in it || "draw step" in it || "main phase" in it -> w.onUpkeep
                        "combat" in it -> w.onCombat
                        "end step" in it -> w.onEndStep
                        else -> w.onEnter
                    }
                }
                val rest = head?.groupValues?.get(2) ?: line
                // "At the beginning of …, if …, X. Y.": the condition is for all of it.
                val whole = if (head == null) null else ifFirst.find(rest)?.let { m -> needOf(m.groupValues[1])?.let { Gated(it, m.groupValues[2], false) } }
                val (kept, found) = if (whole != null) "" to listOf(whole) else gates(rest)
                if (found.isEmpty()) return@mapNotNull raw
                for (g in found) {
                    // Vines of Vastwood: a pump with its kicker is a pump spell for both costs.
                    val pump = if (w.permanent || g.need.check != Check.KICKED) null else kickPumpText.find(g.text)
                    if (pump != null) { w.pump = pump.groupValues[1].toInt(); w.kickPump = true; continue }
                    part(w, g).takeIf { it.anyNow() || it.ofThose > 0 }?.let { into.parts += it }
                }
                return@mapNotNull if (kept.isEmpty()) null else if (head != null) "$start, $kept" else kept
            }
            val (words, rest) = staticFirst.find(line)?.let { it.groupValues[1] to it.groupValues[2] }
                ?: staticLast.find(line)?.let { it.groupValues[2] to it.groupValues[1] } ?: return@mapNotNull raw
            val need = needOf(words) ?: return@mapNotNull raw
            val self = Regex("^(?:this creature|${Regex.escape(w.name.lowercase())}|${Regex.escape(w.name.substringBefore(',').lowercase())}) gets \\+(\\d+)/").find(rest.lowercase())
            if (self != null) {
                w.lords += Lord(null, self.groupValues[1].toInt(), other = false, need = need, self = true)
                return@mapNotNull null
            }
            val before = w.lords.size
            // Since 1.152: "… get +1/+0 and have trample"; double strike and haste are read from what's left.
            val both = Regex("^((?:other )?(.+?) get \\+\\d+/\\+\\d+) and have ([^.]+)\\.?$").find(rest.lowercase())
            if (("have " in rest.lowercase() && both == null) || !readLords(w, both?.groupValues?.get(1) ?: rest.lowercase())) return@mapNotNull raw
            for (i in before until w.lords.size) w.lords[i] = w.lords[i].copy(need = need)
            both?.takeIf { Regex("strike|haste").containsMatchIn(it.groupValues[3]) }?.let { "As long as $words, ${it.groupValues[2]} have ${it.groupValues[3]}." }
        }.joinToString("\n")
    }

    private val kickPumpText = Regex("creature gets \\+(\\d+)/\\+\\d+ until end of turn", I)

    /** "… instead": only the difference with what already happened counts. Since 1.140. */
    private fun settleInstead(w: WinCard) {
        for (a in w.abilities()) for (p in a.parts) {
            val once = a === w.onEnter
            if (p.ofThose > 0) {
                if (a.copies > 0) p.copies = p.ofThose else { p.tokens = p.ofThose; p.token = a.token ?: w.token }
            }
            if (!p.instead) continue
            p.copies = (p.copies - a.copies).coerceAtLeast(0)
            p.draw = (p.draw - a.draw - (if (once) w.drawOnce else 0) - (if (a === w.onUpkeep) w.drawTurn else 0) - (if (a === w.onEndStep) w.drawLate else 0)).coerceAtLeast(0)
            p.drainEach = (p.drainEach - a.drainEach - if (once) w.drainOnce else 0).coerceAtLeast(0)
            p.drainOne = (p.drainOne - a.drainOne - if (once) w.oneOnce else 0).coerceAtLeast(0)
            p.tokens = (p.tokens - a.tokens - (if (once) w.tokensOnceCount else 0) - if (a === w.onUpkeep || a === w.onEndStep || a === w.onCombat) w.tokensTurnCount else 0).coerceAtLeast(0)
            p.landRamp = minOf(p.landRamp, 1)
        }
    }

    /**
     * A Station card (Exploration Broodship, Starship Enterprise; since 1.124): the charge counters it needs to be an
     * artifact creature, and its "3+ | …" gated lines — an extra land drop and Flying (which only counts once it's a
     * creature). A line that is just "8+" applies to the next one. Returns the lines with the gated ones taken out, so
     * nothing reads them as always on; null when the card has no Station.
     */
    private fun readStation(w: WinCard, text: String): List<String>? {
        val lines = text.split('\n')
        if (lines.none { "Station (" in it }) return null
        stationCreatureText.find(text)?.let { w.stationCreature = it.groupValues[1].toInt() }
        val kept = ArrayList<String>()
        var next = 0
        for (raw in lines) {
            val line = raw.trim()
            val gate = stationGate.find(line)
            if (gate != null) {
                val n = gate.groupValues[1].toInt()
                val rest = gate.groupValues[2].trim()
                if (rest.isEmpty()) next = n else stationLine(w, n, rest)
                continue
            }
            if (next > 0) {
                stationLine(w, next, line)
                next = 0
                continue
            }
            kept += raw
        }
        return kept
    }

    /** A Station's gated line: its extra land drop, or Flying. Since 1.124. */
    private fun stationLine(w: WinCard, n: Int, line: String) {
        val low = line.lowercase()
        if ("play an additional land" in low) w.stationLands = n
        if (low.trim().trimEnd('.') == "flying") w.flying = true
    }

    /** Rituals and extra land drops (since 1.62). */
    private fun read62(w: WinCard, text: String, own: Set<Char>) {
        if (!w.permanent) for (raw in text.split('\n')) {
            val line = raw.trim().removePrefix("•").trim().replace(reminder, "")
            ritualText.find(line)?.let { m ->
                w.ritual = Regex("\\{([wubrgc])\\}", I).findAll(m.groupValues[1]).map { it.groupValues[1].uppercase()[0] }
                    .groupingBy { it }.eachCount().map { (colour, n) -> setOf(colour) to n }
            }
            ritualAny.find(line)?.let { m -> w.ritual = listOf(own.ifEmpty { setOf('C') } to number(m.groupValues[1])) }
            // Jeska's Will (since 1.69).
            Regex("^add \\{([wubrgc])\\} for each card in target opponent's hand", I).find(line)?.let { m ->
                w.ritual = listOf(setOf(m.groupValues[1].uppercase()[0]) to OPPONENT_HAND)
            }
            // Mana Geyser (since 1.64): the mana is worked out in the game.
            Regex("^add \\{([wubrgc])\\} for each tapped land your opponents control", I).find(line)?.let { m ->
                w.ritual = listOf(setOf(m.groupValues[1].uppercase()[0]) to 0)
                w.ritualOppLands = true
            }
            // Since 1.142: "Add {R} for each creature you control".
            if (w.ritual.isEmpty()) manaCountOf("{t}: " + line.lowercase(), own)?.let { m -> w.ritual = listOf(m.colours to 0); w.ritualCount = m.count }
            if (w.ritual.isNotEmpty()) break
        }
        // Since 1.63: Invasion of Ikoria.
        xCreatureText.find(text)?.let { m ->
            w.xCreature = m.groupValues[2].trim().lowercase()
            w.xCreatureGraveyard = m.groupValues[1].isNotEmpty()
        }
        extraLandText.find(text)?.let { m ->
            val n = number(m.groupValues[1])
            if ("each of your turns" in m.groupValues[2].lowercase()) w.extraLands = n else w.extraLandsNow = n
        }
    }

    /**
     * Since 1.69: team double strike (Akroma's Will), Soul Immolation, Mizzix's Mastery, cards played from the top of the
     * library this turn (Jeska's Will; one fewer than exiled, as a land can't always be played), Sagas, Vehicles, toxic,
     * Twenty-Toed Toad.
     */
    private fun read69(w: WinCard, text: String) {
        val low = text.replace(reminder, "").lowercase()
        if (!w.permanent) {
            if (Regex("creatures you control gain [^.]*double strike until end of turn").containsMatchIn(low)) w.teamDouble = true
            if (Regex("as an additional cost to cast this spell, blight x\\b").containsMatchIn(low) && "deals x damage to each opponent" in low) {
                w.blightX = true
            }
            if ("instant or sorcery from your graveyard" in low && "copy it, and you may cast the copy without paying its mana cost" in low) {
                w.mizzix = true
                Regex("overload ((?:\\{[^}]+\\})+)").find(low)?.let { w.overload = ManaOddsCalc.cost(it.groupValues[1]) }
            }
        }
        if ("Saga" in w.subtypes) w.chapters = readChapters(w, text)
        if ("Vehicle" in w.subtypes) Regex("^crew (\\d+)", RegexOption.MULTILINE).find(low)?.let { w.crew = it.groupValues[1].toInt() }
        Regex("^toxic (\\d+)", RegexOption.MULTILINE).find(low)?.let { w.toxic = it.groupValues[1].toInt() }
        Regex("(?:enchanted|equipped) creature [^.]*has toxic (\\d+)").find(low)?.let { w.gearToxic = it.groupValues[1].toInt() }
        if ("you win the game if there are twenty or more counters on it or you have twenty or more cards in hand" in low) w.toadWin = true
    }

    /**
     * A Saga's chapters (since 1.69), I first, each read as an ability: mana it adds (Maximum Carnage's {R}{R}{R}), an
     * ability it grants (Urza's Saga's Construct; its "{T}: Add {C}" is the land's own mana), Urza's Saga's search.
     */
    private fun readChapters(w: WinCard, text: String): List<Ability> {
        val byChapter = HashMap<Int, Ability>()
        for (raw in text.split('\n')) {
            val m = chapterLine.find(raw.trim()) ?: continue
            val effect = m.groupValues[2].replace(reminder, "").trim()
            val a = Ability()
            val grant = Regex("gains \"([^\"]*)\"", I).find(effect)?.groupValues?.get(1)
            when {
                grant != null -> {
                    if (Regex("^\\{T\\}: Add", I).containsMatchIn(grant)) continue
                    readAbility(a, grant.substringAfter(':'), w, full = true)
                    a.cost = ManaOddsCalc.cost(grant.substringBefore(':'))
                    a.granted = true
                }
                ritualText.find(effect) != null -> a.addMana = Regex("\\{([wubrgc])\\}", I).findAll(ritualText.find(effect)!!.groupValues[1])
                    .map { it.groupValues[1].uppercase()[0] }.groupingBy { it }.eachCount().map { (colour, n) -> setOf(colour) to n }
                "search your library for an artifact card with mana cost {0} or {1}" in effect.lowercase() -> a.cheapArtifact = true
                else -> readAbility(a, effect, w, full = true)
            }
            m.groupValues[1].split(", ").forEach { byChapter[romans.getValue(it)] = a }
        }
        val last = byChapter.keys.maxOrNull() ?: return emptyList()
        return (1..last).map { byChapter[it] ?: Ability() }
    }

    private val spreeMode = Regex("^\\+ ((?:\\{[^}]+\\})+) — (.*)$")
    private val landTapText = Regex("^((?:\\{[^}]+\\})+), \\{T\\}: Create (.*)$", I)
    /** Mutavault: "{1}: This land becomes a 2/2 creature …" — its cost, then the power. Since 1.124. */
    private val manlandText = Regex("^(\\{[^}]+\\}(?:\\{[^}]+\\})*): (?:until end of turn, )?this land becomes an? (\\d+)/\\d+ [^.]*creature", I)

    /**
     * A spree card (since 1.70) as the spell with the modes worth at least their extra mana (by [modeScore]; else the best
     * one), and their costs added to its own; null when the card has no spree.
     */
    private fun spree(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>): StatsCard? {
        val lines = c.oracleText?.split('\n') ?: return null
        if (lines.none { it.trim().startsWith("Spree") }) return null
        val modes = lines.mapNotNull { spreeMode.find(it.trim()) }
        if (modes.isEmpty()) return null
        val base = lines.filter { !it.trim().startsWith("Spree") && spreeMode.find(it.trim()) == null }
        fun with(kept: List<MatchResult>) = c.copy(
            oracleText = (base + kept.map { it.groupValues[2] }).joinToString("\n"),
            manaCost = c.manaCost.orEmpty() + kept.joinToString("") { it.groupValues[1] },
            cmc = c.cmc + kept.sumOf { ManaOddsCalc.cost(it.groupValues[1]).manaValue },
        )
        val plain = modeScore(classify(with(emptyList()), own, lands, comboKeys))
        val scores = modes.associateWith { m -> modeScore(classify(with(listOf(m)), own, lands, comboKeys)) - plain }
        val kept = modes.filter { m -> scores.getValue(m) > 0 && scores.getValue(m) >= ManaOddsCalc.cost(m.groupValues[1]).manaValue }
            .ifEmpty { listOfNotNull(modes.maxByOrNull { scores.getValue(it) }) }
        return with(kept)
    }

    // Since 1.143: cards that turn over.
    private const val TURN = 1
    private const val RETURN = 2
    private const val DAY = 1
    private const val NIGHT = 2
    private val turnWords = Regex("\\b(?:transform|convert)", I)
    private val daybound = Regex("^daybound\\b", setOf(I, RegexOption.MULTILINE))
    private val turnReminder = Regex("\\s*\\([^)]*(?:transform|convert)[^)]*\\)", I)

    /**
     * The two sides of a card that turns over, each as a card of its own; null for any other card, and while the back's
     * numbers aren't known (then only the front counts, as before). A land on the back of such a card can't be played.
     */
    private fun sides(c: StatsCard): Pair<StatsCard, StatsCard>? {
        // A battle's defense stands after the back's numbers ("4/4|5"; since 1.145).
        val stats = c.backStats?.substringBefore('|') ?: return null
        val defense = c.backStats.substringAfter('|', "").ifEmpty { null }
        val text = c.oracleText?.split(CardInfo.FACE_BREAK) ?: return null
        val type = (c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types).split(" // ")
        if (text.size != 2 || type.size != 2 || defense == null && !turnWords.containsMatchIn(text[0]) && !daybound.containsMatchIn(text[0]) &&
            !disturbText.containsMatchIn(text[0]) && !craftText.containsMatchIn(text[0])
        ) return null
        val names = c.name.split(" // ")
        val made = { side: String -> if ("add" in side.lowercase()) c.producedMana else "" }
        val front = c.copy(
            typeLine = type[0], types = type[0].substringBefore(" — "), manaCost = c.manaCost?.substringBefore(" // "),
            producedMana = made(text[0]), oracleText = turnText(text[0], names[0], type[0], back = false), backStats = defense,
        )
        val back = c.copy(
            name = names.getOrElse(1) { names[0] }, typeLine = type[1], types = type[1].substringBefore(" — "), manaCost = "",
            producedMana = made(text[1]), oracleText = turnText(text[1], names.getOrElse(1) { names[0] }, type[1], back = true),
            powerToughness = stats.takeIf { '/' in it }, loyalty = stats.takeIf { it.isNotEmpty() && '/' !in it }, backStats = null,
        )
        return front to back
    }

    /** A card that turns over: its front, with its back when something in it gets there. */
    private fun turned(sides: Pair<StatsCard, StatsCard>, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>): WinCard {
        val (front, back) = sides
        val w = classify(front, own, lands, comboKeys)
        w.defense = front.backStats?.toIntOrNull() ?: 0
        val behind = back.oracleText.orEmpty()
        w.daybound = daybound.containsMatchIn(front.oracleText.orEmpty())
        fun turning(s: WinCard) = (s.effects() + s.chapters.flatMap { it.all() }).any { it.turn > 0 }
        if (!turning(w)) turnLines(w, front.oracleText.orEmpty())
        w.turning = turning(w)
        // Since 1.145: cast from the graveyard turned over, crafted into its back, or a Siege that's defeated.
        val text = front.oracleText.orEmpty()
        w.disturb = disturbText.find(text)?.let { ManaOddsCalc.cost(it.groupValues[1]) }
        w.craft = craftOf(text)
        if (w.disturb != null || w.craft != null || w.defense > 0 || w.turns) {
            val b = classify(back, own, lands, comboKeys)
            b.nightbound = "nightbound" in back.oracleText.orEmpty().lowercase()
            if (!turning(b)) turnLines(b, back.oracleText.orEmpty())
            b.side2 = w.disturb != null || w.defense > 0
            b.craftPower = w.craft != null && "total power of the exiled cards" in behind
            b.front = w
            b.back = w
            w.back = b
            for (s in listOf(w, b)) { s.sideEnter = enterWorth(s); s.side = sideWorth(s) - s.sideEnter }
        }
        return w
    }

    /** A side's text with every way of turning it over said the same: "turn this over", "return this turned". */
    private fun turnText(text: String, name: String, type: String, back: Boolean): String {
        val first = name.substringBefore(' ').takeIf { "Legendary" in type && it.length > 2 && it.lowercase() != "the" }
        val names = listOfNotNull(name, name.substringBefore(','), first).distinct().joinToString("|") { Regex.escape(it) }
        val self = "(?:$names|this [a-z]+|it|him|her|them)(?![\\w'-])"
        fun String.swap(pattern: String, with: String) = replace(Regex(pattern, I), with)
        return text.replace(turnReminder, "")
            .swap("exile $self, then return (?:it|him|her|them|this card) to the battlefield transformed(?: under [^.,]*? control)?", "return this turned")
            // A back that comes back without "transformed" comes back as the front.
            .let { if (back) it.swap("exile $self, then return (?:it|him|her|them|this card) to the battlefield(?: under [^.,]*? control)?(?=[.,]|$)", "return this turned") else it }
            .swap("return (?:it|him|her|this card) to the battlefield (tapped and )?(?:transformed|converted)(?: under [^.,]*? control)?", "return this turned $1").replace("return this turned tapped and ", "return this turned tapped")
            .swap("\\b(?:transform|convert) $self", "turn this over")
            .swap("^when(?:ever)? you attack with ([a-z]+) or more creatures, ", "Whenever you attack, if you attacked with $1 or more creatures this turn, ")
            .split('\n').joinToString("\n") { it.swap("^when(?:ever)? you attack with ([a-z]+) or more creatures, ", "Whenever you attack, if you attacked with $1 or more creatures this turn, ") }
            .swap("at the beginning of each of your postcombat main phases", "At the beginning of your second main phase")
            .swap("(whenever you cast an? [a-z ]*spell), if at least four mana was spent to cast it, ", "$1 with mana value 4 or greater, ")
            .swap("fourteen or more", "14 or more")
            // The counters a side counts, told apart from those on cards that don't turn over, which aren't counted.
            .swap("(or more|has no) (\\+1/\\+1|[a-z]+) counters on (?=it|this|$self)", "$1 named $2 counters on ")
            .swap("unattach $self, then ", "")
            // What the deck's own turn can tell a little later or a little wider than the card says it.
            .swap("turn this over at (?:the beginning of the next (?:upkeep|end step)|end of combat)", "turn this over")
            .swap("when this vehicle attacks, exile it at end of combat, then return it to the battlefield transformed under your control", "Whenever this creature deals combat damage to a player, return this turned")
            .swap("at end of combat, if $self and at least two other creatures attacked this combat, ", "At the beginning of your second main phase, if you attacked with three or more creatures this turn, ")
            .swap("when you draw your third card in a turn, ", "At the beginning of your end step, if you've drawn three or more cards this turn, ")
            .swap("whenever you cast your third spell in a turn, ", "At the beginning of your end step, if you've cast three or more spells this turn, ")
            .swap("when you attack with exactly two creatures, ", "Whenever you attack, if you attacked with two or more creatures this turn, ")
            .swap("whenever you create an? [a-z]+ token, if ", "At the beginning of your end step, if ")
            .swap("waterbend (\\{\\d+\\})", "$1")
            .swap("\\{T\\}, tap an untapped ([a-z]+) you control: ", "{T}: You may tap one untapped $1 you control. If you do, ")
            .swap("(turn this over|return this turned(?: tapped)?)\\. if you do, ", "$1. ")
            .split('\n').flatMap { line ->
                val m = Regex("^(?:[^—\"]{1,40} — )?(?:when|whenever|as) $self (enters or )?(?:transforms|converts) into (?:$names)( and at the beginning of your first main phase)?, (.+)$", I).find(line.trim())
                if (m == null) listOf(line) else listOfNotNull(
                    "When this creature enters, ${m.groupValues[3]}".takeIf { m.groupValues[1].isNotEmpty() },
                    "At the beginning of your first main phase, ${m.groupValues[3]}".takeIf { m.groupValues[2].isNotEmpty() },
                    TURNED + m.groupValues[3],
                )
            }.joinToString("\n")
    }

    /**
     * The lines that turn the card over and that nothing else read: only the turning over is read from them, as the other
     * things they do may have been.
     */
    private fun turnLines(w: WinCard, text: String) {
        readMarks(w, text)
        for (raw in text.split('\n')) {
            val line = ownName(w, raw.replace(reminder, "").trim()).replace(anyAbilityWord, "").replace(Regex("\"[^\"]*\""), "").replace(" with  Then", ". Then")
            val at = Regex("turn this over|return this turned", I).find(line) ?: continue
            if (line.startsWith(TURNED) || chapterLine.containsMatchIn(raw.trim())) continue
            val a = Ability()
            val colon = line.indexOf(": ")
            if (colon in 1 until at.range.first && '.' !in line.substring(0, colon)) {
                // "Sacrifice three other creatures: …", "{T}, Discard your hand: …".
                val hand = Regex(",? ?discard your hand", I).find(line.substring(0, colon))
                val taps = abilityCost(line.substring(0, colon).replace(hand?.value ?: "\u0000", ""), a) ?: continue
                turnOnly(a, line.substring(colon + 2), w)
                if (hand != null) a.turnDiscard = ALL
                if (a.turn > 0 || a.parts.isNotEmpty()) if (taps) w.taps += a else w.activated += a
                continue
            }
            val m = Regex("^((?:when|whenever|at the beginning of) [^,]+), (.+)$", I).find(line) ?: continue
            turnOnly(a, m.groupValues[2], w)
            if (a.turn == 0 && a.parts.isEmpty()) continue
            val head = m.groupValues[1].lowercase().replace(Regex("^when "), "whenever ").replace(Regex("this [a-z]+ or "), "this creature or ")
            when {
                head.startsWith("at the beginning") -> (if ("second main phase" in head) w.postCombat else if ("each opponent" in head) continue else beginning(w, "$head,")).parts += a
                Regex("^whenever this [a-z]+ enters$").matches(head) -> w.onEnter.parts += a
                Regex("^whenever this [a-z]+ attacks$").matches(head) -> w.onAttack.parts += a
                Regex("^whenever this [a-z]+ deals combat damage to a player$").matches(head) -> w.onHit.parts += a
                head == "whenever a land you control enters" -> w.onLandfall.parts += a
                else -> {
                    val (on, found) = listOf(On.DIE to dieText, On.SACRIFICE to sacrificeText, On.ENTER to enterReaction).firstNotNullOfOrNull { (on, r) -> r.find("$head, x")?.let { on to it } } ?: continue
                    val at0 = if (on == On.SACRIFICE) 1 else 2
                    // "A non-Angel creature": any other one.
                    val words = found.groupValues[at0 + 1].replace(Regex("^non-?([a-z]+) creature"), "creature")
                    val who = whoOf(words, "other" in found.groupValues[at0], on != On.SACRIFICE && found.groupValues[1].isNotEmpty()) ?: continue
                    w.reactions += Reaction(on, who, found.groupValues[at0].startsWith("one or more") && on != On.DIE, a)
                }
            }
        }
        w.effects().forEach { it.freeze() }
    }

    /** The counters a card's turning over asks for. */
    private fun readMarks(w: WinCard, text: String) {
        if (w.markName != null || "turn this over" !in text && "return this turned" !in text) return
        w.markName = Regex("(?:or more|has no) named ([a-z]+) counters on (?:it|this)").find(ownName(w, text).lowercase())?.groupValues?.get(1)
        w.markName?.let { m -> Regex("enters with ([a-z]+) $m counters on it").find(text.lowercase())?.let { w.marksStart = number(it.groupValues[1]) } }
    }

    /** What an effect says about turning over, with the condition or the price it's behind, and nothing else. */
    private fun turnOnly(a: Ability, text: String, w: WinCard) {
        val whole = ifFirst.find(text)
        if (whole != null) {
            val need = needOf(whole.groupValues[1]) ?: return
            val part = Ability().also { it.need = need }
            turnOnly(part, whole.groupValues[2], w)
            if (part.turn > 0 || part.parts.isNotEmpty()) a.parts += part
            return
        }
        val sentences = text.split(Regex("(?<=\\.) "))
        val i = sentences.indexOfFirst { Regex("turn this over|return this turned", I).containsMatchIn(it) }
        if (i < 0) return
        val gate = gated(sentences[i])
        if (gate != null) {
            val part = Ability().also { it.need = gate.need }
            readEffect143(part, gate.text, w)
            if (part.turn > 0) a.parts += part
            return
        }
        val said = if (i > 0 && sentences[i].startsWith("If you do", true)) sentences[i - 1] + " " + sentences[i] else sentences[i]
        Regex("^you may pay ((?:\\{[^}x]+\\})+)\\. (?:when|if) you do", I).find(said)?.let { a.pay = ManaOddsCalc.cost(it.groupValues[1].uppercase()) }
        readEffect143(a, said, w)
        if (a.turn == 0) a.pay = null
    }

    /** Marks a line that is about turning over ("when this creature transforms into …"). */
    private const val TURNED = "\u0000turned: "

    /** The lines about turning over, day and night, taken out of the text. */
    private fun readTurnLines(w: WinCard, text: String): String {
        if (TURNED !in text && "night" !in text.lowercase()) return text
        return text.split('\n').filterNot { raw ->
            val low = raw.lowercase()
            val does = if (raw.startsWith(TURNED)) w.turnDoes to raw.removePrefix(TURNED) else
                Regex("^whenever day becomes night or night becomes day, (.+)$", I).find(raw.trim())?.let { w.onDayNight to it.groupValues[1] }
            if (does != null) {
                if (!unsure(does.second)) {
                    readAbility(does.first, does.second, w, full = true)
                    readAmount(does.first, does.second, w, null)
                    if (does.first.tokens > 0 && does.first.token == null) does.first.token = tokenKind(does.second)
                }
                return@filterNot true
            }
            if ("neither day nor night" in low && "becomes day" in low) { w.startsDay = true; return@filterNot true }
            false
        }.joinToString("\n")
    }

    private val turnTapText = Regex("tap (one|two|three|four|five|six|seven|eight) (?:other )?untapped ([a-z/ -]+?) you control\\. if you do,", I)
    private val turnExileText = Regex("^you may pay ((?:\\{[^}x]+\\})+) and exile ([a-z]+) cards from your graveyard$")
    private val markText = Regex("\\b(put|remove) (an?|one|two|three) ([a-z]+) counters? (?:on|from) (?:it|this [a-z]+)\\b")

    // Since 1.145: cards that can be played from either side.
    /** How a card's two sides go together: either one, or a spell first and the card later (or back into the library). */
    enum class Half { EITHER, ADVENTURE, OMEN, ROOM }

    /** What a craft ability costs and takes: at least [n] (or [all] it can find) of one of [kinds], on the battlefield or in the graveyard. */
    class Craft(val cost: ManaOddsCalc.Cost, val n: Int, val kinds: List<String>)

    private val aftermathText = Regex("^aftermath\\b.*$", setOf(I, RegexOption.MULTILINE))
    private val fuseText = Regex("^fuse\\b.*$", setOf(I, RegexOption.MULTILINE))
    private val disturbText = Regex("^disturb ((?:\\{[^}x]+\\})+)", setOf(I, RegexOption.MULTILINE))
    private val craftText = Regex("^craft with (.+?) ((?:\\{[^}x]+\\})+)", setOf(I, RegexOption.MULTILINE))
    private val unlockText = Regex("^when you unlock this door, (.+)$", I)
    private val fullyUnlock = Regex("^(?:[a-z ]{1,20} — )?(whenever .+? enters) and (whenever you fully unlock a room), (.+)$", I)
    private val unlockReaction = Regex("^whenever you fully unlock a room, (.+)$", I)
    private val laterReminder = Regex("\\s*\\((?:Then exile this card|Then shuffle this card|You may cast either half)[^)]*\\)")

    /** What an effect prepares or unlocks. */
    private fun readEffect145(a: Ability, text: String) {
        val low = text.lowercase()
        if ("prepared" in low && Regex("\\b(?:this creature|it) becomes prepared").containsMatchIn(low)) a.prepare = true
        if ("unlock" in low && Regex("\\bunlock a (?:locked )?door of (?:up to one )?(?:target|a) room you control").containsMatchIn(low)) a.unlock = true
    }

    /** "Craft with two creatures {4}{B}{B}": null when the materials aren't known here. */
    private fun craftOf(text: String): Craft? {
        val m = craftText.find(text) ?: return null
        val words = m.groupValues[1].lowercase().trim()
        val at = Regex("^(?:(one|two|three|four|five|six)( or more)? ?)?(.*)$").find(words)!!
        val n = at.groupValues[1].takeIf { it.isNotEmpty() }?.let(::number) ?: 1
        val kind = at.groupValues[3].trim()
        val kinds = when {
            kind.isEmpty() -> listOf("permanent")
            Regex("^[a-z]+$").matches(kind) -> listOf(if (n > 1 || at.groupValues[2].isNotEmpty()) kind.removeSuffix("s") else kind)
            else -> return null
        }
        return Craft(ManaOddsCalc.cost(m.groupValues[2]), n, kinds)
    }

    /**
     * A card with two sides that can each be cast (since 1.145): the front as the card itself, with the other side, both
     * at once (fuse), the one only cast from the graveyard, the spell of a prepared creature or the other door of a Room.
     * Null for any other card. A side that turns over does that as well.
     */
    private fun halves(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>): WinCard? {
        val type = (c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types).split(" // ")
        val text = c.oracleText.orEmpty().split(CardInfo.FACE_BREAK)
        // A land with an adventure comes with just the adventure's cost.
        val costs = c.manaCost.orEmpty().split(" // ").map { it.trim() }.let { if (it.size == 1 && "Adventure" in type.last() && "Land" in type[0]) listOf("", it[0]) else it }
        if (type.size != 2 || text.size != 2 || costs.size != 2 || costs[1].isEmpty()) return null
        fun isLand(t: String) = "Land" in t.substringBefore(" — ").split(' ')
        if (isLand(type[1]) || costs[0].isEmpty() && !isLand(type[0])) return null
        val adventure = "Adventure" in type[1]
        val omen = "Omen" in type[1]
        val room = "Room" in type[1]
        val after = aftermathText.containsMatchIn(text[1])
        val prepares = "prepared" in text[0].lowercase() && "Creature" in type[0]
        val stats = c.backStats?.takeIf { '/' in it }
        // A creature whose size isn't known yet can't be compared with the front.
        if ("Creature" in type[1] && stats == null) return null
        val names = c.name.split(" // ")
        val produced = { side: String -> if ("add" in side.lowercase()) c.producedMana else "" }
        fun door(t: String) = if (!room) t else t.split('\n').joinToString("\n") { it.replace(unlockText, "When this enchantment enters, $1") }
        fun shut(t: String) = t.split('\n').filterNot { unlockText.containsMatchIn(it.trim()) }
        val both = !adventure && !omen && !prepares && "Creature" !in type[0] && (room || after || (type[0] + type[1]).let { "Instant" in it || "Sorcery" in it })
        fun side(i: Int, said: String) = c.copy(
            name = if (i == 0) c.name else names.getOrElse(1) { names[0] },
            typeLine = type[i], types = type[i].substringBefore(" — "), manaCost = costs[i],
            // A split card's mana value is that of both halves; on the stack each has its own.
            cmc = if (i == 0 && !both) c.cmc else ManaOddsCalc.cost(costs[i]).manaValue.toDouble(),
            producedMana = produced(text[i]), oracleText = said, backStats = null,
            powerToughness = if (i == 0) c.powerToughness else stats, loyalty = if (i == 0) c.loyalty else c.backStats?.takeIf { it.isNotEmpty() && '/' !in it },
        )
        val texts = text.map { door(it.replace(laterReminder, "").replace(fuseText, "").replace(aftermathText, "").trim()) }
        val enters = Regex("^.+ enters prepared\\b.*$", RegexOption.MULTILINE)
        val turned = if (both || adventure || omen || prepares) null else sides(c)?.let { turned(it, own, lands, comboKeys) }
        val w = turned ?: classify(side(0, if (prepares) texts[0].replace(enters, "").trim() else texts[0]), own, lands, comboKeys)
        val o = classify(side(1, texts[1]), own, lands, comboKeys)
        o.front = w
        o.side2 = true
        when {
            prepares -> { w.prepared = o; w.entersPrepared = enters.containsMatchIn(texts[0]) }
            after -> w.after = o
            else -> {
                w.other = o
                w.half = if (adventure) Half.ADVENTURE else if (omen) Half.OMEN else if (room) Half.ROOM else Half.EITHER
                for (x in listOf(w, o)) { x.sideEnter = enterWorth(x); x.side = sideWorth(x) - x.sideEnter }
            }
        }
        if (text.any { fuseText.containsMatchIn(it) }) {
            val cost = costs.joinToString("")
            w.fused = classify(side(0, texts.joinToString("\n")).copy(manaCost = cost, cmc = ManaOddsCalc.cost(cost).manaValue.toDouble()), own, lands, comboKeys).also { it.front = w; it.side2 = true }
        }
        if (room) {
            w.whole = classify(side(0, text.flatMap { shut(it.replace(laterReminder, "").trim()) }.joinToString("\n")).copy(cmc = c.cmc), own, lands, comboKeys).also {
                it.front = w
                it.side = sideWorth(it)
            }
            for ((x, t) in listOf(w to text[0], o to text[1])) for (line in t.split('\n')) unlockText.find(line.replace(reminder, "").trim())?.let { wayDoes(x.onUnlock, it.groupValues[1], x) }
            for (x in listOf(w, o)) x.onUnlock.freeze()
        }
        // A land that went on an adventure is played later as just the land.
        if (w.land) w.alone = classify(side(0, texts[0]), own, lands, comboKeys).also { it.front = w }
        return w
    }

    // Since 1.144: morph, disguise, evoke and the like.
    /** What a face-down card is, as a word a card's text can ask for. */
    private const val FACE_DOWN = "facedown"
    private val NO_MANA = ManaOddsCalc.Card(ManaOddsCalc.Kind.SPELL, emptySet(), false, ManaOddsCalc.Cost(3, emptyList()), 0)
    private const val MANA = "((?:\\{[^}]+\\})+)"
    private val wayWords = Regex(
        "^(?:(?:mega)?morph|disguise|evoke|warp|impending|suspend|foretell|plot|prototype|offspring|bestow|mutate|level up|embalm|eternalize|encore)\\b ?(?:\\d+|x)?(?:—| ?\\{)|" +
            "face-down|face up|suspended|time counter|manifest", setOf(I, RegexOption.MULTILINE),
    )
    private val wayLine = Regex("^(morph|megamorph|disguise|evoke|warp|foretell|plot|bestow|mutate|level up|embalm|eternalize|encore|offspring) ?—?(.+)$", I)
    private val timedLine = Regex("^(impending|suspend) (\\d+|x)—$MANA(?:\\. x can't be 0\\.)?$", I)
    private val prototypeLine = Regex("^prototype $MANA — (\\d+)/(\\d+)$", I)
    private val levelLine = Regex("^level (\\d+)(?:-\\d+|\\+)$", I)
    private val upLine = Regex("^(?:when|as) this [a-z]+ (enters or )?is turned face up, (.+)$", I)
    private val downLessText = Regex("^(the first )?facedown (?:creature )?spells? you cast (?:each turn )?costs? \\{(\\d+)\\} less", I)

    /** What a way of playing a card costs, or null when something of it isn't known here. */
    private fun wayCost(text: String): WayCost? {
        val t = text.trim().replace(Regex("\\. This cost is reduced by .+$", I), "").removeSuffix(".")
        Regex("^$MANA(?:, (.+))?$", I).find(t)?.let { m ->
            val more = m.groupValues[2].lowercase()
            return WayCost(ManaOddsCalc.cost(m.groupValues[1]), if (more == "discard a card") 1 else if (more.isEmpty() || Regex("^pay \\d+ life$").matches(more)) 0 else return null, life = lifePaid(more))
        }
        val free = ManaOddsCalc.Cost(0, emptyList())
        val low = t.lowercase()
        return when {
            low == "discard a card" -> WayCost(free, discard = 1)
            Regex("^pay \\d+ life$").matches(low) -> WayCost(free, life = lifePaid(low))
            else -> Regex("^reveal a ([a-z]+) card in your hand$").find(low)?.let { m -> COLOUR_LETTERS[m.groupValues[1]] }?.let { WayCost(free, show = it) }
        }
    }

    /** The 2/2 a card is while it's face down. */
    private fun faceDown(w: WinCard): WinCard = WinCard(FACE_DOWN, NO_MANA, ManaOddsCalc.Cost(3, emptyList()), 0).also {
        it.creature = true
        it.power = 2
        it.toughness = 2
        it.types = setOf("Creature")
        it.subtypes = setOf(FACE_DOWN)
        it.front = w
        it.back = w
        it.side = 4
    }

    /** What the turning up of a card, or something that isn't the battlefield, sets off. */
    private fun wayDoes(a: Ability, text: String, w: WinCard) {
        if (unsure(text)) return
        readAbility(a, text, w, full = true)
        readAmount(a, text, w, null)
        if (a.tokens > 0 && a.token == null) a.token = tokenKind(text)
        Regex("^add ((?:\\{[wubrgc]\\})+)\\.?$", I).find(text)?.let { a.addMana = manaOf(it.groupValues[1].lowercase()) }
        Regex("^put (a|an|two|three|four|five|six) \\+1/\\+1 counters? on (?:it|this creature)\\.?$", I).find(text)?.let { a.selfCounters = number(it.groupValues[1]) }
    }

    /**
     * A card that can be played face down, for another cost or from somewhere else (since 1.144): read without those lines,
     * with what each of them makes of it. Null for any other card.
     */
    private fun ways(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>): WinCard? {
        val text = c.oracleText.orEmpty()
        if (!wayWords.containsMatchIn(text) || " // " in (c.typeLine ?: c.types) || CardInfo.FACE_BREAK in text) return null
        val lines = text.split('\n')
        val plain = lines.map { it.replace(reminder, "").trim() }
        val clean = plain.map {
            it.replace(Regex("[Ff]ace-down permanent"), "$FACE_DOWN creature").replace(Regex("[Ff]ace-down"), FACE_DOWN)
                .replace("Whenever you turn a permanent face up,", "Whenever a permanent you control is turned face up,")
                .replace(Regex("(^Whenever you cast [^,.]*) from your hand(?=, manifest)"), "$1")
        }
        val keep = ArrayList<String>()
        val levelAt = clean.indexOfFirst { levelLine.matches(it) }
        val self = Regex("(?:${Regex.escape(c.name)}|${Regex.escape(c.name.substringBefore(','))})(?![\\w'-])")
        val todo = ArrayList<(WinCard) -> Unit>()
        var level: Pair<Int, ArrayList<String>>? = null
        val levels = ArrayList<Pair<Int, ArrayList<String>>>()
        var type = c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types
        fun read(with: List<String>, change: (StatsCard) -> StatsCard = { it }) = classify(change(c.copy(oracleText = with.joinToString("\n"))), own, lands, comboKeys)
        fun WinCard.of(w: WinCard) = also { it.front = w }
        val notBestowed by lazy { keep.filterNot { it.startsWith("enchanted creature", ignoreCase = true) } }
        for ((i, line) in clean.withIndex()) {
            val said = line.replace(self, "this creature")
            if (levelAt in 0..i) {
                val at = levelLine.find(line)
                if (at != null) level = (at.groupValues[1].toInt() to ArrayList<String>()).also { levels += it } else level!!.second += line
                continue
            }
            val m = wayLine.find(line)
            if (m != null && (line.contains('{') || line.contains('—')) && "Land" !in type) {
                val word = m.groupValues[1].lowercase()
                // X is nothing for what's turned up, but a card cast for X does nothing without it.
                val cost = if ("{X}" in m.groupValues[2] && !word.endsWith("morph") && word != "disguise") null else wayCost(m.groupValues[2])
                if (word.endsWith("morph") || word == "disguise") {
                    todo.add { w -> w.down = faceDown(w); w.downCast = true; w.up = cost; w.megamorph = word == "megamorph" }
                    continue
                }
                if (cost != null && (cost.discard == 0 || word == "embalm" || word == "eternalize")) {
                    val mana = cost.mana
                    val does: (WinCard) -> Unit = when (word) {
                        "evoke" -> { w -> w.evoke = mana }
                        "warp" -> { w -> w.warp = mana }
                        "foretell" -> { w -> w.foretell = mana }
                        "plot" -> { w -> w.plot = mana }
                        "mutate" -> { w -> w.mutate = mana }
                        "level up" -> { w -> w.levelCost = mana }
                        "encore" -> { w -> w.encore = mana }
                        "embalm" -> { w -> w.again = cost to read(keep) { it.copy(typeLine = type.replace("— ", "— Zombie ")) } }
                        "eternalize" -> { w -> w.again = cost to read(keep) { it.copy(typeLine = type.replace("— ", "— Zombie "), powerToughness = "4/4") } }
                        "offspring" -> { w -> w.kick = mana; w.offspring = read(keep) { it.copy(powerToughness = "1/1") } }
                        // The Aura it is while it's bestowed.
                        else -> { w -> w.bestow = mana to read(listOf("Enchant creature") + keep) { it.copy(typeLine = "Enchantment — Aura", powerToughness = null) }.of(w) }
                    }
                    todo.add(does)
                    continue
                }
            }
            val timed = timedLine.find(line)
            if (timed != null) {
                val n = timed.groupValues[2].toIntOrNull() ?: 0
                val mana = ManaOddsCalc.cost(timed.groupValues[3])
                if (timed.groupValues[1].equals("suspend", true)) todo.add { w -> w.suspend = n to mana; w.noCost = c.manaCost.isNullOrEmpty() }
                else todo.add { w ->
                    w.impendingTime = n
                    w.impending = mana to read(keep) { it.copy(typeLine = type.replace(" Creature", "").substringBefore(" — "), powerToughness = null) }.of(w)
                }
                continue
            }
            val small = prototypeLine.find(line)
            if (small != null) {
                todo.add { w ->
                    val mana = ManaOddsCalc.cost(small.groupValues[1])
                    w.prototype = mana to read(keep) { it.copy(manaCost = small.groupValues[1], cmc = mana.manaValue.toDouble(), powerToughness = small.groupValues[2] + "/" + small.groupValues[3]) }.of(w)
                }
                continue
            }
            val up = upLine.find(said)
            if (up != null) {
                if (up.groupValues[1].isNotEmpty()) keep += "When this creature enters, ${up.groupValues[2]}"
                todo.add { w -> wayDoes(w.turnDoes, up.groupValues[2], w) }
                continue
            }
            val on = tickLine.find(said)
            if (on != null) {
                val head = on.groupValues[1].lowercase()
                todo.add { w ->
                    val a = when {
                        "mutates" in head -> Ability()
                        "plotted" in head -> w.onPlot
                        "last" in head -> w.onLastTick
                        else -> w.onTick
                    }
                    wayDoes(a, on.groupValues[2], w)
                    if ("mutates" in head && a.anyNow()) w.onMutate += a
                }
                continue
            }
            val less = downLessText.find(line)
            if (less != null) {
                todo.add { w -> w.downLess = less.groupValues[2].toInt(); w.downLessFirst = less.groupValues[1].isNotEmpty() }
                continue
            }
            if (dreadHand.containsMatchIn(line)) {
                todo.add { w -> w.dreadToHand = true }
                continue
            }
            val again = suspendsAgain.find(said)
            if (again != null) todo.add { w -> w.suspendAgain = number(again.groupValues[1]) }
            val rest = if (again != null) said.substring(0, again.range.first).trim() else line
            if (rest.isNotEmpty()) keep += rest
        }
        if (levels.isNotEmpty() && clean.none { it.startsWith("level up", ignoreCase = true) }) return null
        // Only its reminder text, or something else about counters: read as always.
        if (todo.isEmpty() && clean == plain) return null
        val bestowed = clean.any { it.startsWith("bestow", ignoreCase = true) }
        val w = read(if (bestowed) notBestowed else keep)
        todo.forEach { it(w) }
        for ((n, said) in levels) {
            val size = said.firstOrNull { Regex("^\\d+/\\d+$").matches(it) }
            w.levels += n to read(keep + said.filter { it != size }) { it.copy(powerToughness = size ?: it.powerToughness) }.of(w)
        }
        w.up?.let { w.side = sideWorth(w) }
        w.effects().forEach { it.freeze() }
        return w
    }

    private val tickLine = Regex(
        "^(whenever this creature mutates|when this (?:card|creature) becomes plotted|when(?:ever)? (?:a time counter is removed|you remove a time counter|the last time counter is removed) " +
            "from this card while it's exiled), (.+)$", I,
    )
    private val suspendsAgain = Regex("(?:^| )exile this creature with (two|three|four|five) time counters on it\\.?$", I)
    private val dreadHand = Regex("^whenever you manifest dread, put a card you put into your graveyard this way into your hand", I)

    /** Two creature cards that mutated together: [top]'s name, type and size with all the abilities of both. */
    private fun merge(top: WinCard, under: WinCard, own: Set<Char>, lands: List<StatsCard>): WinCard? {
        val a = top.stats ?: return null
        val b = under.stats ?: return null
        val name = Regex("(?:${Regex.escape(b.name)}|${Regex.escape(b.name.substringBefore(','))})(?![\\w'-])")
        fun lines(c: StatsCard) = c.oracleText.orEmpty().split('\n').filterNot { it.startsWith("Mutate {") }
        val both = a.copy(oracleText = (lines(a) + lines(b).map { it.replace(name, "this creature") }).filter { it.isNotBlank() }.joinToString("\n"))
        return classify(both, own, lands, emptySet()).also { it.stats = both }
    }

    private val diesText = Regex("^when this [a-z]+ dies, (.+)$", I)
    private val theirUpkeep = Regex("^at the beginning of each opponent's upkeep, (.+)$", I)
    private val entersText = Regex("^when(?:ever)? this [a-z]+ enters(?: or attacks)?, (.+)$", I)
    private const val NUMBER = "(a|an|one|two|three|four|five)"
    private val manifestTop = Regex("\\b(?:manifest|cloak) the top (?:$NUMBER )?cards? of your library(?:, then put $NUMBER \\+1/\\+1 counters? on it)?", I)
    private val manifestDread = Regex("\\bmanifest dread( twice)?(?! x times)(?:, then put $NUMBER \\+1/\\+1 counters?[^.]*? on that creature)?", I)

    /** What an effect puts face down onto the battlefield or turns up. Since 1.144. */
    private fun readEffect144(a: Ability, text: String) {
        val low = text.lowercase()
        if ("manifest" !in low && "cloak" !in low && "face up" !in low) return
        // Those that go away for it, once.
        if ("return this creature to its owner's hand" in low || "shuffle enchanted" in low) return
        val top = manifestTop.find(text)
        val dread = manifestDread.find(text)
        when {
            top != null -> { a.manifest = top.groupValues[1].ifEmpty { "one" }.let(::number); if (top.groupValues[2].isNotEmpty()) a.manifestCounters = number(top.groupValues[2]) }
            dread != null -> { a.dread = true; a.manifest = if (dread.groupValues[1].isNotEmpty()) 2 else 1; if (dread.groupValues[2].isNotEmpty()) a.manifestCounters = number(dread.groupValues[2]) }
            Regex("look at the top \\w+ cards of your library[.,] (?:cloak|manifest) (one|two) of (?:them|those cards)").containsMatchIn(low) -> { a.manifest = if (" two of " in low) 2 else 1 }
            Regex("(?:^|\\W)(?:cloak|manifest) a card from your hand").containsMatchIn(low) -> a.manifestHand = 1
        }
        if (a.manifest > 0) {
            if (a.manifestCounters > 0) { a.selfCounters = 0; a.itCounters = 0; a.countersTarget = 0 }
            a.manifestGear = Regex("attach this [a-z]+ to (?:it|that creature)").containsMatchIn(low)
        }
        if (Regex("\\bturn (?:a|target) (?:facedown )?(?:creature|permanent)(?: you control)? face up").containsMatchIn(low)) a.turnUp = true
    }

    /** What an effect does to its own card: turning it over, named counters, day and night. Since 1.143. */
    private fun readEffect143(a: Ability, text: String, w: WinCard) {
        val low = ownName(w, text).lowercase()
        w.markName?.let { name ->
            markText.findAll(low).forEach { m -> if (m.groupValues[3] == name) a.marks += number(m.groupValues[2]) * if (m.groupValues[1] == "put") 1 else -1 }
            if (Regex("remove (?:them|those counters|all of them)\\b").containsMatchIn(low)) a.clearMarks = true
        }
        if (" if " !in " $low") Regex("\\bit becomes (day|night)\\b").find(low)?.let { a.becomes = if (it.groupValues[1] == "day") DAY else NIGHT }
        val at = Regex("turn this over|return this turned( tapped)?").find(low) ?: return
        val sentence = low.substring(0, at.range.last + 1).substringAfterLast(". ")
        // Anything else it depends on isn't known, so it doesn't turn.
        val paid = Regex("^(?:if|when) you do, ").containsMatchIn(sentence)
        if (" if " in " " + sentence.replace(Regex("^(?:if|when) you do, "), "") || " unless " in low || "otherwise" in sentence || " flip" in low) return
        if (paid) {
            val before = low.substringBefore(". " + sentence)
            when {
                a.pay != null && Regex("^\\s*you may pay (?:\\{[^}]+\\})+$").matches(before) || a.sacFirst != null -> Unit
                turnExileText.containsMatchIn(before) -> turnExileText.find(before)!!.let { m ->
                    a.pay = ManaOddsCalc.cost(m.groupValues[1].uppercase())
                    a.turnExile = number(m.groupValues[2])
                }
                Regex("^you may discard a card$").matches(before) -> a.turnDiscard = 1
                turnTapText.containsMatchIn(low) -> turnTapText.find(low)!!.let { m ->
                    a.turnTap = number(m.groupValues[1])
                    a.turnTapWho = Who(m.groupValues[2].split(Regex(" and/or | or | and ")).map { listOf(singular(it.trim())) })
                }
                else -> return
            }
        }
        a.turn = if (low[at.range.first] == 't') TURN else RETURN
        a.turnMay = paid || "you may " in sentence
        a.turnTapped = at.groupValues[1].isNotEmpty()
        a.turnUntap = "then untap it" in low
    }

    /** Roughly what a side is worth on the battlefield, to choose whether to turn it over. */
    private fun enterWorth(w: WinCard): Int = 3 * w.drainOnce + w.oneOnce + w.tokensOnce + 2 * w.drawOnce + 3 * w.overrun + w.pump + w.artifactsOnce + w.treasuresOnce +
        (if (w.token?.per != null) 3 * w.tokensOnceCount else 0) + w.ritualMana + 2 * w.extraLandsNow + w.onEnter.all().sumOf(::effectScore)

    private fun sideWorth(w: WinCard): Int = modeScore(w) + (if (w.creature) 2 * w.power * (if (w.double) 2 else 1) + (if (w.flying) 1 else 0) else 0) +
        (if (w.planeswalker) 6 + w.loyalty / 2 else 0) + (if (w.land || w.mana.kind in setOf(ManaOddsCalc.Kind.ROCK, ManaOddsCalc.Kind.CREATURE)) 3 * w.mana.amount.coerceAtLeast(1) else 0) +
        (if (w.manaPer != null || w.manaCount != null) 6 else 0) + 3 * w.lords.size + 3 * (w.reactions.size + w.twice.size + w.onCast.size + w.enterDoes.size)

    /** A spell // land card (Malakir Rebirth): a land on its back face only. Since 1.62. */
    private fun spellFace(c: StatsCard): Boolean {
        val type = c.typeLine?.takeIf { it.isNotEmpty() } ?: c.types
        return " // " in type && "Land" !in type.substringBefore(" // ").substringBefore(" — ").split(' ')
    }

    /**
     * The text with only the best of a "choose one" or "choose two" block's modes (since 1.62): each mode is read on its
     * own and scored by what it does ([modeScore]). "Choose one or more" keeps them all.
     */
    private fun chooseModes(c: StatsCard, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>, text: String, w: WinCard): String {
        val lines = text.split('\n')
        chooseBoth(c, own, lands, comboKeys, lines, w)?.let { return it }
        val i = lines.indexOfFirst { modeHeader.containsMatchIn(it.trim()) }
        if (i < 0) return text
        // Since 1.142 a trigger's or an ability's modes all stay: the choice is made when it happens.
        if (w.permanent) {
            val trial = WinCard(w.name, w.mana, w.cost, w.manaValue)
            trial.creature = w.creature
            trial.permanent = true
            if (choiceSlot(trial, lines[i].trim()) != null) return text
        }
        var end = i + 1
        while (end < lines.size && lines[end].trim().startsWith("•")) end++
        val modes = lines.subList(i + 1, end)
        val picks = if (modeHeader.find(lines[i].trim())!!.groupValues[1].equals("two", true)) 2 else 1
        if (modes.size <= picks) return text
        fun with(kept: List<String>) = (lines.subList(0, i + 1) + kept + lines.subList(end, lines.size)).joinToString("\n")
        val each = modes.associateWith { m -> classify(c.copy(oracleText = with(listOf(m))), own, lands, comboKeys) }
        val best = modes.sortedByDescending { m -> modeScore(each.getValue(m)) }.take(picks).toSet()
        // Since 1.142 the choice is made when it's cast: all modes, or the pairs of the ones that do something.
        if (!w.permanent) {
            val some = modes.filter { modeScore(each.getValue(it)) > 0 }
            w.modeCards = if (picks == 1) some.map { each.getValue(it) } else some.take(4).flatMapIndexed { k, a -> some.take(4).drop(k + 1).map { b -> listOf(a, b) } }
                .map { pair -> classify(c.copy(oracleText = with(pair)), own, lands, comboKeys) }
        }
        return with(modes.filter { it in best })
    }

    /** What a card (one mode of it) does, roughly, to pick the best modes. Since 1.62. */
    private fun modeScore(w: WinCard): Int = 3 * (w.drainOnce + w.drainTurn) + w.oneOnce + w.oneTurn + w.tokensOnce + 2 * w.tokensTurn +
        2 * (w.drawOnce + w.drawTurn) + 3 * (w.overrun + w.anthem) + w.pump + (if (w.pumpDouble) 6 else 0) + (if (w.teamDouble) 8 else 0) + (if (w.pumpX) 3 else 0) +
        // A token that grows (Urza's Command's Construct) is worth more than its 0 power.
        (if (w.token?.per != null) 3 * w.tokensOnceCount else 0) + w.artifactsOnce + 2 * w.artifactsTurn + w.treasuresOnce + 3 * (w.scaled.size + w.castTriggers.size + w.enterTriggers.size) +
        (if (w.mana.kind == ManaOddsCalc.Kind.RAMP) 2 else 0) + w.ritualMana + 2 * (w.extraLands + w.extraLandsNow) +
        w.effects().sumOf(::effectScore)

    private fun effectScore(a: Ability): Int =
        (if (a.any152 || a.any153) 4 else 0) + 2 * a.draw + 3 * a.drainEach + a.drainOne + a.tokens * maxOf(1, a.token?.power ?: 1) + a.treasures + a.artifacts + (2 + a.manifestCounters) * (a.manifest + a.manifestHand) +
            4 * a.reanimate.coerceAtMost(3) + 4 * a.copies + 3 * a.flicker + 2 * a.toHand + 2 * a.landRamp + a.made.values.sum() + a.proliferate +
            // Since 1.70: spree and "dies" modes. Since 1.124: Saw in Half's two copies, Planar Genesis's land.
            (if (a.extraCombat) 6 else 0) + a.lootDraw + (if (a.strike > 0) 5 else 0) + (if (a.powerTimes > 0) 5 else 0) + (if (a.wheel > 0) 6 else 0) + (if (a.freeDefender > 0) 1 else 0) + (if (a.crown) 6 else 0) + (if (a.initiative) 8 else 0) + 3 * a.venture + 2 * a.countersAll + (if (a.sawInHalf) 8 else 0) + 2 * a.digLand +
            // Since 1.142.
            (if (a.search != null) 4 else 0) + 2 * a.landsToHand + (if (a.copyWho != null) 4 else 0) + a.bestPump + (if (a.bestHaste) 1 else 0) + (if (a.teamHaste) 2 else 0) + (if (a.freeCast > 0) 4 else 0) +
            // Since 1.140.
            (if (a.amount != null) 3 else 0) + a.itCounters + a.itPump + 2 * (a.attackersCounters + a.attackersPump) + 10 * a.extraTurns + (if (a.drawGreatest) 6 else 0) + (if (a.pumpGreatest) 6 else 0) + (if (a.doubleAll) 4 else 0)

    /** How much the card does so far, to tell whether a mode of a "choose one" trigger read as something. Since 1.124. */
    private fun readScore(w: WinCard): Int = modeScore(w) + w.landfallTokens + w.landfallMana + w.landfallTargetCounters +
        w.landfallProliferate + w.madeLandfall.values.sum() + w.enterTriggers.size + w.kindTriggers.size +
        (if (w.landfallCounters != null) 1 else 0) + (if (w.landfallToken != null) 1 else 0)

    private val leavesTokenText = Regex("when (?:this \\w+|[^,.]+) is put into a graveyard from the battlefield, create (?:a|an) (?:tapped )?(\\d+)/\\d+")

    /** What sacrifice decks and X spells need (since 1.54). */
    private fun readSacrifice(w: WinCard, cost: String) {
        val t = w.text
        w.abilityHaste = "activate abilities of creatures you control as though those creatures had haste" in t
        w.untapsOwn = w.aura && "untap enchanted creature" in t
        w.untapsOther = Regex("untap (?:up to one )?target (?:legendary )?creature").containsMatchIn(t)
        w.copiesAbilities = "has all activated abilities of creatures you control" in t
        w.artifactDrain = Regex("whenever an artifact you control is put into a graveyard from the battlefield, target opponent loses life equal to (?:this creature's|its) power").containsMatchIn(t)
        w.fabricate = Regex("fabricate (\\d+)").find(t)?.groupValues?.get(1)?.toInt() ?: 0
        w.landLeavesToken = Regex("whenever a land you control is put into a graveyard from the battlefield, create (?:a|an) (\\d+)/").find(t)?.groupValues?.get(1)?.toInt() ?: 0
        w.landSacToken = Regex("whenever you sacrifice a land, create (?:a|an) (?:tapped )?(\\d+)/").find(t)?.groupValues?.get(1)?.toInt() ?: 0
        w.sacCounters = "sacrifices another permanent, put a +1/+1 counter on each creature you control" in t
        // The same lines aren't also a reaction (since 1.141).
        fun about(r: Reaction, word: String) = r.who.kinds.any { word in it }
        w.reactions.removeAll { r -> w.artifactDrain && about(r, "artifact") || w.landLeavesToken + w.landSacToken > 0 && about(r, "land") || w.sacCounters && r.on == On.SACRIFICE }
        w.liquimetal = Regex("target (?:nonland )?permanent becomes an artifact in addition").containsMatchIn(t)
        w.stun = Regex("enters tapped with (\\w+) stun counters").find(t)?.let { number(it.groupValues[1]) } ?: 0
        w.xEach = !w.permanent && "{X}" in cost &&
            Regex("each opponent loses x life|deals x damage to each of up to three targets|deals x damage to each opponent").containsMatchIn(t)
        w.copiesFirst = "whenever you cast your first instant or sorcery spell each turn, copy that spell" in t
        w.xs = Regex("\\{X\\}").findAll(cost).count()
        if ("{X}" in cost) {
            // Since 1.152.
            if (!w.permanent && !w.xEach) xBurnText.find(t)?.let { m ->
                w.xOne = when (m.groupValues[1]) { "five times " -> 5; "three times " -> 3; "twice " -> 2; else -> 1 }
                if ("up to x targets" in m.value) w.xTargets = 3
                if ("each of them" in m.value) { w.xKick = "multikicker {1}" in t; if (!w.xKick) w.xOne = 0 }
            }
            if (!w.permanent && w.xOne > 0 && "target player draws x cards" in t) w.xDraw = 1
            if (!w.permanent && Regex("^(?:• )?(?:you gain x life and |you |target player |each player )?draws? x cards(?!, where)", RegexOption.MULTILINE).containsMatchIn(t)) w.xDraw = 1
            if (w.permanent && Regex("when you cast this spell, you gain half x life and draw half x cards").containsMatchIn(t) || Regex("put x \\+1/\\+1 counters on (?:him|her|it|this creature)\\. then draw half x cards").containsMatchIn(t)) w.xDraw = 2
            if (Regex("reveal the top x cards of your library\\. you may put any number of permanent cards with mana value x or less from among them onto the battlefield").containsMatchIn(t)) w.xWave = true
            if (Regex("reveal cards from the top of your library until you reveal x land cards\\. put those land cards onto the battlefield").containsMatchIn(t)) w.xLands = true
            if ("x can't be greater than the number of players" in t) w.xCap = 4
            if (w.creature && "put x +1/+1 counters on" in t && w.xDraw == 2) w.xCounters = 1
        }
        if ("{X}" in cost) xTokens.find(t)?.let { m ->
            w.xTokens = m.groupValues[1].toIntOrNull() ?: 0
            w.xToken = tokenKind(t.substring(m.range.first))
            // "If X is 5 or more, destroy all other creatures" (Martial Coup): kept under 5.
            if (Regex("if x is (\\d+) or more, destroy all other creatures").containsMatchIn(t)) w.xCap = 4
            if (w.xTokens == 0) w.xTokens = 1
        }
    }

    private val xBurnText = Regex("deals (five times |three times |twice )?x damage (?:to any target|to target (?:player|opponent)|divided (?:evenly|as you choose)[^.]* among (?:any number of targets|one or more targets|any number of target creatures and/or players)|to each of up to x targets|to each of them)|target (?:player|opponent) loses (twice )?x life")

    /** What the win turn reads since 1.55 from the whole text. */
    private fun read55(w: WinCard, text: String) {
        val t = w.text
        // A Station's gated "8+ | Flying" counts too (since 1.124).
        w.flying = w.flying || Regex("^flying\\b", setOf(I, RegexOption.MULTILINE)).containsMatchIn(text)
        // Keywords anywhere on a keyword line ("Flying, myriad" on Battle Angels of Tyr; since 1.128).
        w.myriad = keyword("myriad").containsMatchIn(text)
        if ("nonlegendary artifact creatures you control have myriad" in t) w.myriadFor = "artifact"
        // Since 1.128: melee and battle cry, Skyhunter Strike Force's lieutenant, Niko's Shards, Panharmonicon.
        w.melee = keyword("melee").containsMatchIn(text)
        w.battleCry = keyword("battle cry").containsMatchIn(text)
        if (Regex("\\bother creatures you control have melee\\b").containsMatchIn(t)) {
            w.meleeOthers = true
            w.meleeNeedsCommander = "as long as you control your commander" in t
        }
        Regex("\\bcreate (\\w+) shard tokens?\\b").find(t)?.let { w.shardsOnce = number(it.groupValues[1]).coerceAtLeast(1) }
        w.shardCopy = "shards you control become copies of it" in t
        w.panharmonicon = "if an artifact or creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time" in t
        backgroundPump.find(t)?.let { w.background = it.groupValues[1].toInt() }
        if ("nontoken creatures you control have riot" in t) w.hasteFor = "nontoken"
        if ("whenever a creature you control with flying enters, it gains haste" in t) w.hasteFor = "flying"
        if ("if you didn't cast it from your hand, it gains haste" in t) w.hasteFor = "cheated"
        if (w.cheaper.none { it.count != null }) affinity.find(t)?.let { m -> w.affinityFor = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim().removeSuffix("s") }
        if (Regex("^improvise\\b", RegexOption.MULTILINE).containsMatchIn(t)) w.affinityFor = "artifact"
        manaDraw.find(t)?.let { w.manaDrawAt = it.groupValues[1].toInt() }
        w.treasureDouble = "treasures you control have \"{t}, sacrifice this artifact: add two mana" in t
        w.treasureExtra = "if you would create one or more treasure tokens, instead create those tokens plus an additional treasure token" in t
        devotionText.find(t)?.let { m -> w.devotion = mapOf("white" to 'W', "blue" to 'U', "black" to 'B', "red" to 'R', "green" to 'G')[m.groupValues[1]] }
        if (w.devotion != null) { w.drainOnce = 0 }
        w.attachOnEnter = attachOnEnter.containsMatchIn(t)
        w.attachEntering = attachEntering.containsMatchIn(t)
        w.equipZero = "equipment you control have equip {0} as long as you control three or more artifacts" in t
        w.equipLess += equipLess.find(t)?.groupValues?.get(1)?.toInt() ?: 0
        w.firstEquipFree = "rather than pay the equip cost of the first equip ability you activate during each of your turns" in t
        w.crucible = "you may play lands from your graveyard" in t
        w.monument = "whenever you discard a card, choose one that hasn't been chosen this turn" in t
        castFromGraveyard.find(t)?.let { w.castFromGraveyard = it.groupValues[1].trim().ifEmpty { "creature" } }
        // Since 1.134: Serra Paragon, Banon.
        if (w.castFromGraveyard == null) Regex("cast a permanent spell with mana value (\\d+) or less from your graveyard", I).find(t)?.let { w.castFromGraveyard = "permanent:" + it.groupValues[1] }
        if (w.castFromGraveyard == null && Regex("cast a creature spell from among cards in your graveyard that were put there from anywhere other than the battlefield this turn", I).containsMatchIn(t)) w.castFromGraveyard = "fresh"
        Regex("^unearth ((?:\\{[^}]+\\})+)", setOf(I, RegexOption.MULTILINE)).find(t)?.let { w.unearthCost = ManaOddsCalc.cost(it.groupValues[1]) }
        selfFromGraveyard.find(t)?.let { w.selfFromGraveyard = it.groupValues[1] }
        flashback.find(text)?.let { m ->
            w.flashbackLife = lifePaid(m.groupValues[2])
            w.flashbackCost = if ("jump-start" in m.value.lowercase()) w.cost else ManaOddsCalc.cost(m.groupValues[1] + Regex("^(?:\\{[^}]+\\})+").find(m.groupValues[2])?.value.orEmpty())
        }
        w.entersAsCopy = enterCopy.containsMatchIn(t)
        // Since 1.142 a copy of any kind of permanent.
        Regex("enter as a copy of (?:any|an?|another)(?: other)? (.+?)(?: on the battlefield)?(?=[,.]| except|$)").find(t)?.let { m ->
            val who = whoOf(m.groupValues[1].removePrefix("another "), other = true) ?: return@let
            w.entersAsCopy = true
            if (who.kinds.none { it == listOf("creature") }) w.copyOf = who
        }
        w.copyReanimated = copyReanimated.containsMatchIn(t)
        w.demonstrate = Regex("^demonstrate\\b", RegexOption.MULTILINE).containsMatchIn(t)
        if (danse.containsMatchIn(t)) w.onEnter.flicker = maxOf(w.onEnter.flicker, 1)
        for (l in text.split('\n')) {
            val line = ownName(w, l.replace(reminder, "").trim()).replace(anyAbilityWord, "")
            diesText.find(line)?.let { if (!unsure(it.groupValues[1])) { readEffect144(w.onDeath, it.groupValues[1]); readEffect145(w.onDeath, it.groupValues[1]); readEffect149(w.onDeath, it.groupValues[1], w) } }
            theirUpkeep.find(line)?.let { m ->
                val a = Ability()
                if (!unsure(m.groupValues[1])) { readEffect144(a, m.groupValues[1]); readEffect145(a, m.groupValues[1]) }
                // Once for each opponent, all of them by our own upkeep.
                if (a.manifest > 0) { w.onUpkeep.manifest = a.manifest * OPPONENTS; w.onUpkeep.dread = a.dread }
            }
            val said = if (!w.permanent) line.removePrefix("•").trim() else entersText.find(line)?.groupValues?.get(1) ?: continue
            if (!unsure(said) && " when " !in " " + said.lowercase()) { readEffect144(w.onEnter, said); readEffect145(w.onEnter, said); readEffect149(w.onEnter, said, w) }
        }
        if (!w.permanent) {
            // A spell: what it does goes with what it does when cast.
            readAbility(w.onEnter, if (w.countedLines.isEmpty()) t else t.split('\n').filterNot { l -> w.countedLines.any { l.trim().lowercase().endsWith(it) } }.joinToString("\n"), w, full = false)
            // "Draw cards equal to the sacrificed creature's power" (since 1.141).
            if (w.castSac != null) readAmount(w.onEnter, t.split('\n').filterNot { "additional cost" in it.lowercase() }.joinToString("\n"), w, null)
        }
    }

    /** A token's kind from its words: "1/1 colorless Shrine enchantment creature token". */
    private fun tokenKind(line: String): TokenKind? {
        val m = tokenWords.find(line) ?: return null
        val words = m.groupValues[3].trim().split(' ').filter { it.isNotBlank() }
        val types = setOf("Creature") + words.filter { it.lowercase() in setOf("artifact", "enchantment") }.map { it.lowercase().replaceFirstChar(Char::uppercase) }
        val subtypes = words.filter { it.lowercase() !in colourWords && it.lowercase() !in setOf("artifact", "enchantment") }
            .map { w -> w.replaceFirstChar(Char::uppercase) }.toSet()
        val after = line.substring(m.range.last + 1).substringBefore('.').lowercase()
        val per = Regex("gets \\+1/\\+1 for each ([a-z]+)(?: (?:and/or|or|and) ([a-z]+))? you control").find(line.substring(m.range.first).substringBefore("\n"))?.groupValues?.drop(1)?.filter { it.isNotEmpty() }?.joinToString("|") { it.removeSuffix("s") }
        val haste = Regex("^[^\"]*\\bhaste\\b").containsMatchIn(after) || Regex("\\. (?:that token|those tokens|it) gains? haste", I).containsMatchIn(line.substring(m.range.first))
        return TokenKind(
            m.groupValues[1].toIntOrNull() ?: 0, types, subtypes, flying = "with flying" in after || "flying" in after.substringBefore(" and ").take(20), per = per, haste = haste,
            toughness = m.groupValues[2].toIntOrNull() ?: -1,
            lifelink = "lifelink" in after.substringBefore('"'),
            vigilance = "vigilance" in after.substringBefore('"'), defender = "with defender" in after || ", defender" in after || "and defender" in after, double = "double strike" in after.substringBefore('"'),
            toxic = Regex("with toxic (\\d+)").find(line.substring(m.range.first).lowercase())?.groupValues?.get(1)?.toInt() ?: 0,
        )
    }

    /** An effect that counts permanents ([per]); false when the line isn't one the win turn reads. Since 1.54. */
    private fun readScaled(w: WinCard, line: String, low: String, per: String, factor: Int, turn: Boolean, once: Boolean): Boolean {
        if (Regex("(?:this creature|${Regex.escape(w.name.lowercase())}) gets \\+1/\\+1 for each").containsMatchIn(low)) {
            w.powerPer = per
            return true
        }
        if ("becomes an x/x" in low && "land" in low) {
            w.animates = Scaled(Effect.TOKENS, true, per, factor)
            return true
        }
        if (!turn && !once) return false
        val what = when {
            pumpPerCreature.containsMatchIn(low) -> Scaled(Effect.PUMP, turn, per, factor)
            "each opponent loses x life" in low || "x damage to each opponent" in low || "each opponent loses life equal to the number" in low -> Scaled(Effect.DRAIN, turn, per, factor)
            Regex("deals? (?:x damage to (?:target player|any target|target opponent)|damage to (?:any target|target player|target opponent)[^.]*equal to the number)").containsMatchIn(low) ->
                Scaled(Effect.DRAIN, turn, per, factor, each = false)
            "token" in low && "create" in low -> Scaled(Effect.TOKENS, turn, per, factor, token = tokenKind(line))
            Regex("draws? (?:a card for each|x cards|cards equal to the number)").containsMatchIn(low) -> Scaled(Effect.DRAW, turn, per, factor)
            Regex("put x \\+1/\\+1 counters on each creature you control").containsMatchIn(low) -> Scaled(Effect.COUNTERS, turn, per, factor)
            else -> return false
        }
        w.scaled += what
        return true
    }

    /** "Whenever (this or) another Shrine you control enters, …": what it does. Since 1.54. */
    private fun readKindTrigger(w: WinCard, line: String, low: String): Boolean {
        val m = kindEnter.find(low) ?: return false
        val kind = m.groupValues[3]
        if (kind in setOf("creature", "land", "nontoken")) return false
        val self = m.groupValues[1] != "another " || " or another" in m.value
        val rest = line.substring(m.range.last + 1)
        val e = eachOpponent.find(rest)
        val o = oneOpponent.find(rest)
        val c = create.find(rest)
        val d = drawCards.find(rest)
        val per = perKindX.find(rest)?.groupValues?.get(1)?.lowercase()
        val eachAmount = e?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        val oneAmount = o?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        w.kindTriggers += KindTrigger(
            kind = kind,
            self = self,
            nontoken = m.groupValues[2].isNotEmpty(),
            drainEach = number(eachAmount),
            drainOne = if (e == null) number(oneAmount) else 0,
            token = c?.let { tokenKind(rest) },
            tokens = c?.let { number(it.groupValues[1]) } ?: 0,
            draw = d?.let { number(it.groupValues[1]) } ?: 0,
            counters = if (Regex("put a \\+1/\\+1 counter on each creature you control", RegexOption.IGNORE_CASE).containsMatchIn(rest)) 1 else 0,
            land = Regex("search your library for a basic land card, put it onto the battlefield", RegexOption.IGNORE_CASE).containsMatchIn(rest),
            treasures = artifactToken.find(rest)?.takeIf { it.groupValues[2].equals("treasure", true) }?.let { number(it.groupValues[1]) } ?: 0,
            perEach = per?.takeIf { eachAmount.equals("x", true) },
            perOne = per?.takeIf { e == null && oneAmount.equals("x", true) },
            made = artifactToken.findAll(rest).filter { !it.groupValues[2].equals("treasure", true) }.associate { it.groupValues[2].lowercase() to number(it.groupValues[1]) },
            selfCounters = if (Regex("put (?:a|two) \\+1/\\+1 counters? on (?:this creature|it\\b)", RegexOption.IGNORE_CASE).containsMatchIn(rest) &&
                !Regex("on each creature", RegexOption.IGNORE_CASE).containsMatchIn(rest)) 1 else 0,
            oncePerTurn = "only once each turn" in rest.lowercase(),
        )
        return true
    }

    private fun readArtifacts(w: WinCard, line: String) {
        val m = artifactToken.find(line) ?: return
        val low = line.lowercase()
        val n = number(m.groupValues[1])
        val kind = m.groupValues[2].lowercase()
        val t = if (kind == "treasure") n else 0
        fun add(map: HashMap<String, Int>) { map[kind] = (map[kind] ?: 0) + n }
        when {
            low.startsWith("landfall") || (low.startsWith("whenever a land") && "enters" in low) -> { w.artifactsLandfall += n; w.treasuresLandfall += t; add(w.madeLandfall) }
            low.startsWith("whenever") && " attacks" in low -> Unit
            low.startsWith("at the beginning of your") && !low.startsWith("at the beginning of your second main") -> { w.artifactsTurn += n; w.treasuresTurn += t; add(w.madeTurn) }
            low.startsWith("when ") && "enters" in low && "at the beginning of your upkeep" in low -> {
                w.artifactsOnce += n; w.artifactsTurn += n; w.treasuresOnce += t; w.treasuresTurn += t; add(w.madeOnce); add(w.madeTurn)
            }
            low.startsWith("when ") && "enters" in low || !w.permanent -> { w.artifactsOnce += n; w.treasuresOnce += t; add(w.madeOnce) }
        }
    }

    /**
     * What an ability's or a trigger's text does (since 1.55): with the graveyard, copies and cheating, and when [full]
     * also cards, damage, tokens, Treasures and pumps (for abilities and attack triggers, whose 1.52–1.54 effects aren't read
     * elsewhere).
     */
    private fun readAbility(a: Ability, text: String, w: WinCard, full: Boolean) {
        if (!full || " if " !in " " + text.lowercase()) return readEffect(a, text, w, full)
        // Since 1.140: what's behind a condition the game can check goes into [Ability.parts].
        val t = text.trim()
        onlyIf.find(t)?.let { m -> needOf(m.groupValues[1])?.let { a.need = it } }
        ifFirst.find(t)?.let { m ->
            val need = needOf(m.groupValues[1]) ?: return@let
            part(w, Gated(need, m.groupValues[2], false)).takeIf { it.anyNow() }?.let { a.parts += it }
            return
        }
        val (kept, found) = gates(t)
        if (found.isEmpty()) return readEffect(a, text, w, full)
        for (g in found) part(w, g).takeIf { it.anyNow() || it.ofThose > 0 }?.let { a.parts += it }
        if (kept.isNotEmpty()) readEffect(a, kept, w, full)
    }

    private fun readEffect(a: Ability, text: String, w: WinCard, full: Boolean) {
        readEffect148(a, text, w)
        readEffect141(a, text, w, full)
        readEffect142(a, text, w, full)
        if (full) readEffect143(a, text, w)
        if (full) readEffect144(a, text)
        if (full) readEffect145(a, text)
        if (full) readEffect146(a, text)
        if (full) readEffect149(a, text, w)
        readEffect152(a, text)
        readEffect153(a, text)
    }

    private fun readEffect141(a: Ability, text: String, w: WinCard, full: Boolean) {
        val low = text.lowercase()
        lootText.find(low)?.let { a.lootDraw += number(it.groupValues[1]); a.lootDiscard += number(it.groupValues[2]) }
        discardThenDraw.find(low)?.let { a.lootDiscard += number(it.groupValues[1]); a.lootDraw += number(it.groupValues[2]) }
        if (lootThatMany.containsMatchIn(low)) a.thatMany = true
        if (a.lootDiscard > 0 && Regex("if you discarded an instant or sorcery card this way, each opponent loses (\\d+)").find(low)?.let { a.lootDrain = it.groupValues[1].toInt() } != null) Unit
        millText.findAll(low).forEach { m -> if ("target player" !in low.substring(maxOf(0, m.range.first - 14), m.range.first + 1)) a.mill += number(m.groupValues[1]) }
        surveilText.find(low)?.let { a.surveil += it.groupValues[1].toInt() }
        if ("from your hand on the bottom of your library" in low) a.toBottom += 1
        if ("opponent's turn" !in low) {
            reanimateText.find(low)?.let { m ->
                a.reanimate += m.groupValues[1].let { if (it.isEmpty()) 1 else if (it == "x") OPPONENTS else number(it) }
                val kind = m.groupValues[2].trim()
                a.reanimateKind = kind.takeIf { it.isNotEmpty() && it !in setOf("creature", "permanent") }
                // Since 1.134: power and mana value limits.
                val with = m.groupValues[4]
                Regex("with power (\\d+) or less").find(with)?.let { a.reanimateMaxPower = it.groupValues[1].toInt() }
                Regex("with mana value (\\d+) or less").find(with)?.let { a.reanimateMaxValue = it.groupValues[1].toInt() }
                if (Regex("with mana value less than or equal to (?:its|[a-z' ,-]+'s) power").containsMatchIn(with)) a.reanimateUpToPower = true
            }
        }
        // Since 1.140 any cost, and for every trigger; what a creature does on a hit is paid after combat (since 1.134).
        Regex("^\\s*you may pay ((?:\\{[^}x]+\\})+)\\. (?:when|if) you do").find(low)?.let { m ->
            val cost = ManaOddsCalc.cost(m.groupValues[1].uppercase())
            if (a === w.onHit) a.payFirst = cost.manaValue else a.pay = cost
        }
        if (a.reanimate == 0) reanimateSome.find(low)?.let { a.reanimate += number(it.groupValues[1]) }
        reanimateChosen.find(low)?.let { a.reanimate = number(it.groupValues[1]); a.reanimateSacrifice = true }
        if (a.reanimate == 0 && reanimateEach.containsMatchIn(low)) a.reanimate = 1
        reanimateAll.find(low)?.let { m ->
            a.reanimate = ALL
            a.reanimateKind = when {
                m.groupValues[2].isNotEmpty() -> "chosen"
                else -> m.groupValues[1].ifEmpty { null }
            }
            a.reanimateEverything = m.groupValues[3].isNotEmpty()
            if ("each of them is a 1/1" in low) a.reanimateAsOne = true
        }
        toHandText.find(low)?.let { m ->
            a.toHand += m.groupValues[1].let { if (it.isEmpty()) 1 else number(it) }
            a.toHandKind = m.groupValues[2].trim().ifEmpty { null }
        }
        flickerText.find(low)?.let { a.flicker += number(it.groupValues[1]).coerceAtLeast(1) }
        if (a.flicker == 0 && flickerEndStep.containsMatchIn(low)) a.flicker = 1
        copyText.find(low)?.let { m ->
            if ("from a graveyard" !in low && "an opponent controls" !in low.substring(m.range.first).substringBefore('.')) a.copies += number(m.groupValues[1]) * (if (w.demonstrate) 2 else 1)
        }
        if (copyArtifactToken.containsMatchIn(low)) a.copyArtifactToken = true
        // Since 1.124: Saw in Half's two copies, Coiling Rebirth's 1/1 copy of what came back, Planar Genesis's land.
        if (sawInHalfText.containsMatchIn(low)) a.sawInHalf = true
        if (reanimateCopyText.containsMatchIn(low)) a.reanimateCopy = true
        digLandText.find(low)?.let { a.digLand = number(it.groupValues[1]) }
        if (Regex("create a token that's a copy of target artifact you control, except it's a 1/1").containsMatchIn(low)) a.copyArtifact = true
        if (Regex("\\bpopulate\\b").containsMatchIn(low)) a.populate += 1
        if (copyExiled.containsMatchIn(low) && "artifact token" in low) a.copyExiled = true
        polymorph.find(low)?.let { m -> if ("onto the battlefield" in low) a.polymorph = if ("that many" in m.value) ALL else 1 }
        doubleStrikeFor.find(low)?.let { a.doubleStrikeFor = it.groupValues[1] }
        sacrificeForToken.find(low)?.let { a.sacrificeForToken = it.groupValues[1].toInt() }
        if (exileFromGraveyard.containsMatchIn(low) && !Regex("create a token that's a copy of it").containsMatchIn(low)) a.exileGraveyard = maxOf(a.exileGraveyard, 1)
        // The Scarab God: a creature card from a graveyard comes back as a token copy (not "put there this turn").
        if (Regex("exile target creature card from a graveyard\\. create a token that's a copy of it").containsMatchIn(low) && "this turn" !in low) a.copyFromGraveyard = true
        if (landBack.containsMatchIn(low)) a.landBack = true
        Regex("put x \\+1/\\+1 counters on [^,.]+, where x is (twice )?the number of creature cards in your graveyard").find(low)?.let {
            a.countersPerGraveyardCreature = if (it.groupValues[1].isNotEmpty()) 2 else 1
        }
        // "Whenever Gau attacks, put a +1/+1 counter on it" (since 1.134).
        if (Regex("^\\s*put a \\+1/\\+1 counter on it\\.?$").matches(low)) a.selfCounters += 1
        if (Regex("^\\s*you may sacrifice another nonland permanent\\. if you do, draw \\w+ cards? and each opponent loses life equal to the mana value of the sacrificed permanent").containsMatchIn(low)) a.sacrificeForMv = true
        if (a.countersPerGraveyardCreature == 0) Regex("put (a|two|three|x) \\+1/\\+1 counters? on (this creature|${Regex.escape(w.name.lowercase())}|${Regex.escape(w.name.substringBefore(',').lowercase())})\\b").find(low)?.let { a.selfCounters += number(it.groupValues[1]).coerceAtLeast(1) }
        Regex("put (a|two|three) \\+1/\\+1 counters? on each (?:other )?creature you control").find(low)?.let { a.countersAll += number(it.groupValues[1]) }
        Regex("put (a|two|three) \\+1/\\+1 counters? on (?:another )?target (?:attacking )?creature").find(low)?.let { a.countersTarget += number(it.groupValues[1]) }
        if ("put a +1/+1 counter on each of those creatures" in low) { if (full) a.countersHit = 1 else a.countersAll += 1 }
        if ("double the number of +1/+1 counters on it" in low) a.doubleCounters = true
        if (Regex("draw x cards[^.]*where x is the number of counters on").containsMatchIn(low)) a.drawPerCounters = true
        if ("create a token that's a copy of this creature" in low) a.copySelf = true
        if ("put a land card from your hand onto the battlefield" in low) a.landFromHand = true
        if ("only once each turn" in low) a.oncePerTurn = true
        artifactToken.findAll(low).forEach { m -> if (m.groupValues[2] != "treasure") a.made[m.groupValues[2]] = (a.made[m.groupValues[2]] ?: 0) + number(m.groupValues[1]) }
        // Since 1.63: proliferate (the first mention: "proliferate twice. (to proliferate, …)" is two), poison, emblems.
        proliferateText.find(low)?.let { a.proliferate += if (it.groupValues[1].isNotEmpty()) 2 else 1 }
        if (Regex("fewer than nine poison counters, they get a number of poison counters equal to the difference").containsMatchIn(low)) a.poisonTo = 9
        Regex("(?:target player|target opponent|each opponent) gets? (\\w+) poison counters?").find(low)?.let { a.poison += number(it.groupValues[1]) }
        Regex("you get an emblem with \"creatures you control get \\+(\\d+)/\\+\\d+").find(low)?.let { a.emblemAnthem = it.groupValues[1].toInt() }
        // Since 1.64: Animate Dead, -1/-1 counters, amass.
        if (a.reanimate == 0 && Regex("(?:return|put) enchanted creature card (?:to|onto) the battlefield").containsMatchIn(low)) a.reanimate = 1
        minusOwnText.find(low)?.let { m ->
            a.minusOwn += number(m.groupValues[1].ifEmpty { m.groupValues[2] }).coerceAtLeast(1)
            a.minusMay = "you may blight" in low
        }
        minusTargetText.findAll(low).firstOrNull { !low.startsWith(" you control", it.range.last + 1) }?.let { m ->
            a.minusTarget += number(m.groupValues[1]).coerceAtLeast(1) * (m.groupValues[2].takeIf { it.isNotEmpty() }?.let(::number) ?: 1)
        }
        // On each creature: kept to permanents (Soul Snuffers, Harbinger of Night); a sweeper (Black Sun's Zenith) isn't cast.
        if (w.permanent) minusEachText.find(low)?.let { a.minusEach += number(it.groupValues[1]).coerceAtLeast(1) }
        minusOppText.find(low)?.let { a.minusOpp += number(it.groupValues[1]) }
        amassText.find(low)?.let { a.amass += number(it.groupValues[1]).coerceAtLeast(1) }
        // Since 1.140.
        extraTurnText.find(low)?.let { m ->
            // Its own sentence decides whether it's ours and for free; losing the game for it can come after.
            val said = low.substring(0, m.range.first).substringAfterLast('.') + m.value
            // Since 1.149: a turn that loses the game at its end.
            if ("lose the game" in low && !w.permanent && "at the beginning of that turn's end step, you lose the game" in low) { a.extraTurns += 1; a.doom = true }
            if ("lose the game" !in low && listOf("if ", "sacrifice", "opponent", "flip", "exert", "gift", "that player", "remove").none { it in said }) a.extraTurns += number(m.groupValues[1])
        }
        if (greatestText.containsMatchIn(low)) a.drawGreatest = true
        if (pumpGreatestText.containsMatchIn(low)) a.pumpGreatest = true
        if ("double the number of +1/+1 counters on each creature you control" in low) a.doubleAll = true
        val perKind = gainPerText.find(low)
        if (perKind != null) { a.gainLife += number(perKind.groupValues[1]); a.gainPer = perKind.groupValues[2] }
        else if ("then if" !in low) gainText.find(low)?.let { a.gainLife += number(it.groupValues[1]) }
        if ("gain life equal to the life lost this way" in low) a.gainLost = true
        if (!full) return
        val eachPlayer = Regex("each player (?:may )?draws? a card").containsMatchIn(low)
        if (eachPlayer) a.eachPlayerDraws = 1
        if (Regex("you and target opponent each draw a card|two target players each draw a card").containsMatchIn(low)) { a.draw += 1; a.oppDraws += 1 }
        if (a.wheel == 0 && a.lootDraw == 0 && !a.thatMany && !eachPlayer && a.oppDraws == 0 && !a.drawPerCounters) {
            drawCards.find(low)?.let { m -> if ("opponent" !in low.substring(0, m.range.first)) a.draw += number(m.groupValues[1]) }
        }
        if ("draw a card for each equipped attacking creature" in low) { a.drawPerEquipped = true; a.draw = 0 }
        if (a.lootDrain == 0) eachOpponent.find(low)?.let { a.drainEach += number(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
        if (a.drainEach == 0) oneOpponent.find(low)?.let { a.drainOne += number(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
        // "Each opponent loses 1 life for each Shrine you control" (since 1.64; before, 1).
        drainPerText.find(low)?.let { a.drainPer = it.groupValues[2] }
        if (a.copies == 0 && !a.copyArtifactToken && !a.copyExiled && !a.copySelf && !a.copyFromGraveyard && !a.copyArtifact) create.find(low)?.let { m ->
            a.tokens += if ("for each opponent, create" in low) OPPONENTS else number(m.groupValues[1])
            a.token = tokenKind(text.substring(m.range.first))
            if (m.groupValues[1].equals("x", true)) perKindX.find(low)?.let { a.tokensPer = it.groupValues[1] }
            if ("tapped and attacking" in low) {
                a.attackingTokens = true
                // Since 1.152: Kari Zev's Ragavan is gone after combat.
                if (Regex("(?:exile|sacrifice) (?:it|them|that token|those tokens)[^.]* at (?:the beginning of the next end step|end of combat)").containsMatchIn(low)) a.copyEnd = true
            }
            if (Regex("tokens? with decayed").containsMatchIn(low)) a.decayed = true
        }
        artifactToken.findAll(low).forEach { m ->
            val n = number(m.groupValues[1])
            powerCondition.find(low)?.takeIf { m.groupValues[2] == "treasure" }?.let { a.powerAtLeast = it.groupValues[1].toInt() }
            // "A Treasure for each artifact that player controls" (Cavern-Hoard Dragon): opponents have none here.
            if ("for each artifact that player controls" in low) return@forEach
            if (m.groupValues[2] == "treasure") a.treasures += n else a.artifacts += n
        }
        landRamp.find(low)?.let { a.landRamp += number(it.groupValues[1]).coerceAtLeast(1) }
        if (a.countersAll == 0) Regex("put (a|two|three) \\+1/\\+1 counters? on each ((?:other )?[a-z -]+?) you control(?=[.,]|$| and )").find(low)?.takeIf { "attacking" !in it.value && it.groupValues[2] != "creature" }?.let { m ->
            whoOf(m.groupValues[2], m.groupValues[2].startsWith("other "))?.let { a.countersOn = number(m.groupValues[1]); a.countersWho = it }
        }
        // Since 1.141: what each attacking creature gets, and the creatures with enough power.
        Regex("put (a|two|three) \\+1/\\+1 counters? on each (other )?attacking creature").find(low)?.let { a.attackersCounters += number(it.groupValues[1]); a.attackersOther = it.groupValues[2].isNotEmpty() }
        Regex("(?:each (other )?attacking creature(?: you control)? gets|(other )?attacking creatures(?: you control)? get) \\+(\\d+)/\\+\\d+ until end of turn").find(low)?.let {
            a.attackersPump += it.groupValues[3].toInt()
            a.attackersOther = (it.groupValues[1] + it.groupValues[2]).isNotEmpty()
        }
        Regex("each (other )?creature you control with power (\\d+) or greater gets \\+(\\d+)/\\+\\d+ (?:and gains [a-z ]+ )?until end of turn").find(low)?.let {
            a.attackersPump += it.groupValues[3].toInt()
            a.attackersOther = it.groupValues[1].isNotEmpty()
            a.attackersPower = it.groupValues[2].toInt()
        }
        Regex("(?:it|this creature|${Regex.escape(w.name.lowercase())}|${Regex.escape(w.name.substringBefore(',').lowercase())}) gets \\+(\\d+)/\\+\\d+ until end of turn").find(low)?.let { a.selfPump += it.groupValues[1].toInt() }
        whileCondition.find(low)?.let { a.needsPower = it.groupValues[1].toInt() }
        Regex("(?:other )?creatures you control get \\+(\\d+)/\\+\\d+ until end of turn").find(low)?.let { a.teamPump += it.groupValues[1].toInt() }
    }

    private val COST_MARKS = Regex("remove (an?|one|two|three|four|five|six|seven|eight|nine|ten|twelve) (?!\\+|loyalty|time|stun)[a-z]+ counters? from this [a-z]+")

    /** The cost of an activated ability (before the colon), and whether it taps; null when it can't be read. Since 1.55. */
    private fun abilityCost(head: String, a: Ability): Boolean? {
        val low = head.lowercase()
        var rest = low.replace(Regex("\\{[^}]+\\}"), "").replace(",", " ").trim()
        if ("sacrifice two artifact tokens" in low) rest = rest.replace("sacrifice two artifact tokens", "")
        if ("exile an artifact or creature card from your graveyard" in low) rest = rest.replace("exile an artifact or creature card from your graveyard", "")
        Regex("exile (\\w+) cards? from your graveyard").find(low)?.let { a.exileGraveyard = number(it.groupValues[1]); rest = rest.replace(it.value, "") }
        Regex("pay (?:((?:\\{e\\})+)|(\\w+) \\{e\\})").find(low)?.let { m -> a.payEnergy = if (m.groupValues[1].isNotEmpty()) m.groupValues[1].count { it == 'e' } else number(m.groupValues[2]).also { if (it == 0) return null }; rest = rest.replace(Regex("\\bpay\\b(?: ${m.groupValues[2]})?(?! \\w+ life)"), "") }
        Regex("discard an? ([a-z]+) card").find(low)?.let { m -> a.discardCost = 1; a.discardKind = m.groupValues[1]; rest = rest.replace(m.value, "") }
        // About two colours in a commander's identity.
        if ("pay life equal to the number of colors in your commanders' color identity" in low) { a.payLife = 2; rest = rest.replace("pay life equal to the number of colors in your commanders' color identity", "") }
        if ("discard a card" in low) { a.discardCost = 1; rest = rest.replace("discard a card", "") }
        if ("discard your hand" in low) { a.discardCost = ALL; rest = rest.replace("discard your hand", "") }
        // Since 1.69: sacrificing another permanent, blight, removing a counter; life isn't counted.
        // Since 1.141 any kind and number ("sacrifice a Goblin", "sacrifice two other artifacts and/or creatures").
        val wide = costSacrifice.find(low)?.takeIf { it.groupValues[3] !in setOf("creature", "artifact", "clue", "food", "treasure") || it.groupValues[1] in setOf("two", "three", "four", "five") }
        if (wide != null && "artifact tokens" !in wide.value) whoOf(wide.groupValues[3], wide.groupValues[1] == "another" || wide.groupValues[2].isNotEmpty())?.let { who ->
            a.sacWho = who
            a.sacCount = number(wide.groupValues[1]).coerceAtLeast(1)
            rest = rest.replace(wide.value, "")
        }
        if (a.sacWho == null) sacrificeCostText.find(low)?.let { m ->
            a.sacrificeCost = m.groupValues[2]
            a.sacrificeAnother = m.groupValues[1] == "another"
            rest = rest.replace(m.value, "")
        }
        Regex("blight (\\w+)").find(low)?.let { a.blightCost = number(it.groupValues[1]); rest = rest.replace(it.value, "") }
        Regex("remove an? (?:\\+1/\\+1 )?counter from a creature you control").find(low)?.let { a.counterCost = 1; rest = rest.replace(it.value, "") }
        // Since 1.146 the life is paid; "pay X life" isn't read.
        Regex("pay (\\w+) life").find(low)?.let { m ->
            a.payLife = number(m.groupValues[1])
            if (a.payLife == 0) return null
            rest = rest.replace(m.value, "")
        }
        a.payLife += 2 * Regex("\\{[^}]*/p\\}").findAll(low).count()
        // Since 1.152: counters with a name.
        COST_MARKS.find(rest)?.let { a.marksCost = number(it.groupValues[1]); rest = rest.replace(it.value, "") }
        Regex("remove (an?|two|three|four|five) \\+1/\\+1 counters? from this creature").find(rest)?.let { a.ownCounters = number(it.groupValues[1]); rest = rest.replace(it.value, "") }
        Regex("tap (an|two|three|four|five|six) (other )?untapped ([a-z /-]+?) you control").find(rest)?.let { m ->
            a.tapSome = number(m.groupValues[1]) to (whoOf(m.groupValues[3], m.groupValues[2].isNotEmpty()) ?: return null)
            rest = rest.replace(m.value, "")
        }
        Regex("sacrifice this (?:creature|artifact|enchantment|land)").find(rest)?.let { a.sacrificeSelf = true; rest = rest.replace(it.value, "") }
        if (rest.replace(Regex("\\s+"), "").isNotEmpty()) return null
        a.cost = ManaOddsCalc.cost(if (a.payEnergy > 0) head.replace("{E}", "") else head)
        return "{t}" in low
    }

    // Since 1.152: what the lines of the cards played most still said.

    private val landAura = Regex("^whenever enchanted (?:land|plains|island|swamp|mountain|forest) is tapped for mana, its controller adds an additional (.+?)\\.?$")
    private val manaWords = Regex("^add (?:((?:\\{[wubrgc]\\})+)|(one|two|three) mana of any (?:one )?(?:color|type)[^.]*)")

    /**
     * What a card really makes and costs: an Aura on a land, {C}{C}{C}, and the counters it's cast for (Everflowing Chalice's
     * {2} for each, Astral Cornucopia's {X}{X}{X}).
     */
    private fun mana152(c: StatsCard, own: Set<Char>, mana: ManaOddsCalc.Card): ManaOddsCalc.Card {
        if (c.isLand) return mana
        val face = c.oracleText.orEmpty().split(CardInfo.FACE_BREAK).first().replace(reminder, "")
        val lines = face.lowercase().split('\n').map { it.trim() }
        val any = own.ifEmpty { setOf('C') }
        fun rock(colours: Set<Char>, cost: ManaOddsCalc.Cost, amount: Int) = ManaOddsCalc.Card(ManaOddsCalc.Kind.ROCK, colours, false, cost, amount)
        lines.firstNotNullOfOrNull { landAura.find(it) }?.let { m ->
            val symbols = Regex("^(?:\\{([wubrgc])\\})+").find(m.groupValues[1])
            val colours = if (symbols == null) any else Regex("[wubrgc]").findAll(symbols.value).map { it.value.uppercase()[0] }.toSet()
            return rock(colours, ManaOddsCalc.cost(c.manaCost), symbols?.value?.count { it == '{' } ?: if (m.groupValues[1].startsWith("two mana")) 2 else 1)
        }
        if (lines.any { it.startsWith("this artifact enters with a charge counter on it for each time it was kicked") } && mana.kind == ManaOddsCalc.Kind.ROCK)
            return rock(mana.colours, ManaOddsCalc.Cost(2, emptyList()), 1)
        if (lines.any { it.startsWith("this artifact enters with x charge counters on it") } && lines.any { Regex("^\\{t\\}: (?:choose a color\\. )?add [^.]*for each charge counter on this artifact").containsMatchIn(it) })
            return rock(any, ManaOddsCalc.Cost(Regex("\\{X\\}").findAll(c.manaCost.orEmpty()).count().coerceAtLeast(1), emptyList()), 1)
        if (mana.kind != ManaOddsCalc.Kind.ROCK && mana.kind != ManaOddsCalc.Kind.CREATURE) return mana
        val most = lines.mapNotNull { Regex("^\\{t\\}: add ((?:\\{c\\})+)\\.?$").find(it) }.maxOfOrNull { it.groupValues[1].length / 3 } ?: 0
        return if (most <= mana.amount) mana else ManaOddsCalc.Card(mana.kind, mana.colours, mana.tapped, mana.cost, most, haste = mana.haste)
    }

    private fun manaWord(text: String, own: Set<Char>): Pair<Set<Char>, Int>? = manaWords.find(text)?.let { m ->
        if (m.groupValues[1].isEmpty()) own.ifEmpty { setOf('C') } to number(m.groupValues[2])
        else m.groupValues[1].filter { it in "wubrgc" }.let { s -> s.map { it.uppercaseChar() }.toSet() to s.length }
    }

    private val anyLandsText = Regex("^(?:as long as (.+?), )?lands you control (?:have \"\\{t\\}: add one mana of any color\\.\"|are every basic land type in addition to their other types)\\.?$")
    private val grantManaText = Regex("^(other )?(.+?) you control have (?:[a-z, ]+ and )?\"\\{t\\}: (add .+)\"$")
    private val tapOneText = Regex("^tap an untapped ([a-z ]+?) you control: (add .+)$")
    private val tapExtraText = Regex("^whenever you tap a (creature|nonland permanent) for mana, add (?:an additional \\{([wubrgc])\\}|one mana of any type that permanent produced)\\.?$")
    private val discardCostText = Regex("^as an additional cost to cast this spell, discard (a|two|three) cards?\\.?$")
    private val marksPut = Regex("\\b(?:put|with|when the [a-z]+) (?:an? |one |two |three |four |five |six |seven |eight |nine |ten |twelve |that many )?([a-z]+) counters? (?:is put )?on (?:it|this [a-z]+)\\b")
    private val noMarks = setOf(
        "loyalty", "stun", "lore", "time", "flying", "shield", "finality", "indestructible", "trample", "vigilance", "lifelink", "deathtouch", "haste", "reach", "hexproof", "menace",
        "strike", "of", "more", "no", "defense", "level", "fade", "age", "additional", "that", "those", "the",
    )

    /** Lands: the one that returns a land, any colour from all of them, devotion (Nykthos). */
    private fun readLand152(w: WinCard, text: String, own: Set<Char>) {
        for (line in text.lowercase().split('\n').map { it.trim() }) {
            if (line.startsWith("when this land enters, return a land you control to its owner's hand")) w.bounce = true
            // Since 1.153: Eye of Ugin, Drownyard Temple.
            readCost153(w, line)
            read153(w, line.replace(w.name.lowercase(), "this land").replace("this permanent", "this land"))
            if (": return this card from your graveyard" in ownName(w, line)) readYard(w, ownName(w, line))
            readAnyLands(w, line)
            if (w.manaPer == null) Regex("^((?:\\{\\d+\\}, )?)\\{t\\}: choose a color\\. add an amount of mana of that color equal to your devotion to that color\\.?$").find(line)?.let { m ->
                w.manaCount = ManaCount(Count(Tally.DEVOTION, kind = "that color"), own.ifEmpty { setOf('C') }, number(m.groupValues[1].filter { it.isDigit() }))
            }
        }
    }

    private fun readAnyLands(w: WinCard, low: String): Boolean {
        val m = anyLandsText.find(low) ?: return false
        if (m.groupValues[1].isNotEmpty()) w.anyLandsNeed = needOf(m.groupValues[1]) ?: return false
        w.anyLands = true
        return true
    }

    /** The lines about mana, costs and counters with a name, taken out of the text; what's left is read as always. */
    private val moreRitual = Regex("add ((?:\\{[wubrgc]\\})+) instead if ([^.]+)\\.", I)

    private fun readText152(w: WinCard, start: String, own: Set<Char>): String {
        val text = readText153(w, start)
        if (!w.permanent) moreRitual.find(text)?.let { m ->
            // Cabal Ritual with seven cards in the graveyard.
            needOf(m.groupValues[2])?.let { need -> w.ritualMore = need to listOf(setOf(m.groupValues[1][1].uppercaseChar()) to m.groupValues[1].count { it == '{' }) }
        }
        val rock = w.mana.kind == ManaOddsCalc.Kind.ROCK || w.mana.kind == ManaOddsCalc.Kind.CREATURE
        val stays = rock && text.lowercase().split('\n').any { Regex("^this artifact doesn't untap during your untap step\\.?$").matches(it.trim()) }
        val kept = text.split('\n').filterNot { raw ->
            val low = ownName(w, raw.replace(reminder, "").trim()).lowercase()
            if (!w.permanent) {
                discardCostText.find(low)?.let { w.castDiscard = number(it.groupValues[1]); return@filterNot true }
                Regex("^until end of turn, whenever a player taps an? ([a-z]+) for mana, that player adds an additional \\{([wubrg])\\}").find(low)?.let { m ->
                    w.ritual = listOf(setOf(m.groupValues[2].uppercase()[0]) to 0)
                    w.ritualCount = Count(Tally.PERMANENTS, Who(listOf(listOf(m.groupValues[1]))))
                    return@filterNot true
                }
                return@filterNot false
            }
            Regex("^exile this (?:card|creature) from your hand: (add .+)$").find(low)?.let { m -> w.handMana = manaWord(m.groupValues[1], own); return@filterNot w.handMana != null }
            if (rock && !stays) Regex("^\\{t\\}, sacrifice this [a-z]+: add ").find(low)?.let {
                if (text.lowercase().split('\n').none { l -> l.trim().startsWith("{t}: add") }) { w.onceMana = w.mana.colours to (manaWord(low.substringAfter(": "), own)?.second ?: w.mana.amount); return@filterNot true }
            }
            if (!rock) Regex("^sacrifice this (?:creature|artifact|enchantment): (add .+)$").find(low)?.let { m -> w.onceMana = manaWord(m.groupValues[1], own); return@filterNot w.onceMana != null }
            if (stays) {
                w.onceMana = w.mana.colours to w.mana.amount
                w.onceStays = true
                if (low.startsWith("this artifact doesn't untap")) return@filterNot true
                Regex("^(?:at the beginning of your upkeep, you may pay \\{(\\d+)\\}\\. if you do, untap this artifact|\\{(\\d+)\\}: untap this artifact)\\.?$").find(low)?.let { m ->
                    w.onceUntap = (m.groupValues[1] + m.groupValues[2]).toInt()
                    return@filterNot true
                }
            }
            if (rock && Regex("^imprint — when this artifact enters, you may exile a nonartifact, nonland card from your hand\\.?$").matches(low)) { w.imprintMana = true; return@filterNot true }
            if (rock && low.startsWith("if this artifact would enter, you may discard a land card instead")) { w.landForMana = true; return@filterNot true }
            if (readAnyLands(w, low)) return@filterNot true
            grantManaText.find(low)?.let { m ->
                val who = whoOf(m.groupValues[2], m.groupValues[1].isNotEmpty()) ?: return@let
                if (who.kinds.any { k -> k.any { it in setOf("land", "food", "treasure", "clue", "artifact", "permanent", "token", "cave") } && "creature" !in k }) return@let
                val (colours, n) = manaWord(m.groupValues[3], own) ?: return@let
                w.grantMana = GrantMana(who, colours, n, false)
                return@filterNot true
            }
            tapOneText.find(low)?.let { m ->
                val who = whoOf(m.groupValues[1]) ?: return@let
                if ("creature" !in who.kinds[0]) return@let
                val (colours, n) = manaWord(m.groupValues[2], own) ?: return@let
                w.grantMana = GrantMana(who, colours, n, true)
                return@filterNot true
            }
            tapExtraText.find(low)?.let { m ->
                w.tapExtra = m.groupValues[1].substringBefore(' ') to (if (m.groupValues[2].isEmpty()) emptySet() else setOf(m.groupValues[2].uppercase()[0]))
                return@filterNot true
            }
            if (w.equipment && Regex("^whenever equipped creature dies, draw (two|three) cards\\.?$").matches(low) && Regex("equipped creature gets \\+\\d+/-\\d+").containsMatchIn(text.lowercase())) {
                w.clamp = number(low.substringAfter("draw ").substringBefore(' '))
                return@filterNot true
            }
            false
        }.joinToString("\n")
        // A legend's first name ("Whenever Svyelun attacks") is the creature itself.
        val named = if (w.legendary && w.creature && ',' !in w.name) kept.split('\n').joinToString("\n") { if (it.startsWith("When")) ownName(w, it) else it } else kept
        return readNamed(w, named.split('\n').joinToString("\n") { say152(say153(it)) })
    }

    /** The same said another way, so one reader knows it. */
    private fun say152(line: String): String = line
        .replace(Regex("^When (this [a-z]+) enters and whenever ([^,]+), (.+)$")) { m -> "When ${m.groupValues[1]} enters, ${m.groupValues[3]}\nWhenever ${m.groupValues[2]}, ${m.groupValues[3]}" }
        .replace(Regex("^Whenever one or more ([a-z ]+?)s you control enter, (this [a-z]+ deals) that much damage to each opponent")) { m -> "Whenever a ${m.groupValues[1]} you control enters, ${m.groupValues[2]} 1 damage to each opponent" }
        .replace(Regex("^Whenever (an? |another )([A-Za-z ]+?) you control becomes tapped, ")) { m -> "Whenever ${m.groupValues[1]}${m.groupValues[2]} you control attacks, " }
        .replace(Regex("^Whenever a player attacks one (?:or more )?of your opponents, that attacking player (create|draw|gain)s "), "Whenever you attack, $1 ")
        .replace("Whenever enchanted player is attacked, create a Gold token", "Whenever you attack, create a Treasure token")
        .replace("Whenever this creature attacks a player, if no opponent has more life than that player, ", "Whenever this creature attacks, ")
        .replace(Regex("^Whenever this land attacks, "), "Whenever this creature attacks, ")
        .replace(Regex("^Whenever one or more (nontoken )?creatures you control die, create a ([A-Za-z ]+?creature token) with base power and toughness each equal to the total power of those creatures")) { m -> "Whenever a ${m.groupValues[1]}creature you control dies, create an X/X ${m.groupValues[2]}, where X is its power" }
        .replace("Creatures you control that are enchanted or equipped have", "Equipped creatures you control have")
        .replace("an artifact card with a mana ability or a basic land card", "a basic land card")
        .replace(Regex("^Whenever this (creature|vehicle) attacks or blocks, ", I), "Whenever this creature attacks, ")
        .replace(Regex("^Commander creatures you own have \"When(?:ever)? this creature (?!becomes tapped, it and other)(.+?)\"\\.?$")) { m -> "Whenever a commander you control " + m.groupValues[1].replace("enters or leaves the battlefield", "enters") }
        .replace(Regex("\\b(?:it|he|she|this creature) connives(?=\\.|$)"), "draw a card, then discard a card and put a +1/+1 counter on this creature")
        .replace("Creatures attacking your opponents have double strike", "Attacking creatures you control have double strike")
        .replace(Regex("^During your turn, (other )?([a-z]+ )?creatures you control (have|get) ")) { m -> (m.groupValues[1] + m.groupValues[2]).replaceFirstChar { it.uppercase() } + "creatures you control ${m.groupValues[3]} " }
        .replace(Regex("create [A-Z][\\w' -]+, a legendary (\\d+/\\d+ [A-Za-z ]+?creature token)\\. [A-Z][\\w' -]+ enters tapped and attacking\\."), "create a $1 that's tapped and attacking.")
        .replace(Regex("\\b(Merfolk|Moonfolk|Samurai|Eldrazi|Kithkin|Kor|Naga|Fish) you control (get|have)"), "$1s you control $2")
        .replace(Regex("\\b([Nn])on-([A-Z][a-z]+)")) { m -> m.groupValues[1] + "on" + m.groupValues[2].lowercase() }
        .replace("Whenever a creature deals combat damage to one of your opponents, its controller may pay 1 life. If they do, they draw a card", "Whenever a creature you control deals combat damage to a player, you draw a card and you lose 1 life")
        .replace("Whenever your commander enters", "Whenever a commander you control enters").replace("Whenever your commander attacks", "Whenever a commander you control attacks")
        .replace("Each player may play an additional land on each of their turns", "You may play an additional land on each of your turns")
        .replace("Each creature you control with a counter on it has", "Creatures you control with a counter on it have")
        .replace("Whenever a player attacks one of your opponents, if that opponent has more life than another of your opponents, that attacking player draws a card and you put", "Whenever you attack, if an opponent has more life than another opponent, draw a card. Put")
        .replace("a basic Plains card or a creature card with mana value 1 or less", "a basic Plains card")
        .replace(Regex("^(Whenever you cast an) artifact, instant, or sorcery spell, copy "), "$1 instant or sorcery spell, copy ")
        .replace(Regex("\\bdistribute (one|two|three|four|five|six|seven|x) \\+1/\\+1 counters among [^.]*?target creatures?(?: you control)?", I), "put $1 +1/+1 counters on target creature you control")
        .replace(Regex("\\bsupport (\\d)\\b", I)) { "put a +1/+1 counter on each of up to ${WORDS.getOrElse(it.groupValues[1].toInt()) { "five" }} target creatures" }
        .replace(Regex("(\\+1/\\+1 counters? on (?:up to one )?(?:another )?target )(?:artifact or creature|creature or vehicle|permanent) you control", I), "$1creature you control")
        .replace(Regex("^((?:[^,.:]{1,30} — )?Whenever) you create (a|one or more) ((?:creature )?token)s?,", I)) { m -> "${m.groupValues[1]} ${if (m.groupValues[2].equals("a", true)) "a ${m.groupValues[3]} you control enters" else "one or more ${m.groupValues[3]}s you control enter"}," }
        .replace(Regex("^(creatures you control) also (get|have) ", I), "$1 $2 ")
        // Creatures seldom share a power, so three of them will do.
        .replace(Regex("(creatures) with different powers"), "$1")
        .replace("Whenever this land or another land you control enters", "Whenever a land you control enters")
        .replace("if you control at least five other Mountains, you may have", "if you control six or more Mountains, have")
        .replace(Regex("^When this creature leaves the battlefield, "), "When this creature dies, ")
        .replace(", if it doesn't have the same name as another creature you control or a creature card in your graveyard,", ",")
        .replace(Regex("^Whenever this creature enters or deals combat damage to a player, (?!.*if it was)(.+)$")) { m -> "When this creature enters, ${m.groupValues[1]}\nWhenever this creature deals combat damage to a player, ${m.groupValues[1]}" }
        .replace(Regex("^Whenever this Vehicle (attacks|deals combat damage to a player)")) { "Whenever this creature ${it.groupValues[1]}" }
        .replace(Regex("^You draw X cards and you lose X life, where X is the mana value of a commander you own.*"), "Draw X cards, where X is the mana value of a commander you own.")
        .replace(Regex("^You and target opponent each draw (\\w+) cards\\.")) { "Draw ${it.groupValues[1]} cards." }
        .replace("Each other creature you control that's a Werewolf or a Wolf gets", "Other Werewolves and Wolves you control get")
        .replace(Regex("^All creatures have double strike and attack each combat if able"), "Creatures you control have double strike")
        .replace(Regex("^(?:This creature|This creature and enchanted creature each) gets? \\+X/\\+X, where X is the number of creature cards in all graveyards"), "This creature gets +1/+1 for each creature card in your graveyard")
        .replace(Regex("^When this creature deals combat damage to a player, sacrifice it and create that many"), "Whenever this creature deals combat damage to a player, create that many")
        .replace("Whenever this artifact deals combat damage to a player, ", "Whenever this creature deals combat damage to a player, ")
        .replace(Regex("^Whenever ((?:an? |another |one or more )[^,]+?) enters or attacks, (.+)$")) { m -> "Whenever ${m.groupValues[1]} enters, ${m.groupValues[2]}\nWhenever ${m.groupValues[1]} attacks, ${m.groupValues[2]}" }
        .replace(Regex("^Whenever (?:you play|a player plays) an? ((?:[a-z]+ )?land), (?:that player draws|(?:you )?draw) ")) { "Whenever a ${it.groupValues[1]} you control enters, draw " }
        .replace(Regex("^Whenever you play an? ((?:[a-z]+ )?land) or cast (an? (?:[a-z]+ )?spell), (.+)$")) { m -> "Whenever a ${m.groupValues[1]} you control enters, ${m.groupValues[3]}\nWhenever you cast ${m.groupValues[2]}, ${m.groupValues[3]}" }
        .replace(Regex("^Whenever (a [^,]*?creature you control) enters, ([^.]+?) if its power is (\\d) or greater\\. Otherwise, (.+)$")) { m ->
            val n = m.groupValues[3].toInt()
            "Whenever ${m.groupValues[1]} with power $n or greater enters, ${m.groupValues[2]}.\nWhenever ${m.groupValues[1]} with power ${n - 1} or less enters, ${m.groupValues[4]}"
        }
        .replace(Regex("^(whenever this creature attacks, .*)each tapped creature you control", I), "$1each attacking creature")
        .replace(Regex("^((?:other |each )?(?:[a-z-]+ )*creatures?(?: you control)? (?:gets?|have|has) [^.\"]*?) as long as ([^.\"]+)\\.$", I)) { "As long as ${it.groupValues[2]}, ${it.groupValues[1].replaceFirstChar { c -> c.lowercase() }}." }
        .replace(Regex("(it|this creature) gets (\\+\\d+/\\+\\d+) and gains (?:[a-z]+(?:, | and |, and )?)+ until end of turn", I)) { m -> if (Regex("strike|haste").containsMatchIn(m.value)) m.value else "${m.groupValues[1]} gets ${m.groupValues[2]} until end of turn" }

    // Since 1.153: more cards, found in a wider test.

    /** Lines about the card itself, taken out of the text before the rest of it is read. */
    private fun readText153(w: WinCard, text: String): String = text.split('\n').flatMap { spellOutX(it).replace(Regex("^(Whenever [^,.]+), you gain (\\d+) life and get ((?:\\{E\\})+)"), "$1, you gain $2 life.\n$1, you get $3").split('\n') }.filterNot { raw ->
        val low = ownName(w, raw.replace(reminder, "").trim()).lowercase()
        if ('.' !in low && low.length < 60) for (k in low.split(", ")) if (k in KEYS && k != "flying") w.keys += k
        Regex("^imprint — when this artifact enters, you may exile an instant card with mana value (\\d) or less from your hand").find(low)?.let { w.imprintSpell = it.groupValues[1].toInt(); return@filterNot true }
        if (w.permanent && low.length < 60) for (k in low.removeSuffix(".").split(", ")) if (k == "undying" || k == "persist") { w.dieBack = if (k == "undying") BackHow.UNDYING else BackHow.PERSIST; if (k == low) return@filterNot true }
        if (w.permanent && low.startsWith("when this creature dies, if it had") && read153(w, low)) return@filterNot true
        Regex("^you may sacrifice an? (.+?) rather than pay this spell's mana cost").find(low)?.let { m -> whoOf(m.groupValues[1])?.let { w.sacInstead = it; return@filterNot true } }
        if (w.permanent && readCost153(w, low)) return@filterNot true
        false
    }.joinToString("\n")

    /** What makes spells cheaper or free. True when read. */
    private fun readCost153(w: WinCard, said: String): Boolean {
        val low = said.replace(Regex("^[^—:{]{1,40} — (?=(?:each|spells|colorless|the |instant|as long))"), "").replace(Regex("^during your turn, (?=spells you cast)"), "")
        fun kind(words: String) = words.trim().removeSuffix(" spells").removeSuffix(" spell").trim().split(Regex(",? (?:and/or|or|and) |, ")).filter { it.isNotEmpty() }.joinToString("|") { it.trim().removeSuffix(" spells").replace(' ', '&') }
        Regex("^you may cast (.+?) spells without paying their mana costs\\.?$").find(low)?.let { w.freeKind = kind(it.groupValues[1]); return true }
        Regex("^once (?:each turn|during each of your turns), you may (?:pay \\{0\\} rather than pay the mana cost for|cast) an? (.+?) spell (?:you cast )?from your hand(?: without paying its mana cost)?\\.?$").find(low)?.let {
            if ("{0}" !in low && "without paying" !in low) return@let
            w.freeEachKind = kind(it.groupValues[1]); return true
        }
        Regex("^each spell you cast that's an? (.+?) costs \\{(\\d)\\} less to cast").find(low)?.let { w.reducers += listOf(kind(it.groupValues[1]) to it.groupValues[2].toInt()); return true }
        Regex("^((?:[a-z]+ )*)spells you cast with mana value (\\d+) or greater cost \\{(\\d)\\} less to cast").find(low)?.let { m ->
            w.reducers += listOf((kind(m.groupValues[1]) + "&mv:" + m.groupValues[2]).removePrefix("&") to m.groupValues[3].toInt()); return true
        }
        Regex("^colorless ([a-z]+) spells you cast cost \\{(\\d)\\} less to cast").find(low)?.let { w.reducers += listOf("colorless&" + it.groupValues[1] to it.groupValues[2].toInt()); return true }
        Regex("^spells you cast from your graveyard or from exile cost \\{(\\d)\\} less to cast").find(low)?.let { w.reducers += listOf(FROM_GRAVEYARD to it.groupValues[1].toInt()); return true }
        if (low.startsWith("spells you cast that share a card type with the exiled card cost {2} less to cast")) { w.reducers += listOf(CHOSEN_CARDS to 2); return true }
        Regex("^creature spells with flying you cast cost \\{(\\d)\\} less to cast").find(low)?.let { w.reducers += listOf("creature&flying" to it.groupValues[1].toInt()); return true }
        if (low.startsWith("each creature spell you cast with toughness greater than its power costs {1} less to cast")) { w.reducers += listOf("creature&tough" to 1); return true }
        Regex("^((?:[a-z]+, )+(?:and )?[a-z]+) spells you cast cost \\{(\\d)\\} less to cast").find(low)?.let { w.reducers += listOf(kind(it.groupValues[1].replace(", and ", ", ")) to it.groupValues[2].toInt()); return true }
        Regex("^as long as .{0,40}?this creature is in the command zone or on the battlefield, other ([a-z]+) spells you cast cost \\{(\\d)\\} less to cast").find(low)?.let { w.zoneLess = it.groupValues[1] to it.groupValues[2].toInt(); return true }
        Regex("^((?:[a-z]+ )*)spells you cast cost \\{(?:1|x)\\} less to cast(?: for each (.+?)|, where x is (.+?))\\.?$").find(low)?.let { m ->
            val what = m.groupValues[2] + m.groupValues[3]
            Regex("for each ([a-z]+) counter on this ").find(low)?.let { w.markName = it.groupValues[1].takeIf { n -> n != "a" } }
            val count = if (what == "equipped creature's power") Count(Tally.OWN_POWER) else tallyOf(what) ?: whoOf(what.removePrefix("the number of "))?.let { Count(Tally.PERMANENTS, it) } ?: return@let
            w.lessPer += LessPer(if (Regex("instant (?:and|or) sorcery").containsMatchIn(m.groupValues[1])) "instant or sorcery" else kind(m.groupValues[1]), count)
            return true
        }
        Regex("^the second spell you cast each turn costs \\{(\\d)\\} less to cast").find(low)?.let { w.secondLess = it.groupValues[1].toInt(); return true }
        Regex("^ninjutsu abilities you activate cost \\{(\\d)\\} less").find(low)?.let { w.ninjaLess = it.groupValues[1].toInt(); return true }
        if (low.startsWith("abilities you activate that aren't mana abilities cost {2} less to activate")) { w.abilityLess += Who(listOf(listOf("permanent"))) to 2; w.equipLess += 2; return true }
        return false
    }

    private val elsewhereText = Regex(
        "^whenever (?:you|a player) (casts? an? spell|play a card|play a land or cast a spell|play a land or a spell) from (exile|(?:your|a) graveyard|anywhere other than your hand|(?:exile or from your graveyard|your graveyard or (?:from )?exile))" +
            "(?: or a land you control enters from exile| and whenever a permanent you control enters from exile| or a permanent you control enters from exile)?, (.+)$", I,
    )

    /** Whole lines read since 1.153, when nothing before could. True when read. */
    private fun read153(w: WinCard, line: String): Boolean {
        val own = ownName(w, line)
        val low = own.lowercase()
        if (!w.permanent && !w.land) return false
        if (w.land) {
            Regex("^\\{t\\}: add \\{c\\}\\. if you control an? urza's ([a-z-]+) and an? urza's ([a-z-]+), add ((?:\\{c\\})+) instead").find(low)?.let { m ->
                w.landMore = listOf(m.groupValues[1], m.groupValues[2]) to m.groupValues[3].count { it == 'c' }
                return true
            }
            if (Regex("this land becomes a copy of target land|^you may have this land enter (?:tapped )?as a copy of any land").containsMatchIn(low)) { w.landCopy = true; return true }
            Regex("^this land enters with (\\w+) [a-z]+ counters on it\\.?$").find(low)?.let { w.marksStart = number(it.groupValues[1]) }
            Regex("^(\\{\\d+\\}): remove an? ([a-z]+) counter from this land").find(low)?.let { m -> w.depths = ManaOddsCalc.cost(m.groupValues[1]) to (w.depths?.second ?: TokenKind(0, CREATURE_TYPES, emptySet())); return true }
            Regex("^when this land has no [a-z]+ counters on it, sacrifice it\\. if you do, (create .+)$").find(low)?.let { m -> w.depths = (w.depths?.first ?: ManaOddsCalc.cost("{3}")) to (tokenKind(own.substring(own.length - m.groupValues[1].length).replace(Regex("create [^,]+, a legendary ", I), "create a ")) ?: return@let); return true }
        }
        when (low.removeSuffix(".")) {
            "undying" -> { w.dieBack = BackHow.UNDYING; return true }
            "persist" -> { w.dieBack = BackHow.PERSIST; return true }
        }
        if (Regex("^when this creature dies, if it had no (?:\\+1/\\+1 )?counters on it, return it to the battlefield").containsMatchIn(low)) { w.dieBack = if ("with a +1/+1 counter" in low) BackHow.UNDYING else BackHow.ONCE; return true }
        if (Regex("^when this creature dies, if it had an? [a-z]+ counter on it, return it to the battlefield with one fewer").containsMatchIn(low)) { w.dieBack = BackHow.LATER; return true }
        Regex("^whenever (this creature or )?(another |a )(.+?) dies, return (?:it|that card) to the battlefield under (?:its owner's|your) control( with a flying counter on it| at the beginning of the next end step)").find(low)?.let { m ->
            val who = whoOf(m.groupValues[3].replace(" without flying", ""), m.groupValues[2] == "another ") ?: return@let
            val how = if ("flying" in m.groupValues[4]) BackHow.FLYING else BackHow.LATER
            w.dieBackAll = who to how
            if (m.groupValues[1].isNotEmpty()) w.dieBack = how
            return true
        }
        Regex("^(?:each )?(?:other )?(.+?) you control (?:gets? \\+\\d/\\+\\d and )?(?:have|has) (undying|persist)\\.?$").find(low)?.let { m ->
            w.dieBackAll = (whoOf(m.groupValues[1].replace("non-human ", ""), "other" in low.take(12)) ?: return@let) to if (m.groupValues[2] == "undying") BackHow.UNDYING else BackHow.PERSIST
            if ("gets" !in low && "get " !in low) return true
        }
        // Mana that costs life, cards or counters, and more mana from what's untapped.
        val head = own.substringBefore(": ", "")
        if (head.isNotEmpty() && '"' !in head) {
            val does = low.substringAfter(": ")
            val mana = manaWords.find(does)
            if (mana != null && "{" !in head && !Regex("only (?:to activate|to cast (?:equipment|a spell from))").containsMatchIn(does)) {
                val a = Ability()
                if (abilityCost(head, a) != null && a.sacWho == null && a.sacrificeCost == null && a.exileGraveyard + a.blightCost + a.counterCost + a.marksCost == 0 && (a.payLife + a.discardCost + a.ownCounters > 0 || a.tapSome != null)) {
                    a.addMana = if (mana.groupValues[1].isNotEmpty()) manaOf(mana.groupValues[1]) else listOf(setOf('W', 'U', 'B', 'R', 'G') to number(mana.groupValues[2]))
                    w.manaFor += a
                    return true
                }
            }
            Regex("^untap (?:another )?target (artifact|land|permanent|legendary permanent|basic land|forest|elf|creature or land|artifact or creature)\\.?$").find(does)?.let { m ->
                val a = Ability()
                val taps = abilityCost(head, a) ?: return@let
                if (!taps && a.tapSome == null || a.sacWho != null || a.sacrificeCost != null || a.payEnergy > 0) return@let
                a.oncePerTurn = taps
                w.untaps += a to (whoOf(m.groupValues[1], other = true) ?: Who(emptyList(), other = true))
                return true
            }
            if (Regex("^copy target (?:instant or sorcery spell|instant spell|sorcery spell|spell) you control\\.").containsMatchIn(does)) {
                val a = Ability()
                if (abilityCost(head, a) != true || a.sacWho != null || a.sacrificeCost != null) return false
                w.copier = a
                return true
            }
        }
        if (Regex("^at the beginning of your end step, choose target creature card in your graveyard\\. if that card's mana value is less than or equal to the number of experience counters").containsMatchIn(low)) { w.onEndStep.merenBack = true; return true }
        Regex("^at the beginning of each player's draw step, that player draws (\\w+) additional cards").find(low)?.let { w.eachDrawStep += number(it.groupValues[1]); return true }
        Regex("^each other creature you control enters with a number of additional \\+1/\\+1 counters on it equal to this creature's toughness").find(low)?.let { w.enterCounters = Triple(Who(listOf(listOf("creature")), other = true), w.toughness, null); return true }
        Regex("^(other )?(.+?) you control (?:get|gets) \\+x/\\+x, where x is (the number of .+?)\\.?$").find(low)?.let { m ->
            val count = countIn("where x is " + m.groupValues[3])?.first ?: return@let
            w.lords += Lord(null, 1, m.groupValues[1].isNotEmpty(), per = count, who = whoOf(m.groupValues[2], m.groupValues[1].isNotEmpty()) ?: return@let)
            w.anthem += 1
            return true
        }
        if ("lesser mana value" in low) Regex("^whenever you cast (an?|your first) ((?:[a-z]+ )*?)spell(?: each turn)?(?: from your hand)?, (.+)$", I).find(own)?.let { m ->
            val a = reaction(w, m.groupValues[3].replace(Regex(" if it's a spell with lesser", I), " if it's a spell with lesser"), On.CAST) ?: Ability().also { readEffect153(it, m.groupValues[3]) }
            if (!a.anyNow()) return@let
            if ("first" in m.groupValues[1].lowercase()) a.oncePerTurn = true
            w.onCast += m.groupValues[2].trim().lowercase().replace(' ', '&').ifEmpty { null } to a
            return true
        }
        Regex("^whenever you cast your first instant or sorcery spell each turn, (exile an instant or sorcery card at random .+)$", I).find(own)?.let { m ->
            w.onCast += "instant or sorcery" to Ability().also { it.oncePerTurn = true; readEffect153(it, m.groupValues[1]) }
            return true
        }
        elsewhereText.find(own)?.let { m ->
            val from = m.groupValues[2].lowercase()
            val any = "anywhere" in from
            val copies = Regex("^(?:you may )?copy (?:it|that spell)\\b", I).containsMatchIn(m.groupValues[3])
            val a = if (copies) Ability() else reaction(w, m.groupValues[3], On.CAST) ?: return@let
            w.elsewhere += Elsewhere(any || "exile" in from, any || "graveyard" in from, "play" in m.groupValues[1].lowercase() || "enters from exile" in low, copies, a)
            return true
        }
        if ("graveyard" in low) {
            Regex("^once during each of your turns, you may cast an? (.+?) spell from your graveyard\\b").find(low)?.let { m ->
                w.yardCast = YardCast(m.groupValues[1].replace("instant or sorcery", "instant|sorcery").split(" or ").map { it.trim().replace(' ', '&') }, perTurn = 1)
                return true
            }
            if (Regex("^whenever one or more opponents lose life, you may cast target instant or sorcery card from your graveyard").containsMatchIn(low)) { w.yardCast = YardCast(listOf("instant or sorcery"), perTurn = 1, need = Need(Check.THEY_LOST)); return true }
            Regex("^whenever another creature is put into your graveyard from the battlefield, you may pay ((?:\\{[^}]+\\})+)\\. if you do, return this card from your graveyard to the battlefield").find(low)?.let { m ->
                w.rise = Rise(Ability().also { it.cost = ManaOddsCalc.cost(m.groupValues[1].uppercase()) }, On152.PAY, false, Need(Check.DIED))
                return true
            }
        }
        return false
    }

    /** What an effect does since 1.153. */
    private fun readEffect153(a: Ability, text: String) {
        val said = text.trim().lowercase()
        if (Regex("^this (?:creature|permanent) gains haste until end of turn\\.?$").containsMatchIn(said)) a.selfHaste = true
        if (Regex("(?:^|, |\\. )(?:until end of turn, )?you may (?:(play lands and )?cast spells|(play lands and cast spells)) from your graveyard(?: this turn)?(?=[.,]|$)").containsMatchIn(said)) {
            a.yardAll = true
            a.yardLands = "play lands" in said
        }
        if ("cast your commander from the command zone without paying its mana cost" in said) a.freeLeader = true
        Regex("search your library for any number of ([a-z ]+?) cards with total mana value (\\d+) or less,? (?:and )?put them onto the battlefield").find(said)?.let { m -> a.hulk = Hulk(kinds152(m.groupValues[1]), m.groupValues[2].toInt()) }
        if (a.polymorph == 0) Regex("reveal cards from the top of your library until you reveal (an?|x) ([a-z, ]+?) cards?(?: of the chosen type)?(?:, where x is ([^.]+))?\\. put (?:that card|those cards) onto the battlefield( tapped and attacking)?").find(said)?.let { m ->
            val kind = m.groupValues[2] + if ("cards of the chosen type" in m.value) " $CHOSEN" else ""
            val count = if (m.groupValues[1] == "x") countIn("where x is " + m.groupValues[3].replace(" of that type", " of the chosen type"))?.first ?: return@let else null
            a.untilOut = Until(kind.replace("$CHOSEN", "").trim().replace(' ', '&') + (if (CHOSEN in kind) "&$CHOSEN" else ""), count, m.groupValues[4].isNotEmpty())
        }
        if (Regex("look at the top card of your library\\. if it's a land card, you may put it onto the battlefield tapped\\.?$").containsMatchIn(said)) a.topLand = true
        Regex("(?:you )?gets? ((?:\\{e\\})+)").find(said)?.let { m -> a.energy = m.groupValues[1].count { it == 'e' } }
        Regex("you get (\\w+) \\{e\\}").find(said)?.let { a.energy = number(it.groupValues[1]) }
        Regex("you (?:may )?pay (?:((?:\\{e\\})+)|(\\w+) \\{e\\})[.,]").find(said)?.let { m -> a.payEnergy = if (m.groupValues[1].isNotEmpty()) m.groupValues[1].count { it == 'e' } else number(m.groupValues[2]) }
        if (Regex("you get an experience counter").containsMatchIn(said)) a.experience = 1

        if (Regex("^choose target creature card in your graveyard\\. if that card's mana value is less than or equal to the number of experience counters you have, return it to the battlefield").containsMatchIn(said)) a.merenBack = true
        if (Regex("target creature (?:becomes [a-z]+ and )?gains haste until end of turn").containsMatchIn(said)) a.bestHaste = true
        if (Regex("^add x mana in any combination of colors, where x is the total power of attacking creatures").containsMatchIn(said)) {
            a.amount = Amount(Of.COUNT, Gives.MANA, null, Count(Tally.ATTACK_POWER), 1, setOf('W', 'U', 'B', 'R', 'G'))
            a.keepMana = true
        }
        if (Regex("exile any number of (?:other )?target nonland permanents you control, then return those cards to the battlefield").containsMatchIn(said)) a.flickerAll = true
        Regex("double the power of (?:each (.+?)|target creature)(?: you control)? until end of turn").find(said)?.let { m -> a.doublePower = if (m.groupValues[1].isEmpty()) Who(emptyList()) else whoOf(m.groupValues[1]) }
        if (Regex("^sacrifice any number of artifacts, enchantments, and/or tokens\\. return that many creature cards from your graveyard to the battlefield").containsMatchIn(said)) a.tradeBack = true
        Regex("search your library for an? ([a-z ]+?) card with mana value (\\d+) or less and cast that card without paying its mana cost").find(said)?.let { m -> a.searchCast = m.groupValues[1].let { k -> Regex("^([a-z]+) or ([a-z]+) ([a-z]+)$").find(k)?.let { "${it.groupValues[1]}&${it.groupValues[3]}|${it.groupValues[2]}&${it.groupValues[3]}" } ?: k.replace(' ', '&') } to m.groupValues[2].toInt() }
        Regex("you may cast (?:up to (one|two|three) )?(?:target )?(instant|sorcery|instant or sorcery|instant and/or sorcery) (?:cards?|spells?)(?: with (?:total )?mana value (\\d+) or less)? from (?:your|a) graveyard(?: and/or hand)?(?: this turn)?( without paying (?:its|their) mana costs?)?").find(said)?.let { m ->
            if (m.groupValues[4].isEmpty()) a.yardFlash = 1
            else a.yardFree = YardFree(m.groupValues[2].replace("and/or", "or"), number(m.groupValues[1]).coerceAtLeast(1), m.groupValues[3].toIntOrNull() ?: 99)
        }
        if (Regex("exile an instant or sorcery card at random from your graveyard\\. then copy each card exiled with this enchantment").containsMatchIn(said)) a.bombard = true
        Regex("each opponent (?:[^.]*? and )?gets (an?|two|three) (?:additional )?poison counters?").find(said)?.let { a.poisonAll = number(it.groupValues[1]).coerceAtLeast(1); a.poison = 0 }
        if (Regex("you may cast a permanent spell with equal or lesser mana value from your hand without paying its mana cost").containsMatchIn(said)) a.handLesser = true
        Regex("(?:look at|exile|reveal) (?:the top (\\w+) cards|(that many) cards from the top) of your library\\. you may (?:cast an? (.*?)spell (?:with mana value less than or equal to [^.]*?power[^.]*? )?from among them[^.]*? without paying its mana cost|exile a nonland card from among them.*cast the exiled card without paying its mana cost)").find(said)?.let { m ->
            a.freeTop = FreeTop(number(m.groupValues[1]), false, 1, m.groupValues[3].trim().let { if (it.isEmpty()) emptyList() else kinds152(it) }, -1, false, if (m.groupValues[2].isEmpty()) null else Count(Tally.THAT), if ("less than or equal to" in m.value) STRONGEST else 0)
            a.dig = null
            a.impulse = 0
        }
        if (Regex("^reveal the top card of your library\\. you may cast it without paying its mana cost if it's a spell with lesser mana value\\. if you don't cast it, put it into your hand").containsMatchIn(said)) a.freeTop = FreeTop(1, false, 1, emptyList(), -1, false, limit = LESSER, toHand = true)
        Regex("^exile cards from the top of your library until you exile an? ([a-z]+) nonland card with lesser mana value\\. you may cast that card without paying").find(said)?.let { a.freeTop = FreeTop(1, true, 1, listOf(it.groupValues[1]), -1, false, limit = LESSER) }
        Regex("return (all|up to (?:one|two|three)|target|each) ([a-z]+) cards? of (?:the chosen|that) type from your graveyard to (the battlefield|your hand)").find(said)?.let { m ->
            a.reanimate = 0; a.reanimateKind = null
            a.back = Back(if (m.groupValues[1] in setOf("all", "each")) ALL else number(m.groupValues[1].removePrefix("up to ")).coerceAtLeast(1), listOf("${m.groupValues[2]}&$CHOSEN"), if ("hand" in m.groupValues[3]) To.HAND else To.FIELD, -1, -1, false, false, false, false)
        }
        Regex("return another target ([a-z]+) card with lesser mana value from your graveyard to the battlefield").find(said)?.let { m -> a.reanimate = 0; a.reanimateKind = null; a.back = Back(1, listOf(m.groupValues[1]), To.FIELD, LESS, -1, false, false, false, true) }
        Regex("search your library for an? ([a-z ]+?) card with mana value (\\d+) or greater, reveal it, (?:put it into your hand|then shuffle and put that card on top)").find(said)?.let { m ->
            a.search = Search(listOf(m.groupValues[1].replace(' ', '&') + "&mv:" + m.groupValues[2]), -1, if ("on top" in m.value) To.TOP else To.HAND, 1)
        }
        if (Regex("^you may copy the exiled card\\. if you do, you may cast the copy without paying its mana cost").containsMatchIn(said)) a.imprinted = true
    }

    /** The same said another way, so a reader knows it (as [say152]). */
    private fun say153(line: String): String = line
        .replace(Regex("^(When(?:ever)? this creature attacks), you may tap X untapped (\\w+?)s? you control\\. If you do, this creature gets \\+X/\\+0 until end of turn and deals X damage to the player or planeswalker it's attacking"), "$1, it deals X damage to any target, where X is twice the number of $2 you control")
        .replace(Regex("^((?:\\{[^}]+\\})+): (?!Target|Creatures|This)[A-Z][\\w'-]+ gains haste until end of turn"), "$1: This creature gains haste until end of turn")
        .replace(Regex("^(?:Landfall — )?Whenever a land you control enters, you may return (target [a-z ]+ card) from your graveyard to your hand\\. If that land is an? (\\w+), you may return that [a-z ]+ card to the battlefield instead"), "Landfall — Whenever a land you control enters, you may return $1 from your graveyard to your hand")
        .replace(Regex("^Creature tokens you control have haste"), "Tokens you control have haste")
        .replace(Regex("^(?:Other )?[Aa]rtifact creatures you control have haste"), "Artifacts you control have haste")
        .replace(Regex("that player gets (\\w+) poison counters?"), "target player gets $1 poison counters")
        .replace(Regex("[Tt]arget player draws X cards and loses X life, where X is the number of creatures they control of the chosen type"), "You draw X cards and lose X life, where X is the number of creatures of the chosen type you control")
        .replace(Regex("draw cards equal to its power"), "draw X cards, where X is its power")
        .replace(Regex("[Dd]raw cards equal to the greatest mana value among"), "draw X cards, where X is the greatest mana value among")
        .replace(Regex("[Ee]ach opponent loses life equal to that card's mana value"), "each opponent loses X life, where X is that card's mana value")
        .replace(Regex("then draws that many cards minus one"), "then draws that many cards")

        .replace(Regex("(\\+1/\\+1 counters?) and an? (?:flying|trample|menace|lifelink|vigilance|first strike|deathtouch|haste) counter on"), "$1 on")
        .replace(Regex("\\b([Ee])arthbend (\\d+|X)\\b(?=[.,]|$)")) { m -> "create a ${m.groupValues[2]}/${m.groupValues[2]} Earthland creature token with haste" }
        .replace(Regex("^At the beginning of each player's upkeep, (?:this \\w+|[A-Z][^,.]*?) deals (\\d+) damage to (?:them|that player)"), "At the beginning of your upkeep, each opponent loses $1 life and you lose $1 life")
        .replace(Regex("^At the beginning of each opponent's upkeep, (?:this \\w+|[A-Z].*?) deals (\\d+) damage to that player(?: unless they sacrifice a creature of their choice)?"), "At the beginning of your upkeep, each opponent loses $1 life")
        .replace(Regex("^Whenever a player draws a card, this (\\w+) deals (\\d+) damage to that player"), "Whenever an opponent draws a card, that player loses $2 life")
        .replace(Regex("^Creatures of the chosen color get "), "Creatures you control of the chosen color get ")
        .replace(Regex("^Whenever you discard one or more cards, this creature deals that much damage to each opponent"), "Whenever you discard a card, this creature deals 1 damage to each opponent")
        .replace(Regex("put X \\+1/\\+1 counters on target creature, where X is that creature's power"), "put X +1/+1 counters on target creature, where X is the greatest power among creatures you control")
        .replace(Regex("^Whenever one or more (creatures you control with power \\d+ or greater) attack, search your library for up to that many basic land cards, put them onto the battlefield tapped, then shuffle"), "Whenever you attack, search your library for up to X basic land cards, put them onto the battlefield tapped, then shuffle, where X is the number of $1")
        .replace(Regex("^Choose target creature you control\\. Whenever that creature deals combat damage to a player(?: or planeswalker)? this turn, draw that many cards"), "Draw X cards, where X is the greatest power among creatures you control")
        .replace(Regex("^Each creature you control gets \\+1/\\+0 for each time it has attacked this turn"), "Attacking creatures you control get +1/+0")
        .replace(Regex("^Whenever a nontoken creature enters, if this artifact is untapped, that creature's controller creates "), "Whenever a nontoken creature you control enters, create ")
        .replace(Regex("^You may play up to (two|three) additional lands this turn"), "You may play $1 additional lands this turn")
        .replace(Regex("^At the beginning of each player's upkeep, if that player has no cards in hand, that player draws "), "At the beginning of your upkeep, if you have no cards in hand, draw ")
        .replace(Regex("^Double all damage that sources you control of the chosen type would deal"), "If a source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead")
        .replace(Regex("double the number of each kind of counter on (?:any number of target permanents|each creature you control)"), "double the number of +1/+1 counters on each creature you control")
        .replace(Regex("^When this artifact is put into a graveyard from the battlefield, "), "When this creature dies, ")
        .replace(Regex("^At the beginning of each end step, if a player lost (\\d+) or more life this turn, you "), "At the beginning of your end step, if an opponent lost $1 or more life this turn, you ")
        .replace(Regex("[Rr]eveal cards from the top of your library until you reveal a (?:basic )?land card\\. Put that card onto the battlefield tapped and the rest on the bottom of your library in (?:a random|any) order"), "search your library for a basic land card, put it onto the battlefield tapped, then shuffle")
        .replace(Regex("Reveal the top (\\w+) cards of your library\\. Put all land cards from among them onto the battlefield tapped and the rest"), "Look at the top $1 cards of your library. Put all land cards from among them onto the battlefield tapped and the rest")
        .replace(Regex("reveal that many cards from the top of your library\\. (?:You may )?[Pp]ut (any number of|a) ([\\w /]+?) cards? from among them onto the battlefield")) { m ->
            "look at the top X cards of your library, where X is that much. Put ${if (m.groupValues[1] == "a") "two" else "any number of"} ${m.groupValues[2].replace(Regex("^(\\w+) card and/or a (\\w+)$"), "$1 or $2")} cards from among them onto the battlefield" }
        .replace(Regex("(mill that many cards)\\. Put any number of land cards from among them onto the battlefield tapped"), "look at the top X cards of your library, where X is that much. Put any number of land cards from among them onto the battlefield tapped. Put the rest into your graveyard")
        .replace(Regex("^When this creature leaves the battlefield, (?=return|draw|create|search|each)", I), "When this creature dies, ")
        .replace(Regex("^(When [^,.]+ dies), (?:you may )?exile it\\. (?:If|When) you do, ", I), "$1, ")
        .replace(Regex("(Whenever [^,.]+? deals) damage to (?:a player|an opponent), "), "$1 combat damage to a player, ")
        .replace(Regex("[Cc]reate [A-Z][^,.]{2,40}, an? legendary (\\d+/\\d+)"), "create a $1")
        .replace(Regex("(create an? (?:\\w+ )?X/X [^.]*?), where X is the amount of damage [^.]*"), "$1, where X is that much damage")
        .replace(Regex("(?:[Tt]arget creature you control|[Ee]nchanted creature|[Tt]arget creature) deals damage equal to its power to any (?:other )?target"), "it deals X damage to any target, where X is the greatest power among creatures you control")
        .replace(Regex("^Each player (?:may )?puts? an? ([a-z, ]+?) cards? from their (hand|graveyard) onto the battlefield")) { m -> if (m.groupValues[2] == "hand") "You may put a ${m.groupValues[1]} card from your hand onto the battlefield" else "Return target ${m.groupValues[1]} card from your graveyard to the battlefield" }
        .replace(Regex("[Ss]earch your library for a card (?:that shares a color with a legendary creature you control|with mana value less than or equal to the number of lands you control), reveal it"), "search your library for a card, reveal it")
        .replace(Regex("[Tt]arget player searches their library for a basic land card, puts it onto the battlefield tapped, then shuffles"), "search your library for a basic land card, put it onto the battlefield tapped, then shuffle")
        .replace(Regex("^Threshold — Return that card from your graveyard to the battlefield instead if there are seven or more cards in your graveyard"), "If there are seven or more cards in your graveyard, return target creature card from your graveyard to the battlefield")
        .replace(Regex("^• [\\w']+ — (?=Whenever|At the|When|Creatures|You may)"), "")
        .replace(Regex("^You may cast this card from your graveyard or from exile\\."), "You may cast this card from your graveyard as long as you control a land.")
        .replace(Regex("^You may cast this card from your graveyard by paying ((?:\\{[^}]+\\})+) and exiling (\\w+) other cards from your graveyard rather than paying its mana cost\\."), "Escape—$1, Exile $2 other cards from your graveyard.")
        .replace("Shuffle your library, then exile the top card. Until end of turn, you may play that card without paying its mana cost.", "Exile the top card of your library. Until end of turn, you may play that card without paying its mana cost.")
        .replace(Regex("Shuffle your library, then reveal cards from the top of it until you reveal a nonland card\\. Exile that card and put the rest [^.]*\\. You may cast the exiled card without paying its mana cost"), "Exile cards from the top of your library until you exile a nonland card. You may cast that card without paying its mana cost")
        .replace(Regex("(You may cast (?:it|that card) without paying its mana cost) if that spell's mana value is 8 or less\\. If you don't, put that card into your hand"), "$1")
        .replace(Regex("^(?:Landfall — )?Whenever a land you control enters, you may return target nonland permanent card from your graveyard to your hand\\. If that land is a Plains, you may return that nonland permanent card to the battlefield instead\\."),
            "Whenever another plains you control enters, return target nonland permanent card from your graveyard to the battlefield.")
        .replace("Return target Dragon creature card or Ugin planeswalker card", "Return target Dragon card")
        .replace(Regex("^((?:\\{[^}]+\\}(?:, )?)*(?:, )?)Exile this (creature|artifact|enchantment|land)(?=[:,])")) { "${it.groupValues[1]}Sacrifice this ${it.groupValues[2]}" }
    /** A line with a number in place of X: "mana value 4", "4/4", "+4/+4", "four cards". Since 1.153. */
    private fun xText(line: String, x: Int): String = (if (x == 1) line.replace("X tokens that are copies of", "a token that's a copy of") else line)
        .replace(Regex("\\btwo times X\\b"), "${2 * x}").replace(Regex("\\b([Aa]mass [A-Z][a-z]+) X\\b"), "$1 $x").replace(Regex("(mana value|power|toughness) X\\b"), "$1 $x").replace(Regex("\\bX/X\\b"), "$x/$x").replace(Regex("\\+X/"), "+$x/").replace(Regex("/\\+X"), "/+$x")
        .replace(Regex("\\b[Tt]wice X\\b"), xWord(2 * x)).replace(Regex("\\bhalf X\\b"), xWord((x + 1) / 2)).replace(Regex("\\bX (life|damage)\\b"), "$x $1").replace(Regex("\\bX\\b"), xWord(x))

    private fun xWord(n: Int) = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").getOrNull(n) ?: "$n"

    /** What a spell with {X} in its cost does for each X, when no other reader knows it. The text without those lines. Since 1.153. */
    private fun readX(w: WinCard, text: String): String {
        val low = text.lowercase()
        if (w.xCounters > 0 && !w.creature || Regex("creates? x (?:[\\w-]+ ){0,4}?\\d+/\\d+|draws? x cards|x damage|loses x life|until you reveal x land cards|any number of permanent cards with mana value x or less|half x (?:life|cards)|sacrifice x|repeat the following|roll x|power x times").containsMatchIn(low)) return text
        val lines = text.split('\n').filter { l ->
            Regex("\\bX\\b").containsMatchIn(l.replace(Regex("\\{X\\}"), "")) && "where X" !in l && !l.startsWith("If X") && "enters with X" !in l && ':' !in l && "additional cost" !in l && "spell costs" !in l && ('"' !in l || Regex("creates? ", I).containsMatchIn(l.substringBefore('"'))) && !Regex("gets? \\+X/").containsMatchIn(l) &&
                (!w.permanent || Regex("^When (?:you cast this spell|[^,.]+ enters), ").containsMatchIn(l))
        }
        if (lines.isEmpty()) return text
        val said = lines.map { ownName(w, it.replace(reminder, "")).removePrefix("• ").replace(Regex("^When (?:you cast this spell|[^,.]+ enters), (?:if you cast it, )?(?:you may )?"), "").replace(Regex("\\. If X is [^.]*(?=\\.)"), "") }
        val does = (1..10).map { x -> Ability().also { a -> for (l in said) { val t = say152(say153(xText(l, x))); readAbility(a, t, w, full = true); readAmount(a, t, w, null) }
            val all = said.joinToString("\n").lowercase()
            if ("proliferate x times" in all) a.proliferate = x
            if ("manifest dread x times" in all) { a.manifest = x; a.manifestCounters = x }
            // Dread Summons: four players mill X cards each, about a quarter of them creatures.
            if ("each player mills x cards. for each creature card" in all) a.tokens = x

            if ("fractal creature token. put x +1/+1 counters on it" in all) a.token = a.token?.copy(power = x, toughness = x) } }
        if (!does[2].anyNow()) return text
        w.xDoes = does
        return text.split('\n').filter { it !in lines }.joinToString("\n")
    }

    /** An ability whose cost has X in it, once for each X (the biggest first). Since 1.153. */
    private fun spellOutX(line: String): String {
        val head = line.substringBefore(':', "")
        val does = line.substringAfter(':')
        if (head.isEmpty() || '"' in head || "where X" in does || !Regex("\\{X\\}|\\bX\\b").containsMatchIn(head) || !Regex("mana value X|power X|\\bX (?:cards|target|artifact|creature|\\d+/\\d+|Treasure)|draws? X").containsMatchIn(does)) return line
        val n = Regex("\\{X\\}").findAll(head).count()
        // One {X} for "draw X cards" was read before: all the mana left goes into it (Ability.drawX).
        if (n == 1 && Regex("\\b[Dd]raws? X cards").containsMatchIn(does)) return line
        return (6 downTo 1).joinToString("\n") { x -> xText(if (n > 0) head.replace(Regex("(?:\\{X\\})+"), "{${n * x}}") else head, x) + ":" + xText(does, x) }
    }
    private val WORDS = listOf("zero", "one", "two", "three", "four", "five")

    private val enterMore = Regex("^(?:each )?(other )?(?:each )?(.+?) (?:you control )?enters? with (an|two|three|four|a number of) additional \\+1/\\+1 counters? on (?:it|them)(?: for each (.+?)|(?: equal to|, where x is) .+?)?\\.?$")
    private val equipSome = Regex("^equip ([a-z][a-z' -]*?) ?((?:\\{[^}]+\\})+)")
    private val kindPumpText = Regex("^(other )?((?:[a-z-]+ )*[a-z-]+?) you control get \\+(\\d+)/[+-]\\d+(?: and gain [a-z ,]+?)? until end of turn")
    private val basePumpText = Regex("(?:^|, )(?:until end of turn, )?(?:each )?(.+?) (?:you control )?(?:have|has) base power and toughness (\\d+|x)/(?:\\d+|x)(.*)$")
    private val chosenColourLord = Regex("^(other )?creatures you control of the chosen color get \\+(\\d+)/")
    private val countersReaction = Regex("^whenever (?:(?:you put )(?:a|one or more) \\+1/\\+1 counters? on (.+?)|(?:a|one or more) \\+1/\\+1 counters? (?:is|are) put on (.+?)(?: under your control)?), (.+)$", I)

    /** Whole lines read since 1.152, when nothing before could. True when read. */
    private fun read152(w: WinCard, line: String): Boolean {
        val own = ownName(w, line)
        val low = own.lowercase()
        if (!w.permanent) return false
        if ("from the top of your library" in low && readFromTop(w, own)) return true
        if ("graveyard" in low && readYard(w, own)) return true
        if (Regex("^at the beginning of each end step, each opponent loses life equal to the life (?:they|that player) lost this turn").containsMatchIn(low)) { w.lossAgain = true; return true }
        if (low.startsWith("if you would proliferate, proliferate twice instead")) { w.proliferateTimes = true; return true }
        Regex("^the first ((?:[a-z]+ )*?)spell you cast (?:each turn|during each of your turns) costs \\{(\\d)\\} less to cast").find(low)?.let { m -> w.firstLess = m.groupValues[1].trim().replace(' ', '&') to m.groupValues[2].toInt(); return true }
        if (low.startsWith("spells of the chosen type you cast cost {w}{u}{b}{r}{g} less to cast")) { w.pipsLess = true; return true }
        if (low.startsWith("lands you control have \"{t}: create a treasure token")) { w.landTreasures = true; return true }
        if (Regex("^whenever an opponent loses life during your turn, you draw that many cards").containsMatchIn(low)) { w.lossDraw = true; return true }
        Regex("^equip abilities you activate cost \\{(\\d)\\} less").find(low)?.let { w.equipLess += it.groupValues[1].toInt(); return true }
        Regex("^(other )?((?:[a-z]+s, )+(?:and )?[a-z]+s) you control get \\+(\\d+)/\\+\\d+\\.?$").find(low)?.let { m ->
            val who = whoOf(m.groupValues[2].replace(", and ", ", "), m.groupValues[1].isNotEmpty()) ?: return@let
            w.lords += Lord(null, m.groupValues[3].toInt(), m.groupValues[1].isNotEmpty(), who = who)
            w.anthem += m.groupValues[3].toInt()
            return true
        }
        // More mana from what makes colourless mana, or the chosen colour.
        Regex("^whenever (?:you tap an? (land|permanent) for \\{c\\}|(a land)'s ability causes you to add one or more mana of the chosen color), add an additional").find(low)?.let { m ->
            w.manaExtra = (if (m.groupValues[1] == "permanent") "permanent" else "land") to emptySet()
            w.manaExtraOnly = if (m.groupValues[1].isEmpty()) CHOSEN_COLOUR else "colorless"
            return true
        }
        if (Regex("^whenever a source you control deals noncombat damage to an opponent, you draw that many cards").containsMatchIn(low)) { w.burnDraw = true; return true }
        Regex("^hideaway (\\d+)").find(low)?.let { w.hideaway = it.groupValues[1].toInt(); return true }
        Regex("^activated abilities of (.+?) (?:you control )?cost \\{(\\d)\\} less to activate").find(low)?.let { m ->
            w.abilityLess += (whoOf(m.groupValues[1].removeSuffix(" you control")) ?: return@let) to m.groupValues[2].toInt()
            if (m.groupValues[1].startsWith("artifacts")) w.equipLess += m.groupValues[2].toInt()
            return true
        }
        Regex("^whenever you draw (?:a|one or more) cards?(, if it isn't the first card you've drawn this turn| except the first (?:one|card) (?:you draw )?(?:in )?each (?:of your draw steps?|turn))?, (.+)$", I).find(own)?.let { m ->
            val a = reaction(w, m.groupValues[2], On.CAST) ?: return@let
            w.onDraw.parts += a
            if (m.groupValues[1].isNotEmpty()) w.drawNotFirst = true
            return true
        }
        Regex("^whenever you (?:cycle or )?discard (an?|another|one or more) (?:([a-z, ]+?) )?cards?, (.+)$", I).find(own)?.let { m ->
            val a = reaction(w, m.groupValues[3], On.CAST) ?: return@let
            w.onDiscard += Discards(m.groupValues[2].lowercase().split(Regex("[, ]+")).filter { it.isNotEmpty() && it != "and" }, m.groupValues[1].lowercase().startsWith("one"), a)
            return true
        }
        growText.find(low)?.let { m -> if (countOf.find(low)?.takeIf { "+1/+1 for each" in low } == null && w.powerPer == null && w.grows.isEmpty()) tallyOf(m.groupValues[2])?.let { w.grows += Grow(it, m.groupValues[1].toInt()); return true } }
        chosenColourLord.find(low)?.let { m ->
            w.lords += Lord(null, m.groupValues[2].toInt(), false, who = Who(listOf(listOf("creature", CHOSEN_COLOUR)), m.groupValues[1].isNotEmpty()))
            w.anthem += m.groupValues[2].toInt()
            return true
        }
        enterMore.find(low)?.let { m ->
            val who = whoOf(m.groupValues[2], m.groupValues[1].isNotEmpty()) ?: return@let
            if (m.groupValues[3] == "a number of" || "where x is" in low) return@let
            val each = m.groupValues[4].replace("you already control", "you control")
            val per = if (each.isEmpty()) null else tallyOf(each) ?: return@let
            w.enterCounters = Triple(who, if (m.groupValues[3] == "an") 1 else number(m.groupValues[3]), per)
            return true
        }
        Regex("^\\{x\\}: until end of turn, (.+?) you control have base power and toughness x/x").find(low)?.let { m -> w.baseX = whoOf(m.groupValues[1]) ?: return@let; return true }
        countersReaction.find(own)?.let { m ->
            val words = m.groupValues[1] + m.groupValues[2]
            val self = words.lowercase() == "this creature"
            val who = if (self) Who(listOf(listOf("itself")), self = true) else whoOf(words.replace(Regex("^(?:an?|another) ", I), ""), words.lowercase().startsWith("another")) ?: return@let
            val a = reaction(w, m.groupValues[3].replace("draw that many cards", "draw a card"), On.COUNTERS) ?: return@let
            a.thatDraws = "draw that many cards" in low
            a.oncePerTurn = a.oncePerTurn || "only once each turn" in low
            w.reactions += Reaction(On.COUNTERS, who, false, a)
            return true
        }
        return false
    }

    /** A creature or a permanent entering, when no older reader knew what it does. */
    private fun readEnter152(w: WinCard, line: String) {
        val own = ownName(w, line)
        val m = enterReaction.find(own) ?: return
        val lead = m.groupValues[2].lowercase()
        val who = whoOf(m.groupValues[3], lead == "another" || "other" in lead, m.groupValues[1].isNotEmpty()) ?: return
        if ("opponent" in m.groupValues[3].lowercase()) return
        val a = reaction(w, m.groupValues[4], On.ENTER) ?: return
        a.oncePerTurn = a.oncePerTurn || lead.startsWith("one or more") || "only once each turn" in own.lowercase()
        w.reactions += Reaction(On.ENTER, who, false, a)
    }


    /**
     * Counters with a name that do something later: a number of them it's about (Beastmaster Ascension's seven quest
     * counters), one taken off as a cost, a card for each. Counted as a turning card's are (since 1.143).
     */
    private fun readNamed(w: WinCard, text: String): String {
        if (!w.permanent || w.markName != null || w.planeswalker || "Station" in text || "Saga" in w.subtypes || "turn this over" in text) return text
        val low = ownName(w, text.replace(reminder, "")).lowercase()
        val name = marksPut.findAll(low).map { it.groupValues[1] }.firstOrNull { it !in noMarks } ?: return text
        val used = Regex("(?:or more|has no|are no) $name counters on|remove (?:an?|one|two|three|four|five|six|seven|eight|nine|ten|twelve|x) $name counters? from (?:this|it)|(?:for each|number of) $name counters? on|when the [a-z]+ $name counter is put")
        if (!used.containsMatchIn(low)) return text
        w.markName = name
        Regex("enters with ([a-z]+) $name counters? on it").find(low)?.let { w.marksStart = number(it.groupValues[1]) }
        return text.split('\n').filterNot { raw ->
            val line = ownName(w, raw.replace(reminder, "").trim()).lowercase()
            Regex("^this [a-z]+ enters with [a-z]+ $name counters? on it\\.?$").matches(line) || Regex("^when the ([a-z]+) $name counter is put on this [a-z]+, (.+)$").find(line)?.let { m ->
                val n = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth").indexOf(m.groupValues[1]) + 1
                if (n == 0 || unsure(m.groupValues[2])) return@let false
                readAbility(w.onMarks, m.groupValues[2], w, full = true)
                if (w.onMarks.anyNow()) w.marksAt = n
                w.marksAt > 0
            } == true
        }.joinToString("\n") { it.replace(Regex("(or more|has no|are no) $name counters on", I), "$1 named $name counters on") }
    }

    private const val CHOSEN_COLOUR = "chosen color"

    /** A Class's levels: the card again with the lines so far, what each costs, and what it does on the way up. Since 1.152. */
    private fun readClass(w: WinCard, c: StatsCard, text: String, own: Set<Char>, lands: List<StatsCard>, comboKeys: Set<String>) {
        if ("Class" !in w.subtypes) return
        val at = Regex("^((?:\\{[^}]+\\})+): level (\\d)", I)
        val kept = ArrayList<String>()
        var level = 1
        fun done() { if (level > 1) w.levels += level to classify(c.copy(oracleText = kept.joinToString("\n")), own, lands, comboKeys).also { it.front = w } }
        for (line in text.split('\n')) {
            val m = at.find(line)
            if (m != null) {
                done()
                level = m.groupValues[2].toInt()
                w.classCosts += level to ManaOddsCalc.cost(m.groupValues[1])
                continue
            }
            val does = Regex("^when this class becomes level \\d, (.+)$", I).find(line)
            if (does == null) { kept += line; continue }
            val a = Ability()
            readAbility(a, does.groupValues[1], w, full = true)
            readAmount(a, does.groupValues[1], w, null)
            if (a.anyNow()) w.classDoes += level to a
        }
        done()
    }

    /** What an effect does since 1.152. */
    private fun readEffect152(a: Ability, text: String) {
        Regex("put (a|two|three|four) \\+1/\\+1 counters? on each of (?:up to )?(one|two|three|four|five) (?:other )?target (?:attacking )?creatures", I).find(text)?.let { m ->
            a.eachCounters = number(m.groupValues[1]); a.eachCreatures = number(m.groupValues[2])
        }
        val said = text.trim().lowercase()
        kindPumpText.find(said)?.let { m ->
            val words = m.groupValues[2]
            if (words == "creatures" || Regex("\\b(?:target|each|attacking|it|that|this|equipped|enchanted|blocking|tapped)\\b").containsMatchIn(words)) return@let
            whoOf(words, m.groupValues[1].isNotEmpty())?.let { a.kindPump = it to m.groupValues[3].toInt() }
        }
        if ("target" !in said) basePumpText.find(said)?.let { m ->
            if ("until end of turn" !in said) return@let
            val who = if (m.groupValues[1] == "this creature") Who(listOf(listOf("itself")), self = true) else whoOf(m.groupValues[1].removePrefix("each ")) ?: return@let
            if (m.groupValues[2] != "x") a.basePower = m.groupValues[2].toInt()
            else a.baseCount = countIn(m.groupValues[3])?.first ?: return@let
            a.baseWho = who
        }
        readDig(a, said)
        readFree(a, said)
        readBack(a, said)
        val low = text.lowercase().split(Regex("(?<=\\.) ")).filterNot { " if " in " $it" && !it.startsWith("if you do") || "flip" in it }.joinToString(" ")
        Regex("\\buntap (?:up to )?(all|one|two|three|four|five|six|seven) (?:target )?lands?(?: you control)?(?=[.,]|$| and )").find(low)?.let { m ->
            a.untapLands = if (m.groupValues[1] == "all") ALL else number(m.groupValues[1])
        }
    }

    private val fromHandText = Regex(
        "put (any number of|up to (?:one|two|three|four|five|x)|an?|one|two|three) ((?:(?!cards?\\b|target |that )[a-z,/-]+ )*?)cards?(?: with mana value (\\d+) or less)? from your hand(?: or graveyard)? onto the battlefield( tapped)?",
    )
    private val podText = Regex(
        "search your library for an? ((?:[a-z]+ )*?)card [^.]*?mana value (equal to|x or less, where x is|less than or equal to) (\\d+|one|two) plus (?:the sacrificed|that) (?:creature|artifact|enchantment|permanent)'s mana value(.*)$",
    )
    private val freeTopText = Regex(
        "(?:exile|reveal)s? (?:the top (card|\\w+ cards) of (?:each player's|your|their) library|cards from the top of (?:your|their) library until (?:you|they) (?:exile|reveal) an? ([a-z]+) card)(?:\\.|,)?(?: then)?(?: until end of turn,)? you may (cast|play) " +
            "(any number of|up to \\w+|an?|that|those|one|two|it|the exiled) ?((?:[a-z]+,? )*?)(?:spells?|cards?)?\\b([^.]*?)without paying (?:its|their) mana costs?(.*)$",
    )

    /** Cards put in from the hand, found by what was sacrificed, cast from the top for free, and other amounts (since 1.152). */
    private fun readFree(a: Ability, said: String) {
        fromHandText.find(said)?.let { m ->
            val words = m.groupValues[2].trim()
            if (Regex("\\b(?:land|chosen|revealed|exiled)\\b").containsMatchIn(words)) {
                if (!a.landFromHand && Regex("^(?:basic )?land$").matches(words) && !m.groupValues[1].startsWith("any")) a.landFromHand = true
                return@let
            }
            val n = m.groupValues[1].removePrefix("up to ").let { if (it == "any number of") ALL else number(it).coerceAtLeast(1) }
            a.fromHand = FromHand(n, kinds152(words), m.groupValues[4].isNotEmpty(), m.groupValues[3].toIntOrNull() ?: -1)
        }
        podText.find(said)?.let { m ->
            if ("onto the battlefield" !in m.groupValues[4]) return@let
            a.pod = Pod(number(m.groupValues[3]), m.groupValues[2] == "equal to", kinds152(m.groupValues[1].trim()))
            a.search = null
        }
        if ("without paying" in said && !a.topFree) freeTopText.find(said)?.let { m ->
            val g = m.groupValues
            if ("opponent" in said.substring(0, m.range.first).substringAfterLast('.') || "from your hand" in g[6] || a.freeCast > 0) return@let
            val words = g[5].trim()
            if (Regex("\\b(?:copy|copies|same|different|chosen)\\b").containsMatchIn(words)) return@let
            val most = Regex("mana value (\\d+) or less").find(g[6])?.groupValues?.get(1)?.toInt() ?: if ("mana value" in g[6] || "mana value" in g[7] || "mana value" in m.value) return@let else -1
            val take = when (g[4]) { "any number of", "those" -> ALL; else -> number(g[4].removePrefix("up to ")).coerceAtLeast(1) }
            val until = g[2].isNotEmpty()
            a.freeTop = FreeTop(if (until || g[1] == "card") 1 else number(g[1].removeSuffix(" cards")).takeIf { it > 0 } ?: return@let, until, take, kinds152(if (until && g[2] != "nonland") g[2] else words), most, g[3] == "play")
            a.impulse = 0
        }
        if (Regex("you may play the exiled card without paying its mana cost").containsMatchIn(said)) a.hidden = true
        if (Regex("(?:that player|they|defending player|target opponent) loses? half their life, rounded up").containsMatchIn(said)) a.halfLife = true
        if (Regex("draws? cards equal to half the number of cards in (?:their|your) library").containsMatchIn(said)) { a.drawHalf = true; if ("half their life" in said) a.loseHalf = true }
        if (Regex("reveal the top card of your library and put (?:it|that card) into your hand\\. each opponent loses x life(?: and you gain x life)?, where x is (?:that card's|its) mana value").containsMatchIn(said)) { a.topDrain = true; a.topDrainGain = "you gain x life" in said }
        Regex("if you have fewer than (\\w+) cards in hand, draw cards equal to the difference").find(said)?.let { a.fillTo = number(it.groupValues[1]) }
        Regex("sacrifice any number of (other )?([a-z ]+?)\\. (?:if|when) you do, draw that many cards").find(said)?.let { m -> a.sacDraw = whoOf(m.groupValues[2], m.groupValues[1].isNotEmpty()) }
        if (a.landRamp == 0 && Regex("create an? (?:tapped )?(?:[a-z]+ )*land token").containsMatchIn(said)) { a.landRamp = 1; a.tokens = 0; a.token = null }
        if (Regex("(?:target creature you control|this creature) deals damage equal to its power to each (?:other creature and each )?opponent").containsMatchIn(said) && a.amount == null) a.amount = Amount(Of.COUNT, Gives.EACH, null, Count(Tally.GREATEST))
        Regex("discard (?:up to (one|two|three) cards|any number of cards)(?:\\. if you do, |, then )draw that many cards( plus one)?").find(said)?.let { m ->
            val n = number(m.groupValues[1]).coerceAtLeast(2)
            if (a.lootDraw == 0 && a.wheel == 0) { a.lootDraw = n + (if (m.groupValues[2].isEmpty()) 0 else 1); a.lootDiscard = n }
        }
    }

    private val digText = Regex(
        "(?:look at|reveal) the top (\\w+) cards of your library(?:, where x is ([^.]+))?\\. (?:then )?(?:you may )?(?:reveal|put|choose) (?:up to )?" +
            "(an?|one|two|three|four|any number of|all) ((?:(?!of them|of those|and put|from among|with )[a-z,/-]+ )*?)(?:cards? |of (?:them|those cards) |(?=from among))" +
            "(?:with (mana value|power) (\\d+|less than or equal to the number of lands you control)(?: or (less|greater))? )?(?:from among them )?(?:and put (?:it|them|that card|those cards) )?" +
            "(into your hand|onto the battlefield)( tapped)?( and attacking)?(.*)$",
    )
    private val impulseText = Regex(
        "exile the top (card|\\w+ cards) of your library(?:, where x is ([^.]+?))?(?:\\.|,) (?:then )?(until [^.]*?, |during any turn [^.,]*, )?you may (play|cast) (?:that card|those cards|it|them|cards exiled this way|(?:the|an) exiled cards?|one of (?:them|those cards))([^.]*)\\.?(.*)$",
    )

    /** What an effect takes from the top of the library (since 1.152). */
    private fun readDig(a: Ability, said: String) {
        if ("library" !in said) return
        // "A land onto the battlefield, else a card" has its own reader.
        if (a.digLand == 0 && digLandText.find(said) == null) digText.find(said)?.let { m ->
            val g = m.groupValues
            val also = if ("you may play the exiled card this turn" in g[11]) 1 else 0
            val count = if (g[2].isEmpty()) null else countIn(g[2])?.first ?: return@let
            if (g[1] == "x" && count == null) return@let
            val low = g[5] == "mana value" && g[7] == "less"
            if (g[5].isNotEmpty() && g[6][0].isDigit() && !low && !(g[5] == "power" && g[7] == "greater")) return@let
            val words = g[4].trim().replace("instant or sorcery", "instant|sorcery").replace("instant and/or sorcery", "instant|sorcery").replace("chosen type", CHOSEN)
            if (Regex("\\b(?:same|different|that|named|shares?|other)\\b").containsMatchIn(words)) return@let
            val kinds = kinds152(words)
            a.dig = Dig(
                if (count != null) 0 else number(g[1]), count, if (g[3] == "all" || g[3] == "any number of") ALL else number(g[3]).coerceAtLeast(1) + also, kinds, g[8].startsWith("onto"),
                "into your graveyard" in g[11], if (low) g[6].toInt() else -1, if (g[5] == "power") g[6].toInt() else 0, g[6].startsWith("less"), g[9].isNotEmpty(), g[10].isNotEmpty(),
            )
        }
        if (a.dig == null) Regex("reveal the top card of your library\\. if it's a(?: ([a-z]+))? card, (?:you may )?put it onto the battlefield( tapped)?\\. (?:otherwise|if you don't put the card onto the battlefield), put (?:that card|it) into your hand").find(said)?.let {
            a.topOnto = it.groupValues[1]
        }
        if (Regex("look at the top card of your library\\. if it's a land card, you may put it onto the battlefield\\. if you don't put the card onto the battlefield, put it into your hand").containsMatchIn(said)) a.topOnto = "land"
        impulseText.find(said)?.let { m ->
            val g = m.groupValues
            if ("without paying" in g[5] || "face down" in said || "if you" in g[5]) return@let
            val n = if (g[1] == "card") 1 else number(g[1].removeSuffix(" cards"))
            a.impulseCount = if (g[2].isEmpty()) null else countIn(g[2])?.first ?: return@let
            if (n == 0 && a.impulseCount == null) return@let
            a.impulse = maxOf(n, 1)
            a.impulseCast = g[4] == "cast"
            val time = g[3] + g[5]
            a.impulseLast = if ("next" in time) 1 else if ("as long as" in time || "during any turn" in time || time.isBlank()) 50 else 0
        }
    }

    private val backText = Regex(
        "(?:return|put) (all|any number of|each|one, two, or three(?= target)|up to (?:one|two|three|four|five)|an?|one|two|three|four)? ?(another |other )?(?:target )?((?:(?!cards?\\b|target )[a-z/,-]+ )*?)cards?(?: with different names)?" +
            "(?:(?: each)? with (total )?(mana value|power) (\\d+) or less)? from (?:your|a|all) graveyards? (?:to|onto|on) (the battlefield|your hand|top of (?:your|its owner's) library)( tapped)?(.*)$",
    )
    private val entombText = Regex("search your library for (?:up to )?(an?|one|two|three|four|five) ((?:[a-z]+ )*?)cards?(?: [^,.]*)?, put (?:that card|it|them|those cards) into your graveyard, then shuffle")

    /** "Artifact, creature or land" is any of them, "noncreature, nonland" both; each kind's words joined with "&". */
    private fun kinds152(words: String): List<String> {
        val t = words.replace(Regex("instant (?:or|and/or|and) sorcery"), "instant|sorcery")
        val any = Regex(" (?:and/or|or|and) ").containsMatchIn(t)
        return (if (any) t.split(Regex(",? (?:and/or|or|and) (?:an? )?|, (?:an? )?")) else listOf(t)).map { k -> k.split(Regex("[ ,]+")).filter { it.isNotEmpty() }.joinToString("&") }.filter { it.isNotEmpty() }
    }

    /** What comes back from the graveyard, or goes there from the library (since 1.152). */
    private fun readBack(a: Ability, said: String) {
        if ("graveyard" !in said) return
        backText.find(said)?.let { m ->
            val g = m.groupValues
            val words = g[3].trim()
            if (Regex("\\b(?:this|that|those|these|it|them|opponent's|chosen|up)\\b").containsMatchIn(words) || "for each" in g[9]) return@let
            val field = "battlefield" in g[7]
            if (field && a.reanimate > 0) {
                if (a.reanimateSacrifice || a.reanimateEverything || !(words.isEmpty() || Regex("\\b(?:artifact|enchantment|permanent|planeswalker|equipment|aura)\\b").containsMatchIn(words)) || "creature" in words) return@let
                a.reanimate = 0
                a.reanimateKind = null
                a.reanimateMaxPower = -1
                a.reanimateMaxValue = -1
            }
            if (g[7] == "your hand" && a.toHand > 0) return@let
            val kinds = kinds152(words)
            val n = when (g[1]) { "all", "any number of", "each" -> ALL; "" -> 1; "one, two, or three" -> 3; else -> number(g[1].removePrefix("up to ")).coerceAtLeast(1) }
            val most = g[6].toIntOrNull() ?: -1
            a.back = Back(n, kinds, if (field) To.FIELD else if ("hand" in g[7]) To.HAND else To.TOP, if (g[5] == "mana value") most else -1, if (g[5] == "power") most else -1,
                g[4].isNotEmpty(), g[8].isNotEmpty(), Regex("(?:gains?|have|has) haste").containsMatchIn(g[9]), g[2].isNotEmpty())
        }
        entombText.find(said)?.let { m -> a.entomb = number(m.groupValues[1]).coerceAtLeast(1); a.entombKind = m.groupValues[2].trim().replace(' ', '&').ifEmpty { null } }
        if (Regex("each instant and sorcery card in your graveyard gains flashback until end of turn").containsMatchIn(said)) a.yardFlash = ALL
        else if (Regex("target instant or sorcery card in your graveyard gains flashback until end of turn").containsMatchIn(said)) a.yardFlash = 1
    }

    /** What a card does in the graveyard, or lets the cards there do (since 1.152). */
    private fun readYard(w: WinCard, own: String): Boolean {
        val low = own.lowercase()
        fun kinds(t: String) = t.trim().split(Regex(",? (?:and/or|or|and) |, ")).map { it.trim().replace(' ', '&') }.filter { it.isNotEmpty() }
        Regex("^escape—((?:\\{[^}]+\\})+), exile (\\w+) other cards from your graveyard").find(low)?.let { w.escape = ManaOddsCalc.cost(it.groupValues[1]) to number(it.groupValues[2]); return true }
        Regex("^each (.+?) card in your graveyard has escape\\. the escape cost is equal to the card's mana cost plus exile (\\w+) other cards from your graveyard").find(low)?.let {
            w.yardCast = YardCast(kinds(it.groupValues[1]), exile = number(it.groupValues[2])); return true
        }
        Regex("^(?:during your turn, )?(.+?) cards in your graveyard have retrace").find(low)?.let { w.yardCast = YardCast(listOf(it.groupValues[1].replace(' ', '&')), discardLand = true); return true }
        if (low.startsWith("during each of your turns, you may play a land and cast a permanent spell of each permanent type from your graveyard")) { w.crucible = true; w.yardCast = YardCast(listOf("permanent"), perType = true); return true }
        if (low.startsWith("during your turn, you may play cards from your graveyard")) { w.crucible = true; w.yardCast = YardCast(emptyList()); return true }
        if (low.startsWith("once during each of your turns, you may cast a permanent spell from your graveyard by sacrificing a land in addition to paying its other costs")) { w.yardCast = YardCast(listOf("permanent"), sacLand = true, perTurn = 1); return true }
        Regex("^as long as this card is in your graveyard and you control an? ([a-z]+), creatures you control have haste").find(low)?.let { w.yardHaste = it.groupValues[1]; return true }
        Regex("^whenever (?:one or more|an?) ((?:[a-z]+ )*?)cards? (?:is|are) put into your graveyard from (your library|anywhere), (.+)$", I).find(own)?.let { m ->
            val does = m.groupValues[3]
            val onto = Regex("^(?:you may )?put (them|it|one of them) onto the battlefield( tapped)?", I).find(does)
            val a = if (onto == null) reaction(w, does, On.CAST) ?: return@let else null
            w.onMilled += Milled(m.groupValues[1].trim().lowercase().replace(' ', '&').ifEmpty { null }, m.groupValues[2] == "anywhere", if (onto == null) 0 else if (onto.groupValues[1] == "one of them") 1 else ALL, onto?.groupValues?.get(2).orEmpty().isNotEmpty(), a)
            return true
        }
        if ("return this card from your graveyard to" in low) {
            val hand = "from your graveyard to your hand" in low
            Regex("^([^:]+): return this card from your graveyard to (?:the battlefield|your hand)([^\"]*)$", I).find(own)?.let { m ->
                val cost = Ability()
                if (abilityCost(m.groupValues[1].replace(Regex("^[^—:{]{1,40} — "), "").replace(Regex("sacrifice a (swamp and a )?forest", I), "sacrifice a forest"), cost) == null || cost.blightCost + cost.counterCost + cost.marksCost > 0 || cost.sacrificeSelf) return@let
                val attacked = "only if you attacked this turn" in m.groupValues[2].lowercase()
                if ("only if" in m.groupValues[2].lowercase() && !attacked) return@let
                // Since 1.153: something else sacrificed for it.
                cost.sacrificeCost?.let { cost.sacWho = whoOf(it) ?: return@let; cost.sacCount = 1; cost.sacrificeCost = null }
                w.rise = Rise(cost, On152.PAY, hand, if (attacked) Need(Check.ATTACKED) else null)
                return true
            }
            Regex("^(whenever a land you control enters|landfall — whenever a land you control enters|at the beginning of (?:your upkeep|combat on your turn|your end step|the end step)), (?:if ([^,]+), )?(?:you may )?(?:pay ((?:\\{[^}]+\\})+)\\. if you do, )?return this card from your graveyard to", I).find(own)?.let { m ->
                val t = m.groupValues[1].lowercase()
                val need = if (m.groupValues[2].isEmpty()) null else needOf(m.groupValues[2]) ?: return@let
                val cost = if (m.groupValues[3].isEmpty()) null else Ability().also { it.cost = ManaOddsCalc.cost(m.groupValues[3]) }
                w.rise = Rise(cost, if ("land" in t) On152.LAND else if ("upkeep" in t) On152.UPKEEP else if ("combat" in t) On152.COMBAT else On152.END, hand, need)
                return true
            }
        }
        return false
    }

    /** The triggers of a land (since 1.152): as it enters, at our upkeep, and for other permanents entering. */
    private fun readLandTriggers(w: WinCard, raw: String) {
        val line = say152(say153(ownName(w, raw.replace(reminder, "").trim().replace(Regex("^[^—:{]{1,40} — (?=when|whenever|at )", I), ""))))
        Regex("^when(?:ever)? this land enters(?: untapped)?, (?:you may )?(.+)$", I).find(line)?.let { m ->
            // Gaining life has a reader of its own.
            if (unsure(m.groupValues[1]) || "sacrifice it" in m.groupValues[1] || Regex("^you gain \\d+ life\\.?$").matches(m.groupValues[1])) return
            readAbility(w.landEnter, m.groupValues[1], w, full = true)
            return
        }
        Regex("^at the beginning of your upkeep, (.+)$", I).find(line)?.let { m ->
            Ability().also { readAbility(it, m.groupValues[1].replace("you may return", "return"), w, full = true) }.takeIf { it.anyNow() }?.let { w.onUpkeep.parts += it }
            return
        }
        if (line.startsWith("Whenever ") && " enters, " in line) readEnter152(w, line)
    }

    private val fromTopText = Regex("^(?:as long as (.+?), )?you may (?:play ((?:[a-z]+ )?lands))?(?: and )?(?:cast (.*?)spells?( of the chosen type)?(?: with (mana value|power) (\\d+) or greater)?(?: and ([a-z]+) spells)?)? from the top of your library\\b", I)

    private fun readFromTop(w: WinCard, own: String): Boolean {
        val m = fromTopText.find(own.lowercase()) ?: return false
        val g = m.groupValues
        val need = if (g[1].isEmpty()) null else if ("attached to a creature" in g[1]) null else needOf(g[1]) ?: return false
        val more = when { g[5] == "power" -> "&power:${g[6]}"; g[5] == "mana value" -> "&mv:${g[6]}"; g[4].isNotEmpty() -> "&$CHOSEN"; else -> "" }
        val spells = if ("cast " !in m.value) emptyList() else (g[3].trim().split(Regex(",? and |, ")).map { it.trim().removeSuffix(" spells") } + listOf(g[7]).filter { it.isNotEmpty() })
            .map { (it.replace(' ', '&') + more).removePrefix("&") }
        w.fromTop += FromTop(if (g[2].isEmpty()) null else g[2].removeSuffix("lands").trim().ifEmpty { "land" }, spells, need)
        return true
    }

    private fun readLine(w: WinCard, raw: String) {
        if (!w.permanent || !whenever152.containsMatchIn(raw)) return readLine0(w, raw)
        fun known() = w.known() + readScore(w) - 2 * w.drawTurn
        val before = known()
        val draws = w.draws()
        val was = w.drawTurn
        readLine0(w, raw)
        if (w.drawTurn == was && known() != before) return
        // The older rule is a card each turn for any trigger that draws: only when nothing says when it happens.
        if (w.draws() > draws) { w.drawTurn = was; return }
        val line = raw.replace(reminder, "").trim().replace(Regex("^[^—:{]{1,40} — (?=whenever)", I), "")
        val reactions = w.reactions.size
        readEnter152(w, line)
        val low = line.lowercase()
        if (w.reactions.size > reactions || !Regex("\\bdraws? ").containsMatchIn(low.substringAfter(", ")) || othersTrigger.containsMatchIn(low.substringBefore(", "))) w.drawTurn = was
    }

    private val whenever152 = Regex("^(?:[^—:{]{1,40} — )?whenever ", I)
    private val othersTrigger = Regex("\\b(?:an opponent|another player|opponents|you don't control|attacks you|casts their|other player)\\b")

    private fun readLine0(w: WinCard, raw: String) {
        // Since 1.55: reminder text left out (a Treasure's "{T}, Sacrifice this token: Add one mana" isn't the card's own),
        // ability words too ("Bad Breath — When…", not "Landfall —"), and investigating read as making a Clue.
        var line = raw.replace(reminder, "").trim()
        val exhaust = line.startsWith("exhaust — ", ignoreCase = true)
        if (!line.lowercase().startsWith("landfall")) line = line.replace(Regex("^[^—:{]{1,40} — (?=(?:when|whenever|at|if|as|each|creatures|other|this|you|tap|\\{))", I), "")
        if (Regex("^whenever you investigate for the first time each turn, investigate an additional time", I).containsMatchIn(line)) { w.investigateExtra = true; return }
        line = line.replace(Regex("\\binvestigate x times, where x is the number of opponents you have", I), "create three Clue tokens")
            .replace(Regex("\\binvestigate twice", I), "create two Clue tokens")
            .replace(Regex("\\binvestigate(?! that many| an additional| for the first)\\b", I), "create a Clue token")
        teamUntil.find(line)?.let { line = it.groupValues[1] + " until end of turn." }
        abilityUntil.find(line)?.let { line = it.groupValues[1] + it.groupValues[2] + " until end of turn." }
        // Curiosity (since 1.141): the damage counted here is the combat damage.
        line = line.replace("creature deals damage to an opponent", "creature deals combat damage to a player", ignoreCase = true)
        line = readGain(w, line)
        if (line.isEmpty()) return
        val low = line.lowercase()
        // A planeswalker's loyalty abilities (since 1.55).
        if (w.planeswalker) loyaltyLine.find(line)?.let { m ->
            // Since 1.153: "−X: Search for an artifact with mana value X or less", for each X it has loyalty for.
            if (m.groupValues[2].equals("x", true)) {
                if (Regex("where x is|\\bdamage\\b", I).containsMatchIn(m.groupValues[3])) return
                for (x in 1..9) Ability().also { a -> readAbility(a, xText(m.groupValues[3], x), w, full = true); readCounted(a, xText(m.groupValues[3], x), w); if (a.any) w.loyalties += -x to a }
                return
            }
            val cost = m.groupValues[2].toInt() * if (m.groupValues[1] == "+" || m.groupValues[1].isEmpty() && m.groupValues[2] == "0") 1 else -1
            val a = Ability()
            readAbility(a, m.groupValues[3], w, full = true)
            readCounted(a, m.groupValues[3], w)
            // Ultimates are kept since 1.63 (used when they do something here and the loyalty is there).
            w.loyalties += cost to a
            return
        }
        if (readFirst141(w, line)) return
        readArtifacts(w, line)
        sacrificeAbility.find(line)?.let { m ->
            w.sacrifice = SacrificeAbility(number(m.groupValues[1]), number(m.groupValues[2]), m.groupValues[3].toInt(), number(m.groupValues[4]))
            return
        }
        if (keywordLine.matches(low)) {
            val words = low.split(", ")
            if ("haste" in words) w.haste = true
            if ("double strike" in words) w.double = true
            // Since 1.148.
            if ("defender" in words) w.defender = true
            if ("vigilance" in words) w.vigilance = true
            if ("islandwalk" in words) w.islandwalk = true
            if ("triple strike" in words) w.triple = true
            w.exalted += words.count { it == "exalted" }
            if ("lifelink" in words) w.lifelink = true
            if ("infect" in words) w.infect = true
            w.cascade += words.count { it == "cascade" }
            if ("paradigm" in words) w.paradigm = true
            return
        }
        if (read142(w, line)) return
        if (read140(w, line, low)) return
        if (read70(w, line, low)) return
        if (read134(w, low)) return
        if (readSpecial(w, line, low)) return
        if (read141(w, line)) return
        if (read152(w, line)) return
        if (read153(w, line)) return
        // Since 1.62: combat and end step triggers also go the turn the card comes in, and "each end step" counts (once a
        // turn: ours) unless it has a condition ("if …", "for each opponent who drew two or more cards this turn").
        val late = lateTriggerText.containsMatchIn(low) &&
            !(Regex("^at the beginning of (?:each|the) end step, ").containsMatchIn(low) && (", if" in low || "this turn" in low))
        val recurring = low.startsWith("at the beginning of your") || low.startsWith("at the beginning of combat on your") || late
        val tap = tapAbility.containsMatchIn(low) && "sacrifice" !in low.substringBefore(':')
        if (recurring) { if (late) w.lateTrigger = true else w.earlyTrigger = true }
        if (recurring || tap) { if (low.startsWith("at the beginning of combat") || low.startsWith("at the beginning of each combat")) w.combatLines = true else w.otherLines = true }
        if (recurring || tap) w.steps = w.steps or when {
            low.startsWith("at the beginning of your upkeep") -> UPKEEP
            low.startsWith("at the beginning of your draw step") -> DRAW_STEP
            Regex("^at the beginning of (?:your|each|the) end step").containsMatchIn(low) -> END_STEP
            else -> OTHER_STEP
        }
        if (tap && "add {" !in low) w.tapTurn = true
        val once = !w.permanent || (low.startsWith("when ") && "enters" in low)
        val plain = line.replace(abilityWord, "")
        if (readKindTrigger(w, plain, plain.lowercase())) return
        // Since 1.55: abilities with {T} or a mana cost are used when it pays, not every turn for free.
        // Since 1.146 also with life alone ("Pay 7 life: Draw seven cards").
        if (w.permanent && Regex("^(?:\\{[^}]+\\}(?:, )?)+[^:]*:|^pay \\d+ life(?:, [^:]*)?:|^(?:remove an? \\+1/\\+1 counter from this creature|remove (?:an?|one|two|three|four|five|six|seven|eight|nine|ten|twelve) (?!loyalty|time|stun)[a-z]+ counters? from this [a-z]+|tap (?:two|three|four|five) untapped [a-z /-]+ you control|sacrifice (?:two|three|four|five) [a-z /-]+):").containsMatchIn(low.replace(anyAbilityWord, ""))) {
            if (readActivated(w, line, low, exhaust)) return
        }
        countOf.find(low)?.let { m ->
            // "Create a 0/0 Construct token with "This token gets +1/+1 for each artifact you control"": one token that grows.
            if ("\"this token gets +1/+1 for each" in low || "\"this creature gets +1/+1 for each" in low) return@let
            if (readScaled(w, line, low, m.groupValues[2], if (m.groupValues[1].isNotEmpty()) 2 else 1, recurring || tap, once)) return
        }
        if (readCountedLine(w, line, recurring, once)) return
        castTrigger.find(line)?.let { m ->
            val what = m.groupValues[2].lowercase()
            if (m.groupValues[1].lowercase() == "a player" && "their first spell" !in what) return
            val filter = when {
                "instant or sorcery" in what -> Filter.SPELL
                "noncreature" in what -> Filter.NONCREATURE
                "creature spell" in what -> Filter.CREATURE
                else -> Filter.ANY
            }
            val first = "first spell" in what
            val e = eachOpponent.find(line)
            val o = oneOpponent.find(line)
            when {
                manaValueDamage.containsMatchIn(line) -> w.castTriggers += CastTrigger(first, filter, "each opponent" in low, MANA_VALUE)
                e != null -> number(e.groupValues[1].ifEmpty { e.groupValues[2] }).takeIf { it > 0 }?.let { w.castTriggers += CastTrigger(first, filter, true, it) }
                o != null -> number(o.groupValues[1].ifEmpty { o.groupValues[2] }).takeIf { it > 0 }?.let { w.castTriggers += CastTrigger(first, filter, false, it) }
            }
            return
        }
        // "Whenever a creature you control enters" is read here only when it deals damage (the rest as before 1.61).
        val enters = enterTrigger.find(line)?.takeIf { m ->
            !m.groupValues[1].equals("a ", true) || eachOpponent.containsMatchIn(line) || oneOpponent.containsMatchIn(line) || powerDamage.containsMatchIn(line)
        }
        if (enters != null || low.startsWith("landfall")) {
            val head = low.substringBefore(',')
            val land = enters?.groupValues?.get(3)?.lowercase() == "land" || low.startsWith("landfall")
            val nontoken = enters?.groupValues?.get(2)?.isNotEmpty() == true
            val landfallBefore = readScore(w) + w.landfallCharge
            val e = eachOpponent.find(line)
            val o = oneOpponent.find(line)
            when {
                e != null -> number(e.groupValues[1].ifEmpty { e.groupValues[2] }).takeIf { it > 0 }?.let { w.enterTriggers += EnterTrigger(land, "another" in head, true, it, nontoken) }
                o != null -> number(o.groupValues[1].ifEmpty { o.groupValues[2] }).takeIf { it > 0 }?.let { w.enterTriggers += EnterTrigger(land, "another" in head, false, it, nontoken) }
                !land && powerDamage.containsMatchIn(line) -> w.enterTriggers += EnterTrigger(false, "another" in head, "each opponent" in low, POWER, nontoken)
            }
            // Landfall tokens (Omnath, Locus of Rage) and counters (Avenger of Zendikar's Plants), since 1.55; proliferate
            // (Evolution Sage) since 1.63.
            if (land) {
                if (proliferateText.containsMatchIn(low)) w.landfallProliferate += 1
                create.find(line)?.let { m ->
                    w.landfallTokens += number(m.groupValues[1])
                    w.landfallToken = tokenKind(line.substring(m.range.first))
                }
                landfallCounters.find(line)?.let { w.landfallCounters = it.groupValues[1] }
                // Since 1.124: counters on a creature of ours, and the mana of any colour Lotus Cobra makes.
                landfallTargetCounters.find(line)?.let { w.landfallTargetCounters = number(it.groupValues[1]) }
                landfallMana.find(line)?.let { w.landfallMana = number(it.groupValues[1]) }
                // Starship Enterprise's charge counters (since 1.124).
                landfallChargeText.find(line)?.let { w.landfallCharge = number(it.groupValues[1]) }
                // Since 1.142 whatever else a land entering does.
                val rest = ownName(w, line).substringAfter(", ", "")
                if (rest.isNotEmpty() && readScore(w) + w.landfallCharge == landfallBefore && !landfallSneakText.containsMatchIn(line) && !unsure(rest) && "you control enter" in low) {
                    val a = Ability()
                    readAbility(a, rest, w, full = true)
                    readAmount(a, rest, w, null)
                    if (a.anyNow()) w.onLandfall.parts += a
                }
            }
            return
        }
        // "Any number of target opponents each sacrifice … and lose 3 life" drains each of them (since 1.124).
        val e = eachOpponent.find(line)
        val each = if (e == null) targetOpponentsEach.find(line) else null
        val o = oneOpponent.find(line)
        if (e != null || each != null || o != null) {
            val n = when {
                e != null -> number(e.groupValues[1].ifEmpty { e.groupValues[2] })
                each != null -> number(each.groupValues[1])
                else -> number(o!!.groupValues[1].ifEmpty { o.groupValues[2] })
            }
            when {
                n <= 0 -> Unit
                recurring || tap -> if (e != null || each != null) w.drainTurn += n else w.oneTurn += n
                once -> if (e != null || each != null) w.drainOnce += n else w.oneOnce += n
            }
        }
        // "Then if you control three or more Deserts, create…": a condition the win turn can't check.
        if (Regex("if you control (?:two|three|four|five|\\d+) or more [a-z]+s, create", RegexOption.IGNORE_CASE).containsMatchIn(line)) return
        create.find(line)?.let { m ->
            if (w.token == null) w.token = tokenKind(line.substring(m.range.first))
            // A 0/0 that grows ("for each artifact you control") counts as power 1 so it's made (since 1.55).
            val per = tokenKind(line.substring(m.range.first))?.per != null
            val p = number(m.groupValues[1]) * ((m.groupValues[2].toIntOrNull() ?: 0).takeIf { it > 0 || !per } ?: 1)
            val n = number(m.groupValues[1])
            if (recurring || tap) { w.tokensTurn += p; w.tokensTurnCount += n } else if (once) { w.tokensOnce += p; w.tokensOnceCount += n }
            // Quintorius, Loremaster: only with such a card in the graveyard to exile.
            endStepExile.find(line)?.let { w.tokensNeed = it.groupValues[1] }
        }
        drawCards.find(line)?.let { m ->
            if ("opponent" in low.substring(0, m.range.first) || "each player" in low || wheelText.containsMatchIn(low) || lootText.containsMatchIn(low) || discardThenDraw.containsMatchIn(low)) return@let
            val n = number(m.groupValues[1])
            if (late && !tap) w.drawLate += n
            when {
                recurring || tap -> w.drawTurn += n
                low.startsWith("whenever") -> w.drawTurn += minOf(n, 1)
                once -> w.drawOnce += n
            }
        }
        val lord = readLords(w, low)
        if (!lord) lordText.find(low)?.let { m ->
            val n = m.groupValues[5].toInt()
            if ("until end of turn" in low) {
                if ("creatures" == m.groupValues[3]) w.overrun += n
            } else if (w.permanent && !low.startsWith("when")) w.anthem += n
        }
        if (w.permanent && (recurring || once)) readAbility(if (once) w.onEnter else w.eachTurn, line, w, full = false)
        // Since 1.149: "at the beginning of your upkeep, venture into the dungeon".
        if (w.permanent && recurring && !once && " if " !in low) stepText.find(line)?.let { readEffect149(w.eachTurn, it.groupValues[1], w) }
        if (!w.permanent) {
            pumpText.find(line)?.let { m -> if (m.groupValues[1].lowercase() == "x") w.pumpX = true else if (w.pump == 0) w.pump = m.groupValues[1].toInt() }
            if (pumpDouble.containsMatchIn(line)) w.pumpDouble = true
        } else {
            if (attackDouble.containsMatchIn(line)) w.attackDouble = true
            targetedBonus.find(line)?.let { w.targetedBonus += it.groupValues[1].toInt() }
            if (!lootText.containsMatchIn(line)) combatDraw.find(line)?.let { w.combatDraw = if ("many" in it.groupValues[1].lowercase()) MANA_VALUE else 1 }
        }
    }

    /** Lords: "(Other) Zombies/Zombie creatures/artifact creatures you control get +1/+1"; true when the line is one. Since 1.55. */
    /** Since 1.134: Celes, Gau, Braids, The Warring Triad, Gogo. */
    private fun read134(w: WinCard, low: String): Boolean {
        if (Regex("^whenever one or more other creatures you control enter, if one or more of them entered from a graveyard or was cast from a graveyard, put a \\+1/\\+1 counter on each creature you control").containsMatchIn(low)) {
            w.graveyardEnterCounters = 1
            return true
        }
        if (Regex("^at the beginning of each end step, if a card left your graveyard this turn, [^,.]+ deals damage equal to its power to each opponent").containsMatchIn(low)) {
            w.endPowerDamage = true
            return true
        }
        if (Regex("^at the beginning of your end step, you may sacrifice an artifact, creature, enchantment, land, or planeswalker\\. if you do, each opponent may sacrifice a permanent of their choice that shares a card type with it\\. for each opponent who doesn't, that player loses (\\d+) life and you draw a card").containsMatchIn(low)) {
            w.braids = true
            return true
        }
        Regex("^as long as there are fewer than (\\w+) cards in your graveyard, [^,.]+ isn't a creature").find(low)?.let {
            w.creatureFromGraveyard = number(it.groupValues[1])
            return true
        }
        if (Regex("^at the beginning of combat on your turn, you may have [^,.]+ become a copy of another target creature you control until end of turn, except its name is [^.]+\\. if you do, [^.]+ and that creature each get \\+2/\\+0 and gain haste").containsMatchIn(low)) {
            w.gogo = true
            return true
        }
        return false
    }

    private fun readLords(w: WinCard, low: String): Boolean {
        if (!w.permanent || low.startsWith("when") || low.startsWith("at the beginning") || "until end of turn" in low) return false
        twoLords.find(low)?.let { m ->
            val n = m.groupValues[3].toInt()
            w.lords += Lord(m.groupValues[1], n, false)
            w.lords += Lord(m.groupValues[2], n, true)
            w.anthem += n
            return true
        }
        val m = lordText.find(low) ?: return false
        val n = m.groupValues[5].toInt()
        val words = m.groupValues[2].trim().split(' ').filter { it.isNotBlank() && it !in colourWords && it != "nontoken" }
        val noun = m.groupValues[3]
        val kind = when {
            m.groupValues[4].isNotEmpty() -> m.groupValues[4] + if ("and/or tokens" in m.value) "|token" else ""
            noun != "creatures" -> singular(noun)
            else -> words.lastOrNull()
        }
        // Since 1.152 "non-Human creatures" too.
        val not = kind?.takeIf { it.startsWith("non") }?.let { whoOf("$it creatures", m.groupValues[1].isNotEmpty()) }
        w.lords += if (not != null) Lord(null, n, m.groupValues[1].isNotEmpty(), who = not) else Lord(kind, n, m.groupValues[1].isNotEmpty())
        w.anthem += n
        if (kind != null && Regex("and have [^.]*haste").containsMatchIn(low)) w.hasteFor = kind
        return true
    }

    /**
     * Lines read whole since 1.55: attack triggers, damage-on-hit triggers, team pumps, lords' haste, drains on tokens
     * and deaths, Sneak Attack, cost reducers, abilities paid with mana. True when the line was read.
     */
    /**
     * Since 1.70: Currency Converter's exile, Renewed Solidarity, "when this creature dies" (the best mode of a "choose
     * one"), "whenever another Zombie you control dies, create" (Wilhelt), Wilderness Reclamation.
     */
    private fun read70(w: WinCard, line: String, low: String): Boolean {
        if (low.startsWith("whenever you discard a card, you may exile that card from your graveyard")) { w.exilesDiscards = true; return true }
        if (Regex("^at the beginning of your end step, for each token you control of the chosen type that entered this turn, create a token that's a copy of it").containsMatchIn(low)) {
            w.copyNewTokens = true
            return true
        }
        Regex("^creatures you control of the chosen type get \\+(\\d+)/\\+0").find(low)?.let { w.chosenPump = it.groupValues[1].toInt(); return true }
        if (low.startsWith("at the beginning of your end step, untap all lands you control")) { w.untapLandsEnd = true; return true }
        val dies = Regex("^when (?:this creature|[^,]{1,30}) dies, (.*)").find(low)
        if (dies != null) {
            if ("create a token that's a copy of it" in dies.groupValues[1]) { w.deathCopy = true; return true }
            val a = Ability()
            readAbility(a, line.substring(dies.groups[1]!!.range.first), w, full = true)
            readAmount(a, line.substring(dies.groups[1]!!.range.first), w, null)
            if (a.tokens == 0 && a.treasures + a.artifacts == 0 && a.made.isEmpty()) Regex("^create (a|an|one|two|three) ").find(dies.groupValues[1])?.let { a.tokens = number(it.groupValues[1]) }
            if (a.tokens > 0 && a.token == null) a.token = tokenKind(line)
            if (a.any && (deathScore(a) > deathScore(w.onDeath) || (a.any152 || a.any153) && !w.onDeath.any)) w.onDeath = a
            return true
        }
        Regex("^whenever another ([a-z]+) you control dies, (?:if it didn't have decayed, )?create ").find(low)?.let { m ->
            val kind = tokenKind(line) ?: return@let
            w.deathToken = m.groupValues[1].takeIf { it != "creature" } to kind
            w.deathTokenDecayed = "with decayed" in low
            return true
        }
        return false
    }

    private fun deathScore(a: Ability): Int = (if (a.turn > 0) 10 else 0) + (if (a.amount != null) 3 else 0) + 2 * a.draw + a.tokens * maxOf(1, a.token?.power ?: 1) + a.treasures + 2 * a.countersAll + 3 * a.drainEach + a.drainOne + a.artifacts

    private fun readSpecial(w: WinCard, line: String, low: String): Boolean {
        val short = Regex.escape(w.name.substringBefore(',').lowercase())
        val full = Regex.escape(w.name.lowercase())
        fun after(m: MatchResult, group: Int) = line.substring(m.groups[group]!!.range.first)
        // Cascade and discover (since 1.55).
        if ("the first spell you cast each turn has cascade" in low) { w.cascadeFirst = true; return true }
        discoverPower.find(low)?.let { w.discoverPower = it.groupValues[1].toInt(); return true }
        discoverEnter.find(low)?.let { w.discover = it.groupValues[1].toInt(); return true }
        capstone.find(low)?.let { w.capstone = it.groupValues[1].toInt(); return true }
        if ("whenever you cast a spell with cascade, return this card from your graveyard to your hand" in low) { w.cascadeReturn = true; return true }
        newCounters.find(low)?.let { w.newCounters = number(it.groupValues[1]); return true }
        if (read64(w, line, low)) return true
        // Items 9–11 (since 1.55): the second card drawn each turn, opponents drawing, group draw, casting a kind of
        // spell, creatures entering, combat damage, Clues, counters, second main phase.
        secondDraw.find(low)?.let { m ->
            when (m.groupValues[1]) {
                "you" -> readAbility(w.onSecondDraw, after(m, 2), w, full = true)
                "a player" -> { readAbility(w.onSecondDraw, after(m, 2), w, full = true); readAbility(w.onOppSecondDraw, after(m, 2), w, full = true); w.oppSecondDrawTheirTurn = true }
                else -> readAbility(w.onOppSecondDraw, after(m, 2), w, full = true)
            }
            return true
        }
        if (oppSecondDrawDraws.containsMatchIn(low)) { w.onOppSecondDraw.draw += 1; return true }
        oppDrawDrain.find(low)?.let { w.oppDrawDrain = it.groupValues[1].toInt(); return true }
        if (oppDrawTreasure.containsMatchIn(low)) { w.oppDrawTreasure = true; return true }
        if (eachDrawStep.containsMatchIn(low)) { w.eachDrawStep += 1; return true }
        if (eachUpkeepDraw.containsMatchIn(low)) { w.eachUpkeepDraws = true; return true }
        secondSpell.find(low)?.let { m -> readAbility(w.onSecondSpell, after(m, 1), w, full = true); return true }
        castMakes.find(low)?.let { m ->
            val rest = m.groupValues[2]
            if (("create" in rest || "draw" in rest) && eachOpponent.find(rest) == null && oneOpponent.find(rest) == null && "damage" !in rest) {
                val a = Ability()
                readAbility(a, after(m, 2), w, full = true)
                if (a.any) { w.onCast += m.groupValues[1].ifEmpty { null } to a; return true }
            }
        }
        creatureEnterDoes.find(low)?.let { m ->
            val rest = m.groupValues[3]
            if (eachOpponent.find(rest) == null && oneOpponent.find(rest) == null && !powerDamage.containsMatchIn(rest) && ("create" in rest || "counter" in rest || Regex("^mills? \\w+ cards?\\.?$").matches(rest))) {
                readAbility(w.onCreatureEnter, after(m, 3), w, full = true)
                w.creatureEnterAnother = m.groupValues[1].isNotEmpty()
                w.creatureEnterNontoken = m.groupValues[2].isNotEmpty()
                return true
            }
        }
        if (Regex("^whenever a creature you control with a counter on it deals combat damage to a player, draw a card").containsMatchIn(low)) { w.counteredHitDraw = true; return true }
        anyHit.find(low)?.let { m ->
            readAbility(w.onAnyHit, after(m, 2), w, full = true)
            w.onAnyHit.hitKinds = m.groupValues[1].takeIf { it.isNotBlank() }?.split(Regex(",? (?:and/or |and |or )?|, "))
                ?.map { it.trim().removeSuffix("s") }?.filter { it.isNotBlank() && it != "creature" }?.joinToString("|")?.ifEmpty { null }
            return true
        }
        clueSac.find(low)?.let { m -> readAbility(w.onClueSac, after(m, 1), w, full = true); return true }
        eachUpkeepLine.find(low)?.let { m -> readAbility(w.eachUpkeep, after(m, 1), w, full = true); return true }
        Regex("other clues you control become (\\d+)/\\d+").find(low)?.let { w.animateClues = it.groupValues[1].toInt(); return true }
        if ("create a token that's a copy of enchanted artifact" in low && "eight or more artifacts with the same name" in low) { w.mechanized = true; return true }
        if ("if you control twenty or more artifacts, you win the game" in low) { w.artifactWin = 20; return true }
        if ("if you would create a clue, food, or treasure token, instead create one of each" in low) { w.manufactor = true; return true }
        if ("those tokens plus an additional food token are created instead" in low) { w.extraFood = true; return true }
        if ("those tokens plus a mutagen token are created instead" in low) { w.extraMutagen = true; return true }
        Regex("^\\{t\\}: add \\{([wubrg])\\} for each ([a-z]+?)s? (?:you control|on the battlefield)").find(low)?.let { w.manaPer = it.groupValues[2] to it.groupValues[1].uppercase()[0]; return true }
        Regex("^tokens you control have \"\\{t\\}: add \\{([wubrg])\\}").find(low)?.let { w.manaPer = "token" to it.groupValues[1].uppercase()[0]; return true }
        Regex("^tap an untapped artifact you control: add \\{([wubrg])\\}").find(low)?.let { w.manaPer = "artifact" to it.groupValues[1].uppercase()[0]; return true }
        if ("nonartifact spells you cast have improvise" in low) { w.improvise = true; return true }
        if (Regex("^foods you control have \"\\{t\\}, sacrifice this artifact: add one mana").containsMatchIn(low)) { w.foodMana = true; return true }
        if ("tap two untapped artifacts you control: draw a card" in low) { w.tapTwoDraw = true; return true }
        if ("creatures you control get +x/+x, where x is the number of cards you've drawn this turn" in low) { w.drawnAnthem = true; return true }
        if ("where x is the number of cards you've drawn this turn minus one" in low) { w.combatCountersDrawn = true; return true }
        if ("except the first one you draw in each of your draw steps, draw two cards instead" in low) { w.drawDouble = true; return true }
        if (Regex("^at the beginning of each end step, if you created a token this turn, draw a card").containsMatchIn(low)) { w.endDrawIfToken = true; return true }
        if ("that many plus one +1/+1 counters are put on it instead" in low) { w.counterPlus += 1; return true }
        if ("twice that many +1/+1 counters are put on it instead" in low) { w.counterTimes = true; return true }
        if (Regex("^whenever you put one or more \\+1/\\+1 counters on a creature you control, [^,]* deals that much damage").containsMatchIn(low)) { w.counterDamage = true; return true }
        if (Regex("^whenever you put a counter on a creature you control, draw a card").containsMatchIn(low)) { w.counterDraw = true; return true }
        if (Regex("^whenever you draw a card, put a \\+1/\\+1 counter on").containsMatchIn(low)) { w.drawCounter = true; return true }
        if ("double all damage that creatures you control with counters on them would deal" in low) { w.doubleCountered = true; return true }
        if ("attacking creatures you control have double strike" in low) { w.attackersDouble = true; return true }
        entersWith.find(low)?.let { w.entersWithCounters = number(it.groupValues[1]); return true }
        if (Regex("^when this aura enters, put a \\+1/\\+1 counter on enchanted creature").containsMatchIn(low)) { w.auraCounter = 1; return true }
        if (Regex("^enchanted creature has \"whenever this creature attacks, double the number of \\+1/\\+1 counters on it").containsMatchIn(low)) {
            w.onAttack.doubleCounters = true
            w.onAttackEquipped = true
            return true
        }
        if (Regex("for each other opponent, create a token that's a copy of [^.]* tapped and attacking").containsMatchIn(low)) { w.myriad = true; return true }
        if ("at the beginning of enchanted opponent's end step, you and that player each draw a card" in low) { w.truce = true; return true }
        Regex("each noncreature artifact you control becomes a (\\d+)/\\d+ artifact creature until end of turn").find(low)?.let { w.animateArtifacts = it.groupValues[1].toInt(); return true }
        if ("noncreature artifact you control becomes a 0/0 artifact creature" in low) { w.riseAndShine = 4; return true }
        tokenDrain.find(low)?.let { w.tokenDrain = it.groupValues[1].toInt(); return true }
        // Since 1.61: Nesting Dovehawk, Worldwalker Helm, Nuka-Cola Vending Machine, Sai.
        if (Regex("^whenever a creature token you control enters, put a \\+1/\\+1 counter on (?:this creature|$short|$full)").containsMatchIn(low)) { w.tokenEnterCounter = true; return true }
        if ("if you would create one or more artifact tokens, instead create those tokens plus an additional map token" in low) { w.extraMap = true; return true }
        if (Regex("^whenever you sacrifice a food, create a (?:tapped )?treasure token").containsMatchIn(low)) { w.foodTreasure = true; return true }
        Regex("^((?:\\{[^}]+\\})+), sacrifice (two|three|an?) artifacts?: draw a card\\.?$").find(low)?.let { m ->
            w.sacArtifactsDraw = ManaOddsCalc.cost(m.groupValues[1]) to number(m.groupValues[2])
            return true
        }
        tokenBatchDrain.find(low)?.let { w.tokenBatchDrain = it.groupValues[1].toInt(); return true }
        dieDrain.find(low)?.let { w.dieDrain = it.groupValues[1].toInt(); return true }
        leaveToken.find(low)?.let { m -> w.leaveToken = tokenKind(line) ?: TokenKind(m.groupValues[1].toInt(), CREATURE_TYPES, emptySet()); return true }
        if (leaveDraw.containsMatchIn(low)) { w.leaveDraw = true; return true }
        Regex("^whenever one or more cards leave your graveyard(?: during your turn)?, (.+)$", I).find(line.trim())?.let { m ->
            if (!unsure(m.groupValues[1])) readAbility(w.onLeaveYard, m.groupValues[1], w, full = true)
            if (w.onLeaveYard.anyNow()) return true
        }
        discardCreatureToken.find(low)?.let { w.discardToken = it.groupValues[1].toInt(); return true }
        reducer.find(low)?.let { m ->
            val n = m.groupValues[3].toInt()
            w.reducers += when {
                "other than your hand" in m.groupValues[2] -> listOf(NOT_FROM_HAND to n)
                "graveyard" in m.groupValues[2] -> listOf(FROM_GRAVEYARD to n)
                // From exile: only cascade and the like cast from there here, for free anyway.
                m.groupValues[2].isNotEmpty() -> emptyList()
                m.groupValues[1].isEmpty() -> listOf("spell" to n)
                else -> m.groupValues[1].split(Regex(" and/or | and ")).map { it.trim() to n }
            }
            return true
        }
        sneak.find(low)?.let { w.sneakCost = ManaOddsCalc.cost(it.groupValues[1]); return true }
        hasteFor.find(low)?.let { m -> if (w.permanent && !low.startsWith("when")) w.hasteFor = m.groupValues[1] }
        if (pumpPerCreature.containsMatchIn(low) && (low.startsWith("when") || !w.permanent)) {
            w.overrunPerCreature = true
            return true
        }
        activatedPump.find(low)?.let { m ->
            val self = m.groupValues[5].isNotEmpty()
            val words = m.groupValues[3].trim().split(' ').filter { it.isNotBlank() && it !in colourWords }
            val kind = if (self) null else if (m.groupValues[4] != "creatures") m.groupValues[4].removeSuffix("s") else words.lastOrNull() ?: "creature"
            w.pumps += ActivatedPump(ManaOddsCalc.cost(m.groupValues[1]), kind, m.groupValues[6].toInt())
            return true
        }
        // Attack triggers: when it attacks (Teval, Cloud, Ruby, Archon "enters or attacks"), when equipped creature
        // attacks (Sword of the Animist), when you attack (Varina, Temmet), when a Dragon attacks (Utvara).
        val selfAttack = Regex("^whenever (?:this creature|this permanent|$short|$full)(?: and at least one other creature)?( enters or)? attacks").find(low)
        val equipped = equippedAttack.containsMatchIn(low)
        val you = youAttack.find(low)
        val kind = attackKindToken.find(low)
        if (selfAttack != null || equipped || you != null || kind != null) {
            if (attackDouble.containsMatchIn(line)) w.attackDouble = true
            val a = when {
                you != null -> w.onYouAttack.also { it.perKind = you.groupValues[1].ifEmpty { null } }
                kind != null -> w.onKindAttack.also { w.kindAttack = kind.groupValues[1] }
                else -> w.onAttack
            }
            readAbility(a, line.substringAfter(',').trim(), w, full = true)
            if (a.amount == null) readAmount(a, line.substring(Regex(" attacks?\\b| attack\\b").find(low)?.range?.first ?: 0).substringAfter(',').trim(), w, null)
            if (equipped && a.anyNow()) w.onAttackEquipped = true
            // Since 1.140: everything behind a condition the game checks is in the ability's parts.
            if (ifFirst.find(line.substringAfter(',').trim())?.let { needOf(it.groupValues[1]) } != null) return true
            // Commander Spock: the "draw a card" at the end only happens when the top card wasn't cast or put in.
            if (topFreeText.containsMatchIn(low)) { a.topFree = true; a.draw = 0 }
            if (a.all().any { it.strike > 0 }) w.attackDouble = false
            whileCondition.find(low)?.let { a.needsPower = it.groupValues[1].toInt() }
            if (Regex("(?:other )?creatures you control get \\+(\\d+)/").find(low)?.let { w.attackOverrun += it.groupValues[1].toInt() } != null) a.teamPump = 0
            // "Whenever this creature enters or attacks" (Archon of Cruelty) also does it when it enters.
            if (selfAttack?.groupValues?.get(1)?.isNotEmpty() == true) {
                w.drainOnce += a.drainEach
                w.oneOnce += a.drainOne
                w.drawOnce += a.draw
                if (a.tokens > 0) { w.tokensOnce += a.tokens * maxOf(1, a.token?.power ?: 1); w.tokensOnceCount += a.tokens; if (w.token == null) w.token = a.token }
                a.made.forEach { (k, n) -> w.madeOnce[k] = (w.madeOnce[k] ?: 0) + n; w.artifactsOnce += n }
                if (a.treasures > 0) { w.madeOnce["treasure"] = (w.madeOnce["treasure"] ?: 0) + a.treasures; w.artifactsOnce += a.treasures; w.treasuresOnce += a.treasures }
                w.onEnter.proliferate += a.proliferate
                if (w.onEnter.amount == null && a.amount?.of in setOf(Of.OWN_POWER, Of.OWN_COUNTERS, Of.COUNT)) w.onEnter.amount = a.amount
                if (a.topFree) w.onEnter.topFree = true
            }
            return true
        }
        if (Regex("^whenever (?:this creature|$short|$full|equipped creature|enchanted creature) deals combat damage to (?:a player|an opponent)").containsMatchIn(low) &&
            (!combatDraw.containsMatchIn(line) || lootText.containsMatchIn(line))
        ) {
            // A name with a comma in it: the effect starts after the damage.
            readAbility(w.onHit, line.substringAfter(','), w, full = true)
            readAmount(w.onHit, line.substring(low.indexOf("combat damage to")).substringAfter(','), w, On.HIT)
            return w.onHit.any
        }
        // "… deals 2 damage to any target and you draw a card" (Sword of Fire and Ice): the damage too, the card is [combatDraw]'s.
        if (Regex("^whenever equipped creature deals combat damage to a player, [^.]*damage to").containsMatchIn(low) && combatDraw.containsMatchIn(line)) {
            oneOpponent.find(low)?.let { w.onHit.drainOne += number(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
        }
        val afterComma = low.substringAfter(", ")
        if (w.permanent && low.startsWith("when") && "until end of turn" in afterComma) lordText.find(afterComma)?.takeIf { it.groupValues[3] == "creatures" }?.let { m ->
            // "When this creature enters / When you cast this spell, creatures you control get +2/+2 until end of turn"
            // (End-Raze Forerunners, Jubilation, Decimator): counted the turn it comes in.
            w.overrun += m.groupValues[5].toInt()
            return true
        }
        return false
    }

    /** Deaths, sacrifice outlets, -1/-1 counters, Sunbird's Invocation and Approach of the Second Sun (since 1.64). */
    private fun read64(w: WinCard, line: String, low: String): Boolean {
        deathLine.find(low)?.let { m ->
            val qualifier = m.groupValues[4]
            if (qualifier == "attacking" || qualifier == "blocking") return@let
            val rest = m.groupValues[7]
            val e = eachOpponent.find(rest)
            val o = if (e == null) oneOpponent.find(rest) else null
            val d = drawCards.find(rest)?.takeIf { "opponent" !in rest.substring(0, it.range.first) && "each player" !in rest }
            val amount = e?.let { number(it.groupValues[1].ifEmpty { it.groupValues[2] }) } ?: o?.let { number(it.groupValues[1].ifEmpty { it.groupValues[2] }) } ?: 0
            val draw = d?.let { number(it.groupValues[1]) } ?: 0
            if (amount <= 0 && draw <= 0) return@let
            val kind = qualifier.ifEmpty { m.groupValues[5].lowercase() }.takeIf { it != "creature" }
            w.deathDrains += DeathDrain(e != null, amount, draw, m.groupValues[1].isNotEmpty(), m.groupValues[2] == "another ", m.groupValues[3] == "nontoken ", kind)
            return true
        }
        freeSacText.find(low)?.let { m ->
            val a = Ability()
            readOutlet(a, line.substring(m.groups[3]!!.range.first), w)
            a.payLife = number(m.groupValues[1])
            w.freeSac = a
            w.freeSacAnother = m.groupValues[2] == "another"
            return true
        }
        val put = "^whenever you put one or more -1/-1 counters on a creature, "
        Regex("${put}create that many ", I).find(low)?.let { w.minusTokens = tokenKind(line) ?: TokenKind(1, CREATURE_TYPES, emptySet()); return true }
        Regex("${put}create an? ", I).find(low)?.let { w.minusToken = tokenKind(line) ?: TokenKind(1, CREATURE_TYPES, emptySet()); return true }
        Regex("${put}each opponent loses (\\d+) life", I).find(low)?.let { w.minusDrain = it.groupValues[1].toInt(); return true }
        if (Regex("^whenever a -1/-1 counter is put on a creature, (?:you may )?create an? ").containsMatchIn(low)) {
            w.minusEveryToken = tokenKind(line) ?: TokenKind(1, CREATURE_TYPES, emptySet())
            return true
        }
        if (Regex("^whenever one or more -1/-1 counters are put on a creature, draw a card if you control that creature").containsMatchIn(low)) { w.minusDraw = true; return true }
        if (Regex("^whenever a creature dies, if it had a -1/-1 counter on it, put a -1/-1 counter on target creature").containsMatchIn(low)) { w.minusDeathSpread = true; return true }
        if (Regex("^whenever a creature with a -1/-1 counter on it dies, draw a card").containsMatchIn(low)) { w.minusDeathDraw = true; return true }
        if (Regex("^whenever you put one or more counters on a permanent or player, [^,]* deals that much damage to target opponent").containsMatchIn(low)) { w.counterBurn = true; return true }
        entersMinus.find(low)?.let { w.entersMinus = number(it.groupValues[1]); return true }
        if (Regex("^whenever you cast a spell from your hand, reveal the top x cards of your library, where x is that spell's mana value\\. you may cast a spell with mana value x or less").containsMatchIn(low)) {
            w.sunbird = true
            return true
        }
        if ("you've cast another spell named" in low && "you win the game" in low && "seventh from the top" in low) { w.approach = true; return true }
        return false
    }

    /** An activated ability: a sacrifice-free {T} or mana ability the win turn uses when it pays (since 1.55). */
    private fun readActivated(w: WinCard, line: String, low: String, exhaust: Boolean = false): Boolean {
        val head = line.substringBefore(':')
        if ("add {" in low.substringAfter(':').take(8) || " add " in low.substringAfter(':').take(6)) return false
        val a = Ability()
        val taps = abilityCost(head, a) ?: return false
        val only = onlyIf(line.substringAfter(':'))
        val effect = (only?.first ?: line.substringAfter(':')).trim()
        a.need = only?.second
        readAbility(a, effect, w, full = true)
        readAmount(a, effect, w, null)
        // From the graveyard, not from the battlefield.
        if (a.wheel > 0 && "from your graveyard" in head.lowercase()) return false
        if ("{x}" in head.lowercase() && Regex("\\bdraws? x cards").containsMatchIn(effect.lowercase())) a.drawX = true
        // Currency Converter (since 1.70): a Treasure or a Rogue for a card exiled with it.
        if ("put a card exiled with this" in effect.lowercase()) {
            a.fromExiled = true
            a.treasures = 0
        }
        if (copyExiled.containsMatchIn(effect.lowercase()) && "sacrifice two artifact tokens" in head.lowercase()) a.copyExiled = true
        if (!a.any) return false
        if (a.payLife > 0 && "only once each turn" in effect.lowercase()) a.oncePerTurn = true
        // Since 1.134: sacrificing itself for bringing a creature back (Priest of Fell Rites); since 1.141 also for lands,
        // cards and damage.
        if (a.sacrificeSelf && a.reanimate + a.landRamp + a.draw + a.drainEach + a.drainOne + a.wheel == 0 && a.search == null && !a.any152 && !a.any153 && a.toHand == 0 && !a.teamHaste) return false
        a.exhaust = exhaust
        if (taps) w.taps += a else w.activated += a
        return true
    }

    private fun readGear(w: WinCard, text: String) {
        gearGets.find(text)?.let { w.bonus = it.groupValues[1].toInt() }
        gearForEach.find(text)?.let { m ->
            val what = m.groupValues[1].lowercase()
            w.forEach = when {
                "color" in what -> ForEach.COLOURS
                "card in your hand" in what -> ForEach.HAND
                "artifact" in what -> ForEach.ARTIFACTS_ENCHANTMENTS
                "enchantment" in what -> ForEach.ENCHANTMENTS
                else -> ForEach.ONE
            }
        }
        // Since 1.142 any amount for anything that can be counted.
        gearCountText.find(ownName(w, text).lowercase())?.let { m ->
            val count = tallyOf(m.groupValues[2])?.takeIf { w.forEach == null || w.forEach == ForEach.ONE } ?: return@let
            w.forEach = null
            w.bonus = 0
            w.gearGrow = Grow(count, m.groupValues[1].toInt())
        }
        gearBase.find(text)?.let { w.base = it.groupValues[1].toInt() }
        w.grantsDouble = gearDouble.containsMatchIn(text)
        w.grantsHaste = gearHaste.containsMatchIn(text)
        if (w.equipment) {
            w.equip = equipCost.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.minOrNull()
            // Since 1.152: "Equip commander {3}", "Equip {W}{W}".
            val all = text.lowercase().split('\n').map { it.trim() }
            all.firstNotNullOfOrNull { Regex("^equip ?(?:—)?((?:\\{[^}]+\\})+)").find(it) }?.let { w.equip = ManaOddsCalc.cost(it.groupValues[1].uppercase()).manaValue }
            for (l in all) equipSome.find(l)?.let { m -> whoOf(m.groupValues[1])?.let { w.equipFor += it to ManaOddsCalc.cost(m.groupValues[2].uppercase()).manaValue } }
            if (w.equip == null) w.equip = w.equipFor.minOfOrNull { it.second }
            val low = text.lowercase()
            w.equipsToken = when {
                "for mirrodin!" in low -> 2
                "living weapon" in low -> 0
                else -> null
            }
        }
    }

    /**
     * Whether the deck casts this card when it has the mana (pump spells wait for combat). With spell triggers every
     * spell helps; with a sacrifice ability (Baba Lysaga) every permanent is something to sacrifice.
     */
    private fun useful(c: WinCard, spellTriggers: Boolean, creatureTriggers: Boolean, fodder: Boolean): Boolean = when {
        // Rituals are cast when their mana pays for something more (since 1.62).
        c.land || c.pumpSpell || c.xBurn || c.xLast || c.xCounters > 0 && !c.combo || c.ritual.isNotEmpty() || c.xCreature != null -> false
        // An instant or sorcery that's a combo piece waits for the rest of the combo.
        c.combo && !c.permanent -> false
        spellTriggers -> true
        fodder && c.permanent -> true
        creatureTriggers && c.creature -> true
        else -> c.creature && (c.power > 0 || c.pumpable) || c.tokensOnce + c.tokensTurn > 0 || c.dealsDamage || c.anthem + c.overrun > 0 ||
            c.drawOnce + c.drawTurn > 0 || c.combo && c.permanent || c.castTriggers.isNotEmpty() || c.enterTriggers.isNotEmpty() ||
            (c.equipment || c.aura) && c.gearBonus || c.attackDouble || c.targetedBonus > 0 || c.combatDraw != 0 ||
            c.sacrifice != null || c.artifactsOnce + c.artifactsTurn + c.artifactsLandfall > 0 || c.tutorUseful || c.newUse || c.use55 ||
            c.creature && c.mana.kind == ManaOddsCalc.Kind.CREATURE || c.extraLands + c.extraLandsNow > 0 ||
            // Since 1.145.
            c.hasHalves && (c.craft != null || c.defense > 0 && c.back!!.let { it.side + it.sideEnter } >= 4) ||
            // Since 1.69.
            c.vigilUse || c.crew != null && c.power > 0 || c.chapters.isNotEmpty() || c.toadWin ||
            c.turns || c.copyNewTokens || c.chosenPump > 0 || c.untapLandsEnd || c.exilesDiscards || c.deathToken != null
    }

    fun calculate(
        cards: List<StatsCard>,
        identity: String,
        combos: List<SaltCombo>,
        games: Int = GAMES,
        turns: Int = TURNS,
        random: Random = Random(52),
        // Asked between games: true stops the games and gives null (the deck page was left; since 1.122).
        stop: () -> Boolean = { false },
        // What a hand has to be worth to be kept, when the deck doesn't decide ([Openings.bars]; since 1.150): with
        // [KEEP_ALL] the first seven cards are always kept, so a test can compare two decks over the same hands.
        keep: IntArray? = null,
    ): WinOdds? {
        val commanders = cards.filter { it.commander }
        val library = cards.filterNot { it.commander }
        if (commanders.isEmpty() || library.sumOf { it.quantity } < 8) return null
        val own = identity.filter { it in "WUBRG" }.toSet()
        // Since 1.143 a card that turns into a land isn't one in the hand.
        val lands = library.filter { it.isLand && (sides(it)?.first?.isLand != false) }
        val candidates = combos.mapNotNull(::plan)
        val comboKeys = candidates.flatMap { it.keys }.toSet()
        val deck = ArrayList<WinCard>()
        val kinds = ArrayList<WinCard>()
        for (c in library) {
            val w = classify(c, own, lands, comboKeys)
            kinds += w
            repeat(c.quantity.coerceAtLeast(0)) { deck += w }
        }
        val leaders = commanders.map { classify(it, own, lands, comboKeys) }
        // Since 1.144: any card can be face down when something manifests; two creature cards can mutate together.
        if (kinds.any { it.mutate != null } || leaders.any { it.mutate != null }) {
            library.forEachIndexed { i, c -> kinds[i].stats = c }
            commanders.forEachIndexed { i, c -> leaders[i].stats = c }
        }
        if ((kinds + leaders).any { w -> w.effects().any { it.manifest + it.manifestHand > 0 } }) for (w in kinds) if (w.down == null) {
            w.down = faceDown(w)
            w.side = sideWorth(w)
        }
        // Life only counts when a card of the deck does something with it (since 1.140).
        val sides = kinds + leaders + kinds.mapNotNull { it.spellSide } + (kinds + leaders).mapNotNull { it.back } + (kinds + leaders).flatMap { it.others() }
        if (!lifeMatters(sides)) for (w in sides) {
            w.gains.clear()
            w.lifelinkFor = null
            w.gearLifelink = false
            w.lifeTimes = false
            w.lifePlus = 0
            w.lossGain = false
            w.taps.removeAll { a -> a.gainLife > 0 && a.also { it.gainLife = 0; it.freeze() }.let { !it.any } }
            w.effects().forEach { it.gainLife = 0; it.gainLost = false; it.doubleLife = false; it.lifeTo = 0; if (it.amount?.gives == Gives.LIFE) it.amount = null; it.freeze() }
        }
        // Creatures without power are cast when one of the deck's lords pumps them (since 1.61).
        val lords = (kinds + leaders).flatMap { l -> (l.lords + l.back?.lords.orEmpty()).map { l to it } }
        for (c in kinds + leaders) if (c.creature && c.power <= 0) c.pumpable = lords.any { (l, lord) ->
            l !== c && lord.amount > 0 && (lord.kind == null || lord.kind.split('|').any { k ->
                c.types.any { it.equals(k, true) } || c.subtypes.any { it.equals(k, true) }
            })
        }
        // Since 1.148: a creature without power hits by its toughness; vigilance is for tapping afterwards or another combat.
        val hitters = sides.flatMap { l -> l.gives.filter { it.word == Word.TOUGHNESS || it.word == Word.TOUGHER } }
        if (hitters.isNotEmpty()) for (c in kinds + leaders) if (c.creature && c.power <= 0 && c.toughness > 0 && !c.noAttack && hitters.any { g -> g.gear || g.who != null || c.gives.any { it === g } }) c.pumpable = true
        if (sides.any { c -> c.creature && c.taps.isNotEmpty() || c.effects().any { it.extraCombat } }) for (c in sides) c.vigilUse = c.gives.any { it.word == Word.VIGILANCE }
        // A loop only counts when the deck has a card that turns it into life loss (or it makes endless tokens).
        val plans = candidates.filter { settle(it, kinds + leaders) }
        val payoffKeys = plans.filter { it.kind == ComboKind.LOOP }.flatMap { it.payoffs }.toSet()
        (kinds + leaders).forEach { if (it.key in payoffKeys) it.combo = true }
        // Since 1.142 a tutor also finds the best card in a deck without combos.
        (kinds + leaders).forEach { if (it.tutor != null) it.tutorUseful = true }
        val won = IntArray(turns + 1)
        val byCombo = IntArray(turns + 1)
        val byMaze = IntArray(turns + 1)
        val dealt = LongArray(SOURCES.size)
        var knockouts = 0
        var wins = 0
        val features = Features((kinds + leaders + kinds.mapNotNull { it.spellSide } + (kinds + leaders).mapNotNull { it.back } + (kinds + leaders).flatMap { it.others() }).toSet())
        if (features.mutate) features.merger = { top, under -> merge(top, under, own, lands)?.also { it.front = leaders.firstOrNull { l -> l === under || l === top || l === under.front || l === top.front } } }
        // The games are played in [BATCHES] batches side by side (on phones with more cores), each with its own seed
        // from [random], so the results don't depend on the phone. Since 1.55.
        val batches = minOf(BATCHES, games)
        val bars = keep ?: Openings(deck, leaders, features.fodder).bars
        val seeds = List(batches) { random.nextLong() }
        val results = arrayOfNulls<Batch>(batches)
        val failed = arrayOfNulls<Throwable>(batches)
        val threads = (0 until batches).map { b ->
            Thread {
                try {
                    results[b] = playBatch(games / batches + if (b < games % batches) 1 else 0, Random(seeds[b]), deck, leaders, own, plans, features, bars, turns, stop)
                } catch (e: Throwable) {
                    failed[b] = e
                }
            }.also { it.start() }
        }
        threads.forEach { it.join() }
        failed.firstOrNull { it != null }?.let { throw it }
        if (stop()) return null
        for (r in results.filterNotNull()) {
            for (t in 0..turns) {
                won[t] += r.won[t]
                byCombo[t] += r.byCombo[t]
                byMaze[t] += r.byMaze[t]
            }
            r.dealt.forEachIndexed { i, d -> dealt[i] += d }
            wins += r.wins
            knockouts += r.knockouts
        }
        fun cumulative(counts: IntArray): List<Int> {
            var sum = 0
            return (1..turns).map { t ->
                sum += counts[t]
                val p = Math.round(100.0 * sum / games).toInt()
                if (p == 100 && sum < games) 99 else p
            }
        }
        val total = dealt.sum().coerceAtLeast(1)
        val all = kinds + leaders
        return WinOdds(
            games = games,
            byTurn = cumulative(won),
            byCombo = cumulative(byCombo),
            damage = SOURCES.mapIndexed { i, k -> k to Math.round(100.0 * dealt[i] / total).toInt() }.filter { it.second > 0 }.toMap(),
            commanderKnockouts = if (wins == 0) 0 else Math.round(100.0 * knockouts / wins).toInt(),
            counted = WinCounted(
                creatures = deck.count { it.creature && it.power > 0 } + leaders.count { it.creature && it.power > 0 },
                tokenMakers = all.count {
                    it.tokensOnce + it.tokensTurn + it.landfallTokens + it.xTokens + it.eachUpkeep.tokens + it.eachTurn.tokens > 0 || listOf(it.onUpkeep, it.onCombat, it.onEndStep).any { a -> a.parts.any { p -> p.tokens > 0 } } || it.leaveToken != null
                },
                triggers = all.count { it.castTriggers.isNotEmpty() || it.enterTriggers.isNotEmpty() },
                drains = all.count { it.dealsDamage },
                gear = all.count { (it.equipment || it.aura) && it.gearBonus },
                pumps = all.count { it.pumpSpell || it.overrun + it.attackOverrun > 0 || it.overrunPerCreature || it.pumps.isNotEmpty() || it.background > 0 },
                combos = plans.map { p ->
                    p.names.joinToString(" + ") + when (p.kind) {
                        ComboKind.WINS -> ""
                        ComboKind.TOKENS -> " (endless tokens: wins the turn after)"
                        ComboKind.LOOP -> (kinds + leaders).filter { it.key in p.payoffs && it.key !in p.keys }.map { it.name }.distinct()
                            .takeIf { it.isNotEmpty() && p.keys.none { it in p.payoffs } }
                            ?.let { names -> " (with " + names.take(3).joinToString(" or ") + if (names.size > 3) "…)" else ")" } ?: ""
                    }
                },
                tutors = all.count { it.tutorUseful },
                counting = all.count { it.scaled.isNotEmpty() || it.kindTriggers.any { k -> k.drainEach + k.drainOne + k.tokens + k.draw + k.counters > 0 } || it.powerPer != null },
                sacrifice = all.count { it.untapsOwn || it.untapsOther || it.abilityHaste || it.copiesAbilities || it.artifactDrain || it.liquimetal ||
                    it.landLeavesToken + it.landSacToken + it.leavesToken > 0 || it.sacCounters },
                xSpells = all.count { it.xBurn || it.xTokens > 0 },
                mazeEnd = all.any { it.mazeEnd },
                graveyard = all.count { it.graveyardUse },
                copies = all.count { it.copyUse },
                planeswalkers = all.count { it.planeswalker && it.loyalties.isNotEmpty() },
                cascade = all.count { it.cascade > 0 || it.cascadeFirst || it.discover + it.discoverPower + it.capstone > 0 || it.paradigm },
            ),
            byMaze = if (byMaze.any { it > 0 }) cumulative(byMaze) else emptyList(),
        )
    }

    private val CREATURE_TYPES = setOf("Creature")

    internal val KEEP_ALL = intArrayOf(0, 0, 0)

    /** How many batches of games are played side by side (see [calculate]). */
    private const val BATCHES = 4

    /**
     * The hands that are kept (since 1.150): what a hand is worth, in hundredths of how much a deck's win turn varies.
     * Measured over random hands of twenty decks of all kinds and checked on twenty others; one rule for every deck. A
     * hand is kept when it's worth at least what the next one is on average, which the deck itself gives ([bars]): so the
     * free mulligan is taken sooner than one that costs a card, and five cards are always kept.
     */
    internal class Openings(private val deck: List<WinCard>, leaders: List<WinCard>, fodder: Boolean = false, known: IntArray? = null) {
        /** What counts of a card in an opening hand. */
        private class Look(c: WinCard, fodder: Boolean) {
            val card = c
            val land = c.land
            val free = c.startsOut
            val makes = if (c.mana.kind == ManaOddsCalc.Kind.RAMP) 31 else mask(c.mana.colours)
            val fast = !c.land && c.manaValue <= 3 && c.mana.kind != ManaOddsCalc.Kind.SPELL
            val cost = c.manaValue
            /** What each coloured symbol can be paid with, and the sources a colour asked for twice needs. */
            val pips = c.cost.pips.map { mask(it) }.distinct().toIntArray()
            val twice = c.cost.pips.filter { it.size == 1 }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.map { COLOURS.indexOf(it.first()) }.filter { it >= 0 }.toIntArray()
            val worth = 10 + (if (free || useful(c, false, false, fodder)) 9 else 0) - (if (free || cost < 3) 0 else if (cost < 6) 6 else 7)
            /** Between hands worth the same: the card that does more, the land with more colours that comes in untapped. */
            val tie = if (c.land) 2 * c.mana.colours.size + (if (c.mana.tapped) 0 else 1) else minOf(c.side + c.sideEnter, 12)
            val combo = c.combo
        }

        private val looks = HashMap<WinCard, Look>().also { m -> (deck + leaders).forEach { c -> m.getOrPut(c) { Look(c, fodder) } } }
        private val command = leaders.map { looks.getValue(it) }
        private val sources = IntArray(COLOURS.length)

        private fun castable(c: Look): Boolean = c.free || c.pips.all { p -> sources.indices.any { sources[it] > 0 && p shr it and 1 == 1 } } && c.twice.all { sources[it] > 1 }

        private fun add(c: Look) { for (i in sources.indices) if (c.makes shr i and 1 == 1) sources[i]++ }

        private fun looks(hand: List<WinCard>) = Array(hand.size) { looks.getValue(hand[it]) }

        fun worth(hand: List<WinCard>): Int = worth(looks(hand), -1, -1)

        /** The [away] least useful cards of a hand, the ones that go to the bottom. */
        fun bottom(hand: List<WinCard>, away: Int): List<WinCard> = best(looks(hand), away).filter { it >= 0 }.map { hand[it] }

        /** What a hand is worth without the cards at [a] and [b]. */
        private fun worth(hand: Array<Look>, a: Int, b: Int): Int {
            sources.fill(0)
            var lands = 0
            for (i in hand.indices) if (i != a && i != b && hand[i].land) { lands++; add(hand[i]) }
            var sum = LANDS[minOf(lands, LANDS.size - 1)]
            // The mana makers it can cast, the cheapest first: they bring colours too.
            var fast = 0
            var used = 0
            if (lands > 0) for (cost in 0..3) for (i in hand.indices) {
                val c = hand[i]
                if (i == a || i == b || !c.fast || c.cost != cost || cost > lands + fast || !castable(c)) continue
                fast++
                used = used or (1 shl i)
                add(c)
                sum += (if (cost == 1) 35 else if (cost == 2) 10 else 0) + (if (lands <= 2) 10 else 0)
            }
            if (lands == 1 && fast > 0) sum += 30
            for (i in hand.indices) if (i != a && i != b) {
                val c = hand[i]
                // A legend that's already in the hand is no use twice.
                val second = c.card.legendary && !c.land && (0 until i).any { it != a && it != b && hand[it] === c }
                sum += if (c.land || used shr i and 1 == 1 || second || !castable(c)) 10 else c.worth
            }
            if (lands > 0 && command.all { castable(it) }) sum += 14
            return sum
        }

        /** The hand of seven without its [away] least useful cards (at most two; pieces of a combo stay longer), and those cards. */
        private fun best(hand: Array<Look>, away: Int): IntArray {
            var pick = intArrayOf(-1, -1)
            if (away == 0) return pick
            var most = Int.MIN_VALUE
            for (a in hand.indices) for (b in if (away == 1) -1..-1 else a + 1 until hand.size) {
                fun loss(i: Int) = if (i < 0) 0 else hand[i].tie + if (hand[i].combo) 4_000 else 0
                val now = 100 * worth(hand, a, b) - loss(a) - loss(b)
                if (now > most) { most = now; pick = intArrayOf(a, b) }
            }
            return pick
        }

        /** What a hand has to be worth to be kept: the first one, the one after the free mulligan, and six cards. */
        val bars: IntArray = known ?: run {
            val random = Random(BAR_SEED)
            val hands = List(BAR_HANDS) { deck.shuffled(random).take(7).map { looks.getValue(it) }.toTypedArray() }
            fun mean(away: Int, bar: Int) = hands.sumOf { h -> best(h, away).let { (a, b) -> maxOf(worth(h, a, b), bar) } } / hands.size
            val five = mean(2, 0)
            val six = mean(1, five)
            intArrayOf(mean(0, six), six, five)
        }

        /** The hand that's kept and the library, with the cards put back at the bottom. */
        fun deal(random: Random): Pair<MutableList<WinCard>, MutableList<WinCard>> {
            var attempt = 0
            while (true) {
                val shuffled = deck.shuffled(random)
                val hand = shuffled.take(7).map { looks.getValue(it) }.toTypedArray()
                val (a, b) = best(hand, (attempt - 1).coerceAtLeast(0))
                if (attempt == bars.size || worth(hand, a, b) >= bars[attempt]) {
                    val kept = hand.indices.filter { it != a && it != b }.mapTo(ArrayList()) { hand[it].card }
                    val rest = ArrayList(shuffled.subList(minOf(7, shuffled.size), shuffled.size))
                    if (a >= 0) rest += hand[a].card
                    if (b >= 0) rest += hand[b].card
                    return kept to rest
                }
                attempt++
            }
        }

        companion object {
            private const val COLOURS = "WUBRGC"
            private val LANDS = intArrayOf(0, 75, 120, 145, 149, 145, 132)
            private const val BAR_HANDS = 300
            private const val BAR_SEED = 150

            private fun mask(colours: Set<Char>) = colours.sumOf { c -> COLOURS.indexOf(c).let { if (it < 0) 0 else 1 shl it } }
        }
    }

    private fun playBatch(
        count: Int,
        random: Random,
        deck: List<WinCard>,
        leaders: List<WinCard>,
        own: Set<Char>,
        plans: List<ComboPlan>,
        features: Features,
        bars: IntArray,
        turns: Int,
        stop: () -> Boolean,
    ): Batch {
        val mutated = HashMap<Pair<WinCard, WinCard>, WinCard?>()
        val openings = Openings(deck, leaders, features.fodder, bars)
        val r = Batch(turns)
        repeat(count) {
            if (stop()) return r
            val (hand, rest) = openings.deal(random)
            val game = Game(hand, rest, leaders, own, plans, features, mutated, random)
            val turn = game.play(turns)
            if (turn > 0) {
                r.won[turn]++
                r.wins++
                if (game.byCombo) r.byCombo[turn]++
                if (game.byMaze) r.byMaze[turn]++
                game.dealt.forEachIndexed { i, d -> r.dealt[i] += d }
                if (game.knockout) r.knockouts++
            }
        }
        return r
    }

    /** One batch's tallies. */
    private class Batch(turns: Int) {
        val won = IntArray(turns + 1)
        val byCombo = IntArray(turns + 1)
        val byMaze = IntArray(turns + 1)
        val dealt = LongArray(SOURCES.size)
        var wins = 0
        var knockouts = 0
    }

    /** A mana source; [until]: the last turn it makes mana (a depletion land's; since 1.69). */
    private class Source(val colours: Set<Char>, val amount: Int, val from: Int, val creature: Boolean = false, var until: Int = Int.MAX_VALUE)

    /** A creature, token or other permanent on the battlefield; [gear] are the equipment and auras on it. */
    private class Entry(
        /** The side that's up (since 1.143 it can turn over). */
        var card: WinCard?,
        val turn: Int,
        var power: Int,
        var creature: Boolean,
        var haste: Boolean,
        var double: Boolean,
        /** Its card types; tokens and lands from ramp spells have no card. */
        var types: Set<String> = card?.types.orEmpty(),
        var subtypes: Set<String> = card?.subtypes.orEmpty(),
    ) {
        /** Its counters with a name, and whether it already came back turned over (since 1.143). */
        var marks = card?.marksStart ?: 0
        /** It came back once already (since 1.153). */
        var cameBack = false
        var returned = false
        // Since 1.144.
        /** Put face down from the library or the hand: a creature card turns up for its mana cost. */
        var manifested = false
        /** Exiled at the end of the turn, to be cast again (warp). */
        var warped = false
        /** The end steps left before it's a creature (impending); its level; how often it mutated and the cards under it. */
        var time = 0
        var level = 0
        var mutations = 0
        var under: List<WinCard> = emptyList()
        // Since 1.145.
        /** Its spell can be cast once; the defense counters a Siege has left. */
        var prepared = card?.entersPrepared == true
        /** Its mana that's made once is used (Mana Vault; since 1.152). */
        var usedUp = false
        var defense = card?.defense ?: 0
        /** +1/+1 counters on it (since 1.54). */
        var counters = 0
        /** Stun counters, and the turn the last one came off (it stays tapped that turn). */
        var stun = card?.stun ?: 0
        var stunTurn = 0
        /** Toxic (since 1.69). */
        var toxic = card?.toxic ?: 0
        /** Since 1.70: cards exiled with it (Currency Converter); decayed (sacrificed after it attacks). */
        val exiled = ArrayList<WinCard>()
        var decayed = false
        /** The card hidden under it (hideaway, since 1.152). */
        var hidden: WinCard? = null
        /** The spell exiled with it to be copied (since 1.153). */
        var imprint: WinCard? = null

        fun isA(kind: String) = kind == "token" && token || subtypes.any { it.equals(kind, true) } || types.any { it.equals(kind, true) } ||
            art != null && art == kind
        val gear = ArrayList<WinCard>()
        var on: Entry? = null
        /** The mana it makes, gone when it's sacrificed. */
        var source: Source? = null
        /** The turn it was tapped for an ability or mana (it doesn't attack then). */
        var tapped = 0

        // Since 1.55.
        /** A token (a copy of a card has its card). */
        var token = card == null
        var treasure = false
        /** An artifact token's kind: "treasure", "clue", "food", "mutagen"… (since 1.55). */
        var art: String? = null
        /** The turn a token joined combat tapped and attacking (Endless Foot Assault). */
        var joins = 0
        var flying = card?.flying == true
        var per: String? = null
        /** Put onto the battlefield without being cast from the hand (Chainer's haste). */
        var cheated = false
        var hasteNow = false
        /** Sacrificed at the end of the turn (Sneak Attack). */
        var sacrificeAtEnd = false
        /** Exiled instead of going to the graveyard (unearth; since 1.134). */
        var exileOnLeave = false
        /** Put on the bottom of the library at the end of the turn, for a card (U.S.S. Farragut; since 1.124). */
        var bottomAtEnd = false
        /** Charge counters on it, for Station (since 1.124). */
        var charge = 0
        var loyalty = card?.loyalty ?: 0
        /** The card that goes to the graveyard (a Phyrexian Metamorph copying something stays a Metamorph). */
        var self: WinCard? = card
        /** Its toughness without counters, and the -1/-1 counters on it (since 1.64). */
        var toughness = card?.let { if (it.creature) it.toughness else null } ?: maxOf(1, power)
        var minus = 0
        /** A Shard token (Niko); with a card, a Shard that is a copy of it until the end step (since 1.128). */
        var shard = false
        /** Its kicker was paid; it was cast (since 1.140). */
        var kicked = false
        var wasCast = false
        /** A token made with lifelink (since 1.140). */
        var lifelink = false
        // Since 1.148: a token's vigilance and defender, and the last turn it attacked.
        var vigilant = false
        var wall = false
        var lastAttack = -9
        /** The turn its last loyalty ability was used (since 1.149). */
        var loyal = 0
    }

    /** What the deck's cards can do at all, so a game skips the checks for the rest (they'd scan the battlefield). Since 1.55. */
    /** Whether life gained does something in the deck: a card uses it, or life is spent and it's what allows that (since 1.146). */
    private fun lifeMatters(cards: Collection<WinCard>) = cards.any { it.lifePayoff || it.spendsLife } || cards.any { it.takesLife } && cards.any { it.looksAtLife && !it.minusLife }

    private class Features(cards: Set<WinCard>) {
        /** Since 1.146: something takes life from us; what changes a spell's cost for it; what our life loss sets off, and the rest. */
        val ownLife = cards.any { it.takesLife }
        val lifeCosts = cards.any { it.payLife > 0 || it.phyrexian.isNotEmpty() || it.lifePips.isNotEmpty() || it.onEnter.loses || it.minusLife || it.onEnter.swapLife || it.onUpkeep.loses || it.onEndStep.loses }
        val lifePips = cards.any { it.lifePips.isNotEmpty() }
        val lifeKeeps = cards.any { it.lifeKeeps.isNotEmpty() }
        val onLose = cards.any { it.onLose.any || it.loseGives != null }
        val noLose = cards.any { it.noLose || it.lifeFixed || it.lifeFloored }
        val winLife = cards.any { it.winLife != null || it.fellLife != null }
        val pain = cards.any { it.pain > 0 }
        val topLife = cards.any { it.topLife > 0 }
        val lifeCards = cards.any { it.lifeCards > 0 || it.skipDraw }
        val deathLife = cards.any { it.deathLife > 0 }
        val lifeSteps = cards.any { it.onUpkeep.loses || it.onEndStep.loses }
        /** Since 1.144. */
        val ways = cards.any { it.hasWays || it.half == Half.ADVENTURE }
        /** Since 1.145. */
        val halves = cards.any { it.hasHalves }
        val sieges = cards.any { it.defense > 0 }
        val faceDown = cards.any { it.downCast || it.effects().any { a -> a.manifest + a.manifestHand > 0 } }
        val downLess = cards.any { it.downLess > 0 }
        val mutate = cards.any { it.mutate != null }
        val auras = cards.any { it.bestow != null }
        var merger: ((WinCard, WinCard) -> WinCard?)? = null
        /** Since 1.143. */
        val dayNight = cards.any { it.daybound || it.startsDay || it.effects().any { a -> a.becomes > 0 } }
        val myriadFor = cards.any { it.myriadFor != null }
        val lords = cards.any { it.lords.isNotEmpty() }
        val hasteFor = cards.any { it.hasteFor != null }
        val drawTriggers = cards.any { it.drawCounter || it.onSecondDraw.any }
        val counterMods = cards.any { it.counterPlus > 0 || it.counterTimes || it.counterDamage || it.counterDraw }
        val tokenTriggers = cards.any { it.tokenDrain + it.tokenBatchDrain > 0 || it.extraFood || it.extraMutagen || it.extraMap || it.tokenExtra != null }
        /** Since 1.61. */
        val tokenCounters = cards.any { it.tokenEnterCounter }
        val sacrificePayoffs = cards.any { it.sacrificePayoff }
        val opponentTurns = cards.any { it.onOppSecondDraw.any || it.oppDrawDrain > 0 || it.oppDrawTreasure || it.eachDrawStep > 0 || it.eachUpkeepDraws || it.eachUpkeep.any || it.truce }
        val castTriggers55 = cards.any { it.onSecondSpell.any || it.onCast.isNotEmpty() }
        val creatureEnter = cards.any { it.onCreatureEnter.any }
        val kindTriggers = cards.any { it.kindTriggers.isNotEmpty() }
        val enterTriggers = cards.any { it.enterTriggers.isNotEmpty() }
        val pool55 = cards.any { it.manaPer != null || it.improvise || it.manaCount != null || it.manaTimes > 1 || it.manaExtra != null || it.anyLands || it.tapExtra != null }
        val foodMana = cards.any { it.foodMana }
        val costChanges = cards.any { it.reducers.isNotEmpty() || it.affinityFor != null || it.cheaper.isNotEmpty() || it.firstLess != null || it.pipsLess || it.zoneLess != null || it.lessPer.isNotEmpty() || it.secondLess > 0 }
        val firstLess = cards.any { it.firstLess != null }
        val abilityLess = cards.any { it.abilityLess.isNotEmpty() }
        val lossAgain = cards.any { it.lossAgain }
        val lossDraw = cards.any { it.lossDraw || it.burnDraw }
        val proliferateTimes = cards.any { it.proliferateTimes }
        val landTreasures = cards.any { it.landTreasures }
        val hideaway = cards.any { it.hideaway > 0 }
        val dorks = cards.any { it.mana.kind == ManaOddsCalc.Kind.CREATURE || it.grantMana != null }
        val manaTokens = cards.any {
            it.onceMana != null ||
            it.treasuresOnce + it.treasuresTurn + it.treasuresLandfall > 0 || it.foodMana || it.manufactor || it.monument ||
                it.kindTriggers.any { k -> k.treasures > 0 } || it.oppDrawTreasure || it.effects().any { a -> a.treasures > 0 || a.amount?.gives == Gives.TREASURES }
        }
        val reanimator = cards.any { c ->
            listOf(c.onEnter, c.eachTurn, c.onHit, c.onUpkeep, c.onCombat, c.onEndStep).flatMap { it.all() }.any { it.reanimate > 0 || it.copyExiled } || c.taps.any { it.reanimate > 0 || it.copyExiled } ||
                c.loyalties.any { it.second.reanimate > 0 } || c.castFromGraveyard != null
        }
        val mazeDeck = cards.any { it.mazeEnd }
        val fodder = cards.any { it.sacrifice != null }
        val eachUpkeep = cards.any { it.eachUpkeep.any || it.eachUpkeepDraws || it.mechanized || it.artifactWin > 0 }
        val eachTurn = cards.any { it.eachTurn.any }
        /** Since 1.140: effects behind a condition at the upkeep, the beginning of combat or the end step. */
        val gates = cards.any { it.onUpkeep.any || it.onCombat.any || it.onEndStep.any }
        val animate = cards.any { it.animateClues > 0 || it.animateArtifacts > 0 }
        val pumps = cards.any { it.pumps.isNotEmpty() }
        val attack55 = cards.any { it.onAttack.any || it.onYouAttack.any || it.onKindAttack.any || it.attackOverrun > 0 }
        /** Since 1.124 also U.S.S. Farragut's creature, which goes at the end of the turn. */
        val afterCombat = cards.any { it.onAnyHit.any || it.counteredHitDraw || it.onHit.any || it.postCombat.any || it.endDrawIfToken || it.sneakCost != null || it.landfallSneak || it.unearthCost != null || it.reactions.any { r -> r.on == On.HIT } || it.effects().any { a -> a.copyEnd } }
        /** Since 1.149. */
        val crown = cards.any { c -> c.effects().any { it.crown || it.crownThem } }
        val dungeons = cards.any { c -> c.effects().any { it.initiative || it.venture > 0 } }
        val waits = cards.any { it.waits }
        val doom = cards.any { it.onEnter.doom }
        val upkeeps = cards.any { it.upkeepsMore > 0 || it.upkeepUntapped }
        val upkeepPays = cards.any { it.steps and UPKEEP != 0 || it.onUpkeep.any || it.suspend != null } || dungeons
        val endsMore = cards.any { it.endsMore > 0 }
        val handMax = cards.any { it.noHandMax || it.handMore > 0 || it.handMax > HAND_SIZE }
        val clues = cards.any { it.onClueSac.any } || cards.any { c -> (c.madeOnce + c.madeTurn + c.madeLandfall).containsKey("clue") || c.effects().any { it.made.containsKey("clue") } || c.kindTriggers.any { it.made.containsKey("clue") } }
        val mutagens = cards.any { c -> c.extraMutagen || (c.madeOnce + c.madeTurn + c.madeLandfall).containsKey("mutagen") || c.effects().any { it.made.containsKey("mutagen") } || c.kindTriggers.any { it.made.containsKey("mutagen") } }
        /** Landers, used for {2} and a basic land (since 1.124). */
        val landers = cards.any { c -> (c.madeOnce + c.madeTurn + c.madeLandfall).containsKey("lander") || c.effects().any { it.made.containsKey("lander") } || c.kindTriggers.any { it.made.containsKey("lander") } }
        val drawnBonus = cards.any { it.drawnAnthem || it.combatCountersDrawn || it.tapTwoDraw }
        val doubles = cards.any { it.attackersDouble || it.doubleCountered || it.background > 0 || it.attackDouble || it.targetedBonus > 0 }
        val graveyardCasts = cards.any { it.castFromGraveyard != null || it.selfFromGraveyard != null || it.flashbackCost != null || it.escape != null || it.yardCast != null || it.effects().any { a -> a.yardFlash > 0 || a.yardAll } || it.unearthCost != null || it.after != null || it.disturb != null }
        val planeswalkers = cards.any { it.planeswalker && it.loyalties.isNotEmpty() }
        val abilities = cards.any { it.taps.isNotEmpty() || it.activated.isNotEmpty() || it.landTaps.isNotEmpty() || it.topLife > 0 }
        val sneak = cards.any { it.sneakCost != null }
        val xTokens = cards.any { it.xLast || it.xCounters > 0 }
        val drawDouble = cards.any { it.drawDouble }
        val cascade = cards.any { it.cascadeFirst || it.discoverPower > 0 || it.cascadeReturn }
        /** Since 1.62. */
        val rituals = cards.any { it.ritual.isNotEmpty() || it.handMana != null }
        val spellLands = cards.any { it.spellSide != null }
        val startsOut = cards.any { it.startsOut }
        /** Since 1.63. */
        val xCreature = cards.any { it.xCreature != null }
        val proliferate = cards.any { c -> c.landfallProliferate > 0 || c.effects().any { it.proliferate > 0 } }
        /** Since 1.64. */
        val deaths = cards.any { it.deathDrains.isNotEmpty() || it.minusDeathSpread || it.minusDeathDraw || it.onDeath.any || it.deathCopy || it.deathToken != null }
        val freeSac = cards.any { it.freeSac != null }
        val minusPayoffs = cards.any { it.minusPayoff }
        val counterBurn = cards.any { it.counterBurn }
        val sunbird = cards.any { it.sunbird }
        /** Since 1.101: Renewed Solidarity's +N/+0 (chosenPump). */
        val chosenPump = cards.any { it.chosenPump > 0 }
        /** Since 1.128. */
        val attackPumps = cards.any { it.melee || it.meleeOthers || it.battleCry }
        val shardCopies = cards.any { it.shardCopy }
        val panharmonicon = cards.any { it.panharmonicon }
        /** Since 1.140. */
        val tokenMods = cards.any { it.tokenTimes > 1 || it.tokenPlus != null }
        val loyaltyMods = cards.any { it.loyaltyTimes }
        val damageMods = cards.any { it.damageMod != null }
        val life = lifeMatters(cards)
        val gains = life && cards.any { it.gains.isNotEmpty() }
        val lossGain = life && cards.any { it.lossGain }
        val infect = cards.any { it.infect || it.gearInfect || it.teamInfect }
        val enterDoes = cards.any { it.enterDoes.isNotEmpty() }
        /** Since 1.141: what the cards react to, and whether triggers happen twice. */
        val reactions = cards.flatMap { c -> c.reactions.map { it.on } }.toSet()
        val attackReactions = On.ATTACK in reactions || cards.any { it.sharedAttack }
        val twice = cards.any { it.twice.isNotEmpty() }
        val castWants = cards.any { it.onCast.isNotEmpty() }
        /** Since 1.152. */
        val bounce = cards.any { it.bounce }
        val anyLands = cards.any { it.anyLands }
        val grantMana = cards.any { it.grantMana != null }
        val tapExtra = cards.any { it.tapExtra != null }
        val onceStays = cards.any { it.onceStays && it.onceUntap > 0 }
        val clamps = cards.any { it.clamp > 0 }
        /** The colour most creatures have, for "the chosen color". */
        val mainColour: Char = cards.filter { it.creature }.flatMap { it.cost.pips.flatten().toSet() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 'C'
        val enterCounters = cards.any { it.enterCounters != null }
        val classes = cards.any { it.classCosts.isNotEmpty() }
        val onDraw = cards.any { it.onDraw.parts.isNotEmpty() }
        val onMilled = cards.any { it.onMilled.isNotEmpty() }
        val rise = cards.any { it.rise != null }
        val yardHaste = cards.any { it.yardHaste != null }
        val yardCasts = cards.any { it.yardCast != null || it.effects().any { a -> a.yardFlash > 0 || a.yardAll } }
        val fromTop = cards.any { it.fromTop.isNotEmpty() }
        /** Since 1.142. */
        val landfall = cards.any { it.onLandfall.any }
        val spellCopies = cards.any { it.spellCopies.isNotEmpty() || it.selfCopy || it.copiesSpell || it.copiesFirst }
        val copyTrigger = cards.any { c -> c.effects().any { it.copyTrigger } }
        val copyAbility = cards.any { it.copyAbilityPay != null }
        val ninjutsu = cards.any { it.ninjutsu != null }
        val tokenInto = cards.any { it.tokenInto != null }
        val free = cards.any { it.freeWith != null || it.freeHand || it.freeKind != null }
        val freeEach = cards.any { it.freeEach > 0 || it.freeEachKind != null || it.sacInstead != null }
        /** Since 1.153. */
        val zoneLess = cards.any { it.zoneLess != null }
        val elsewhere = cards.any { it.elsewhere.isNotEmpty() }
        val manaFor = cards.any { it.manaFor.isNotEmpty() || it.untaps.isNotEmpty() }
        val dieBack = cards.any { it.dieBack != null || it.dieBackAll != null }
        val copier = cards.any { it.copier != null }
        val landMore = cards.any { it.landMore != null }
        val depths = cards.any { it.depths != null }
        val loss = cards.any { it.lossTimes > 1 }
        /** Since 1.148: what cards give creatures, who may stay home, one attacker or many, and what can change an attack. */
        val words = cards.flatMap { c -> c.gives.map { it.word } }.toSet()
        private val tokens = cards.flatMap { c -> listOfNotNull(c.token, c.xToken, c.leaveToken) + c.effects().mapNotNull { it.token } }
        val stays = Word.STAYS in words || cards.any { it.staysHome } || tokens.any { it.defender }
        val triple = Word.TRIPLE in words || cards.any { c -> c.triple || c.effects().any { it.strike > 0 && it.strikes == 3 } }
        val strikes = triple || Word.DOUBLE in words || cards.any { c -> c.effects().any { it.strike > 0 } }
        val vigilance = Word.VIGILANCE in words || cards.any { it.vigilance } || tokens.any { it.vigilance }
        /** A creature that didn't tap to attack can still use its {T} ability afterwards. */
        val tapLater = vigilance && cards.any { it.creature && it.taps.isNotEmpty() }
        val toughness = Word.TOUGHNESS in words || Word.TOUGHER in words
        val alone = On.ALONE in reactions || Word.EXALTED in words || cards.any { it.exalted > 0 }
        val exerts = cards.any { it.exertDoes != null }
        val many = cards.any { it.onMany.isNotEmpty() }
        val combat148 = stays || strikes || vigilance || alone || exerts || many || cards.any { c -> c.effects().any { it.any148 || it.untap > 0 || it.firstTime || it.oncePerTurn } } || cards.any { it.abilityHaste }
        /** What a player names with these cards: the creature type most of the deck's creatures and tokens share, the card type of most spells. */
        val mainType = (cards.filter { it.creature }.flatMap { it.subtypes } + cards.flatMap { c -> listOfNotNull(c.token, c.xToken).flatMap { it.subtypes } })
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
        val mainCards = cards.filter { !it.land }.flatMap { it.types }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
    }

    /** One game, played alone turn by turn. */
    private class Game(
        val hand: MutableList<WinCard>,
        val rest: MutableList<WinCard>,
        val leaders: List<WinCard>,
        val own: Set<Char>,
        val combos: List<ComboPlan>,
        val f: Features,
        /** The creatures two cards make together, kept for the games that follow (since 1.144). */
        private val mutated: HashMap<Pair<WinCard, WinCard>, WinCard?>,
        /** For a library shuffled in the game (since 1.148). */
        private val random: Random,
    ) {
        val command = leaders.toMutableList()
        val sources = ArrayList<Source>()
        val board = ArrayList<Entry>()
        val life = IntArray(OPPONENTS) { LIFE }
        /** Poison counters on each opponent, and the +N/+N an emblem gives our creatures (since 1.63). */
        val poison = IntArray(OPPONENTS)
        var emblemAnthem = 0
        val commanderDamage = Array(leaders.size) { IntArray(OPPONENTS) }
        val dealt = LongArray(SOURCES.size)
        var drawn = 0
        var turn = 0
        var spells = 0
        /** The mana the lands that entered this turn made (Lotus Cobra; since 1.124), waiting to be added to the pool. */
        var landfallManaNow = 0
        var byCombo = false
        /** Since 1.69: mana a Saga chapter adds this turn, and the abilities chapters grant, paid once the mana is there. */
        val chapterMana = ArrayList<Pair<Set<Char>, Int>>()
        val granted = ArrayList<Pair<Ability, Entry>>()
        var knockout = false
        var spellTriggers = false
        var creatureTriggers = false
        var firstSpellTrigger = false
        /** Won with Maze's End (since 1.54). */
        var byMaze = false
        val mazeDeck = f.mazeDeck
        var instantsCast = 0

        /** The deck has a sacrifice ability (in the command zone or the library): its permanents are fodder. */
        val fodder = f.fodder

        // Since 1.55.
        val graveyard = ArrayList<WinCard>()
        /** The deck brings creatures back from the graveyard, so creatures are worth discarding. */
        val reanimator = f.reanimator
        var overrun = 0
        val doubleFor = HashSet<String>()
        var discardsThisTurn = 0
        var leaveDrawn = false
        var graveyardCasts = 0
        var equipFreeUsed = false
        /** How deep cards entering have set off more of them (a guard against loops). */
        var entering = 0
        /** The same for cascade and discover. */
        var cascading = 0
        /** Commander tax (CR 903.8): how often each commander has been cast from the command zone this game. */
        val commanderCasts = HashMap<WinCard, Int>()
        /** Paradigm spells that have resolved: a copy of each is cast for free every first main phase. */
        val paradigms = ArrayList<WinCard>()

        /** The cards in the hand and the command zone, each with the other ways up it can be cast (since 1.145). */
        private fun castable(): List<WinCard> = (if (f.fromTop) pull(land = false) else Unit).let { if (!f.halves) command + hand else (command + hand).flatMap(::sidesNow) }

        private fun handSides(): List<WinCard> = if (!f.halves) hand else hand.flatMap { c -> c.other?.let { listOf(c, it) } ?: listOf(c) }

        /** Whether what's cast is still there: for another side of a card, the card itself. */
        private fun held(c: WinCard) = c in hand || c in command || c.side2 && c.front!!.let { it in hand || it in command }

        /**
         * The sides of a card worth casting now: both halves at once when that can be paid, an adventure first when there's
         * mana for the card after it, and not the lesser side while a clearly better one is at most four mana
         * away (measured: waiting wins sooner).
         */
        private fun sidesNow(c: WinCard): List<WinCard> {
            val o = c.other ?: return listOf(c)
            fun good(x: WinCard) = !x.land && useful(x, spellTriggers, creatureTriggers, fodder) && ready(x)
            c.fused?.let { if (good(c) && good(o) && canSpend(pool, costOf(it))) return listOf(it) }
            if (c.half == Half.ADVENTURE || c.half == Half.OMEN) {
                val each = costOf(c)
                val spell = costOf(o)
                return if (c.half == Half.ADVENTURE && good(o) && canSpend(pool, ManaOddsCalc.Cost(each.generic + spell.generic, each.pips + spell.pips))) listOf(o) else listOf(c, o)
            }
            if (c.half == Half.ROOM || !good(c) || !good(o)) return listOf(c, o)
            // What stays on the battlefield works more than once.
            fun worth(x: WinCard) = 2 * x.side + x.sideEnter
            val (best, less) = if (worth(c) >= worth(o)) c to o else o to c
            val away = costOf(best).manaValue - manaNow()
            return if (canSpend(pool, costOf(best)) || away in 1..4 && 5 * worth(best) >= 8 * worth(less)) listOf(best) else listOf(best, less)
        }

        fun mainOptions() = castable().filter { (if (late) !it.attackOnly && (!quick || "Instant" in it.types) else !(f.waits && it.waits && waitsNow(it))) && (!f.ways || !it.noCost && !downFirst(it)) && (useful(it, spellTriggers, creatureTriggers, fodder) || wantedByTriggers(it) || it.upkeepsMore > 0 && f.upkeepPays || it.events.isNotEmpty() && (f.crown || f.dungeons) || it.roomsTwice && f.dungeons || f.doom && it.cantLose) && ready(it) && !holding(it) }
            // Since 1.141 a spell cast only for the triggers it sets off comes after the rest.
            // Since 1.142 a search comes after what's as expensive and already there.
            .sortedWith(compareByDescending<WinCard> { it in command }.thenBy { it.onEnter.wheel }.thenByDescending { !f.castWants || useful(it, spellTriggers, creatureTriggers, fodder) }.thenByDescending { it.manaValue }.thenBy { it.tutor != null && !it.permanent })

        // Items 9–11 of 1.55: cards drawn this turn, opponents' draws, triggers once each turn.
        var drawnThisTurn = 0
        var firstOfDrawStep = false
        val oppDrawn = IntArray(OPPONENTS)
        /** Whose turn it is among the opponents (-1: ours). */
        var opponentTurn = -1
        var tokensThisTurn = false
        val firedThisTurn = HashSet<Any>()
        var extraGuard = false
        // Since 1.149: the turn.
        /** The opponents' life when the turn began, and who was dealt combat damage in it. */
        private val lifeThen = IntArray(OPPONENTS) { LIFE }
        private val hitNow = BooleanArray(OPPONENTS)
        /** In the main phase after combat; [quick]: in a step, where only instants can be cast. */
        private var late = false
        private var quick = false
        /** Who the monarch is ([NOBODY], [US] or an opponent), and the turn we can't become it; the initiative. */
        private var monarch = NOBODY
        private var noCrown = 0
        private var initiative = false
        /** The rooms we're in (0: not in it), and the dungeons completed. */
        private var mine = 0
        private var undercity = 0
        private var dungeonsDone = 0
        private var venturing = 0
        /** Mana made in this turn's combat that's gone after it. */
        private var fleeting = 0
        private var moreBeginnings = 0
        private var moreUpkeeps = 0
        /** No maximum hand size: for good, or until this turn is over. */
        private var handFree = false
        private var handFreeTurn = 0
        /** Extra turns to come that lose the game at their end, and whether this is one. */
        private var dooms = 0
        private var doomed = false
        // Since 1.148.
        /** Which combat of the turn is being played (0: none), the creatures in it, and the combats still to come. */
        var combat = 0
        private var attackingNow: List<Entry> = emptyList()
        private class Extra(val untap: Int, val user: Entry?, val who: Who?)
        private val moreCombats = ArrayDeque<Extra>()
        /** Tapped from attacking; how often each attacked this turn; exerted this turn; in which combat a "first time each turn" went. */
        private val spent = HashSet<Entry>()
        private val attacksNow = HashMap<Entry, Int>()
        private val exertedNow = HashSet<Entry>()
        private val firstNow = HashMap<Any, Int>()
        /** Double or triple strike given for the turn, and defender ignored for the turn. */
        private val strikes = HashMap<Entry, Int>()
        private var teamStrike = 0
        private val undefended = HashSet<Entry>()
        private var noDefenders = false
        private var giving = false
        /** The mana of this turn that's left; empty before the lands untap. */
        var pool: List<Pair<Set<Char>, Int>> = emptyList()
        /** For conditions: attackers and deaths this turn, whether the spell being cast was kicked. */
        var attackedWith = 0
        var diedNow = 0
        var kicked = false
        private var lording = false
        /** Turns still to take after this one; whether this is one of them. */
        var extraTurns = 0
        var inExtra = false
        /** Our life (what our own cards take of it, since 1.146: the opponents never do), the life gained this turn, and all the life the opponents lost. */
        var myLife = LIFE
        var gainedNow = 0
        var lostTotal = 0
        private var gaining = 0
        /** The life lost this turn (since 1.146), and how deep that has set off more. */
        var lostNow = 0
        private var losing = 0

        /** Whether we've lost: no life left and nothing that keeps us in the game. */
        fun dead() = myLife <= 0 && !(f.noLose && board.any { it.card?.noLose == true })

        /**
         * What our life isn't paid below: 1, what our own cards take in the turns to come, and what a card in play or
         * in hand asks for while we still have it.
         */
        private fun lifeFloor(): Int {
            var floor = lifeLeast() + (if (f.lifeSteps) lifeDues() * ahead() else 0)
            if (f.lifeKeeps) {
                fun keep(c: WinCard?) { c?.lifeKeeps?.forEach { if (it in (floor + 1)..myLife) floor = it } }
                for (b in board) { keep(b.card); b.gear.forEach(::keep) }
                hand.forEach(::keep)
                command.forEach(::keep)
            }
            return floor
        }

        private fun lifeLeast() = if (f.noLose && board.any { it.card?.noLose == true }) 0 else 1
        private fun fixedLife() = f.noLose && board.any { it.card?.lifeFixed == true }

        /** The turns our life still has to last when something takes of it every turn: most games are won by turn 13. */
        private fun ahead() = (13 - turn).coerceAtLeast(3)

        /** What our own cards take every turn (a card's mana value: about 2). */
        private fun lifeDues() = board.sumOf { b -> b.card?.let { duesOf(it) } ?: 0 }
        private fun duesOf(c: WinCard) = c.onUpkeep.loseLife + c.onEndStep.loseLife + (if (c.onUpkeep.loseValue) 2 else 0)

        /** Whether we can take what an effect we choose takes from us. */
        private fun affords(a: Ability): Boolean {
            if (!a.loses || lifeLeast() == 0 || fixedLife()) return true
            return canPayLife((if (a.loseAs == null) a.loseLife else 0) + (if (a.loseHalf) (myLife + 1) / 2 else 0) + (if (a.loseValue && a.reanimate == 0) 4 else 0))
        }

        fun canPayLife(n: Int): Boolean = n <= 0 || myLife - n >= lifeFloor() && !fixedLife()

        /** We lose [n] life, paid, lost or as [damage], and what the battlefield does about it. */
        fun lose(n: Int, damage: Boolean = false) {
            if (n <= 0) return
            var k = n
            if (f.noLose) {
                if (board.any { it.card?.lifeFixed == true }) return
                if (damage && board.any { it.card?.lifeFloored == true }) k = minOf(k, myLife - 1)
                if (k <= 0) return
            }
            myLife -= k
            lostNow += k
            if (!f.onLose || losing >= 20) return
            losing++
            for (b in board.toList()) b.card?.let { c ->
                when (c.loseGives) {
                    Gives.DRAW -> draw(minOf(k, 40))
                    Gives.COUNTERS -> addCounters(b, k)
                    Gives.EACH -> each(k, 3, c)
                    Gives.ONE -> one(k, 3, c)
                    else -> Unit
                }
                if (c.onLose.any && (!c.onLose.oncePerTurn || firedThisTurn.add(b to "lose"))) use(c.onLose, b)
            }
            losing--
        }

        /** Spells from the top of the library for life (Bolas's Citadel), and its lands while there's a land to play. */
        fun castTopForLife() {
            var left = 40
            while (left-- > 0 && drawn < rest.size && board.any { (it.card?.topLife ?: 0) > 0 }) {
                val top = rest[drawn]
                if (top.land) {
                    if (landDrops <= 0) return
                    landDrops--
                    rest.removeAt(drawn)
                    landOnto(top, tapped = false)
                    continue
                }
                if (!canPayLife(top.manaValue + top.payLife) || !ready(top)) return
                rest.removeAt(drawn)
                lose(top.manaValue)
                cast(top).let { overrun += it }
            }
        }

        /** The card the last effect of the kind brought back. */
        private var broughtBack: WinCard? = null

        /** What an effect takes from us. */
        private fun suffer(a: Ability) {
            var n = a.loseLife * (a.loseAs?.let { tally(it, null) } ?: 1)
            if (a.loseHalf) n += (myLife + 1) / 2
            // The card it brought: into play, into the hand, or the one about to be drawn.
            if (a.loseValue) n += (if (a.reanimate > 0) broughtBack else if (a.draw > 0) hand.lastOrNull() else rest.getOrNull(drawn))?.manaValue ?: 0
            lose(n, a.loseDamage)
        }

        /** The pips of a spell our life pays instead of mana (K'rrik, the Defilers). */
        private fun lifePipsOf(c: WinCard): List<Set<Char>> {
            if (!f.lifePips || c.cost.pips.isEmpty()) return emptyList()
            val out = ArrayList<Set<Char>>()
            val floor = lifeFloor()
            for (b in board) {
                val p = b.card?.takeIf { it.lifePips.isNotEmpty() && (!it.lifePipsOne || c.permanent) } ?: continue
                for (pip in c.cost.pips) {
                    if (myLife - 2 * (out.size + 1) - c.payLife < floor) return out
                    if (pip.any { it in p.lifePips } && out.count { it == pip } < c.cost.pips.count { it == pip }) { out += pip; if (p.lifePipsOne) break }
                }
            }
            return out
        }

        /** The life casting a spell takes now, besides what it says. */
        private fun lifeDue(c: WinCard) = 2 * lifePipsOf(c).size + (if (c.phyrexian.isNotEmpty() && canPayLife(2 * c.phyrexian.size + c.payLife)) 2 * c.phyrexian.size else 0)

        /** A spell's cost with what our life has to say about it: out of reach when that can't be paid. */
        private fun lifeCost(c: WinCard, cost: ManaOddsCalc.Cost): ManaOddsCalc.Cost {
            val takes = c.payLife + (if (c.onEnter.loseAs == null) c.onEnter.loseLife else 0)
            if (c.payLife > 0 && !canPayLife(c.payLife) || !affords(c.onEnter) || takes > c.payLife && lifeLeast() > 0 && !fixedLife() && !canPayLife(takes)) return OUT_OF_REACH
            // What takes life every turn isn't started with hardly any left.
            val dues = if (c.permanent) duesOf(c) else 0
            if (dues > 0 && !c.noLose && lifeLeast() > 0 && !fixedLife() && myLife <= ahead() * (dues + lifeDues())) return OUT_OF_REACH
            // What loses the game at 20 life waits for less of it.
            if (c.minusLife && (if (c.creature) c.toughness <= myLife else myLife >= 20)) return OUT_OF_REACH
            if (c.onEnter.swapLife && !c.permanent && (life.maxOrNull() ?: 0) - myLife < 10) return OUT_OF_REACH
            var pips = cost.pips
            if (c.phyrexian.isNotEmpty() && !canPayLife(2 * c.phyrexian.size + takes)) pips = pips + c.phyrexian
            if (pips.isNotEmpty() && f.lifePips) lifePipsOf(c).takeIf { it.isNotEmpty() }?.let { paid -> pips = pips.toMutableList().also { l -> paid.forEach { l.remove(it) } } }
            return if (pips === cost.pips) cost else ManaOddsCalc.Cost(cost.generic, pips)
        }

        /** What the lands and rocks that hurt us took for this turn's mana: they're tapped last. [had]: the mana there was. */
        private fun painful(had: Int, left: Int) {
            val hurts = board.filter { b -> (b.card?.pain ?: 0) > 0 && b.source?.let { it.from <= turn && turn <= it.until } == true }.sortedBy { it.card!!.pain }
            if (hurts.isEmpty()) return
            var used = had - left - (had - hurts.sumOf { it.source!!.amount })
            for (b in hurts) {
                if (used <= 0) return
                used -= b.source!!.amount
                if (myLife > b.card!!.pain) lose(b.card!!.pain, damage = true)
            }
        }
        /** Our creatures have infect this turn (Triumph of the Hordes). */
        var infectNow = false
        /** The instant or sorcery resolving, for what its damage does. */
        private var resolving: WinCard? = null
        /** The tokens the last [token] made: more than one with a doubler. */
        var newTokens: List<Entry> = emptyList()

        /**
         * We gain [n] life: "twice that much" and "plus 1", then what the battlefield does about it. Sanguine Bond with
         * Exquisite Blood goes round until the opponents are out; [gaining] ends rounds that don't. Since 1.140.
         */
        fun gain(n: Int) {
            if (n <= 0 || !f.life) return
            var k = n + board.sumOf { it.card?.lifePlus ?: 0 }
            repeat(board.count { it.card?.lifeTimes == true }) { k = minOf(k * 2, 1000) }
            myLife += k
            gainedNow += k
            if (gaining >= 150) return
            gaining++
            for (b in board.toList()) b.card?.let { c ->
                if (c.gainLoss == 1) one(k, 3, c) else if (c.gainLoss == 2) each(k, 3, c)
                if (c.gainCounters) addCounters(b, k)
                if (c.onGain.any && (!c.onGain.oncePerTurn || firedThisTurn.add(b to "gain"))) use(c.onGain, b)
            }
            gaining--
        }

        /** The life gained when [e] enters or dies. */
        fun gainOn(on: GainOn, e: Entry) {
            for (b in board.toList()) b.card?.gains?.forEach { g ->
                if (g.on == on && (g.self || b !== e) && !(g.nontoken && e.token) && g.kinds!!.any { e.isA(it) }) gain(
                    when (g.amount) {
                        POWER -> e.power + e.counters
                        TOUGHNESS -> e.toughness + e.counters
                        else -> g.amount
                    },
                )
            }
        }

        /** The opponents lost [n] life together. */
        private fun lost(n: Int) {
            lostTotal += n
            if (f.lossGain) repeat(board.count { it.card?.lossGain == true }) { gain(n) }
            if (f.lossDraw && !drawing && board.any { it.card?.lossDraw == true || it.card?.burnDraw == true && !fighting }) {
                drawing = true
                draw(minOf(n, 12 - hand.size, rest.size - drawn - 10).coerceAtLeast(0))
                drawing = false
            }
        }

        private var drawing = false
        private var fighting = false

        private fun hasLifelink(b: Entry) = b.card?.lifelink == true || b.lifelink || b.gear.any { it.gearLifelink } ||
            board.any { l -> l.card?.lifelinkFor?.let { it == "creature" || b.isA(it) } == true }

        private fun hasInfect(b: Entry) = f.infect && (infectNow || b.card?.infect == true || b.gear.any { it.gearInfect })

        /** [n] damage with what doubles it or adds to it ("plus" first, as we'd choose); [by]: the card dealing it. */
        fun damaged(n: Int, by: WinCard?, creature: Boolean, combat: Boolean): Int {
            if (n <= 0 || !f.damageMods) return n
            val mods = board.mapNotNull { it.card?.damageMod }.filter { m ->
                (!m.creature || creature) && !(m.noncombat && combat) && (!m.red || by?.cost?.pips?.any { 'R' in it } == true)
            }
            return mods.fold(n + mods.sumOf { it.plus }) { k, m -> minOf(k * m.times, 100_000) }
        }

        /** The greatest power among our creatures. */
        fun greatestPower() = board.filter { it.creature }.maxOfOrNull { gearPower(it).first }?.coerceAtLeast(0) ?: 0

        /** How many times as many tokens are made, and the Squirrels each comes with. */
        private fun tokenTimes(creature: Boolean) =
            if (!f.tokenMods) 1 else board.fold(1) { n, b -> n * (b.card?.takeIf { creature || !it.tokenTimesCreature }?.tokenTimes ?: 1) }.coerceAtMost(64)

        private fun plusTokens(n: Int, creature: Boolean) {
            if (f.tokenMods) for (k in board.mapNotNull { b -> b.card?.takeIf { creature || !it.tokenTimesCreature }?.tokenPlus }) repeat(n) { if (board.size < MAX_BOARD) oneToken(k.power, k) }
        }

        // Since 1.143: turning over, day and night.
        /** Whether it's one of the commanders, whichever side is up. */
        fun WinCard?.leads() = this != null && (front ?: this) in leaders

        /** The spells cast in the turn before the one an upkeep looks back on; one when it isn't known (an opponent's). */
        var lastSpells = 1
        var dayNight = 0
        private var timesNow = 0
        private val timesDone = HashMap<Pair<Entry, Ability>, Int>()

        /** What turning [e] over gains. */
        fun turnGain(e: Entry, a: Ability): Int = e.card?.let { c -> c.back?.let { it.side - c.side + if (a.turn == RETURN) it.sideEnter else 0 } } ?: 0

        /** The equipment and auras on [e] come off (an aura goes). */
        private fun ungear(e: Entry) {
            board.filter { it.on === e }.forEach(::loose)
            e.gear.clear()
        }

        private fun turnPaid(a: Ability, e: Entry): Boolean {
            // "Discard your hand": when hardly anything is left in it.
            if (a.turnDiscard == ALL) { if (hand.size > 2) return false; discard(hand.size) }
            else if (a.turnDiscard > 0) { if (spareCard() == null) return false; discard(a.turnDiscard) }
            if (a.turnExile > 0) leftGraveyard(graveyard.sortedBy { if (it.creature) worth(it) + 10 else 0 }.take(a.turnExile))
            val who = a.turnTapWho ?: return true
            // What would have attacked for more stays untapped.
            val free = board.filter { it !== e && it.tapped != turn && fits(who, it, e) }.sortedBy { if (it.creature && it.turn < turn) gearPower(it).first else 0 }.take(a.turnTap)
            if (free.size < a.turnTap || free.sumOf { if (it.creature && it.turn < turn) gearPower(it).first else 0 } > 2 * turnGain(e, a)) return false
            free.forEach { it.tapped = turn }
            return true
        }

        /** Whether what turning [e] over costs besides mana can be paid. */
        private fun turnReady(a: Ability): Boolean = graveyard.size >= a.turnExile && (a.turnDiscard != ALL || hand.size <= 2)

        /** An effect's turning over, named counters, day and night. */
        private fun mark(e: Entry, n: Int) {
            e.marks += n
            // Since 1.152: "when the twelfth hour counter is put on this artifact".
            e.card?.let { c -> if (c.marksAt in 1..e.marks) { e.marks = 0; use(c.onMarks, e) } }
        }

        private fun turnNow(a: Ability, e: Entry?) {
            if (a.becomes > 0) becomes(a.becomes)
            if (e == null) return
            if (a.marks < 0) e.marks = (e.marks + a.marks).coerceAtLeast(0)
            if (a.turn > 0 && e.card?.back != null && (!a.turnMay || turnGain(e, a) > 0) && turnPaid(a, e)) turnOver(e, a.turn == RETURN, a.turnTapped, a.turnUntap)
            if (a.clearMarks) e.marks = 0
        }

        /**
         * [e] turns over: the same permanent with its other side's type, size, abilities and mana (its counters, gear and
         * how long it has been here stay), or ([anew]) a new permanent that enters with that side up; a token doesn't come back.
         */
        fun turnOver(e: Entry, anew: Boolean = false, tapped: Boolean = false, untap: Boolean = false) {
            val back = e.card?.back ?: return
            if (anew) {
                if (e.returned) return
                e.returned = true
                e.exileOnLeave = true
                board.remove(e)
                e.source?.let { sources.remove(it) }
                ungear(e)
                e.on?.gear?.remove(e.card!!)
                e.on = null
                if (e.token) return
                if (!back.land) { enter(back, cheated = true); return }
                val land = Entry(back, turn, 0, false, false, false).also { it.self = back.front ?: back }
                land.source = landSource(back, tapped).also { sources += it }
                board += land
                landEntered(land)
                return
            }
            if (e !in board) return
            e.source?.let { sources.remove(it) }
            e.source = null
            if (!back.creature) ungear(e)
            if (!back.equipment && !back.aura) { e.on?.gear?.remove(e.card!!); e.on = null }
            reshape(e, back)
            if (untap) e.tapped = 0
            if (e.creature && e.toughness + e.counters <= 0) died(e) else if (back.turnDoes.any) use(back.turnDoes, e)
        }

        /** What was attached to a permanent that's gone: an Aura goes too, but a bestowed one is a creature again (since 1.144). */
        private fun loose(g: Entry) {
            g.on = null
            if (g.card?.aura != true) return
            val creature = g.card!!.front?.takeIf { f.auras && it.bestow != null }
            if (creature == null) board.remove(g) else reshape(g, creature)
        }

        /** The same permanent as another card: its type, size, abilities and mana. */
        private fun reshape(e: Entry, back: WinCard) {
            e.source?.let { sources.remove(it) }
            e.source = null
            e.card = back
            e.types = back.types
            e.subtypes = back.subtypes
            e.creature = back.creature
            e.power = if (back.creature) back.power - e.minus else 0
            e.toughness = maxOf(1, back.toughness) - e.minus
            e.haste = back.haste
            e.double = back.double
            e.flying = back.flying
            e.toxic = back.toxic
            e.source = when {
                back.land -> landSource(back, false)
                back.mana.kind == ManaOddsCalc.Kind.CREATURE -> Source(back.mana.colours, back.mana.amount, if (back.mana.haste || e.turn < turn) turn else turn + 1, creature = true)
                back.mana.kind == ManaOddsCalc.Kind.ROCK -> Source(back.mana.colours, back.mana.amount, turn)
                else -> null
            }?.also { sources += it }
            if (back.castTriggers.isNotEmpty()) spellTriggers = true
            if (back.castTriggers.any { it.firstOnly }) firstSpellTrigger = true
            if (back.enterTriggers.any { !it.land }) creatureTriggers = true
        }

        private fun landSource(land: WinCard, tapped: Boolean) = Source(land.mana.colours, land.mana.amount, if (tapped || land.mana.tapped) turn + 1 else turn)

        /** Day or night comes: what is daybound or nightbound turns over. */
        fun becomes(now: Int) {
            val before = dayNight
            if (before == now) return
            dayNight = now
            for (e in board.toList()) if (if (now == NIGHT) e.card?.daybound == true else e.card?.nightbound == true) turnOver(e)
            if (before != 0) for (b in board.toList()) b.card?.let { if (it.onDayNight.any) use(it.onDayNight, b) }
        }

        /** Whether a condition holds now, for the permanent it's on ([user]). */
        fun met(need: Need, user: Entry?): Boolean = when (need.check) {
            Check.CONTROL -> if (need.kind == LAND_NAMES) landNames() >= need.n else {
                val kinds = need.kind.split('|').map { it.split('&') }
                val n = board.count { e -> !(need.other && e === user) && kinds.any { all -> all.all { k -> isKind(e, k) } } }
                if (need.none) n == 0 else n >= need.n
            }
            Check.POWER -> board.count { it.creature && (if (lording) it.power + it.counters + it.gear.sumOf { g -> g.bonus } else gearPower(it).first) >= need.power } >= need.n
            Check.COMMANDER -> board.any { it.card.leads() && !it.token }
            Check.BLESSING -> blessed()
            Check.ATTACKED -> attackedWith >= need.n
            Check.DRAWN -> drawnThisTurn >= need.n
            Check.SPELLS -> spells >= need.n
            Check.TOKEN -> tokensThisTurn
            Check.DIED -> diedNow >= need.n
            Check.LEFT_GRAVEYARD -> leftThisTurn
            Check.GAINED -> gainedNow >= need.n
            Check.LIFE -> myLife >= need.n
            Check.LIFE_MOST -> myLife <= need.n
            Check.LOST -> lostNow >= need.n
            Check.GRAVEYARD -> graveyard.count { need.kind.isEmpty() || it.types.any { t -> need.kind.split('|').any { k -> t.equals(k, true) } } || need.kind == "permanent" && it.permanent } >= need.n
            Check.GRAVEYARD_TYPES -> graveyard.flatMap { it.types }.toSet().size >= need.n
            Check.HAND -> hand.size >= need.n
            Check.HAND_MOST -> hand.size <= need.n
            Check.KICKED -> user?.kicked ?: kicked
            Check.CAST -> user?.wasCast != false
            // Since 1.143.
            Check.MARKS -> (user?.marks ?: 0).let { if (need.none) it <= 0 else it >= need.n }
            Check.COUNTERS -> (user?.counters ?: 0) >= need.n
            Check.COUNTERED -> board.any { it.creature && it.counters >= need.n }
            Check.TIMES -> timesNow == need.n
            Check.QUIET -> lastSpells == 0
            Check.BUSY -> lastSpells >= 2
            Check.TOP -> rest.getOrNull(drawn)?.let { c -> c.manaValue >= need.power && need.kind.split('|').any { k -> c.types.any { it.equals(k, true) } } } == true
            Check.FIRST_COMBAT -> combat <= 1
            Check.ATTACK_POWER -> attackingNow.sumOf { hitPower(it).first } >= need.n
            Check.OWN_POWER -> user != null && (if (lording) user.power + user.counters + user.gear.sumOf { g -> g.bonus } else gearPower(user).first) >= need.power
            Check.DAY -> dayNight == DAY
            Check.MONARCH -> if (need.none) monarch == NOBODY else monarch == US
            Check.INITIATIVE -> initiative
            Check.DUNGEON -> dungeonsDone > 0
            Check.TAPPED -> user != null && (user in spent || user.tapped == turn)
            Check.THEY_LOST -> life.indices.any { lifeThen[it] - life[it] >= need.n }
            Check.THEY_HIT -> hitNow.any { it }
            Check.TOTAL_POWER -> board.sumOf { if (it.creature) gearPower(it).first.coerceAtLeast(0) else 0 } >= need.n
            Check.FEWER_COUNTERS -> user != null && user.counters < need.n
            Check.UNEVEN -> life.filter { it > 0 }.toSet().size > 1
            Check.NIGHT -> dayNight == NIGHT
        }

        private fun isKind(e: Entry, kind: String) = when (kind) {
            "permanent" -> true
            "legendary" -> e.card?.legendary == true
            "nontoken" -> !e.token || e.isA("earthland")
            "decayed" -> e.decayed
            // Since 1.148.
            "defender" -> e.wall || e.card?.defender == true
            "flying" -> e.flying
            "nonflying" -> !e.flying
            "nonislandwalk" -> e.card?.islandwalk != true
            "enchanted" -> e.gear.any { it.aura }
            "commander" -> e.card.leads() && !e.token
            "creature" -> e.creature
            // Since 1.141.
            "nonland" -> !e.isA("land") && !(e.token && e.isA("earthland"))
            "noncreature" -> !e.creature
            CHOSEN -> e.isA(f.mainType)
            "colorless" -> e.card?.cost?.pips?.isEmpty() == true
            CHOSEN_COLOUR -> e.card?.cost?.pips?.any { f.mainColour in it } == true
            "tapped" -> e.tapped == turn || e in spent
            "deathtouch", "trample", "lifelink", "menace" -> e.card?.keys?.contains(kind) == true
            "tough" -> e.toughness > e.power
            "modified" -> e.counters > 0 || e.gear.isNotEmpty()
            "historic" -> e.isA("artifact") || e.isA("saga") || e.card?.legendary == true
            "equipped" -> e.gear.any { it.equipment }
            in COLOUR_WORDS -> e.card?.isKind(kind) == true
            else -> if (kind.startsWith("non")) !e.isA(kind.removePrefix("non").removePrefix("-")) else e.isA(kind)
        }

        // Since 1.141: triggers on creatures dying, being sacrificed, attacking and hitting; triggers that happen twice.
        /** Power given to one creature for the turn. */
        val pumped = HashMap<Entry, Int>()
        /** What set off the trigger being carried out, or was sacrificed for it, and its "that many". */
        private var subject: Entry? = null
        private var subjectAmount = 0
        private var reacting = 0

        fun pump(e: Entry, n: Int) { pumped[e] = minOf((pumped[e] ?: 0) + n, 100_000) }

        /** Whether [e] is one of the permanents a card of [owner] is about. */
        fun fits(w: Who, e: Entry, owner: Entry?): Boolean {
            if (e === owner && (w.self || w.other)) return w.self
            if (w.attached) return owner?.on === e
            if (w.kinds.none { all -> all.all { isKind(e, it) } }) return false
            if (w.minValue > 0 || w.maxValue >= 0) (e.card?.manaValue ?: 0).let { if (it < w.minValue || w.maxValue in 0 until it) return false }
            // Counting for a power, the power without what counts (since 1.153).
            fun power() = if (counting > 0) e.power + e.counters else gearPower(e).first
            return (w.minPower == 0 || power() >= w.minPower) && (w.maxPower < 0 || power() <= w.maxPower) && (!w.countered || e.counters > 0)
        }

        /** How many times a trigger of [by] goes when [e] sets it off: once more for each card that says so. */
        fun times(on: On, e: Entry?, by: Entry, instant: Boolean = false): Int {
            if (!f.twice) return 1
            var n = 1
            for (b in board) for (t in b.card?.twice.orEmpty()) {
                val more = when {
                    t.on == On.OWN -> if (t.attached) b.gear.any { it.equipment } && (by === b || by.on === b) else t.who != null && fits(t.who, by, b)
                    t.on != on -> false
                    on == On.CAST -> instant
                    else -> e != null && t.who != null && fits(t.who, e, b)
                }
                if (more && (t.need == null || met(t.need, b))) n++
            }
            return minOf(n, 8)
        }

        /** The same for a trigger nothing in particular doubles: only its owner counts. */
        fun ownTimes(by: Entry) = times(On.OWN, null, by)

        /** The Equipment or Aura [g] on [b] as the permanent it is. */
        fun gearEntry(b: Entry, g: WinCard): Entry = board.firstOrNull { it.on === b && it.card === g } ?: b

        /** Carries out what a trigger of [by] does, [e] having set it off, [n] its "that many". */
        fun act(a: Ability, by: Entry, e: Entry?, n: Int = 0, attackers: List<Entry> = emptyList(), own: Boolean = false) {
            val before = subject
            val beforeAmount = subjectAmount
            subject = e
            subjectAmount = n
            remember(a, by, e)
            // An attacker's own pump is added in the attack.
            if (!own && a.selfPump > 0 && (a.need == null || met(a.need!!, by))) pump(by, a.selfPump)
            use(a, by, attackers)
            subject = before
            subjectAmount = beforeAmount
        }

        /** Everything on the battlefield (and [e] itself) that has a trigger on what happened to [e]. */
        fun react(on: On, e: Entry, n: Int = 0, attackers: List<Entry> = emptyList()) {
            if (on !in f.reactions || reacting > 4) return
            reacting++
            for (b in if (e in board) board.toList() else board + e) for (t in b.card?.reactions.orEmpty()) {
                if (t.on != on || t.once || !fits(t.who, e, b) || t.does.oncePerTurn && !firedThisTurn.add(b to t)) continue
                repeat(times(on, e, b)) { act(t.does, b, e, n, attackers) }
            }
            reacting--
        }

        /** "Whenever one or more creatures you control attack / deal combat damage": once for all of them. */
        fun reactOnce(on: On, all: List<Pair<Entry, Int>>, attackers: List<Entry>) {
            if (on !in f.reactions) return
            for (b in board.toList()) for (t in b.card?.reactions.orEmpty()) {
                if (t.on != on || !t.once) continue
                val fit = all.filter { fits(t.who, it.first, b) }
                if (fit.isEmpty() || t.does.oncePerTurn && !firedThisTurn.add(b to t)) continue
                repeat(times(on, fit.first().first, b)) { act(t.does, b, fit.first().first, fit.sumOf { it.second }, attackers) }
            }
        }

        // Since 1.142: counting, choices, searches, copies and free spells.
        private var counting = 0

        /** How many of what a [Count] counts there are now, for [user] ("it", "other"). */
        fun tally(c: Count, user: Entry?): Int {
            // A power that counts powers would go round.
            if (counting > 0 && (c.tally == Tally.GREATEST || c.tally == Tally.TOTAL_POWER || c.tally == Tally.ATTACK_POWER || c.tally == Tally.OWN_POWER) || counting > 3) return 0
            counting++
            val n = when (c.tally) {
                Tally.PERMANENTS -> board.count { fits(c.who!!, it, user) }
                Tally.FIXED -> 1
                Tally.HAND -> hand.size
                Tally.GRAVEYARD -> graveyard.count { castKind(it, c.kind) }
                Tally.GRAVEYARD_TYPES -> graveyard.flatMap { it.types }.toSet().size
                Tally.GEAR -> user?.gear?.count { c.kind.isEmpty() || (if (c.kind == "aura") it.aura else it.equipment) } ?: 0
                Tally.COUNTERS -> user?.counters ?: 0
                Tally.MARKS -> user?.marks ?: 0
                Tally.OWN_POWER -> user?.let { gearPower(it).first } ?: 0
                Tally.COLOURS -> minOf(own.size, (user?.card ?: resolving)?.manaValue ?: own.size)
                Tally.OPPONENTS -> life.count { it > 0 }
                Tally.ATTACKED -> minOf(attackedWith, life.count { it > 0 })
                // Before combat: those that can attack, since what counts them is used in combat.
                Tally.ATTACKERS -> (if (attackedWith > 0) attackedWith else board.count { it.creature && it.tapped != turn && canHit(it) }) - (if (c.other) 1 else 0)
                Tally.SPELLS -> spells - (if (c.other) 1 else 0)
                Tally.DRAWN -> drawnThisTurn
                Tally.DIED -> diedNow
                Tally.GREATEST -> greatestPower()
                Tally.TOUGHEST -> board.maxOfOrNull { if (it.creature) it.toughness + it.counters else 0 } ?: 0
                Tally.TOTAL_POWER -> board.sumOf { if (it.creature) gearPower(it).first.coerceAtLeast(0) else 0 }
                Tally.ATTACK_POWER -> board.sumOf { if (it.creature && (it in spent || it.tapped != turn && canHit(it))) gearPower(it).first.coerceAtLeast(0) else 0 }
                Tally.THAT -> subjectAmount
                Tally.EXPERIENCE -> experience
                Tally.TOTAL_TOUGHNESS -> board.sumOf { if (it.creature) (it.toughness + it.counters).coerceAtLeast(0) else 0 }
                Tally.GREATEST_VALUE -> board.filter { fits(c.who!!, it, user) }.maxOfOrNull { it.card?.manaValue ?: 0 } ?: 0
                Tally.TOTAL_VALUE -> board.filter { fits(c.who!!, it, user) }.sumOf { it.card?.manaValue ?: 0 }
                Tally.DEVOTION -> (COLOUR_WORDS[c.kind]?.let { setOf(it) } ?: own).maxOfOrNull { k -> board.sumOf { b -> b.card?.cost?.pips?.count { k in it } ?: 0 } } ?: 0
                Tally.COMMANDER_VALUE -> leaders.maxOfOrNull { it.manaValue } ?: 0
                Tally.LAND_NAMES -> landNames()
                Tally.DOMAIN -> board.filter { it.isA("land") }.flatMap { e -> e.card?.mana?.types ?: ManaOddsCalc.basicTypes(e.source?.colours.orEmpty()) }.toSet().size
                Tally.MUTATED -> user?.mutations ?: 0
                Tally.LIFE -> myLife
                Tally.LIFE_LOST -> lostNow
                Tally.LIFE_GAINED -> gainedNow
                Tally.THEIR_LOSS -> life.indices.sumOf { (lifeThen[it] - life[it]).coerceAtLeast(0) }
                Tally.LOSERS -> life.indices.count { lifeThen[it] > life[it] }
                Tally.HIT -> hitNow.count { it }
                Tally.SHARED -> if (user == null) 0 else board.count { it !== user && it.creature && it.subtypes.any { k -> k in user.subtypes } }
            }.coerceAtLeast(0)
            counting--
            return (n * c.times + c.plus).coerceIn(0, 1000)
        }

        /** The modes chosen: this turn's are in [firedThisTurn], those chosen once and for all here. */
        private val chosen = HashSet<Any>()

        private fun modesOpen(a: Ability, user: Entry?): List<Ability> = a.choices.filter { m ->
            (user == null || abilityReady(m, user)) && when (a.chooseNew) { 1 -> (user to m) !in firedThisTurn; 2 -> (user to m) !in chosen; else -> true }
        }.sortedByDescending { value(it, user, subject) }.take(a.choose)

        /** The library card [ok] that's best now: the most useful that can be cast next turn, else the cheapest useful one. */
        fun bestInLibrary(field: Boolean, ok: (WinCard) -> Boolean): Int? {
            val all = (drawn until rest.size).filter { i -> rest[i].let { c -> !c.land && ok(c) && (useful(c, spellTriggers, creatureTriggers, fodder) || field && c.permanent) } }
            if (field) return all.maxByOrNull { worth(rest[it]) + rest[it].manaValue }
            val soon = sources.count { !it.creature } + 2
            return all.filter { rest[it].manaValue <= soon }.maxByOrNull { fetchWorth(rest[it]) } ?: all.minByOrNull { rest[it].manaValue }
        }

        /** What a card is worth to look for: its size, what it does on entering and every turn, what it does as gear. */
        private fun fetchWorth(c: WinCard): Int = 2 * c.manaValue + worth(c) + 4 * (c.drawTurn + c.drainTurn) + 2 * c.tokensTurn + 2 * c.anthem * minOf(5, board.count { it.creature }) +
            (if ((c.equipment || c.aura) && board.any { it.creature }) 2 * c.bonus + 2 * (c.base ?: 0) + (if (c.grantsDouble) 10 else 0) + (if (c.gearGrow != null || c.forEach != null) 6 else 0) else 0) +
            (if (sources.size < 5 && c.mana.kind in RAMP_KINDS) 4 * c.mana.amount else 0)

        fun searched(s: Search, c: WinCard) = (s.maxValue < 0 || c.manaValue <= s.maxValue) && (s.kinds.isEmpty() || s.kinds.any { castKind(c, it) }) && (s.to != To.FIELD || c.permanent)

        /** A search of the library: what a combo misses first, else the best card. */
        fun search(s: Search) = repeat(s.n) {
            val i = comboPiece { searched(s, it) } ?: bestInLibrary(s.to == To.FIELD) { searched(s, it) } ?: return@repeat
            val card = rest.removeAt(i)
            when (s.to) {
                To.HAND -> hand += card
                To.TOP -> rest.add(drawn, card)
                To.FIELD -> enter(card, cheated = true)
            }
        }

        /** A token copy of a permanent, for good or until the end of the turn. */
        fun copyOf(e: Entry, haste: Boolean, end: Boolean) {
            if (board.size >= MAX_BOARD) return
            val c = if (e.card != null) enter(e.card!!, cheated = true, token = true, haste = haste)
            else if (e.creature) token(e.power, TokenKind(e.power, e.types, e.subtypes, e.flying, e.per, haste = haste, toughness = e.toughness))
            else return make(e.art ?: "other", 1)
            if (end) c.sacrificeAtEnd = true
        }

        private fun copyWorth(e: Entry) = if (e.card == null) e.power else (if (e.isA("land")) 1 else worth(e.card!!) + e.card!!.manaValue) - (if (e.card!!.legendary) 6 else 0)

        fun copyTarget(who: Who, user: Entry?): Entry? = board.filter { fits(who, it, user) }.maxByOrNull(::copyWorth)?.takeIf { copyWorth(it) > 0 }

        /** [ready], where a spell that itself casts one for free doesn't ask again (it went round without end; since 1.154). */
        private var picking = false
        private fun worthFree(c: WinCard): Boolean {
            if (picking) return false
            picking = true
            return try { ready(c) } finally { picking = false }
        }

        /** The spell in hand a "cast it without paying" is best used for. */
        fun freePick(most: Int, kind: String?): WinCard? = hand.filter { it.manaValue in 1..most && castKind(it, kind) && useful(it, spellTriggers, creatureTriggers, fodder) && worthFree(it) && !holding(it) }.maxByOrNull { it.manaValue }

        fun castFree(most: Int, kind: String?) {
            if (cascading > 6) return
            val c = freePick(most, kind) ?: return
            cascading++
            cast(c).let { overrun += it }
            cascading--
        }

        /** Once each turn a free spell (As Foretold, one mana value more each turn). */
        fun freeEach() {
            if (f.freeEach) for (b in board.toList()) {
                val n = b.card?.freeEach?.takeIf { it > 0 } ?: continue
                val most = if (b.card!!.freeGrows) turn - b.turn else n
                if (freePick(most, null) != null && firedThisTurn.add(b to "free")) castFree(most, null)
            }
            // Since 1.153.
            if (f.freeEach) {
                for (b in board.toList()) b.card?.freeEachKind?.let { k -> if (freePick(99, k) != null && firedThisTurn.add(b to "free")) castFree(99, k) }
                for (c in hand.filter { it.sacInstead != null }) {
                    if (c !in hand || canSpend(pool, costOf(c)) || holding(c) || !useful(c, spellTriggers, creatureTriggers, fodder) || !ready(c)) continue
                    val gone = victims(c.sacInstead!!, 1, null) { spellWorth(c) } ?: continue
                    gone.forEach { sacrificed(it) }
                    cast(c).let { overrun += it }
                }
            }
        }

        /** The trigger of this turn worth most, for "copy target triggered ability". */
        private var bestTrigger: Triple<Ability, Entry, Entry?>? = null
        private var bestTriggerWorth = 0

        private fun remember(a: Ability, by: Entry, about: Entry?) {
            if (!f.copyTrigger || !a.any || a.copyTrigger) return
            val n = value(a, by, about)
            if (n > bestTriggerWorth) { bestTriggerWorth = n; bestTrigger = Triple(a, by, about) }
        }

        /** A token's worth: its power, and what it grows by (Urza's Construct counts itself too). */
        private fun tokenWorth(k: TokenKind?): Int = maxOf(1, (k?.power ?: 1) + (k?.per?.let { count(it) + 1 } ?: 0))

        /** What a spell brings when it resolves, to pick a mode or decide on a copy. */
        fun spellWorth(c: WinCard): Int = value(c.onEnter) + 2 * c.drawOnce + 3 * c.drainOnce + c.oneOnce + (if (c.token?.per != null) c.tokensOnceCount * tokenWorth(c.token) else c.tokensOnce) + c.madeOnce.values.sum() + ritualOf(c).sumOf { it.second } +
            c.overrun * board.count { it.creature && canHit(it) } + c.scaled.sumOf { s -> if (s.what == Effect.PUMP) 0 else 2 * count(s.per) } + (if (c.tutorUseful) 4 else 0) +
            (if (c.mana.kind == ManaOddsCalc.Kind.RAMP) 3 * c.mana.amount else 0)

        /** The spell as it's cast: its best mode now, or all of them when its condition holds. */
        private fun modeOf(c: WinCard): WinCard =
            if (c.modeCards.isEmpty() || c.modeNeed?.let { met(it, null) } == true) c else c.modeCards.maxBy { spellWorth(it) }

        /** How many copies of a spell come with it. */
        private fun copiesOf(c: WinCard, does: WinCard, copy: Boolean): Int {
            val first = !c.permanent && instantsCast++ == 0
            if (!f.spellCopies || copy) return 0
            var n = if (first && board.any { it.card?.copiesFirst == true }) 1 else 0
            val gain = if (c.permanent) worth(c) else spellWorth(does)
            for (b in board.toList()) for (s in b.card?.spellCopies.orEmpty()) {
                if (!castKind(c, s.kind) || s.once && !firedThisTurn.add(b to s)) continue
                if (s.pay != null) { if (gain < 2) continue; pool = ManaOddsCalc.pay(pool, s.pay) ?: continue }
                n += (if (s.storm) spells - 1 else 1) * ownTimes(b)
            }
            if (c.selfCopy && c.selfCopyNeed?.let { met(it, null) } != false) n += c.selfCopyCount?.let { tally(it, null) } ?: 1
            // "Copy target instant or sorcery spell" from the hand.
            if (!c.permanent && !c.copiesSpell && gain >= 4) hand.firstOrNull { it.copiesSpell }?.let { r ->
                pool = ManaOddsCalc.pay(pool, costOf(r)) ?: return@let
                cast(r)
                n++
            }
            return n.coerceIn(0, 40)
        }

        /** What an instant or sorcery does as it resolves; [x] and [kick] as it was cast, [paid] what was sacrificed for it. */
        private fun resolve(c: WinCard, x: Int, kick: Boolean, paid: Entry?) {
            val before = lostTotal
            each(c.drainOnce, 3, c)
            one(c.oneOnce, 3, c)
            if (c.xEach) each(x, 3, c)
            if (c.xOne > 0) xHits(c, x).let { (n, at) -> life.indices.filter { life[it] > 0 }.sortedBy { life[it] }.take(at).forEach { i -> hit(i, n, 3, c) } }
            if (c.teamInfect) infectNow = true
            draw(c.drawOnce)
            c.tutor?.takeIf { c.tutorUseful && c.onEnter.search == null }?.let { tutor(it, c.tutorToTop) }
            tokens(c.tokensOnceCount, c.tokensOnce, c.token)
            if (c.xTokens > 0) repeat(minOf(x, 30)) { token(c.xTokens, c.xToken) }
            if (c.xLast) xDo(c, x)
            makeAll(c.madeOnce)
            c.scaled.filter { !it.turn }.forEach { scaled(it) }
            if (c.overrunPerCreature) overrun += board.count { it.creature }
            kicked = kick
            val outer = resolving
            resolving = c
            val about = subject
            subject = paid
            use(c.onEnter)
            subject = about
            resolving = outer
            kicked = false
            if (c.onEnter.gainLost) gain(lostTotal - before)
        }

        /** Ninjutsu: an attacker that does less goes back to the hand and the Ninja comes in attacking. */
        fun ninjutsu(t: Int) {
            for (n in (hand + command).filter { it.ninjutsu != null }.sortedByDescending { worth(it) }) {
                val weak = board.filter { it.creature && !it.card.leads() && it.tapped != t && it.stun == 0 && canHit(it) && it.card?.ninjutsu == null && gearPower(it).first < n.power + (if (n.onHit.any || n.combatDraw != 0) 2 else 0) }
                    .minByOrNull { 2 * gearPower(it).first - (it.card?.let { c -> enterWorth(c) } ?: 0) + (if (it.source != null) 2 else 0) } ?: continue
                val less = board.sumOf { it.card?.ninjaLess ?: 0 }
                pool = spend(pool, if (less == 0) n.ninjutsu!! else ManaOddsCalc.Cost((n.ninjutsu!!.generic - less).coerceAtLeast(0), n.ninjutsu!!.pips)) ?: continue
                board.remove(weak)
                weak.source?.let { sources.remove(it) }
                board.filter { it.on === weak }.forEach(::loose)
                if (!weak.token) weak.self?.let { hand += it }
                if (!hand.remove(n)) command.remove(n)
                enter(n, cheated = true, haste = true)
            }
        }

        /** "If an opponent would lose life, they lose twice that much". */
        fun lossX() = if (!f.loss) 1 else board.fold(1) { n, b -> n * (b.card?.lossTimes ?: 1) }.coerceAtMost(16)

        /** How much an [Amount] is, for the permanent it's on and the creature it's about. */
        fun amountOf(a: Amount, user: Entry?, about: Entry?, n: Int): Int = when (a.of) {
            Of.OWN_POWER -> user?.let { gearPower(it).first } ?: 0
            Of.OWN_COUNTERS -> user?.counters ?: 0
            Of.POWER -> about?.let { gearPower(it).first } ?: 0
            Of.TOUGHNESS -> about?.let { it.toughness + it.counters } ?: 0
            Of.VALUE -> about?.card?.takeIf { about.self === it || !about.token }?.manaValue ?: 0
            Of.DAMAGE, Of.SPELL -> n
            Of.COUNT -> tally(a.count!!, user) * a.times
        }.coerceIn(0, 1000)

        private fun give(a: Amount, user: Entry?, by: WinCard?, attacking: Boolean = false) {
            val n = amountOf(a, user, subject, subjectAmount)
            if (n <= 0) return
            when (a.gives) {
                Gives.EACH -> each(n, 3, by)
                Gives.OTHERS -> {
                    // The one it hit is taken to be the lowest.
                    val hit = life.indices.filter { life[it] > 0 }.minByOrNull { life[it] }
                    for (i in life.indices) if (i != hit && life[i] > 0) { life[i] -= n; dealt[3] += n.toLong(); lost(n) }
                }
                Gives.ONE -> one(n, 3, by)
                Gives.DRAW -> draw(minOf(n, 20))
                Gives.TOKENS -> repeat(minOf(n, 30)) {
                    if (board.size < MAX_BOARD) {
                        token(a.token?.power ?: 1, a.token)
                        if (attacking) for (t in newTokens) { t.joins = turn; t.hasteNow = true }
                    }
                }
                Gives.SIZE -> token(n, a.token?.copy(power = n, toughness = n))
                Gives.TREASURES -> make("treasure", minOf(n, 30))
                Gives.COUNTERS -> user?.takeIf { it in board }?.let { addCounters(it, n) }
                Gives.COUNTERS_ALL -> board.filter { it.creature }.forEach { addCounters(it, n) }
                Gives.COUNTERS_BEST -> bestForCounters()?.let { addCounters(it, n) }
                // Since 1.142.
                Gives.PUMP -> user?.takeIf { it in board }?.let { pump(it, n) }
                Gives.PUMP_ALL -> overrun += n
                Gives.PUMP_BEST -> bestForCounters()?.let { pump(it, n) }
                Gives.LIFE -> gain(n)
                Gives.LANDS -> repeat(minOf(n, 15)) { rampLand(own, tapped = true) }
                Gives.MANA -> pool = pool + (a.mana to n)
                Gives.UPKEEPS -> moreUpkeeps += minOf(n, 12)
            }
        }

        /** Roughly what an [Amount] is worth (without a creature to look at: a small one). */
        fun amountWorth(a: Amount?, user: Entry?, about: Entry?): Int {
            a ?: return 0
            val n = if (about == null && a.of != Of.OWN_POWER && a.of != Of.OWN_COUNTERS && a.of != Of.COUNT || a.of == Of.DAMAGE || a.of == Of.SPELL) 2 else amountOf(a, user, about, 0)
            val open = life.filter { it > 0 }
            return when (a.gives) {
                // Knocking a player out is worth any creature.
                Gives.EACH -> 3 * n + (if (n > 0 && open.any { it <= n }) 20 else 0)
                Gives.OTHERS -> 2 * n
                Gives.ONE -> n + (if (n > 0 && open.any { it <= n }) 20 else 0)
                Gives.DRAW -> 2 * n
                Gives.TOKENS -> n * maxOf(1, a.token?.power ?: 1)
                Gives.COUNTERS_ALL -> n * board.count { it.creature }
                Gives.PUMP_ALL -> n * board.count { it.creature && canHit(it) }
                Gives.PUMP_BEST -> if (board.any { it.creature && it.turn < turn }) n else 0
                Gives.LIFE -> if (f.life) 1 else 0
                Gives.LANDS -> 3 * n
                Gives.MANA -> n
                Gives.UPKEEPS -> 2 * n
                else -> n
            }
        }

        /** What the battlefield's triggers give for [e] dying and being sacrificed, besides the drains [deathDrains] counts. */
        fun lossPays(e: Entry): Int = (if (e.creature && e.card?.onDeath?.any == true) value(e.card!!.onDeath, e, e) * times(On.DIE, e, e) else 0) +
            if (On.DIE !in f.reactions && On.SACRIFICE !in f.reactions) 0 else board.sumOf { b ->
            b.card?.reactions.orEmpty().sumOf { t ->
                if ((t.on == On.SACRIFICE || t.on == On.DIE) && b !== e && fits(t.who, e, b) && !(t.does.oncePerTurn && (b to t) in firedThisTurn))
                    value(t.does, b, e) * times(t.on, e, b) else 0
            }
        }

        /**
         * What to sacrifice for something worth [gain] (for a creature: more with a bigger one): the [n] permanents that lose
         * least against it, or null when there aren't enough or it isn't worth it (unless it [must]).
         */
        fun victims(who: Who, n: Int, user: Entry?, must: Boolean = false, a: Ability? = null, gain: (Entry) -> Int): List<Entry>? {
            val all = board.filter { it !== user && !it.card.leads() && it.on == null && fits(who, it, user) }.ifEmpty {
                // "Sacrifice a creature": itself, when there's nothing else and it has to.
                if (must && !who.other && user != null && user.creature && user in board && !user.card.leads() && fits(who, user, null)) listOf(user) else emptyList()
            }
            if (all.size < n) return null
            val pick = all.map { it to gain(it) - (if (a != null) lossFor(a, it) else sacrificeLoss(it) - lossPays(it)) }.sortedByDescending { it.second }.take(n)
            return if (must || pick.sumOf { it.second } > 0) pick.map { it.first } else null
        }

        fun sacrificed(e: Entry) = died(e, sacrificed = true)

        /** What casting [c] brings, against what it sacrifices for it. */
        private fun castWorth(c: WinCard, about: Entry): Int = value(c.onEnter, null, about) + 2 * c.drawOnce + 3 * c.drainOnce + c.oneOnce + c.tokensOnce + 2 * c.overrun +
            ritualOf(c).sumOf { it.second } + (if (c.mana.kind == ManaOddsCalc.Kind.RAMP) 4 * c.mana.amount else 0) + (if (c.tutorUseful || c.combo) 8 else 0) +
            (if (c.creature) c.power else 0) + (if (spellTriggers) 2 else 0)

        /** What [c]'s additional cost would sacrifice now (null: it can't be paid or isn't worth it). */
        fun castVictims(c: WinCard): List<Entry>? = victims(c.castSac!!, c.castSacCount, null, a = c.onEnter) { castWorth(c, it) / c.castSacCount }

        /** Whether [c]'s sacrifice can be paid; "or discard a card" can with another card in hand. */
        fun sacrificeReady(c: WinCard) = (c.castSac == null || c.castSacOr && hand.size > 1 || castVictims(c) != null) &&
            // Since 1.152: the cards it costs.
            (c.castDiscard == 0 || hand.count { it !== c } >= c.castDiscard) && (!c.imprintMana || imprintPick(c) != null) && (!c.landForMana || hand.any { it.land })

        /** A spell a cast trigger on the battlefield wants, though it does nothing here itself. */
        fun wantedByTriggers(c: WinCard): Boolean = f.castWants && !c.land && !c.pumpSpell && !c.xBurn && !c.xLast && c.ritual.isEmpty() && c.xCreature == null && !c.combo &&
            c.castSac == null && board.any { b -> b.card?.onCast.orEmpty().any { (kind, a) -> castKind(c, kind) && (!a.oncePerTurn || (b to a) !in firedThisTurn) } }

        /** Cyberdrive Awakener's 4/4 artifacts this turn. */
        var animateNow = 0
        /** Creature lands made creatures this turn (Mutavault; since 1.124). */
        val manlands = ArrayList<Entry>()

        fun newTurn() {
            drawnThisTurn = 0
            oppDrawn.fill(0)
            firedThisTurn.clear()
            tokensThisTurn = false
        }

        /** Draws [n] cards: twice as many with Teferi's Ageless Insight (but the first of the draw step). */
        fun draw(n: Int) = repeat(n) {
            val first = firstOfDrawStep
            firstOfDrawStep = false
            repeat(if (!first && f.drawDouble && board.any { it.card?.drawDouble == true }) 2 else 1) { drawOne() }
        }

        fun drawOne() {
            if (drawn >= rest.size) return
            hand += rest[drawn++]
            drawnThisTurn++
            if (f.drawTriggers) for (b in board.toList()) b.card?.let { c ->
                if (c.drawCounter) addCounters(b, 1)
                if (drawnThisTurn == 2 && c.onSecondDraw.any && !(c.oppSecondDrawTheirTurn && opponentTurn >= 0)) use(c.onSecondDraw, b)
            }
            // Since 1.152: "whenever you draw a card".
            if (f.onDraw && depth <= 3) {
                depth++
                for (b in board.toList()) b.card?.let { c -> if (c.onDraw.any && !(c.drawNotFirst && drawnThisTurn == 1)) repeat(ownTimes(b)) { use(c.onDraw, b) } }
                depth--
            }
        }

        /** An opponent draws: Scrawling Crawler, Tataru Taru, and "an opponent draws their second card" (Council, Faerie Mastermind). */
        fun oppDraw(i: Int, n: Int) = repeat(n) {
            if (life[i] <= 0) return@repeat
            oppDrawn[i]++
            for (b in board.toList()) b.card?.let { c ->
                if (c.oppDrawDrain > 0) { life[i] -= c.oppDrawDrain; dealt[3] += c.oppDrawDrain.toLong() }
                if (c.oppDrawTreasure && opponentTurn != i && firedThisTurn.add(b to "treasure")) make("treasure", 1)
                if (oppDrawn[i] == 2 && c.onOppSecondDraw.any && (!c.oppSecondDrawTheirTurn || opponentTurn == i)) use(c.onOppSecondDraw, b)
            }
        }

        /**
         * The opponents' turns, for what they set off: their upkeep and draw step with Howling Mine and the like (each
         * player draws), Walking Archive, "at the beginning of each upkeep", Tenuous Truce. They do nothing else.
         */
        fun opponentTurns() {
            if (!f.opponentTurns) return
            lastSpells = spells
            for (i in life.indices) {
                if (life[i] <= 0) continue
                opponentTurn = i
                newTurn()
                board.filter { it.card?.eachUpkeepDraws == true }.sumOf { it.counters }.takeIf { it > 0 }?.let { oppDraw(i, it) }
                board.toList().forEach { b -> b.card?.let { if (it.eachUpkeep.any) use(it.eachUpkeep, b) } }
                lastSpells = 1
                oppDraw(i, 1 + board.sumOf { it.card?.eachDrawStep ?: 0 })
                if (life[i] > 0 && i == life.indices.firstOrNull { life[it] > 0 } && board.any { it.card?.truce == true }) { draw(1); oppDraw(i, 1) }
            }
            opponentTurn = -1
        }

        /** +1/+1 counters on a creature of ours: High Score, Michelangelo, Corpsejack Menace; Casey Jones, Mikey & Leo. */
        fun addCounters(e: Entry, n: Int) {
            if (n <= 0) return
            if (f.counterBurn) countersPut(n)
            if (!f.counterMods) { e.counters = minOf(e.counters + n, 100_000); countersReact(e, n); return }
            var k = n + board.sumOf { it.card?.counterPlus ?: 0 }
            repeat(board.count { it.card?.counterTimes == true }) { k *= 2 }
            e.counters = minOf(e.counters + k, 100_000)
            for (b in board.toList()) b.card?.let { c ->
                if (c.counterDamage) one(k, 3, c)
                if (c.counterDraw && firedThisTurn.add(b to "counter")) draw(1)
            }
            countersReact(e, k)
        }

        /** "Whenever one or more +1/+1 counters are put on a creature you control" (since 1.152). */
        private fun countersReact(e: Entry, n: Int) {
            if (On.COUNTERS !in f.reactions || depth > 2) return
            depth++
            for (b in board.toList()) for (t in b.card?.reactions.orEmpty()) {
                if (t.on != On.COUNTERS || !fits(t.who, e, b) || t.does.oncePerTurn && !firedThisTurn.add(b to t)) continue
                repeat(ownTimes(b)) { act(t.does, b, e, n); if (t.does.thatDraws && n > 1) draw(minOf(n - 1, (rest.size - drawn - 10).coerceIn(0, 15))) }
            }
            depth--
        }

        /** The creature that gets a counter or a pump: the commander, else the biggest that can attack. */
        fun bestForCounters(): Entry? = board.filter { it.creature && canHit(it) && it.card.leads() }.maxByOrNull { it.power }
            ?: board.filter { it.creature && canHit(it) }.maxByOrNull { it.power + it.counters }
            ?: board.filter { it.creature }.maxByOrNull { it.power + it.counters }

        /** Artifact tokens of a kind: Xorn, Erdwal Illuminator, Academy Manufactor; "whenever a token enters" (Leonardo). */
        fun make(kind: String, n: Int) {
            if (n <= 0) return
            var count = n
            if (kind == "treasure" && board.any { it.card?.treasureExtra == true }) count++
            if (kind == "clue" && board.any { it.card?.investigateExtra == true } && firedThisTurn.add("investigate")) count++
            val kinds = if (kind in setOf("clue", "food", "treasure") && board.any { it.card?.manufactor == true }) listOf("clue", "food", "treasure") else listOf(kind)
            val times = tokenTimes(creature = false)
            count *= times
            for (k in kinds) repeat(minOf(count, MAX_BOARD)) {
                val e = Entry(null, turn, 0, false, false, false, ARTIFACT_TOKEN).apply { art = k; treasure = k == "treasure" }
                board += e
                repeat(enterTimes(true, e)) { arrived(e) }
            }
            tokenMade(count * kinds.size, artifact = true)
            plusTokens(count * kinds.size, creature = false)
        }

        /**
         * A creature token of ours entered: Nesting Dovehawk's counter (since 1.61). A Dovehawk token sees itself enter
         * too (since 1.128).
         */
        fun creatureTokenEntered(e: Entry) {
            if (!f.tokenCounters) return
            for (b in board.toList()) if (b.card?.tokenEnterCounter == true) addCounters(b, 1)
        }

        fun makeAll(kinds: Map<String, Int>) = kinds.forEach { (k, n) -> make(k, n) }

        /** [amount] life lost by each opponent; [by]: the card, whose damage (not life loss) can be doubled (since 1.140). */
        fun each(amount: Int, source: Int, by: WinCard? = null) {
            if (amount <= 0) return
            val n = (if (by?.burn == true) damaged(amount, by, creature = by.creature, combat = false) else amount) * lossX()
            var all = 0
            for (i in life.indices) if (life[i] > 0) { life[i] -= n; dealt[source] += n.toLong(); all += n }
            if (all > 0) lost(all)
        }

        /** The loss or damage for one player. */
        private fun hit(i: Int, amount: Int, source: Int, by: WinCard) {
            if (amount <= 0) return
            val n = (if (by.burn) damaged(amount, by, creature = by.creature, combat = false) else amount) * lossX()
            life[i] -= n
            dealt[source] += n.toLong()
            lost(n)
        }

        fun one(amount: Int, source: Int, by: WinCard? = null) {
            if (amount <= 0) return
            val n = (if (by?.burn == true) damaged(amount, by, creature = by.creature, combat = false) else amount) * lossX()
            val i = life.indices.filter { life[it] > 0 }.minByOrNull { life[it] } ?: return
            life[i] -= n
            dealt[source] += n.toLong()
            lost(n)
        }

        fun entered(self: Entry?, land: Boolean) {
            if (!f.enterTriggers) return
            for (b in board.toList()) b.card?.enterTriggers?.forEach { t ->
                if (t.land == land && !(t.another && b === self) && !(t.nontoken && self?.token == true)) {
                    val n = if (t.amount == POWER) self?.let { (it.power + it.counters).coerceAtLeast(0) } ?: 0 else t.amount
                    repeat(ownTimes(b)) { if (t.each) each(n, 2, b.card) else one(n, 2, b.card) }
                }
            }
        }

        /** A creature token, and the ones a doubler or Chatterfang adds (since 1.140), all of them in [newTokens]. */
        fun token(power: Int, kind: TokenKind? = null): Entry {
            // Since 1.153: earthbend turns a land we have into a creature, so nothing is made and nothing enters.
            if (kind != null && EARTHLAND in kind.subtypes) return Entry(null, turn, power, true, false, false, kind.types, kind.subtypes).also { it.hasteNow = true; it.toughness = maxOf(1, power); board += it; newTokens = listOf(it) }
            if (f.tokenInto) board.firstNotNullOfOrNull { it.card?.tokenInto }?.let { k -> if (kind !== k) return token(k.power, k) }
            if (!f.tokenMods) return oneToken(power, kind).also { newTokens = listOf(it) }
            val times = tokenTimes(creature = true)
            val all = arrayListOf(oneToken(power, kind))
            repeat(times - 1) { if (board.size < MAX_BOARD) all += oneToken(power, kind) }
            plusTokens(times, creature = true)
            newTokens = all
            return all.first()
        }

        private fun oneToken(power: Int, kind: TokenKind? = null): Entry =
            Entry(null, turn, power, true, false, kind?.double == true, kind?.types ?: CREATURE_TOKEN, kind?.subtypes.orEmpty()).also {
                it.flying = kind?.flying == true
                it.per = kind?.per
                it.hasteNow = kind?.haste == true
                it.toughness = kind?.toughness?.takeIf { t -> t >= 0 } ?: maxOf(1, power)
                it.toxic = kind?.toxic ?: 0
                it.lifelink = kind?.lifelink == true
                it.vigilant = kind?.vigilance == true
                it.wall = kind?.defender == true
                board += it
                tokenMade(1, artifact = "Artifact" in it.types)
                val e = it
                repeat(enterTimes(true, it)) {
                    creatureTokenEntered(e)
                    entered(e, false)
                    creatureEntered(e)
                    arrived(e)
                }
            }

        /**
         * [n] tokens with [total] power between them (Whirler Rogue's two Thopters); before 1.61 one token with all the
         * power, so Mirkwood Bats and lords counted it once.
         */
        fun tokens(n: Int, total: Int, kind: TokenKind?) {
            if (total <= 0 && n <= 0) return
            val count = n.coerceIn(1, 30)
            // A 0/0 that grows (Urza's Construct) was counted as power 1 to be made; it's 0 plus what it grows by.
            repeat(count) { i -> token(if (kind?.per != null) 0 else total / count + if (i < total % count) 1 else 0, kind) }
        }

        /** Tokens just made: Mirkwood Bats and Kambal; Donatello's Mutagen and Peregrin Took's Food (since 1.55). */
        fun tokenMade(n: Int, artifact: Boolean = false) {
            if (n <= 0) return
            tokensThisTurn = true
            if (!f.tokenTriggers) return
            for (b in board) b.card?.let { c ->
                each(c.tokenDrain * n, 3)
                each(c.tokenBatchDrain, 3)
            }
            if (!extraGuard) {
                extraGuard = true
                if (board.any { it.card?.extraMutagen == true }) make("mutagen", 1)
                if (board.any { it.card?.extraFood == true }) make("food", 1)
                if (artifact && board.any { it.card?.extraMap == true }) make("map", 1)
                if (artifact) board.mapNotNull { it.card?.tokenExtra }.forEach { k -> if (board.size < MAX_BOARD) token(k.power, k) }
                extraGuard = false
            }
        }

        /** "Whenever another nontoken creature you control enters" (Lonis, Rocksteady). */
        fun creatureEntered(e: Entry) {
            if (f.enterDoes) for (b in board.toList()) b.card?.enterDoes?.forEach { t ->
                if (!(t.another && b === e) && !(t.nontoken && e.token) && (t.power == 0 || gearPower(e).first >= t.power)) repeat(ownTimes(b)) { use(t.does, b) }
            }
            if (!f.creatureEnter) return
            for (b in board.toList()) b.card?.let { c ->
                if (c.onCreatureEnter.any && !(c.creatureEnterAnother && b === e) && !(c.creatureEnterNontoken && e.token)) repeat(ownTimes(b)) { use(c.onCreatureEnter, b) }
            }
        }

        /** How many permanents of a kind are on the battlefield ("shrine", "gate", "creature"…). Since 1.54. */
        fun count(kind: String): Int = if ('|' in kind) kind.split('|').let { all -> board.count { e -> all.any { e.isA(it) } } } else board.count { it.isA(kind) }

        /** The Gates on the battlefield with different names, for Maze's End. */
        fun gateNames() = board.filter { it.isA("gate") }.mapNotNull { it.card?.name }.toSet()

        /** How deep "enters" triggers have set off more of them (a guard against loops). */
        var depth = 0

        /** "Whenever another Shrine you control enters" and the like (since 1.54). */
        fun arrived(e: Entry) {
            // Since 1.152: "each other creature you control enters with an additional +1/+1 counter on it".
            if (f.enterCounters && e.creature) for (b in board.toList()) b.card?.enterCounters?.let { (who, n, per) ->
                if (fits(who, e, b)) addCounters(e, n * (per?.let { (tally(it, b) - 1).coerceAtLeast(0) } ?: 1))
            }
            if (f.hideaway) e.card?.takeIf { it.hideaway > 0 }?.let { hide(e, it.hideaway) }
            if (f.gains && depth <= 3) { depth++; gainOn(GainOn.ENTER, e); depth-- }
            // Since 1.142 (a trigger that happens twice is already counted by the caller).
            if (On.ENTER in f.reactions && depth <= 3) {
                depth++
                for (b in board.toList()) for (t in b.card?.reactions.orEmpty()) {
                    if (t.on != On.ENTER || !fits(t.who, e, b) || t.does.oncePerTurn && !firedThisTurn.add(b to t)) continue
                    repeat(ownTimes(b)) { act(t.does, b, e) }
                }
                depth--
            }
            if (depth > 3 || !f.kindTriggers) return
            depth++
            for (b in board.toList()) b.card?.kindTriggers?.forEach { t ->
                if (!e.isA(t.kind) || (!t.self && b === e) || (t.nontoken && e.token)) return@forEach
                if (t.oncePerTurn && !firedThisTurn.add(b to t)) return@forEach
                repeat(ownTimes(b)) {
                makeAll(t.made)
                if (t.selfCounters > 0) addCounters(b, t.selfCounters)
                each(t.drainEach, 3)
                one(t.drainOne, 3)
                t.perEach?.let { each(count(it), 3) }
                t.perOne?.let { one(count(it), 3) }
                repeat(t.tokens) { token(t.token?.power ?: 1, t.token) }
                treasures(t.treasures)
                draw(t.draw)
                if (t.counters > 0) board.filter { it.creature }.forEach { addCounters(it, t.counters) }
                if (t.land) sources += Source(own, 1, turn + 1)
                }
            }
            depth--
        }

        /** An effect counting permanents (since 1.54). */
        fun scaled(s: Scaled) {
            // "Choose a creature type. Draw a card for each permanent you control of that type": the most common type.
            val n = (if (s.per == "permanent") board.filter { it.creature }.flatMap { it.subtypes }.groupingBy { it }.eachCount().values.maxOrNull() ?: 0
            else count(s.per)) * s.factor
            if (n <= 0) return
            when (s.what) {
                Effect.DRAIN -> if (s.each) each(n, 3) else one(n, 3)
                Effect.TOKENS -> repeat(minOf(n, 30)) { token(s.token?.power ?: 1, s.token) }
                Effect.DRAW -> draw(n)
                Effect.COUNTERS -> board.filter { it.creature }.forEach { addCounters(it, n) }
                Effect.PUMP -> overrun += n
            }
        }

        /**
         * Whether a land coming in now is untapped: its own text (since 1.71 with its condition, from [hand] without it:
         * slow, check and battle lands, Game Trail), or Amulet of Vigor, Spelunking, Gond Gate… Since 1.101 the
         * battlefield's lands and the hand are only worked out when the answer needs them, and [out] can be one already
         * worked out for this land drop.
         */
        fun untapped(
            land: WinCard?, out: () -> ManaOddsCalc.LandsOut, hand: () -> List<WinCard>,
        ) = land == null ||
            ManaOddsCalc.entersUntapped(land.mana, out, hand = { hand().map { it.mana } }) ||
            board.any { b -> b.card?.untapsLands?.let { it == 1 || it == 2 && land.subtypes.contains("Gate") } == true }

        /**
         * The lands on the battlefield as an "enters tapped unless …" land sees them (a ramp spell's are basics). Since 1.71;
         * since 1.77 with a legendary creature or planeswalker out and the opponents' life.
         */
        fun landsOut(): ManaOddsCalc.LandsOut {
            val lands = board.filter { it.isA("land") }
            val types = lands.flatMap { e -> e.card?.mana?.types ?: ManaOddsCalc.basicTypes(e.source?.colours.orEmpty()) }
            return ManaOddsCalc.LandsOut(
                lands.size,
                lands.count { it.card?.mana?.basic ?: true },
                types.toSet(),
                types.groupingBy { it }.eachCount(),
                legendary = board.any { it.creature && it.card?.legendary == true },
                planeswalker = board.any { it.card?.planeswalker == true },
                lowestLife = minOf(LIFE, life.min()),
            )
        }

        /**
         * Whether this turn has a use for any extra mana (since 1.77): an X spell in hand, or something on the battlefield
         * with an ability that costs mana (pumps, Kessig Wolf Run, Bonders' Enclave, equip with a creature out).
         */
        fun manaSink(): Boolean = hand.any { it.xBurn || it.xLast } || board.any { e ->
            val c = e.card ?: return@any false
            c.pumps.isNotEmpty() || (c.activated + c.taps + c.landTaps).any { it.cost.manaValue > 0 } ||
                c.equip != null && board.any { it.creature }
        }

        /** A Gate with a new name from the library onto the battlefield (Maze's End, Circuitous Route). */
        fun putGate() {
            val names = gateNames()
            val i = (drawn until rest.size).firstOrNull { rest[it].land && "Gate" in rest[it].subtypes && rest[it].name !in names } ?: return
            val gate = rest.removeAt(i)
            val source = Source(gate.mana.colours, 1, if (untapped(gate, { landsOut() }, { hand })) turn else turn + 1)
            sources += source
            val e = Entry(gate, turn, 0, false, false, false).also { it.source = source }
            board += e
            landEntered(e)
        }

        /** A land entered: landfall (damage, Food and Treasure, tokens, counters) and "whenever a Gate enters". Since 1.55 for every land. */
        fun landEntered(e: Entry?) {
            entered(null, true)
            e?.let { arrived(it) }
            // Since 1.152: what the land itself does, and cards that come back for it.
            e?.card?.takeIf { it.land && it.landEnter.any }?.let { use(it.landEnter, e) }
            if (f.rise) rise(On152.LAND)
            if (f.life) gain(e?.card?.takeIf { it.land }?.onEnter?.gainLife ?: 0)
            // Since 1.141 more than once with Ancient Greenwarden and the like.
            val more = if (f.twice) enterTimes(false, e) - 1 else 0
            for (b in board.toList()) b.card?.let { c -> repeat(more + ownTimes(b)) {
                makeAll(c.madeLandfall)
                if (c.landfallCopyAt > 0 && count("land") >= c.landfallCopyAt) { if (board.size < MAX_BOARD) enter(c, cheated = true, token = true) }
                else repeat(c.landfallTokens) { token(c.landfallToken?.power ?: 1, c.landfallToken) }
                if (c.landfallDouble) addCounters(b, b.counters)
                c.landfallCounters?.let { k -> board.filter { it.creature && it.isA(k) }.forEach { addCounters(it, 1) } }
                // Since 1.124: counters on one of our creatures, and the mana Lotus Cobra makes.
                if (c.landfallTargetCounters > 0) bestForCounters()?.let { addCounters(it, c.landfallTargetCounters) }
                landfallManaNow += c.landfallMana
                // Starship Enterprise's charge counters, and U.S.S. Farragut's creature from the hand (since 1.124).
                if (c.landfallCharge > 0) b.charge += c.landfallCharge
                if (c.landfallSneak) sneakFromHand()
                proliferate(c.landfallProliferate)
                if (c.onLandfall.any && e != null) act(c.onLandfall, b, e)
            } }
        }

        /**
         * U.S.S. Farragut (since 1.124): the creature card worth most in the hand comes in with haste, goes to the bottom
         * of the library at the end of the turn, and that draws a card.
         */
        fun sneakFromHand() {
            val c = hand.filter { it.creature }.maxByOrNull { worth(it) }?.takeIf { worth(it) >= 3 } ?: return
            hand.remove(c)
            enter(c, cheated = true, haste = true).bottomAtEnd = true
        }

        /** A card with a new name, of what [want] picks, from the library into the hand. */
        fun fetchToHand(want: (WinCard) -> Boolean) {
            val i = (drawn until rest.size).firstOrNull { want(rest[it]) } ?: return
            hand += rest.removeAt(i)
        }

        fun wantedGate(c: WinCard) = c.land && "Gate" in c.subtypes && c.name !in gateNames() && hand.none { it.name == c.name }

        /** A card of a kind from the library onto the battlefield (Sanctum of All, Hei Bai). */
        fun fetch(kind: String) {
            val i = (drawn until rest.size).firstOrNull { i -> rest[i].permanent && !rest[i].land && rest[i].subtypes.any { it.equals(kind, true) } } ?: return
            val c = rest.removeAt(i)
            hand += c
            cast(c, free = true)
        }

        /** An X spell in hand, with the X the mana allows (since 1.54; tokens since 1.55). */
        fun xSpell(pool: List<Pair<Set<Char>, Int>>, tokens: Boolean = false): Pair<WinCard, Int>? {
            val c = (if (tokens && f.xTokens) hand + command else hand).filter { if (tokens) it.xLast || it.xCounters > 0 else it.xBurn }.minByOrNull { it.manaValue } ?: return null
            val left = ManaOddsCalc.pay(pool + treasurePool(), costOf(c)) ?: return null
            // {X}{X}{X} asks for three mana each (since 1.152); a creature's counters count them themselves.
            val x = left.sumOf { it.second } / (if (c.xCounters > 0) 1 else c.xs.coerceAtLeast(1))
            // Since 1.153: only when what it does for this X is worth it.
            if (c.xDoes.isNotEmpty() && c.xCounters == 0 && (x == 0 || value(c.xDoes[minOf(x, c.xDoes.size) - 1]) < x)) return null
            return c to if (c.xCap > 0) minOf(x, c.xCap) else x
        }

        /** An X spell at one player or a few (since 1.152): how much each gets, and how many of them. */
        private fun xHits(c: WinCard, x: Int): Pair<Int, Int> {
            if (!c.xKick) return x * c.xOne to if (c.xTargets > 1) minOf(x, 3) else 1
            val alive = life.count { it > 0 }.coerceAtLeast(1)
            return (1..alive).map { k -> x - (k - 1) to k }.filter { it.first > 0 }.maxByOrNull { (n, k) -> life.filter { it in 1..n }.size.coerceAtMost(k) * 1000 + n * k } ?: (0 to 1)
        }

        /** How many opponents it takes out. */
        private fun xKills(c: WinCard, x: Int): Int {
            val (n, at) = xHits(c, x)
            return life.filter { it > 0 }.sorted().take(at).count { it <= n * lossX() }
        }

        /** It waits in the hand until it takes somebody out (or draws enough cards too). */
        private fun xWorth(c: WinCard, x: Int) = xKills(c, x) > 0 || c.xDraw > 0 && x >= 3

        /** What X does besides tokens and counters (since 1.152): never the last cards of the library. */
        private fun xDo(c: WinCard, x: Int) {
            if (c.xDraw > 0) {
                if (c.xDraw == 2) gain(x / 2)
                draw(minOf(x / c.xDraw, rest.size - drawn - 1).coerceAtLeast(0))
            }
            if (c.xDoes.isNotEmpty() && x > 0) use(c.xDoes[minOf(x, c.xDoes.size) - 1], null)
            if (c.xLands) use(Ability().also { it.landRamp = x }, null)
            if (c.xWave) {
                val top = ArrayList<WinCard>()
                repeat(minOf(x, rest.size - drawn)) { top += rest.removeAt(drawn) }
                val (down, gone) = top.partition { it.permanent && it.manaValue <= x }
                down.sortedByDescending { it.land }.forEach { if (it.land) landOnto(it, tapped = false) else if (board.size < MAX_BOARD) enter(it, cheated = true) }
                graveyard += gone
            }
        }

        /**
         * Maze's End: {3}, {T}, back to the hand: a Gate with a new name onto the battlefield; ten Gates with different
         * names win. Returns the mana left, or null when it can't be done now.
         */
        fun maze(pool: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>>? {
            val m = board.firstOrNull { it.card?.mazeEnd == true && (it.source?.from ?: Int.MAX_VALUE) <= turn } ?: return null
            // Its own {C} can't help pay: it taps for the ability.
            val left = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(4, emptyList())) ?: return null
            board.remove(m)
            m.source?.let { sources.remove(it) }
            hand += m.card!!
            putGate()
            if (gateNames().size >= MAZE_GATES) byMaze = true
            return left
        }

        fun treasures(n: Int) = make("treasure", n)

        /** Who carries the equipment and auras and gets the pump spells: the commander, else the biggest creature. */
        fun carrier(gear: WinCard? = null): Entry? = if (gear?.gearInfect == true) board.filter { it.creature }.maxByOrNull { gearPower(it).first } else board.filter { it.creature && it.card.leads() && mayAttack(it) }.maxByOrNull { it.power }
            ?: board.filter { it.creature && mayAttack(it) }.maxByOrNull { it.power + it.gear.size } ?: board.filter { it.creature }.maxByOrNull { it.power + it.gear.size }

        /**
         * A card's cost with Dragonspeaker Shaman and the like, and affinity (since 1.55). Since 1.62 also all spells,
         * commander spells, and spells cast from the command zone or the graveyard ("from anywhere other than your hand").
         */
        fun costOf(c: WinCard, fromGraveyard: Boolean = false): ManaOddsCalc.Cost = if (f.lifeCosts) lifeCost(c, manaCost(c, fromGraveyard)) else manaCost(c, fromGraveyard)

        private fun manaCost(c: WinCard, fromGraveyard: Boolean): ManaOddsCalc.Cost {
            // Commander tax: {2} more for each previous cast of this commander from the command zone this game.
            val zone = if (c.side2) c.front!! else c
            val tax = if (zone in leaders && zone in command) 2 * (commanderCasts[zone] ?: 0) else 0
            // Since 1.142.
            if (f.free && (c.freeWith?.let { met(it, null) } == true || c in hand && board.any { it.card?.freeHand == true } || board.any { it.card?.freeKind?.let { k -> castKind(c, k) } == true })) return ManaOddsCalc.Cost(tax, emptyList())
            if (!f.costChanges) return if (tax == 0) c.cost else ManaOddsCalc.Cost(c.cost.generic + tax, c.cost.pips)
            var less = 0
            for (b in board) b.card?.reducers?.forEach { (kind, n) ->
                val colour = COLOUR_WORDS[kind]
                val fits = when (kind) {
                    "spell" -> true
                    "commander" -> c in leaders
                    NOT_FROM_HAND -> fromGraveyard || c in command
                    FROM_GRAVEYARD -> fromGraveyard
                    else -> colour != null && c.cost.pips.any { colour in it } || c.subtypes.any { it.equals(kind, true) } || c.types.any { it.equals(kind, true) } ||
                        kind.split('|').any { any -> any.split('&').all { spellIs(c, it) } }
                }
                if (fits) less += n
            }
            for (l in c.cheaper) if (l.count != null) less += tally(l.count, null) else if (l.need == null || met(l.need, null)) less += when (l.per) {
                null -> l.amount
                GREATEST -> greatestPower()
                TOTAL_POWER -> board.filter { it.creature }.sumOf { gearPower(it).first.coerceAtLeast(0) }
                ARTIFACT_VALUE -> board.filter { it.isA("artifact") && !it.creature }.sumOf { it.card?.manaValue ?: 0 }
                else -> graveyard.flatMap { it.types }.toSet().size
            }
            // Since 1.153.
            for (b in board) b.card?.let { s ->
                if (s.lessPer.isNotEmpty()) for (l in s.lessPer) if (castKind(c, l.kind)) less += tally(l.count, b)
                if (s.secondLess > 0 && spells == 1) less += s.secondLess
            }
            if (f.zoneLess) for (l in leaders) l.zoneLess?.let { (kind, n) -> if (l !== c && castKind(c, kind) && (l in command || board.any { it.card === l })) less += n }
            c.affinityFor?.let { k -> less += if (k == "token") board.count { it.token } else count(k) }
            if (f.firstLess) for (b in board) b.card?.firstLess?.let { (kind, n) -> if (castKind(c, kind) && (b to "first") !in firedThisTurn) less += n }
            var pips = c.cost.pips
            if (pips.isNotEmpty() && f.mainType in c.subtypes) repeat(board.count { it.card?.pipsLess == true }) {
                val left = pips.toMutableList()
                for (colour in "WUBRG") left.indexOf(setOf(colour)).let { if (it >= 0) left.removeAt(it) }
                pips = left
            }
            if (less == 0 && tax == 0 && pips === c.cost.pips) return c.cost
            return ManaOddsCalc.Cost((c.cost.generic + tax - less).coerceAtLeast(0), pips)
        }

        /** Whether a spell is what a cost reducer's word says (since 1.140). */
        private fun spellIs(c: WinCard, word: String): Boolean = when {
            word.startsWith("power:") -> c.creature && c.power >= word.removePrefix("power:").toInt()
            word == CHOSEN -> f.mainType in c.subtypes
            word == CHOSEN_CARDS -> f.mainCards in c.types
            word == "historic" -> castKind(c, word)
            word == "colorless" -> c.cost.pips.isEmpty()
            word.startsWith("mv:") -> c.manaValue >= word.removePrefix("mv:").toInt()
            word == "flying" -> c.flying
            word == "tough" -> c.creature && c.toughness > c.power
            word.startsWith("non") -> !c.isKind(word.removePrefix("non"))
            else -> c.isKind(word)
        }

        /** The mana left after a card and its kicker, when there's enough for both (since 1.140). */
        fun kickedLeft(c: WinCard) = c.kick?.let { spend(pool, costOf(c) + it, c.manaValue) }

        /** Treasures as mana (Goldspan's make two), for checking what can be paid. */
        /** Treasures, and Foods with Ninja Pizza: one-use mana. */
        fun manaToken(e: Entry) = (e.treasure || e.card?.onceMana != null && !e.usedUp || f.foodMana && e.art == "food" && board.any { it.card?.foodMana == true }) && e.tapped != turn

        /** What one of them makes, and what becomes of it: sacrificed, or left tapped (Mana Vault; since 1.152). */
        private fun tokenMana(e: Entry, two: Boolean): Pair<Set<Char>, Int> = e.card?.onceMana ?: (own.ifEmpty { setOf('C') } to if (two && e.treasure) 2 else 1)

        private fun burn(e: Entry) {
            if (e.card?.onceStays == true) { e.usedUp = true; return }
            board.remove(e)
            left(e, artifact = "Artifact" in e.types || e.treasure || e.art != null)
        }

        private fun burnAll() = board.filter { manaToken(it) }.forEach { burn(it) }

        /** What a mana creature makes, with Kinnan and the like (since 1.152). */
        private fun dorkMana(e: Entry): Pair<Set<Char>, Int> {
            val s = e.source!!
            return s.colours to s.amount + if (!f.tapExtra) 0 else board.count { it.card?.tapExtra != null }
        }

        fun treasurePool(): List<Pair<Set<Char>, Int>> {
            if (!f.manaTokens) return emptyList()
            val all = board.filter { manaToken(it) }
            if (all.isEmpty()) return emptyList()
            val two = board.any { it.card?.treasureDouble == true }
            return all.map { if (it.card?.onceMana != null) it.card!!.onceMana!! else own.ifEmpty { setOf('C') } to if (two) 2 else 1 }
        }

        /** Mana creatures that can still tap now. */
        fun dorks(): List<Entry> {
            if (!f.dorks) return emptyList()
            // Since 1.152: creatures that can tap because another card says so (Cryptolith Rite), not the ones that hit hard.
            if (f.grantMana) for (b in board) b.card?.grantMana?.let { g ->
                for (e in board) if (e.source == null && e.creature && e.power + e.counters < 4 && fits(g.who, e, b)) e.source = Source(g.colours, g.amount, if (g.now || hasHaste(e)) e.turn else e.turn + 1, creature = true)
            }
            return tappers()
        }

        private fun tappers() = board.filter { e -> e.creature && e.source?.creature == true && e.source!!.from <= turn && e.tapped != turn && (!late || e !in spent) }

        fun canSpend(pool: List<Pair<Set<Char>, Int>>, cost: ManaOddsCalc.Cost) =
            ManaOddsCalc.pay(potential(pool), cost) != null

        /**
         * Pays [cost] from the lands and rocks first; then taps mana creatures (the smallest attackers first; they don't
         * attack then) and sacrifices Treasures as needed. Gilanra taps for any spell of 6 or more and draws. The mana
         * left, or null when it can't be paid (nothing is used then). Since 1.55.
         */
        fun spend(pool: List<Pair<Set<Char>, Int>>, cost: ManaOddsCalc.Cost, manaValue: Int = cost.manaValue): List<Pair<Set<Char>, Int>>? {
            val drawers = dorks().filter { manaValue >= (it.card?.manaDrawAt ?: 0) && (it.card?.manaDrawAt ?: 0) > 0 }
            if (drawers.isEmpty()) ManaOddsCalc.pay(pool, cost)?.let { return it }
            if (!f.dorks && !f.manaTokens) return null
            val extras = (drawers + dorks().filter { it !in drawers }.sortedBy { it.power + it.counters }).toMutableList<Entry>()
            val two = board.any { it.card?.treasureDouble == true }
            extras += board.filter { manaToken(it) }.sortedBy { it.card?.onceMana?.second ?: 0 }
            var p = pool
            val used = ArrayList<Entry>()
            for (e in extras) {
                p = p + (if (manaToken(e)) tokenMana(e, two) else dorkMana(e))
                used += e
                ManaOddsCalc.pay(p, cost)?.let { left ->
                    for (u in used) {
                        if (manaToken(u)) burn(u) else {
                            u.tapped = turn
                            if ((u.card?.manaDrawAt ?: 0) in 1..manaValue) draw(1)
                        }
                    }
                    return left
                }
            }
            return null
        }

        /** The mana creatures and Treasures that could pay, for the combo check (nothing is used). */
        fun potential(pool: List<Pair<Set<Char>, Int>>) = pool + dorks().map { dorkMana(it) } + treasurePool()

        /** How much a creature card is worth on entering: its power and what it does when it enters. Since 1.55. */
        fun worth(c: WinCard): Int = (if (c.creature) c.power else 0) + enterWorth(c)

        fun enterWorth(c: WinCard): Int = 3 * c.drainOnce + c.oneOnce + (if (c.devotion != null) 6 else 0) + c.tokensOnce + 2 * c.drawOnce +
            3 * c.onEnter.reanimate.coerceAtMost(3) + 2 * c.onEnter.copies + 2 * c.overrun + (if (c.overrunPerCreature) board.count { it.creature } else 0) +
            c.scaled.count { !it.turn } * 3 + c.kindTriggers.size + c.fabricate + (if (f.shardCopies) 2 * c.shardsOnce else 0)

        /** Whether a card is worth casting now (since 1.55: reanimation needs something to bring back, and so on). */
        fun ready(c: WinCard): Boolean {
            if (!sacrificeReady(c)) return false
            if (c.onEnter.doom) return doomPays()
            // Animate Dead and Necromancy wait for a creature worth bringing back (since 1.64).
            if (c.permanent && !c.creature && c.enchantment && c.onEnter.reanimate in 1 until ALL && c.onEnter.reanimateKind == null && !c.combo &&
                !c.dealsDamage && c.deathDrains.isEmpty()
            ) return spellTriggers || reanimationWorth(c.onEnter) >= 5
            // Since 1.153: an instant to exile with it.
            if (c.imprintSpell > 0) return sceptrePick(c) != null
            if (c.permanent) return true
            if (c.onEnter.yardAll) return yardSpells(ManaOddsCalc.pay(potential(pool), costOf(c)) ?: return false) >= 3
            // Since 1.142.
            if (c.modeCards.isNotEmpty()) return c.modeCards.any { ready(it) }
            val a = c.onEnter
            // Since 1.152: something to bring back, a deck that uses what goes to the graveyard, mana for what's there.
            if (a.dig != null || a.impulse > 0 || a.freeTop != null || a.pod != null || a.halfLife || a.drawHalf || a.topDrain) return true
            a.fromHand?.let { k ->
                val held = hand.filter { it !== c && it.permanent && !it.land && (k.kinds.isEmpty() || k.kinds.any { w -> castKind(it, w) }) && (k.maxValue < 0 || it.manaValue <= k.maxValue) }.sortedByDescending { it.manaValue }.take(k.n)
                if (held.sumOf { it.manaValue } > c.manaValue + 1) return true
            }
            if (a.back != null && backWorth(a.back!!) >= (if (a.back!!.to == To.FIELD) 5 else 2)) return true
            if (a.entomb > 0 && (drawn until rest.size).any { castKind(rest[it], a.entombKind) && entombWorth(rest[it]) > 2 }) return true
            if (a.yardFlash > 0) return graveyard.any { !it.permanent && !it.land && it !== c && canSpend(pool, ManaOddsCalc.Cost(it.cost.generic + c.cost.generic, it.cost.pips + c.cost.pips)) }
            if (a.back != null || a.entomb > 0) return spellTriggers
            // Since 1.148: a new hand waits for its moment ([wheelPays]); the rest for creatures that can attack.
            if (a.wheel > 0) return true
            if (a.any148 && value148(a, null) >= 4) return true
            if (a.any149 && value149(a) > 1) return true
            if (a.any144 || a.any145) return true
            if (a.digLife && myLife > 10 || a.doubleLife || a.lifeTo > myLife || a.swapLife) return true
            if (a.search != null || a.landsToHand + a.landRamp > 0 || a.freeCast > 0 && freePick(a.freeCast, a.freeKind)?.let { it !== c } == true) return true
            if (a.copyWho != null && value142(a, null) >= 4 || a.teamHaste && board.any { it.creature && it.turn == turn && !hasHaste(it) }) return true
            if (a.amount?.of == Of.COUNT) return amountWorth(a.amount, null, null) >= (if (a.amount!!.gives == Gives.PUMP_ALL) 6 else 2)
            // Since 1.140: something behind a condition that holds now (or a kicker, whose cost decides).
            // Since 1.140: an extra turn always; a pump or cards for the greatest power once there's something to count.
            if (a.extraTurns > 0) return true
            if (c.teamInfect) return board.count { it.creature && canHit(it) } >= 3
            if (a.drawGreatest && greatestPower() >= 3 || a.pumpGreatest && board.count { it.creature && it.turn < turn && mayAttack(it) } >= 2 || a.doubleAll && board.any { it.creature && it.counters > 1 } || a.gainLife > 0) return true
            if (a.amount != null || a.parts.any { p -> p.any && p.need?.let { it.check == Check.KICKED || met(it, null) } != false }) return true
            val other = c.drainOnce + c.oneOnce + c.tokensOnce + c.drawOnce + c.artifactsOnce + c.overrun > 0 || c.dealsDamage ||
                c.scaled.isNotEmpty() || c.tutorUseful || c.combo || c.mana.kind == ManaOddsCalc.Kind.RAMP || spellTriggers || c.approach
            if (other || !c.use55) return true
            return a.reanimate > 0 && a.reanimateKind == "land" && graveyard.any { it.land } ||
                a.reanimate > 0 && reanimationWorth(a) >= (if (a.reanimate == ALL) 12 else 5) &&
                (!a.reanimateSacrifice || board.any { it.creature && !it.card.leads() }) ||
                a.flicker > 0 && board.any { e -> e.creature && !e.token && e.card?.let { enterWorth(it) >= 3 } == true } ||
                a.copies > 0 && board.any { e -> e.creature && e.card?.let { worth(it) >= 4 } == true } ||
                // Since 1.124: Saw in Half needs a creature worth bringing back twice, Planar Genesis a card to look at.
                a.sawInHalf && board.any { e -> e.creature && !e.token && e.card?.let { enterWorth(it) >= 3 } == true } ||
                a.digLand > 0 ||
                a.polymorph > 0 && board.count { it.creature && it.token } >= (if (a.polymorph == ALL) 2 else 1) ||
                a.toHand > 0 && graveyard.any { toHandOk(it, a.toHandKind) } ||
                a.lootDraw + a.mill + a.surveil > 0 || a.sacrificeForToken > 0 ||
                a.proliferate > 0 && proliferateWorth() > 0 || a.poison + a.poisonTo + a.emblemAnthem > 0
        }

        fun toHandOk(c: WinCard, kind: String?) = when (kind) {
            null, "" -> true
            "instant or sorcery" -> !c.permanent
            "land" -> c.land
            else -> c.types.any { it.equals(kind, true) } || c.subtypes.any { it.equals(kind, true) }
        }

        fun reanimateKindOk(c: WinCard, kind: String?, chosen: String?) = c.creature && when (kind) {
            null -> true
            "chosen" -> chosen == null || c.subtypes.contains(chosen)
            else -> if (kind.startsWith("non")) !c.isKind(kind.removePrefix("non").removePrefix("-")) else c.isKind(kind)
        }

        /** A card's type, subtype, colour ("white", "multicolored") or "legendary". */
        fun WinCard.isKind(k: String): Boolean = when {
            k == "legendary" -> legendary
            k == "multicolored" -> cost.pips.flatten().toSet().size >= 2
            k in COLOUR_WORDS -> cost.pips.any { COLOUR_WORDS.getValue(k) in it }
            else -> subtypes.any { it.equals(k, true) } || types.any { it.equals(k, true) }
        }

        /** For mass reanimation of a chosen type (Patriarch's Bidding): the type most creatures in the graveyard share. */
        fun chosenType(): String? = graveyard.filter { it.creature }.flatMap { it.subtypes }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

        /** Whether a card fits an ability's power and mana value limits (since 1.134); [user] for Alesha's own power. */
        fun reanimateFits(c: WinCard, a: Ability, user: Entry?) =
            (a.reanimateMaxPower < 0 || c.power <= a.reanimateMaxPower) && (a.reanimateMaxValue < 0 || c.manaValue <= a.reanimateMaxValue) &&
                (!a.reanimateUpToPower || user == null || c.manaValue <= gearPower(user).first) &&
                // Since 1.146: "you lose life equal to its mana value" only for one we can take.
                (!a.loseValue || lifeLeast() == 0 || canPayLife(c.manaValue))

        fun reanimationWorth(a: Ability, user: Entry? = null): Int {
            val chosen = chosenType()
            val ok = graveyard.filter { reanimateKindOk(it, a.reanimateKind, chosen) && reanimateFits(it, a, user) }.map { worth(it) }.sortedDescending()
            return if (a.reanimate == ALL) ok.sum() - (if (a.reanimateEverything) board.filter { it.creature }.sumOf { it.power + it.counters } else 0)
            else ok.take(a.reanimate).sum()
        }

        /** Cards leaving the graveyard: Teval's and Quintorius's tokens, Kishla Skimmer (since 1.55). */
        fun leftGraveyard(cards: Collection<WinCard>) {
            if (cards.isEmpty()) return
            leftThisTurn = true
            cards.forEach { graveyard.remove(it) }
            for (b in board.toList()) b.card?.let { c ->
                c.leaveToken?.let { token(it.power, it) }
                if (c.leaveDraw && !leaveDrawn) { leaveDrawn = true; draw(1) }
                if (c.onLeaveYard.any && depth <= 3) { depth++; use(c.onLeaveYard, b); depth-- }
            }
        }

        /** Mills [n] cards. */
        fun mill(n: Int) {
            if (n <= 0) return
            val gone = ArrayList<WinCard>()
            repeat(n) { if (drawn < rest.size) rest[drawn++].let { graveyard += it; fresh += it; gone += it } }
            if (f.onMilled) milled(gone, library = true)
        }

        /** "Whenever one or more land cards are put into your graveyard from your library" (since 1.152). */
        private fun milled(gone: List<WinCard>, library: Boolean) {
            if (depth > 3) return
            for (b in board.toList()) for (t in b.card?.onMilled.orEmpty()) {
                if (!library && !t.anywhere) continue
                val these = gone.filter { castKind(it, t.kind) && it in graveyard }.ifEmpty { null } ?: continue
                if (t.field > 0) backTo(these.sortedByDescending { digWorth(it, true) }.take(t.field), t.tapped, haste = false)
                t.does?.let { d -> if (!d.oncePerTurn || firedThisTurn.add(b to d)) { depth++; use(d, b); depth-- } }
            }
        }

        /** Cards from the graveyard onto the battlefield. */
        private fun backTo(cards: List<WinCard>, tapped: Boolean, haste: Boolean) {
            leftGraveyard(cards)
            val creatures = ArrayList<Entry>()
            for (c in cards) if (c.land) landOnto(c, tapped) else creatures += enter(c, cheated = true, haste = haste)
            graveyardEntered(creatures)
        }

        private fun backPick(k: Back): List<WinCard> {
            var left = if (k.maxValue >= 0) k.maxValue else k.maxPower
            fun size(c: WinCard) = if (k.maxValue >= 0) c.manaValue else c.power
            val all = graveyard.filter { c -> (k.kinds.isEmpty() || k.kinds.any { castKind(c, it) }) && (left < 0 || size(c) <= left) && (k.to != To.FIELD || c.permanent || c.land) }
                .sortedByDescending { digWorth(it, k.to == To.FIELD) }
            if (!k.total) return all.take(k.n)
            return all.filter { c -> (size(c) <= left).also { if (it) left -= size(c) } }.take(k.n)
        }

        private fun backWorth(k: Back): Int = backPick(k).let { all -> when (k.to) {
            To.FIELD -> all.sumOf { digWorth(it, true) }
            To.HAND -> 2 * all.count { digWorth(it, false) > 2 }
            To.TOP -> all.count { digWorth(it, false) > 8 }
        } }

        private fun back(k0: Back) {
            val k = if (k0.maxValue != LESS) k0 else Back(k0.n, k0.kinds, k0.to, ((subject?.card?.manaValue ?: 0) - 1).coerceAtLeast(0), -1, false, k0.tapped, k0.haste, k0.other)
            val all = backPick(k)
            if (k.to == To.TOP) { all.firstOrNull { digWorth(it, false) > 8 }?.let { leftGraveyard(listOf(it)); rest.add(drawn, it) }; return }
            if (k.to == To.FIELD) return backTo(all, k.tapped, k.haste)
            leftGraveyard(all)
            hand += all
        }

        /** Cards from the library into the graveyard, for a deck that uses them there. */
        private fun entomb(a: Ability) = repeat(a.entomb) {
            val i = (drawn until rest.size).filter { castKind(rest[it], a.entombKind) && entombWorth(rest[it]) > 0 }.maxByOrNull { entombWorth(rest[it]) } ?: return@repeat
            graveyard += rest.removeAt(i).also { fresh += it }
        }

        private fun entombWorth(c: WinCard) = if (reanimator && c.creature) worth(c) + c.manaValue else if (c.wantsYard && graveyard.none { it.name == c.name }) 4 else if (c.flashbackCost != null) 2 else 0

        /** Instants and sorceries that have flashback this turn. */
        private var yardFlash = 0
        /** The turn in which spells and lands can be played from the graveyard (since 1.153). */
        private var yardAllTurn = 0
        private var yardLandTurn = 0
        private fun landsBack() = yardLandTurn == turn || board.any { it.card?.crucible == true }

        /** The mana value of what the graveyard has to cast, with [pool] left. */
        private fun yardSpells(pool: List<Pair<Set<Char>, Int>>): Int {
            var left = potential(pool)
            var n = 0
            for (c in graveyard.filter { !it.land && useful(it, spellTriggers, creatureTriggers, fodder) }.sortedByDescending { it.manaValue }) {
                left = ManaOddsCalc.pay(left, costOf(c, fromGraveyard = true)) ?: continue
                n += c.manaValue
            }
            return n
        }
        private var yardFlashTurn = 0

        /** What lets [c] be cast from the graveyard now, and the permanent that does (none: its own escape, or flashback for a turn). */
        private fun yardWay(c: WinCard): Pair<YardCast, Entry?>? {
            if (c.land) return null
            if (!c.permanent && yardFlashTurn == turn && yardFlash > 0) return YardCast(emptyList(), perTurn = -1) to null
            if (yardAllTurn == turn) return YardCast(emptyList()) to null
            for (b in board) {
                val y = b.card?.yardCast ?: continue
                if (y.need != null && !met(y.need, b)) continue
                // "Once during each of your turns, you may cast a creature spell from your graveyard" has a reader of its own.
                if (b.card!!.castFromGraveyard != null) continue
                if (y.kinds.isNotEmpty() && y.kinds.none { castKind(c, it) } || graveyard.size <= y.exile) continue
                if (y.discardLand && hand.none { it.land } || y.sacLand && sources.count { !it.creature } < 5) continue
                if (y.perTurn > 0 && (b to y) in firedThisTurn || y.perType && c.types.filter { it in PERMANENT_TYPES }.all { (b to it) in firedThisTurn }) continue
                return y to b
            }
            return null
        }

        private fun payYard(y: YardCast, b: Entry?, c: WinCard) {
            if (y.perTurn < 0) yardFlash--
            if (y.exile > 0) leftGraveyard(graveyard.filter { it !== c }.sortedBy { digWorth(it, true) + (if (it.wantsYard) 10 else 0) }.take(y.exile))
            if (y.discardLand) hand.firstOrNull { it.land }?.let { hand.remove(it); graveyard += it; fresh += it; discarded(it) }
            if (y.sacLand) board.filter { it.isA("land") && it.source != null }.minByOrNull { it.source!!.amount }?.let { sacrificed(it) }
            if (b != null && y.perTurn > 0) firedThisTurn += b to y
            if (b != null && y.perType) c.types.first { it in PERMANENT_TYPES && (b to it) !in firedThisTurn }.let { firedThisTurn += b to it }
        }

        /** Cards that bring themselves back from the graveyard. */
        private fun rise(on: On152) {
            for (c in graveyard.filter { it.rise?.on == on }.distinct()) {
                val r = c.rise!!
                if (r.need != null && !met(r.need, null) || r.hand && (hand.size > 6 || !useful(c, spellTriggers, creatureTriggers, fodder))) continue
                if (!r.hand && !(c.creature && (c.power > 0 || fodder || creatureTriggers) || c.land || !c.creature)) continue
                var times = if (r.cost != null && fodder && !r.hand) 3 else 1
                while (times-- > 0 && c in graveyard) {
                    r.cost?.let { cost ->
                        if (!canPayLife(cost.payLife) || cost.discardCost > 0 && spareCard() == null || cost.exileGraveyard > 0 && graveyard.size <= cost.exileGraveyard) return@let null
                        // Since 1.153.
                        val gone = cost.sacWho?.let { who -> victims(who, cost.sacCount, null) { (if (r.hand) 3 else worth(c) + 2) / cost.sacCount } ?: return@let null }
                        pool = spend(pool, cost.cost) ?: return@let null
                        gone?.forEach { sacrificed(it) }
                        lose(cost.payLife)
                        payDiscard(cost)
                        if (cost.exileGraveyard > 0) leftGraveyard(graveyard.filter { it !== c }.sortedBy { digWorth(it, true) }.take(cost.exileGraveyard))
                    } ?: if (r.cost != null) break else Unit
                    if (r.hand) { leftGraveyard(listOf(c)); hand += c } else backTo(listOf(c), tapped = c.land, haste = false)
                }
            }
        }

        /** Cards put into the graveyard this turn from the library or hand (Banon; since 1.134). */
        val fresh = HashSet<WinCard>()
        /** A card left the graveyard this turn (Gau; since 1.134). */
        var leftThisTurn = false
        /** Exhaust abilities used, by permanent (since 1.134). */
        val exhausted = HashSet<Pair<Entry, Ability>>()

        /** Surveil: a creature worth bringing back (in a deck that reanimates) or a spare land goes to the graveyard. */
        fun surveil(n: Int) {
            for (k in 0 until n) {
                val i = drawn + k
                if (i >= rest.size) break
                val c = rest[i]
                if (reanimator && c.creature && worth(c) >= 5 || c.land && hand.count { it.land } >= 2) {
                    graveyard += rest.removeAt(i).also { fresh += it }
                }
            }
        }

        /**
         * Discards [n] cards, picked by rules: in a deck that reanimates, a creature it can't cast soon (the best first);
         * with Vohar, an instant or sorcery the deck can't use; then spare lands, cards the deck can't use, the cheapest.
         * Returns the instants and sorceries discarded. Since 1.55.
         */
        fun discard(n: Int, spellsWanted: Boolean = false): Int {
            var spellsOut = 0
            val manaSoon = sources.count { !it.creature } + 2
            repeat(n) {
                if (hand.isEmpty()) return spellsOut
                val lands = hand.filter { it.land }
                val c = (if (reanimator) hand.filter { it.creature && it.manaValue > manaSoon }.maxByOrNull { worth(it) } else null)
                    ?: (if (f.rise || f.yardHaste) hand.firstOrNull { it.wantsYard } else null)
                    ?: (if (spellsWanted) hand.firstOrNull { !it.permanent && !useful(it, spellTriggers, creatureTriggers, fodder) } else null)
                    ?: (if (lands.size > 2 || lands.size > 1 && sources.size >= 6) lands.minBy { it.mana.colours.size } else null)
                    ?: hand.firstOrNull { !it.land && !useful(it, spellTriggers, creatureTriggers, fodder) }
                    ?: hand.filter { !it.land }.minByOrNull { it.manaValue }
                    ?: lands.first()
                hand.remove(c)
                graveyard += c
                fresh += c
                if (!c.permanent) spellsOut++
                discarded(c)
            }
            return spellsOut
        }

        /** A card the deck can spare to discard as a cost: a third land, or one it can't use. */
        fun spareCard(): WinCard? = hand.filter { it.land }.takeIf { it.size > 2 }?.first()
            ?: hand.firstOrNull { !it.land && !useful(it, spellTriggers, creatureTriggers, fodder) }
            ?: if (reanimator) hand.filter { it.creature && it.manaValue > sources.count { s -> !s.creature } + 2 }.maxByOrNull { worth(it) } else null

        /** Discard payoffs: Monument to Endurance, Bone Miser (since 1.55). */
        fun discarded(c: WinCard) {
            discardsThisTurn++
            if (f.onMilled) milled(listOf(c), library = false)
            // Currency Converter (since 1.70): the card leaves the graveyard, exiled with it.
            board.firstOrNull { it.card?.exilesDiscards == true }?.let { conv ->
                if (c in graveyard) {
                    leftGraveyard(listOf(c))
                    conv.exiled += c
                }
            }
            for (b in board.toList()) b.card?.let { p ->
                if (p.monument) when (discardsThisTurn) {
                    1 -> each(3, 3)
                    2 -> draw(1)
                    3 -> treasures(1)
                }
                if (p.discardToken > 0 && c.creature) token(p.discardToken)
                // Since 1.152.
                if (depth <= 3) for (d in p.onDiscard) {
                    if (!d.kinds.all { k -> if (k == "noncreature") !c.creature else if (k == "nonland") !c.land else c.isKind(k) } || (d.once || d.does.oncePerTurn) && !firedThisTurn.add(b to d)) continue
                    depth++
                    use(d.does, b)
                    depth--
                }
            }
        }

        /** Brings creatures back from the graveyard (the ones worth most), with their enter effects. Since 1.55. */
        fun reanimate(a: Ability, user: Entry? = null) {
            broughtBack = null
            // Lands back from the graveyard (Titania, Lord Windgrace).
            if (a.reanimateKind == "land") {
                val lands = graveyard.filter { it.land }.take(if (a.reanimate == ALL) 99 else a.reanimate)
                leftGraveyard(lands)
                lands.forEach { landOnto(it, tapped = false) }
                return
            }
            val chosen = chosenType()
            var ok = graveyard.filter { reanimateKindOk(it, a.reanimateKind, chosen) && reanimateFits(it, a, user) }.sortedByDescending { worth(it) }
            if (a.reanimate != ALL) ok = ok.take(a.reanimate)
            if (ok.isEmpty()) return
            if (a.reanimateSacrifice) sacrificeWorst() ?: return
            if (a.reanimateEverything) board.filter { it.creature && !it.card.leads() }.forEach { e -> board.remove(e); left(e, artifact = "Artifact" in e.types) }
            broughtBack = ok.first()
            leftGraveyard(ok)
            val back = ok.map { enter(it, cheated = true) }
            if (a.itHaste) back.forEach { it.hasteNow = true }
            if (a.copyEnd) back.forEach { it.sacrificeAtEnd = true }
            if (a.reanimateAsOne) back.forEach { it.power = 1; it.toughness = 1 }
            // Coiling Rebirth (since 1.124): a 1/1 copy of what came back (the power is left as it was), unless legendary.
            if (a.reanimateCopy) back.firstOrNull { it.card?.legendary != true }?.card?.let { enter(it, cheated = true, token = true) }
            graveyardEntered(back)
        }

        /**
         * Creatures that came in from the graveyard, or were cast from it: Twilight Diviner's token copy of the best one, Celes's
         * +1/+1 counter on each creature (since 1.134, also for creatures cast from the graveyard and unearthed).
         */
        fun graveyardEntered(back: List<Entry>) {
            val creatures = back.filter { it.creature }
            if (creatures.isEmpty()) return
            if (board.any { it.card?.copyReanimated == true }) creatures.maxByOrNull { e -> e.card?.let { worth(it) } ?: 0 }?.card?.let { enter(it, cheated = true, token = true) }
            for (b in board.toList()) {
                val n = b.card?.graveyardEnterCounters ?: 0
                if (n > 0 && creatures.any { it !== b }) board.filter { it.creature }.forEach { addCounters(it, n) }
            }
        }

        /** [n] poison counters from infect on opponent [i] (since 1.140); [count]: as damage dealt too. */
        fun poisoned(i: Int, n: Int, count: Boolean = true) {
            poison[i] += n
            if (count) dealt[0] += n.toLong()
            if (poison[i] >= POISON) life[i] = 0
        }

        /** An attacker's toxic, its own and its gear's (since 1.69). */
        fun toxic(b: Entry) = b.toxic + b.gear.sumOf { it.gearToxic }

        /**
         * Station (since 1.124): creatures tap to put charge counters equal to their power on a Spacecraft or Planet that
         * still needs some — the ones that can't attack this turn first, then the weakest attackers when that reaches the
         * next threshold this turn and (for a Spacecraft turning into a creature) it hits at least as hard as they would.
         */
        fun station(t: Int) {
            for (e in board.toList()) {
                val c = e.card ?: continue
                val asCreature = c.stationCreature
                val asLands = c.stationLands
                if (asCreature == null && asLands == null) continue
                val next = listOfNotNull(asCreature, asLands).filter { e.charge < it }.minOrNull() ?: continue
                fun canAttack(o: Entry) = canHit(o)
                fun fodder(o: Entry) = o !== e && o.creature && o.tapped != t && o.power + o.counters > 0 && o.stun == 0
                for (o in board.filter { fodder(it) && !canAttack(it) }.sortedBy { it.power + it.counters }) {
                    o.tapped = t
                    e.charge += o.power + o.counters
                }
                if (e.charge < next) {
                    var sum = e.charge
                    var lost = 0
                    val chosen = ArrayList<Entry>()
                    for (o in board.filter { fodder(it) && canAttack(it) }.sortedBy { gearPower(it).first }) {
                        if (sum >= next) break
                        chosen += o
                        sum += o.power + o.counters
                        lost += gearPower(o).first
                    }
                    if (sum >= next && (asCreature == null || e.power + e.counters >= lost)) chosen.forEach { o ->
                        o.tapped = t
                        e.charge += o.power + o.counters
                    }
                }
                // It stays an artifact creature from then on (nothing turns it back like a crewed Vehicle).
                if (asCreature != null && e.charge >= asCreature) e.creature = true
            }
        }

        /**
         * Vehicles (since 1.69): crewed by creatures that can't attack this turn first, then by the weakest attackers when
         * the Vehicle hits harder than they would; it attacks as a creature this turn (the list, to turn back after combat).
         */
        fun crew(t: Int): List<Entry> {
            val vehicles = board.filter { v -> v.card?.crew != null && !v.creature && (v.turn < t || hasHaste(v)) }
            if (vehicles.isEmpty()) return emptyList()
            val crewed = ArrayList<Entry>()
            for (v in vehicles.sortedByDescending { it.power }) {
                val need = v.card!!.crew!!
                fun canAttack(e: Entry) = canHit(e)
                val free = board.filter { it.creature && it !in crewed && it.tapped != t && it.power > 0 && !it.card.leads() }
                    .sortedWith(compareBy<Entry> { canAttack(it) }.thenBy { it.power })
                var sum = 0
                var lost = 0
                val crew = ArrayList<Entry>()
                for (c in free) {
                    if (sum >= need) break
                    crew += c
                    sum += c.power
                    if (canAttack(c)) lost += gearPower(c).first
                }
                if (sum < need || lost >= v.power) continue
                crew.forEach { it.tapped = t }
                v.creature = true
                crewed += v
            }
            return crewed
        }

        /** A Saga's chapter [k] (0: I): what it does, then the Saga goes after its last one (since 1.69). */
        fun chapter(e: Entry, k: Int) {
            val chapters = e.card?.chapters ?: return
            if (k >= chapters.size) return
            val a = chapters[k]
            when {
                a.granted -> granted += a to e
                a.addMana.isNotEmpty() -> chapterMana += a.addMana
                else -> use(a, e)
            }
            if (k == chapters.size - 1 && e in board) sacrificed(e)
        }

        /**
         * Soul Immolation (since 1.69): blight X on our toughest creature for X damage to each opponent, when that finishes
         * them or X is 8 or more; a combo piece waits for its combo while the rest of it is at hand.
         */
        fun blightX(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            val c = hand.firstOrNull { it.blightX } ?: return start
            val target = board.filter { it.creature }.maxByOrNull { it.toughness + it.counters } ?: return start
            val x = target.toughness + target.counters
            val lethal = life.filter { it > 0 }.all { it <= x }
            val there = (board.mapNotNull { it.card?.key } + hand.map { it.key } + command.map { it.key }).toSet()
            val waiting = c.combo && combos.any { p -> c.key in p.keys && p.keys.all { it in there } }
            if (!lethal && (x < 8 || waiting)) return start
            val pool = spend(start, costOf(c)) ?: return start
            cast(c)
            minus(target, x)
            each(x, 3)
            return pool
        }

        /**
         * Mizzix's Mastery (since 1.69): free copies of the instants and sorceries in the graveyard worth casting (not X
         * spells, whose X would be 0); all of them with overload when there are two or more, else the best one.
         */
        fun mizzix(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            val m = hand.firstOrNull { it.mizzix } ?: return start
            val spells = graveyard.filter { !it.permanent && !it.land && !it.mizzix && !it.xBurn && !it.xLast && worth(it) >= 2 }.sortedByDescending { worth(it) }
            if (spells.isEmpty()) return start
            val overload = m.overload?.takeIf { spells.size >= 2 }?.let { spend(start, it) }
            val pool = overload ?: spells.first().takeIf { worth(it) >= 4 }?.let { spend(start, costOf(m)) } ?: return start
            cast(m)
            graveyard.remove(m)
            val copies = if (overload != null) spells else spells.take(1)
            leftGraveyard(copies)
            copies.forEach { cast(it, copy = true).let { o -> overrun += o } }
            return pool
        }

        /** Sacrifices the creature worth least (a token first); null when there's none. */
        fun sacrificeWorst(): Entry? {
            val e = board.filter { it.creature && !it.card.leads() }.minByOrNull { (if (it.token) 0 else 3) + it.power + it.counters + (it.card?.let { c -> enterWorth(c) } ?: 0) } ?: return null
            board.remove(e)
            left(e, artifact = "Artifact" in e.types)
            return e
        }

        /** What an ability, spell or trigger does (since 1.55); [user] is the permanent using it, [attackers] for "that many". */
        fun use(a: Ability, user: Entry? = null, attackers: List<Entry> = emptyList()) {
            // Since 1.148: "for the first time each turn", and once each turn also in the next combat.
            if (combat > 0 && (a.firstTime || a.oncePerTurn) && firstNow.getOrPut(user to a) { combat } != combat) return
            if (!a.any && a.untap == 0) {
                if (a.loses && a.need?.let { met(it, user) } != false) suffer(a)
                return
            }
            // Since 1.140: a condition, and "you may pay {2}. If you do" from the mana left.
            a.need?.let { if (!met(it, user)) return }
            // Since 1.149: three cards aren't worth the last ones of the library, nor the life that's needed.
            if (a.mayPay && (myLife <= 10 || rest.size - drawn < 10)) return
            // Since 1.143: nothing is paid to turn to a lesser side.
            if (a.turn > 0 && a.turnMay && a.pay != null && (user == null || turnGain(user, a) <= 0 || !turnReady(a))) return
            // Since 1.153: energy comes also when none is paid.
            energy += a.energy
            if (a.payEnergy > 0) { if (energy < a.payEnergy) return; energy -= a.payEnergy }
            if (user != null && a.timed) timesNow = ((timesDone[user to a] ?: 0) + 1).also { timesDone[user to a] = it }
            a.pay?.let { pool = ManaOddsCalc.pay(pool, it) ?: return }
            if (a.payLifeFirst > 0) { if (!canPayLife(a.payLifeFirst)) return; lose(a.payLifeFirst) }
            // Since 1.141: "(you may) sacrifice another creature. If you do, …".
            val before = subject
            a.sacFirst?.let { who ->
                val victim = victims(who, 1, user, must = !a.sacMay) { value(a, user, it) }?.first() ?: return
                sacrificed(victim)
                subject = victim
            }
            effect(a, user, attackers)
            if (a.loses) suffer(a)
            for (p in a.parts) use(p, user, attackers)
            // Since 1.142: the best of its modes, now.
            if (a.choices.isNotEmpty()) for (m in modesOpen(a, user)) {
                if (a.chooseNew == 1) firedThisTurn.add(user to m) else if (a.chooseNew == 2) chosen.add(user to m)
                use(m, user, attackers)
            }
            subject = before
        }

        /** Since 1.152. */
        /** Cards in the hand that are really exiled from the library, with the last turn they can be played (since 1.152). */
        private val lent = ArrayList<Pair<WinCard, Int>>()
        /** The card on top of the library, held in the hand while it may be played from there. */
        private var pulled: WinCard? = null

        private fun digWorth(c: WinCard, field: Boolean): Int = when {
            c.combo && !field -> 100
            c.land -> if (field) 6 else if (sources.size < 5 && hand.none { it.land }) 40 else 3
            field -> worth(c) + c.manaValue
            !useful(c, spellTriggers, creatureTriggers, fodder) -> 2
            else -> fetchWorth(c) - (if (c.manaValue > sources.size + 2) 5 * (c.manaValue - sources.size - 2) else 0)
        }

        private fun dig(d: Dig, user: Entry?) {
            val n = d.count?.let { tally(it, user) } ?: d.top
            val seen = (0 until minOf(n, rest.size - drawn)).map { rest.removeAt(drawn) }.toMutableList()
            val landsOut = if (d.lands) board.count { it.isA("land") } else -1
            val best = seen.filter { c ->
                (d.kinds.isEmpty() || d.kinds.any { castKind(c, it) }) && (d.maxValue < 0 || c.manaValue <= d.maxValue) && (landsOut < 0 || c.manaValue <= landsOut) && c.power >= d.minPower && (!d.field || c.permanent || c.land)
            }.sortedByDescending { digWorth(it, d.field) }.take(d.take)
            best.forEach { seen.remove(it) }
            if (d.grave) { graveyard += seen; fresh += seen; if (f.onMilled) milled(seen, library = true) } else rest += seen
            for (c in best) if (!d.field) hand += c else if (c.land) landOnto(c, d.tapped) else enter(c, cheated = true).let { if (d.attacking && it.creature) { it.joins = turn; it.hasteNow = true } }
        }

        /** Cards from the top of the library that can be played for a while. */
        private fun impulse(a: Ability, user: Entry?) = repeat(minOf(a.impulseCount?.let { tally(it, user) } ?: a.impulse, 20)) {
            if (drawn >= rest.size) return
            val c = rest.removeAt(drawn)
            if (c.land && a.impulseCast) return@repeat
            hand += c
            lent += c to turn + a.impulseLast
        }

        /** What's exiled and wasn't played in time is gone, and the top card of the library goes back. */
        private fun endLent() {
            putBack()
            if (lent.isEmpty()) return
            for (x in lent.toList()) if (x.second <= turn) { lent.remove(x); hand.remove(x.first) }
        }

        private fun putBack() { pulled?.let { if (hand.remove(it)) rest.add(drawn, it) }; pulled = null }

        /** The card left the hand: another copy of an exiled one stays. */
        private fun playedCard(c: WinCard) {
            if (pulled === c) pulled = null
            if (lent.isNotEmpty()) lent.indexOfFirst { it.first === c }.let { if (it >= 0) lent.removeAt(it) }
        }

        /** The top card of the library, when it may be played from there and can be now. */
        fun pull(land: Boolean) {
            if (pulled != null && pulled !in hand) pulled = null
            if (drawn >= rest.size || pulled != null) return
            val c = rest[drawn]
            if (c.land != land) return
            val ok = board.any { b -> b.card?.fromTop?.any { t ->
                (if (land) t.lands != null && castKind(c, t.lands) else t.spells.any { castKind(c, it) }) && (t.need == null || met(t.need, b))
            } == true }
            if (!ok || !land && (!canSpend(pool, costOf(c)) || !useful(c, spellTriggers, creatureTriggers, fodder) || !ready(c))) return
            hand += rest.removeAt(drawn)
            pulled = c
        }

        private fun handPick(k: FromHand): WinCard? = hand.filter { c -> c.permanent && !c.land && (k.maxValue < 0 || c.manaValue <= k.maxValue) && (k.kinds.isEmpty() || k.kinds.any { castKind(c, it) }) && (!c.aura || board.any { it.creature }) }
            .maxByOrNull { 2 * it.manaValue + worth(it) }

        /** The card a [Pod] finds for a sacrificed permanent of that mana value. */
        private fun podPick(k: Pod, value: Int): Int? = (drawn until rest.size).filter { i ->
            rest[i].let { c -> c.permanent && !c.land && (if (k.exact) c.manaValue == value + k.plus else c.manaValue <= value + k.plus) && (k.kinds.isEmpty() || k.kinds.any { castKind(c, it) }) }
        }.maxByOrNull { fetchWorth(rest[it]) }

        private fun podValue(e: Entry) = if (e.token && e.self == null) 0 else e.card?.manaValue ?: 0

        /** What a creature is worth giving up for the next one. */
        private fun podGain(k: Pod, e: Entry, a: Ability, user: Entry?): Int {
            if (!e.creature || e.card.leads() || e === user && a.sacrificeAnother || e.on != null) return -1
            val i = podPick(k, podValue(e)) ?: return -1
            return worth(rest[i]) + rest[i].manaValue - maxOf(sacrificeLoss(e) - lossPays(e), e.power + e.counters)
        }

        /** Casts a card from the library or exile without paying. */
        private fun playFree(c: WinCard) {
            if (c.land) { landOnto(c, tapped = false); return }
            if (cascading > 6) return
            cascading++
            outOfExile = true
            cast(c, free = true).let { overrun += it }
            cascading--
        }

        private fun freeTop(k: FreeTop, user: Entry?) {
            val top = ArrayList<WinCard>()
            val most = when (k.limit) { LESSER -> subjectAmount - 1; STRONGEST -> greatestPower(); else -> 999 }
            if (k.until) while (drawn < rest.size) {
                val c = rest.removeAt(drawn)
                if (!c.land && c.manaValue <= most && (k.kinds.isEmpty() || k.kinds.any { castKind(c, it) })) { top += c; break }
            } else repeat(minOf(k.count?.let { tally(it, user) } ?: k.n, rest.size - drawn)) { top += rest.removeAt(drawn) }
            if (k.toHand) top.filter { it.land || it.manaValue > most || !ready(it) }.let { hand += it; top -= it.toSet() }
            top.removeAll { it.manaValue > most }
            for (c in top.filter { c -> (if (c.land) k.lands else k.kinds.isEmpty() || k.kinds.any { castKind(c, it) }) && (k.maxValue < 0 || c.manaValue <= k.maxValue) && (c.land || ready(c)) }
                .sortedByDescending { it.manaValue }.take(k.take)) playFree(c)
        }

        /** Hideaway: the best of the top cards waits under the land. */
        private fun hide(e: Entry, n: Int) {
            if (e.hidden != null) return
            val many = minOf(n, rest.size - drawn)
            val i = (drawn until drawn + many).maxByOrNull { rest[it].let { c -> if (c.land) 0 else 2 * c.manaValue + worth(c) } } ?: return
            e.hidden = rest.removeAt(i)
            repeat(many - 1) { rest.add(rest.removeAt(drawn)) }
        }

        /** What's drawn for sacrificing tokens and the like that do little themselves. */
        private fun sacDraw(who: Who, user: Entry?, attackers: List<Entry>) {
            val gone = board.filter { it !== user && it !in attackers && it.token && it.card == null && !it.treasure && it.on == null && fits(who, it, user) && (!it.creature || it.power + it.counters <= 1) }.take((9 - hand.size).coerceIn(0, 7))
            gone.forEach { sacrificed(it) }
            if (gone.isNotEmpty()) draw(gone.size)
        }

        /** Since 1.152: the best an opponent can lose is half of the most. */
        private fun halve() = life.indices.maxByOrNull { life[it] }?.takeIf { life[it] > 0 }?.let { i ->
            val n = (life[i] + 1) / 2
            life[i] -= n
            dealt[3] += n.toLong()
            lost(n)
        }

        private fun value152(a: Ability, user: Entry?, about: Entry?): Int =
            (a.fromHand?.let { k -> handPick(k)?.let { c -> c.manaValue + worth(c) } ?: 0 } ?: 0) +
                (a.pod?.let { k -> if (about != null) podPick(k, podValue(about))?.let { rest[it].manaValue + worth(rest[it]) } ?: 0 else 8 } ?: 0) +
                (a.freeTop?.let { if (it.until) 8 else 3 * minOf(it.n, it.take) } ?: 0) + (if (a.hidden) user?.hidden?.let { 2 * it.manaValue } ?: 0 else 0) +
                (if (a.halfLife) (life.maxOrNull() ?: 0) / 2 else 0) + (if (a.drawHalf) 20 else 0) + (if (a.topDrain) 5 else 0) + 2 * (a.fillTo - hand.size).coerceAtLeast(0) + (if (a.sacDraw != null) 1 else 0)

        // Since 1.153.
        private fun sceptrePick(c: WinCard) = hand.filter { it !== c && it.isKind("instant") && !it.permanent && it.manaValue <= c.imprintSpell }.maxByOrNull { spellWorth(it) }?.takeIf { spellWorth(it) > 0 || spellTriggers }

        private fun value153(a: Ability, user: Entry?): Int =
            (a.energy + 1) / 2 + 3 * a.experience + (if (a.selfHaste && user != null) gearPower(user).first else 0) + (if (a.merenBack) merenPick()?.let { digWorth(it, it.manaValue <= experience) } ?: 0 else 0) +
                (a.hulk?.let { hulkPick(it).sumOf { i -> digWorth(rest[i], true) } } ?: 0) + (a.untilOut?.let { u -> 6 * (u.count?.let { tally(it, user) } ?: 1) } ?: 0) + (if (a.topLand) 2 else 0) +
                (if (a.flickerAll) board.sumOf { e -> if (flicks(e)) enterWorth(e.card!!) + value(e.card!!.onEnter) else 0 } else 0) + (a.doublePower?.let { doubled(it, user).sumOf { e -> gearPower(e).first } } ?: 0) +
                (if (a.tradeBack) trade().let { (give, get) -> get.take(give.size).sumOf { digWorth(it, true) } } else 0) + (a.searchCast?.let { (k, most) -> searchFree(k, most)?.let { 2 + spellWorth(rest[it]) } } ?: 0) +
                (a.yardFree?.let { yardFrees(it).sumOf { c -> 1 + spellWorth(c) } } ?: 0) + (if (a.bombard) 6 else 0) + (if (a.poisonAll > 0) (if (f.proliferate) 20 else 6 * a.poisonAll) else 0) + (if (a.handLesser) 4 else 0) +
                (if (a.yardAll) 4 else 0) + (if (a.freeLeader) 2 * (command.maxOfOrNull { it.manaValue } ?: 0) else 0) + (if (a.imprinted) user?.imprint?.let { 1 + 2 * spellWorth(it) } ?: 0 else 0)

        /** Energy and experience counters we have. */
        private var energy = 0
        private var experience = 0
        /** Creatures back at the end step, and how many came back this turn. */
        private val laterBack = ArrayList<WinCard>()
        private var backTurn = 0
        private var backNow = 0

        private fun merenPick() = graveyard.filter { it.creature }.let { all -> all.filter { it.manaValue <= experience }.maxByOrNull { worth(it) } ?: all.maxByOrNull { digWorth(it, false) } }

        /** How a creature that dies now would come back, or null. */
        private fun backHow(e: Entry): BackHow? {
            if (!f.dieBack || e.token || !e.creature || e.card.leads() || e.exileOnLeave) return null
            fun ok(how: BackHow) = when (how) {
                BackHow.UNDYING -> e.counters <= 0
                BackHow.PERSIST -> e.counters >= 0 && e.minus == 0
                BackHow.FLYING -> !e.flying
                BackHow.ONCE -> e.counters <= 0 && !e.cameBack
                BackHow.LATER -> true
            }
            e.card?.dieBack?.let { if (ok(it)) return it }
            return board.firstNotNullOfOrNull { b -> b.card?.dieBackAll?.takeIf { (who, how) -> (b !== e || !who.other) && fits(who, e, b) && ok(how) }?.second }
        }

        private fun comeBack(c: WinCard, how: BackHow) {
            if (c !in graveyard) return
            if (backTurn != turn) { backTurn = turn; backNow = 0 }
            if (++backNow > 12 || board.size >= MAX_BOARD) return
            leftGraveyard(listOf(c))
            if (how == BackHow.LATER) { laterBack += c; return }
            val e = enter(c, cheated = true)
            when (how) {
                BackHow.UNDYING -> addCounters(e, 1)
                BackHow.PERSIST -> if (e.toughness + e.counters > 1) minus(e, 1) else e.minus++
                BackHow.FLYING -> e.flying = true
                else -> { e.cameBack = true; e.tapped = turn }
            }
        }

        /** What a permanent that untaps something adds to the mana: the best source, less what it costs. */
        private fun untapGain(b: Entry, a: Ability, who: Who): Source? {
            if (a.tapSome?.let { (n, w) -> board.count { fits(w, it, b) && it.tapped != turn && it.source == null } < n } == true || a.oncePerTurn && (b.tapped == turn || b.creature && b.turn == turn && !hasHaste(b))) return null
            val own = if (a.oncePerTurn) b.source?.amount ?: 0 else 0
            return board.filter { it !== b && it.source != null && it.source!!.from <= turn && turn <= it.source!!.until && (who.kinds.isEmpty() || fits(who, it, b)) }.maxByOrNull { it.source!!.amount }?.source?.takeIf { it.amount > a.cost.manaValue + own }
        }

        /**
         * The mana for [c] when life, cards or counters can pay for what's short, or an untapped mana rock makes it twice; null
         * when it can't. Since 1.153.
         */
        private fun fundFor(pool: List<Pair<Set<Char>, Int>>, c: WinCard): List<Pair<Set<Char>, Int>>? {
            if (!f.manaFor || c.manaValue < 2) return null
            val cost = costOf(c)
            var made = pool
            val steps = ArrayList<() -> Unit>()
            fun enough() = (ManaOddsCalc.pay(potential(made), cost) != null).also { if (it) steps.forEach { s -> s() } }
            for (b in board.toList()) for ((a, who) in b.card?.untaps.orEmpty()) {
                val s = untapGain(b, a, who) ?: continue
                val own = if (a.oncePerTurn) b.source?.amount ?: 0 else 0
                made = ManaOddsCalc.pay(made, ManaOddsCalc.Cost(a.cost.generic + own, a.cost.pips)) ?: continue
                made = made + (s.colours to s.amount)
                steps += { if (a.oncePerTurn) b.tapped = turn; a.tapSome?.let { (n, w) -> board.filter { fits(w, it, b) && it.tapped != turn && it.source == null }.take(n).forEach { it.tapped = turn } } }
                if (enough()) return made
            }
            for (b in board.toList()) for (a in b.card?.manaFor.orEmpty()) {
                val open = a.tapSome?.let { (_, w) -> board.filter { it.tapped != turn && it.source == null && fits(w, it, b) }.sortedBy { if (it.creature) gearPower(it).first else 0 } }.orEmpty()
                val spare = hand.filter { it !== c && !holding(it) }.sortedBy { digWorth(it, false) }
                val most = when {
                    a.payLife > 0 -> if (c.manaValue < 4) 0 else ((myLife - 12) / a.payLife).coerceAtMost(4)
                    a.discardCost == ALL -> if (c !in hand && hand.size <= 2) 1 else 0
                    a.discardCost > 0 -> minOf(spare.size, c.manaValue / 2, 3)
                    a.ownCounters > 0 -> b.counters / a.ownCounters
                    a.tapSome != null -> open.size / a.tapSome!!.first
                    else -> 0
                }
                for (i in 0 until most) {
                    made = made + a.addMana
                    steps += {
                        if (a.payLife > 0) lose(a.payLife)
                        if (a.discardCost == ALL) discard(hand.size) else if (a.discardCost > 0) spare[i].let { x -> hand.remove(x); graveyard += x; fresh += x; discarded(x) }
                        if (a.ownCounters > 0) b.counters -= a.ownCounters
                        a.tapSome?.let { (n, _) -> open.subList(i * n, i * n + n).forEach { it.tapped = turn } }
                        if (a.sacrificeSelf) sacrificed(b)
                    }
                    if (enough()) return made
                }
            }
            return null
        }

        /** Urza's lands together make more; the lands on the battlefield are looked at once a turn. */
        private fun landsTogether() {
            for (e in board.toList()) {
                val (with, n) = e.card?.landMore ?: continue
                val s = e.source ?: continue
                if (s.amount >= n || with.any { k -> board.none { it.isA(k) } }) continue
                sources.remove(s)
                e.source = Source(s.colours, n, s.from, s.creature, s.until).also { sources += it }
            }
        }

        /** Dark Depths: a copy of it has no counters, else what mana is left takes them off; then its creature comes. */
        private fun thaw() {
            for (e in board.toList()) {
                val (cost, token) = e.card?.depths ?: continue
                val copy = board.firstOrNull { it !== e && it.card?.landCopy == true && it.tapped != turn }
                if (copy != null) ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(2, emptyList()))?.let { pool = it; e.marks = 0 }
                while (e.marks > 0) { pool = ManaOddsCalc.pay(pool, cost) ?: break; e.marks-- }
                if (e.marks > 0) continue
                died(copy ?: e)
                token(token.power, token)
            }
        }

        /** The mana to copy an instant or sorcery with a permanent, when it's worth it. */
        private fun copied(c: WinCard): Int {
            if (!f.copier || c.permanent || c.land || spellWorth(c) < 3) return 0
            var n = 0
            for (b in board.toList()) b.card?.copier?.let { a ->
                if (b.tapped == turn || b.creature && b.turn == turn && !hasHaste(b)) return@let
                pool = spend(pool, a.cost) ?: return@let
                b.tapped = turn
                if (a.sacrificeSelf) sacrificed(b)
                n++
            }
            return n
        }

        private fun hulkPick(h: Hulk): List<Int> {
            val all = (drawn until rest.size).filter { i -> rest[i].permanent && !rest[i].land && rest[i].manaValue <= h.total && (h.kinds.isEmpty() || h.kinds.any { castKind(rest[i], it) }) }
            fun take(order: List<Int>): List<Int> { var left = h.total; return order.filter { i -> (rest[i].manaValue <= left).also { if (it) left -= rest[i].manaValue } } }
            fun sum(l: List<Int>) = l.sumOf { digWorth(rest[it], true) }
            return listOf(take(all.sortedByDescending { digWorth(rest[it], true) }), take(all.sortedByDescending { 10 * digWorth(rest[it], true) / (rest[it].manaValue + 1) })).maxByOrNull { sum(it) }.orEmpty()
        }

        /** A permanent that does something when it comes back (Brago). */
        private fun flicks(e: Entry) = !e.token && !e.isA("land") && e.card != null && (enterWorth(e.card!!) > 0 || e.card!!.onEnter.anyNow())
        private fun doubled(who: Who, user: Entry?) = if (who.kinds.isEmpty()) listOfNotNull(board.filter { it.creature && canHit(it) }.maxByOrNull { gearPower(it).first }) else board.filter { it.creature && fits(who, it, user) && canHit(it) }

        /** What's sacrificed for creatures from the graveyard, and those creatures. */
        private fun trade(): Pair<List<Entry>, List<WinCard>> {
            val back = graveyard.filter { it.creature && worth(it) > 2 }.sortedByDescending { worth(it) }
            val give = board.filter { !it.card.leads() && !it.isA("land") && it.on == null && (it.token || it.isA("artifact") || it.isA("enchantment")) }.sortedBy { sacrificeLoss(it) }
            val n = give.zip(back).takeWhile { (g, b) -> sacrificeLoss(g) < worth(b) }.size
            return give.take(n) to back.take(n)
        }

        private fun searchFree(kind: String, most: Int) = (drawn until rest.size).filter { rest[it].manaValue <= most && castKind(rest[it], kind) && spellWorth(rest[it]) > 0 }.maxByOrNull { spellWorth(rest[it]) }

        private fun yardFrees(y: YardFree): List<WinCard> {
            var left = y.most
            return graveyard.filter { !it.permanent && !it.land && castKind(it, y.kind) && it.manaValue <= y.most && spellWorth(it) > 0 }.sortedByDescending { spellWorth(it) }.filter { c -> (y.n == 1 || c.manaValue <= left).also { if (it) left -= c.manaValue } }.take(y.n)
        }

        private fun effect153(a: Ability, user: Entry?) {
            experience += a.experience
            if (a.selfHaste) user?.hasteNow = true
            if (a.merenBack) merenPick()?.let { c -> if (c.manaValue <= experience) backTo(listOf(c), tapped = false, haste = false) else { leftGraveyard(listOf(c)); hand += c } }
            a.hulk?.let { h -> hulkPick(h).map { rest[it] }.forEach { c -> rest.subList(drawn, rest.size).indexOfFirst { it === c }.let { if (it >= 0) enter(rest.removeAt(drawn + it), cheated = true) } } }
            a.untilOut?.let { u ->
                val seen = ArrayList<WinCard>()
                val found = ArrayList<WinCard>()
                val n = minOf(u.count?.let { tally(it, user) } ?: 1, 20)
                while (found.size < n && drawn < rest.size) rest.removeAt(drawn).let { if (castKind(it, u.kind)) found += it else seen += it }
                rest += seen
                for (c in found) if (board.size < MAX_BOARD) enter(c, cheated = true).let { if (u.attacking && it.creature) { it.joins = turn; it.hasteNow = true } }
            }
            if (a.topLand && drawn < rest.size && rest[drawn].land) landOnto(rest.removeAt(drawn), tapped = true)
            if (a.flickerAll) for (e in board.filter { flicks(it) }) if (e in board) {
                board.remove(e)
                e.source?.let { sources.remove(it) }
                board.filter { it.on === e }.forEach(::loose)
                enter(e.card!!, cheated = true)
            }
            a.doublePower?.let { doubled(it, user).forEach { e -> pump(e, gearPower(e).first) } }
            if (a.tradeBack) trade().let { (give, get) -> give.forEach { sacrificed(it) }; backTo(get.filter { it in graveyard }, tapped = false, haste = false) }
            a.searchCast?.let { (k, most) -> searchFree(k, most)?.let { castAside(rest.removeAt(it)) } }
            a.yardFree?.let { for (c in yardFrees(it)) { leftGraveyard(listOf(c)); cast(c, copy = true).let { o -> overrun += o } } }
            if (a.bombard && user != null) {
                graveyard.filter { !it.permanent && !it.land }.maxByOrNull { spellWorth(it) }?.let { leftGraveyard(listOf(it)); user.exiled += it }
                if (cascading <= 6) { cascading++; user.exiled.toList().forEach { c -> cast(c, copy = true).let { overrun += it } }; cascading-- }
            }
            if (a.poisonAll > 0) {
                for (i in life.indices) if (life[i] > 0) { poison[i] += a.poisonAll; if (poison[i] >= POISON) life[i] = 0 }
                countersPut(a.poisonAll)
            }
            if (a.handLesser) hand.filter { it.permanent && !it.land && it.manaValue <= subjectAmount && !holding(it) }.maxByOrNull { it.manaValue }?.let { castAside(it) }
            if (a.yardAll) { yardAllTurn = turn; if (a.yardLands) yardLandTurn = turn }
            if (a.freeLeader) command.maxByOrNull { it.manaValue }?.let { castAside(it) }
            if (a.imprinted) user?.imprint?.let { cast(it, copy = true).let { o -> overrun += o } }
        }

        /** Cast without paying, as part of an effect. */
        private fun castAside(c: WinCard) {
            if (cascading > 6) return
            cascading++
            cast(c).let { overrun += it }
            cascading--
        }

        /** The next card cast comes from exile. */
        private var outOfExile = false

        /** "Whenever you cast a spell from exile" and the like; the copies the spell gets. */
        private fun fromElsewhere(c: WinCard, exile: Boolean, yard: Boolean, x: Int): Int {
            var copies = 0
            for (b in board.toList()) for (e in b.card?.elsewhere.orEmpty()) {
                if (!(e.exile && exile || e.yard && yard || e.exile && e.yard) || c.land && !e.lands) continue
                if (e.copies) copies++ else if (!e.does.oncePerTurn || firedThisTurn.add(b to e.does)) repeat(ownTimes(b)) { act(e.does, b, null, c.manaValue + x) }
            }
            return copies
        }

        private fun effect152(a: Ability, user: Entry?, attackers: List<Entry>) {
            a.fromHand?.let { k -> repeat(minOf(k.n, hand.size)) { handPick(k)?.let { c -> hand.remove(c); enter(c, cheated = true).also { e -> if (k.tapped) e.tapped = turn } } } }
            a.pod?.let { k -> subject?.let { s -> podPick(k, podValue(s))?.let { enter(rest.removeAt(it), cheated = true) } } }
            if (!a.topFree) a.freeTop?.let { freeTop(it, user) }
            if (a.hidden) user?.hidden?.let { user.hidden = null; playFree(it) }
            if (a.halfLife) halve()
            if (a.drawHalf) draw((rest.size - drawn + 1) / 2)
            if (a.topDrain && drawn < rest.size) { val c = rest.removeAt(drawn); hand += c; each(c.manaValue, 3); if (a.topDrainGain) gain(c.manaValue) }
            if (a.fillTo > hand.size) draw(a.fillTo - hand.size)
            a.sacDraw?.let { sacDraw(it, user, attackers) }
            a.dig?.let { dig(it, user) }
            if (a.entomb > 0) entomb(a)
            a.back?.let { back(it) }
            if (a.yardFlash > 0) { yardFlash = a.yardFlash; yardFlashTurn = turn }
            if (a.impulse > 0) impulse(a, user)
            a.topOnto?.let { kind -> if (drawn < rest.size) {
                val c = rest.removeAt(drawn)
                if (castKind(c, kind) && (c.land || c.permanent)) { if (c.land) landOnto(c, tapped = false) else enter(c, cheated = true) } else hand += c
            } }
            if (a.untapLands > 0) untapLands(a.untapLands)
            a.kindPump?.let { (who, n) -> board.filter { it.creature && fits(who, it, user) }.forEach { pump(it, n) } }
            if (a.eachCreatures > 0) (listOfNotNull(bestForCounters()) + board.filter { it.creature && canHit(it) }.sortedByDescending { it.power + it.counters }).distinct()
                .take(a.eachCreatures).forEach { addCounters(it, a.eachCounters) }
            a.baseWho?.let { who -> base(who, a.baseCount?.let { tally(it, user) } ?: a.basePower, user) }
        }

        /** Creatures get [n] for a power until the turn ends, when that's more in all. */
        private fun base(who: Who, n: Int, user: Entry?) {
            val all = board.filter { it.creature && fits(who, it, user) }
            if (baseGain(all, n) > 0) all.forEach { pump(it, n - it.power) }
        }

        private fun baseGain(all: List<Entry>, n: Int) = all.filter { canHit(it) }.sumOf { n - it.power }

        private fun effect(a: Ability, user: Entry?, attackers: List<Entry>) {
            val by = user?.card ?: resolving
            val before = lostTotal
            // Currency Converter (since 1.70): a card exiled with it back to the graveyard, a Treasure for a land, else a Rogue.
            if (a.fromExiled) {
                val c = user?.exiled?.removeFirstOrNull() ?: return
                graveyard += c
                if (c.land) treasures(1) else token(a.token?.power ?: 2, a.token)
                return
            }
            // Shadow (since 1.134): another nonland permanent sacrificed (the one worth most to lose), else nothing.
            if (a.sacrificeForMv) {
                val victim = board.filter { it !== user && !it.card.leads() && !it.isA("land") }
                    .maxByOrNull { 3 * (it.card?.manaValue ?: 0) - sacrificeLoss(it) }
                    ?.takeIf { 2 * a.draw + 3 * (it.card?.manaValue ?: 0) - sacrificeLoss(it) > 0 } ?: return
                sacrificed(victim)
                each(victim.card?.manaValue ?: 0, 3)
            }
            // Since 1.152 first: "put a burden counter on it, then draw a card for each".
            if (a.marks > 0 && user != null) mark(user, a.marks)
            draw(a.draw)
            // "For each Shrine you control" (since 1.64).
            val per = a.drainPer?.let { count(it) } ?: 1
            each(a.drainEach * per, 3, by)
            one(a.drainOne * per, 3, by)
            a.tokensPer?.let { k -> repeat(minOf(count(k), 20)) { token(a.token?.power ?: 1, a.token) } }
            if (a.tokens > 0) repeat(a.tokens) { 
                token(a.token?.power ?: 1, a.token)
                for (t in newTokens) {
                    if (a.attackingTokens) { t.joins = turn; t.hasteNow = true; if (a.copyEnd) t.sacrificeAtEnd = true }
                    if (a.decayed) t.decayed = true
                }
            }
            makeAll(a.made)
            if (a.powerAtLeast == 0 || user?.let { gearPower(it).first >= a.powerAtLeast } == true) make("treasure", a.treasures)
            if (a.selfCounters > 0 && user != null) addCounters(user, a.selfCounters)
            if (a.countersAll > 0) board.filter { it.creature }.forEach { addCounters(it, a.countersAll) }
            if (a.countersTarget > 0) bestForCounters()?.let { addCounters(it, a.countersTarget) }
            if (a.doubleCounters && user != null) addCounters(user, user.counters)
            if (a.drawPerCounters && user != null) draw(user.counters)
            if (a.copySelf && user?.card != null) repeat(a.copyTimes) { if (board.size < MAX_BOARD) enter(user.card!!, cheated = true, token = true, haste = a.copyHaste).sacrificeAtEnd = a.copyEnd }
            if (a.topFree) topFree()
            if (a.digLand > 0) digLand(a.digLand)
            if (a.landFromHand) hand.firstOrNull { it.land }?.let { l -> hand.remove(l); landOnto(l, tapped = true) }
            if (a.eachPlayerDraws > 0) { draw(a.eachPlayerDraws); life.indices.filter { life[it] > 0 }.forEach { oppDraw(it, a.eachPlayerDraws) } }
            if (a.oppDraws > 0) life.indices.firstOrNull { life[it] > 0 }?.let { oppDraw(it, a.oppDraws) }
            if (a.copyFromGraveyard) graveyard.filter { it.creature }.maxByOrNull { worth(it) }?.let { leftGraveyard(listOf(it)); enter(it, cheated = true, token = true, haste = a.copyHaste).sacrificeAtEnd = a.copyEnd }
            if (a.drawPerEquipped) draw(attackers.count { it.gear.any { g -> g.equipment } })
            repeat(a.landRamp) { rampLand(own, tapped = true) }
            mill(a.mill)
            surveil(a.surveil)
            if (a.countersPerGraveyardCreature > 0 && user != null) addCounters(user, a.countersPerGraveyardCreature * graveyard.count { it.creature })
            val many = if (a.thatMany) attackers.count { e -> a.perKind?.let { e.isA(it) } ?: true } else 0
            if (a.lootDraw + many > 0) {
                draw(a.lootDraw + many)
                val spells = discard(a.lootDiscard + many, spellsWanted = a.lootDrain > 0)
                if (spells > 0) each(a.lootDrain, 3)
            }
            repeat(a.toBottom) { hand.filter { it.land }.takeIf { it.size > 2 }?.first()?.let { hand.remove(it) } ?: hand.minByOrNull { it.manaValue }?.let { hand.remove(it) } }
            if (a.reanimate > 0) reanimate(a, user)
            if (a.toHand > 0) {
                val back = graveyard.filter { toHandOk(it, a.toHandKind) }.sortedByDescending { if (it.land) 1 else worth(it) + it.manaValue }.take(a.toHand)
                leftGraveyard(back)
                hand += back
            }
            if (a.exileGraveyard > 0 && graveyard.size >= a.exileGraveyard) {
                // Cards the deck won't bring back: lands and spells first.
                leftGraveyard(graveyard.sortedBy { if (it.creature) worth(it) + 10 else 0 }.take(a.exileGraveyard))
            }
            if (a.landBack) graveyard.firstOrNull { it.land }?.let { l ->
                leftGraveyard(listOf(l))
                val source = Source(l.mana.colours, 1, turn + 1)
                sources += source
                val e = Entry(l, turn, 0, false, false, false).also { it.source = source }
                board += e
                landEntered(e)
            }
            val blinked = HashSet<WinCard>()
            repeat(a.flicker) { flickerBest(blinked) }
            repeat(a.copies) { copyBest(a) }
            if (a.sawInHalf) sawInHalf()
            if (a.copyArtifact) copyArtifact()
            repeat(a.populate) { populate() }
            if (a.copyArtifactToken) board.filter { it.token && "Artifact" in it.types }
                .maxByOrNull { if (it.card != null) 10 + worth(it.card!!) else if (it.creature) 10 + it.power else if (it.treasure) 1 else 0 }?.let { t ->
                    when {
                        // A token copy of a card (Tawnos's own) is copied with the card's abilities, an artifact still (since 1.61).
                        t.card != null -> enter(t.card!!, cheated = true, token = true, extraTypes = t.types - t.card!!.types)
                        t.creature -> token(t.power, TokenKind(t.power, t.types, t.subtypes, t.flying, t.per))
                        else -> make(t.art ?: "other", 1)
                    }
                }
            if (a.copyExiled) {
                val tokens = board.filter { it.token && "Artifact" in it.types && !it.creature }.take(2).ifEmpty { null }
                    ?: board.filter { it.token && "Artifact" in it.types }.sortedBy { it.power }.take(2)
                val target = graveyard.filter { it.creature || "Artifact" in it.types }.maxByOrNull { worth(it) }
                if (tokens.size == 2 && target != null) {
                    tokens.forEach { board.remove(it); left(it, artifact = true) }
                    leftGraveyard(listOf(target))
                    // "Except it's an artifact in addition to its other types": Urza's and Wanderglyph's lords, myriad (since 1.61).
                    enter(target, cheated = true, token = true, extraTypes = setOf("Artifact"))
                }
            }
            if (a.polymorph > 0) {
                val targets = board.filter { it.creature && it.token }.let { if (a.polymorph == ALL) it else it.take(1) }
                    .ifEmpty { if (a.polymorph == ALL) emptyList() else board.filter { it.creature && !it.card.leads() && it !== user }.minByOrNull { it.power }?.let { listOf(it) }.orEmpty() }
                for (t in targets) {
                    board.remove(t)
                    t.source?.let { sources.remove(it) }
                    val i = (drawn until rest.size).firstOrNull { rest[it].creature || a === user?.card?.loyalties?.firstOrNull { l -> l.second === a }?.second && rest[it].planeswalker } ?: continue
                    enter(rest.removeAt(i), cheated = true)
                }
            }
            a.doubleStrikeFor?.let { doubleFor += it }
            // Since 1.63: poison onto the opponent with the most life (Vraska's −9), emblems, proliferate.
            if (a.poison + a.poisonTo > 0) life.indices.filter { life[it] > 0 && poison[it] < POISON }.maxByOrNull { life[it] }?.let { i ->
                poison[i] = maxOf(poison[i] + a.poison, a.poisonTo)
                if (poison[i] >= POISON) life[i] = 0
            }
            emblemAnthem += a.emblemAnthem
            countersPut(a.poison + a.poisonTo)
            proliferate(a.proliferate)
            // -1/-1 counters and amass (since 1.64).
            if (a.minusOwn > 0) minusOwnTarget(a.minusOwn, a.minusMay)?.let { minus(it, a.minusOwn) }
            if (a.minusTarget > 0) minusTarget(a.minusTarget)
            if (a.minusEach > 0) {
                board.filter { it.creature }.forEach { minus(it, a.minusEach) }
                if (opponentCreature) minus(null, a.minusEach)
            }
            if (a.minusOpp > 0 && opponentCreature) minus(null, a.minusOpp)
            if (a.amass > 0) amass(a.amass)
            // Urza's Saga (since 1.69): a mana rock first, else the artifact worth most.
            if (a.cheapArtifact) (drawn until rest.size).filter { rest[it].isKind("artifact") && !rest[it].land && rest[it].manaValue <= 1 }
                .maxByOrNull { rest[it].mana.amount * 10 + worth(rest[it]) }?.let { enter(rest.removeAt(it), cheated = true) }
            if (a.sacrificeForToken > 0) sacrificeWorst()?.let { token(a.sacrificeForToken, TokenKind(a.sacrificeForToken, CREATURE_TOKEN, setOf("Dragon"), flying = true)) }
            if (a.teamPump > 0) overrun += a.teamPump
            // Since 1.140.
            if (a.drawGreatest) draw(minOf(greatestPower(), 20))
            if (a.pumpGreatest) overrun += greatestPower()
            if (a.doubleAll) board.filter { it.creature }.forEach { addCounters(it, it.counters) }
            if (!a.doom) extraTurns += a.extraTurns else if (doomPays()) { extraTurns++; dooms++ }
            if (a.gainLife > 0) gain(a.gainLife * (a.gainPer?.let { count(it) } ?: 1))
            // Since 1.141.
            a.amount?.let { give(it, if (a.amountIt) subject ?: user else user, by, a.attackingTokens) }
            subject?.takeIf { it in board }?.let { e ->
                if (a.itCounters > 0) addCounters(e, a.itCounters)
                if (a.itPump > 0) pump(e, a.itPump)
            }
            if (a.attackersCounters > 0) attackers.filter { it in board && !(a.attackersOther && it === user) }.forEach { addCounters(it, a.attackersCounters) }
            if (a.attackersPump > 0) (if (a.attackersPower > 0) board.filter { it.creature && gearPower(it).first >= a.attackersPower } else attackers)
                .filter { !(a.attackersOther && it === user) }.forEach { pump(it, a.attackersPump) }
            if (a.countersOn > 0) board.filter { fits(a.countersWho!!, it, user) }.forEach { addCounters(it, a.countersOn) }
            if (a.addMana.isNotEmpty()) {
                pool = pool + a.addMana
                if (combat > 0 && !a.keepMana) fleeting += a.addMana.sumOf { it.second }
            }
            // Since 1.142.
            if (a.any142) {
                a.search?.let { search(it) }
                repeat(a.landsToHand) { fetchToHand { it.land && it.subtypes.any { s -> s in BASIC_TYPES } } }
                a.copyWho?.let { who -> (if (a.copyAll) board.filter { fits(who, it, user) } else listOfNotNull(copyTarget(who, user))).forEach { repeat(a.copyTimes) { _ -> if (board.size < MAX_BOARD) copyOf(it, a.copyHaste, a.copyEnd) } } }
                if (a.copyIt) subject?.let { copyOf(it, a.copyHaste, a.copyEnd) }
                if (a.copyOn) (user?.on ?: user?.takeIf { it.creature })?.let { copyOf(it, a.copyHaste, a.copyEnd) }
                if (a.teamHaste) board.forEach { if (it.creature) it.hasteNow = true }
                if (a.itHaste) subject?.hasteNow = true
                if (a.bestHaste) board.filter { it.creature && it.turn == turn && !hasHaste(it) }.maxByOrNull { it.power + it.counters }?.hasteNow = true
                if (a.bestPump > 0) bestForCounters()?.let { pump(it, a.bestPump) }
                if (a.freeCast > 0) castFree(a.freeCast, a.freeKind)
                if (a.copyTrigger) bestTrigger?.let { (does, by, about) ->
                    if (cascading <= 6 && by in board) {
                        cascading++
                        val was = subject
                        subject = about
                        use(does, by)
                        subject = was
                        cascading--
                    }
                }
            }
            if (a.any148 || a.untap > 0) effect148(a, user)
            if (a.any149) effect149(a)
            if (a.any152) effect152(a, user, attackers)
            if (a.any153) effect153(a, user)
            if (a.any143) turnNow(a, user)
            if (a.any144) faceDown(a, user)
            if (a.any145) {
                if (a.prepare) user?.prepared = true
                if (a.unlock) board.filter { locked(it) != null }.maxByOrNull { doorGain(it) }?.let { openDoor(it) }
            }
            if (a.any146) {
                if (a.digLife) while (drawn < rest.size && canPayLife(rest[drawn].manaValue)) { lose(rest[drawn].manaValue); drawOne() }
                if (a.doubleLife) gain(myLife)
                if (a.lifeTo > 0) if (a.lifeTo > myLife) gain(a.lifeTo - myLife) else lose(myLife - a.lifeTo)
                if (a.swapLife) life.indices.maxByOrNull { life[it] }?.takeIf { life[it] > myLife && myLife > 0 }?.let { i ->
                    val n = life[i] - myLife
                    life[i] -= n
                    dealt[3] += n.toLong()
                    lost(n)
                    gain(n)
                }
            }
            // A spell's and an entering card's own life loss is counted where it happens.
            if (a.gainLost && a !== by?.onEnter) gain(lostTotal - before)
        }

        /**
         * Proliferate [n] times (since 1.63): a loyalty counter on each planeswalker, a +1/+1 counter on each creature
         * that has some, and a poison counter on each opponent who has some (ten knock them out).
         */
        fun proliferate(n: Int) = repeat(if (f.proliferateTimes) n shl board.count { it.card?.proliferateTimes == true } else n) {
            board.filter { it.card?.planeswalker == true }.forEach { it.loyalty++; countersPut(1) }
            board.filter { it.creature && it.counters > 0 }.forEach { addCounters(it, 1) }
            for (i in life.indices) if (life[i] > 0 && poison[i] > 0) {
                poison[i]++
                countersPut(1)
                if (poison[i] >= POISON) life[i] = 0
            }
        }

        // Since 1.64: -1/-1 counters, deaths and sacrifice outlets.
        /** Whether an opponent has a creature to put -1/-1 counters on: from turn 4, as for the combos. */
        val opponentCreature get() = turn >= 4

        /** All Will Be One: [n] counters put on a permanent or player deal that much damage to an opponent. */
        fun countersPut(n: Int) {
            if (n <= 0 || !f.counterBurn) return
            for (b in board.toList()) if (b.card?.counterBurn == true) one(n, 3)
        }

        /** How deep -1/-1 counters have set off more of them (Blowfly Infestation and Nest of Scarabs loop). */
        var minusDepth = 0

        /**
         * [n] -1/-1 counters on [target], or on an opponent's creature (null): the payoffs first, then the creature dies
         * when its toughness is gone (a +1/+1 counter and a -1/-1 counter cancel out).
         */
        fun minus(target: Entry?, n: Int) {
            if (n <= 0 || minusDepth > 4) return
            minusDepth++
            if (f.minusPayoffs) for (b in board.toList()) b.card?.let { c ->
                c.minusTokens?.let { k -> repeat(minOf(n, 10)) { token(k.power, k) } }
                c.minusToken?.let { k -> token(k.power, k) }
                c.minusEveryToken?.let { k -> repeat(minOf(n, 10)) { token(k.power, k) } }
                each(c.minusDrain, 3)
                // Auntie Ool: a card when it's our creature, else its controller loses 1 life.
                if (c.minusDraw) { if (target != null) draw(1) else one(1, 3) }
            }
            countersPut(n)
            if (target != null && target in board) {
                repeat(n) { if (target.counters > 0) target.counters-- else { target.power--; target.toughness--; target.minus++ } }
                if (target.creature && target.toughness + target.counters <= 0) died(target)
            }
            minusDepth--
        }

        /** A creature of ours dies (to -1/-1 counters or a sacrifice outlet): off the battlefield with its gear and mana. */
        fun died(e: Entry, sacrificed: Boolean = false) {
            board.remove(e)
            e.source?.let { sources.remove(it) }
            board.filter { it.on === e }.forEach(::loose)
            left(e, artifact = "Artifact" in e.types, sacrificed = sacrificed)
        }

        /** Whether the deck has something on the battlefield that pays for -1/-1 counters or deaths. */
        fun minusWorth() = board.any { it.card?.let { c -> c.minusPayoff || c.minusDeathSpread || c.minusDeathDraw || c.deathDrains.isNotEmpty() } == true }

        /**
         * The creature of ours that takes [n] -1/-1 counters (blight, Channeler Initiate): one that lives and loses least
         * power (the commander last), else a token, which dies; for a "you may" ([may]) only when there's a payoff.
         */
        fun minusOwnTarget(n: Int, may: Boolean): Entry? {
            if (may && !minusWorth()) return null
            fun lost(e: Entry) = minOf(n, (e.power + e.counters).coerceAtLeast(0)) * (if (e.card.leads()) 3 else 1)
            return board.filter { it.creature && it.toughness + it.counters > n }.minByOrNull { lost(it) * 10 - it.toughness }
                ?: board.filter { it.creature && it.token }.minByOrNull { it.power + it.counters }
                ?: if (may) null else board.filter { it.creature && !it.card.leads() }.minByOrNull { it.power + it.counters }
        }

        /** "Put a -1/-1 counter on target creature": an opponent's, else ours when that pays. */
        fun minusTarget(n: Int) {
            if (opponentCreature) minus(null, n) else minusOwnTarget(n, may = true)?.let { minus(it, n) }
        }

        /** Amass: +1/+1 counters on our Army, made first as a 0/0 Zombie Army token. */
        fun amass(n: Int) {
            val army = board.firstOrNull { it.creature && it.isA("army") } ?: token(0, TokenKind(0, CREATURE_TOKEN, setOf("Zombie", "Army"), toughness = 0))
            addCounters(army, n)
        }

        /** What a creature is worth keeping, against what its death sets off. */
        fun keepWorth(e: Entry): Int = (e.power + e.counters).coerceAtLeast(0) + 2 * e.gear.size + (e.card?.let { c ->
            if (c.deathDrains.isNotEmpty() || c.minusPayoff || c.freeSac != null || c.castTriggers.isNotEmpty() || c.enterTriggers.isNotEmpty() ||
                c.lords.isNotEmpty() || c.anthem > 0 || c.taps.isNotEmpty() || c.eachTurn.any || c.tokensTurn + c.drawTurn + c.drainTurn > 0 || c.kindTriggers.isNotEmpty() ||
                c.reactions.isNotEmpty() || c.twice.isNotEmpty() || c.onCast.isNotEmpty() || c.sharedAttack
            ) 5 else 0
        } ?: 0)

        /** The life [e]'s death costs each opponent ([each]) or one, and the cards it draws, by the cards on the battlefield. */
        fun deathDrains(e: Entry, each: Boolean?): Int = board.sumOf { b ->
            b.card?.deathDrains?.sumOf { d ->
                val fires = !(b === e && d.another && !d.self) && !(d.nontoken && e.token) && (d.kind == null || e.isA(d.kind))
                when {
                    !fires -> 0
                    each == null -> 2 * d.draw
                    d.each == each -> d.amount
                    else -> 0
                }
            }?.let { if (it > 0) it * times(On.DIE, e, b) else it } ?: 0
        }

        /**
         * Free sacrifice outlets (Ashnod's Altar, Carrion Feeder, Yawgmoth) after combat (since 1.64): a creature goes when
         * what its death sets off (drains, cards, the outlet's own effect) is worth more than keeping it, or all of them
         * when their drains finish the opponents.
         */
        fun sacrificeForDeaths() {
            repeat(60) {
                val outlet = board.firstOrNull { it.card?.freeSac != null } ?: return
                val a = outlet.card!!.freeSac!!
                if (a.payLife > 0 && !canPayLife(a.payLife)) return
                val alive = life.count { it > 0 }
                if (alive == 0) return
                // Since 1.141 also artifacts, tokens or a kind of creature ("sacrifice an artifact", "sacrifice a Goblin").
                val who = outlet.card!!.freeSacWho
                val candidates = board.filter { it !== outlet && !it.card.leads() && it.on == null && (if (who == null) it.creature else fits(who, it, outlet)) }
                if (candidates.isEmpty()) return
                // Since 1.141 with the damage, tokens and counters it gives, and what the other triggers give.
                // (The outlet's own damage only counts for finishing: a creature kept attacks again every turn.)
                val others = a.tokens * maxOf(1, a.token?.power ?: 1) + a.countersTarget + a.countersAll * board.count { it.creature } + (if (a.gainLife > 0 && f.life) 1 else 0)
                val outletWorth = 2 * a.draw + a.treasures + a.selfCounters + others + (if (a.minusTarget > 0 && f.minusPayoffs) 3 else 0)
                fun deathWorth(e: Entry) = lossPays(e) +
                    amountWorth(a.amount, outlet, e).let { if (a.amount?.gives == Gives.EACH || a.amount?.gives == Gives.ONE) (it - 3 * keepWorth(e)).coerceAtLeast(0) else it } + alive * deathDrains(e, true) + deathDrains(e, false) + deathDrains(e, null) + outletWorth +
                    (if (e.minus > 0) 2 * board.count { it.card?.minusDeathDraw == true || it.card?.minusDeathSpread == true } else 0)
                // All of them, when together they finish the opponents (since 1.141 with what the outlet and other triggers deal).
                fun reacts(e: Entry, each: Boolean) = if (On.DIE !in f.reactions && On.SACRIFICE !in f.reactions) 0 else board.sumOf { b ->
                    b.card?.reactions.orEmpty().sumOf { t -> if ((t.on == On.DIE && e.creature || t.on == On.SACRIFICE) && fits(t.who, e, b)) (if (each) t.does.drainEach else t.does.drainOne) * times(t.on, e, b) else 0 }
                }
                val toEach = candidates.sumOf { (if (it.creature) deathDrains(it, true) else 0) + a.drainEach + reacts(it, true) }
                val toOne = candidates.sumOf { (if (it.creature) deathDrains(it, false) else 0) + a.drainOne + reacts(it, false) }
                val finish = life.filter { it > 0 }.sumOf { (it - toEach).coerceAtLeast(0) } <= toOne
                val (pick, gain) = candidates.map { it to deathWorth(it) - (if (it.creature) keepWorth(it) else sacrificeLoss(it) + 1) }.maxByOrNull { it.second } ?: return
                if (gain <= 0 && !finish) return
                lose(a.payLife)
                sacrificed(pick)
                act(a, outlet, pick)
            }
        }

        /** Sunbird's Invocation: the best spell with mana value [x] or less among the top [x] cards, cast for free; the rest go to the bottom. */
        fun sunbird(x: Int) {
            if (x <= 0 || cascading > 6) return
            val end = minOf(rest.size, drawn + x)
            val i = (drawn until end).filter { !rest[it].land && rest[it].manaValue <= x && useful(rest[it], spellTriggers, creatureTriggers, fodder) }
                .maxByOrNull { rest[it].manaValue }
            val hit = i?.let { rest[it] }
            val revealed = (drawn until end).filter { it != i }.map { rest[it] }
            repeat(end - drawn) { rest.removeAt(drawn) }
            rest += revealed
            if (hit != null) {
                cascading++
                outOfExile = true; cast(hit).let { overrun += it }
                cascading--
            }
        }

        /** The number of differently named lands on the battlefield (a ramp spell's basics by their colour). Since 1.117. */
        fun landNames(): Int = board.filter { it.isA("land") }
            .map { e -> e.card?.name ?: ManaOddsCalc.basicTypes(e.source?.colours.orEmpty()).firstOrNull() ?: "basic" }.toSet().size

        /** Commander Spock's top card (since 1.117): a land onto the battlefield tapped, a cheap enough spell cast for free, else drawn. */
        fun topFree() {
            if (drawn >= rest.size) return
            val top = rest[drawn]
            when {
                top.land -> { rest.removeAt(drawn); landOnto(top, tapped = true) }
                cascading <= 6 && top.manaValue <= landNames() -> {
                    rest.removeAt(drawn)
                    cascading++
                    cast(top).let { overrun += it }
                    cascading--
                }
                else -> draw(1)
            }
        }

        /** Approach of the Second Sun was cast (it went back into the library seventh from the top). */
        var approached = false

        /**
         * Planar Genesis (since 1.124): among the top [n] cards, a land onto the battlefield tapped; with none, a card
         * drawn.
         */
        fun digLand(n: Int) {
            val end = minOf(drawn + n, rest.size)
            val i = (drawn until end).firstOrNull { rest[it].land }
            if (i == null) draw(1) else landOnto(rest.removeAt(i), tapped = true)
        }

        /** A ritual's mana: Mana Geyser's from half the opponents' lands (since 1.64). */
        fun ritualOf(r: WinCard): List<Pair<Set<Char>, Int>> =
            if (r.ritualOppLands) listOf(r.ritual.first().first to life.count { it > 0 } * (turn - 1) / 2)
            else if (r.ritualMore?.first?.let { met(it, null) } == true) r.ritualMore!!.second else r.ritualCount?.let { listOf(r.ritual.first().first to tally(it, null)) } ?: r.ritual

        /** What a proliferate is worth now, to pick abilities and spells (since 1.63). */
        fun proliferateWorth() = board.count { it.card?.planeswalker == true } + board.count { it.creature && it.counters > 0 } +
            6 * life.indices.count { life[it] > 0 && poison[it] > 0 }

        /**
         * Invasion of Ikoria (since 1.63): the creature worth most with mana value [x] or less, from the library (and the
         * graveyard when the card says so), of the kind it asks for ("non-human").
         */
        fun xCreatureTarget(c: WinCard, x: Int): WinCard? {
            val kind = c.xCreature ?: return null
            fun ok(t: WinCard) = t.creature && t.manaValue <= x && when {
                kind.isEmpty() -> true
                kind.startsWith("non") -> !t.isKind(kind.removePrefix("non").removePrefix("-"))
                else -> t.isKind(kind)
            }
            return ((drawn until rest.size).map { rest[it] } + (if (c.xCreatureGraveyard) graveyard else emptyList())).filter(::ok).maxByOrNull { worth(it) }
        }

        /**
         * Exiles and returns the nontoken creature worth most on entering: its enter effects happen again. A card in
         * [done] isn't picked again (Ghostly Flicker blinks two different creatures; since 1.124).
         */
        fun flickerBest(done: MutableSet<WinCard>) {
            val e = board.filter { it.creature && !it.token && it.card != null && it.card !in done }.maxByOrNull { enterWorth(it.card!!) }?.takeIf { enterWorth(it.card!!) > 0 } ?: return
            board.remove(e)
            e.source?.let { sources.remove(it) }
            board.filter { it.on === e }.forEach(::loose)
            done += e.card!!
            enter(e.card!!, cheated = true)
        }

        /** What a token copy of an artifact card is worth: what it does on entering, its mana (since 1.61). */
        fun artifactCopyWorth(c: WinCard): Int = enterWorth(c) + (if (c.mana.kind == ManaOddsCalc.Kind.ROCK) 2 * c.mana.amount else 0) +
            (if (c.sacrificePayoff || c.lords.isNotEmpty()) 4 else 0) + 1

        /**
         * Urza, Prince of Kroog: a token copy of the artifact worth most that's a 1/1 creature too (a Sol Ring that taps for
         * mana and attacks); a plain 1/1 artifact creature when there's only artifact tokens. Since 1.61.
         */
        fun copyArtifact() {
            val e = board.filter { it.card != null && it.isA("artifact") && !it.isA("land") && !it.card!!.equipment && !it.card!!.legendary }
                .maxByOrNull { artifactCopyWorth(it.card!!) }
            if (e == null) {
                token(1, TokenKind(1, setOf("Artifact", "Creature"), setOf("Soldier")))
                return
            }
            enter(e.card!!, cheated = true, token = true).also { it.creature = true; it.power = 1 }
        }

        /** Populate: a copy of the creature token worth most (Nesting Dovehawk). Since 1.61. */
        fun populate() {
            val e = board.filter { it.token && it.creature }.maxByOrNull { (it.card?.let { c -> worth(c) } ?: 0) + gearPower(it).first } ?: return
            if (e.card != null) enter(e.card!!, cheated = true, token = true)
            else token(e.power, TokenKind(e.power, e.types, e.subtypes, e.flying, e.per))
        }

        /** A token copy of the creature worth most (not legendary if there's another). */
        fun copyBest(a: Ability? = null) {
            val e = board.filter { it.creature && it.card != null }.maxByOrNull { worth(it.card!!) - if (it.card!!.legendary) 4 else 0 } ?: return
            copyOf(e, haste = a?.copyHaste == true, end = a?.copyEnd == true)
        }

        /**
         * Saw in Half (since 1.124): our nontoken creature that does most when it enters dies, and two token copies of it
         * enter (their power is left as it was).
         */
        fun sawInHalf() {
            val e = board.filter { it.creature && !it.token && it.card != null }.maxByOrNull { enterWorth(it.card!!) } ?: return
            val card = e.card!!
            if (enterWorth(card) < 3) return
            died(e)
            enter(card, cheated = true, token = true)
            enter(card, cheated = true, token = true)
        }

        /** A basic land from a ramp effect (tapped or not), with landfall. */
        fun rampLand(colours: Set<Char>, tapped: Boolean) {
            // A basic of one colour, the one the deck lacks most (since 1.77).
            val s = Source(ManaOddsCalc.rampColour(colours, sources.map { it.colours }), 1, if (tapped && !board.any { it.card?.untapsLands == 1 }) turn + 1 else turn)
            sources += s
            val e = Entry(null, turn, 0, false, false, false, LAND).apply { source = s; token = false }
            board += e
            landEntered(e)
        }

        /** Where a spell goes once it's done: an adventure waits in exile for the rest of the card, an omen goes into the library. */
        private fun spent(c: WinCard) {
            val card = if (c.side2) c.front!! else c
            when {
                c !== card.other -> graveyard += card
                card.half == Half.ADVENTURE -> if (card.land) hand += card.alone ?: card else aside += Aside(card, null, turn)
                // Shuffled in: somewhere, the same each time the game is played.
                card.half == Half.OMEN -> rest.add(drawn + (turn * 31 + spells * 17 + rest.size * 7) % (rest.size - drawn + 1), card)
                else -> graveyard += card
            }
        }

        /** The triggers on casting a spell. */
        private fun spellTriggered(c: WinCard, x: Int) {
            for (b in board) b.card?.castTriggers?.forEach { t ->
                if (t.firstOnly && spells > 0) return@forEach
                if (t.filter == Filter.CREATURE && !c.creature || t.filter == Filter.NONCREATURE && c.creature || t.filter == Filter.SPELL && c.permanent) return@forEach
                val n = (if (t.amount == MANA_VALUE) c.manaValue + x else t.amount) * times(On.CAST, null, b, instant = !c.permanent)
                if (t.each) each(n, 2, b.card) else one(n, 2, b.card)
            }
            spells++
            if (f.gains) for (b in board.toList()) b.card?.gains?.forEach { g -> if (g.on == GainOn.CAST && (g.kinds == null || castKind(c, g.kinds.first()))) gain(g.amount) }
            if (f.castTriggers55) for (b in board.toList()) b.card?.let { p ->
                if (spells == 2 && p.onSecondSpell.any) repeat(ownTimes(b)) { use(p.onSecondSpell, b) }
                for ((kind, a) in p.onCast) if (castKind(c, kind) && (!a.oncePerTurn || firedThisTurn.add(b to a))) {
                    repeat(times(On.CAST, null, b, instant = !c.permanent)) { act(a, b, null, c.manaValue + x) }
                }
            }
        }

        fun cast(c: WinCard, free: Boolean = false, x: Int = 0, fromGraveyard: Boolean = false, copy: Boolean = false, kick: Boolean = false): Int {
            // A free spell's kicker from the mana left (since 1.140).
            if (free && !kick) c.kick?.let { k -> ManaOddsCalc.pay(pool, k) }?.let { left ->
                pool = left
                return cast(c, free = true, x = x, fromGraveyard = fromGraveyard, copy = copy, kick = true)
            }
            // Since 1.153: where it's cast from.
            val exile = outOfExile || f.elsewhere && !copy && lent.any { it.first === c }
            outOfExile = false
            val elsewhere = if (f.elsewhere && !copy && (exile || fromGraveyard || c in command || c !in hand && !c.side2)) fromElsewhere(c, exile, fromGraveyard, x) else 0
            val copied = if (copy) 0 else copied(c)
            if (f.firstLess && !copy) for (b in board) b.card?.firstLess?.let { (kind, _) -> if (castKind(c, kind)) firedThisTurn.add(b to "first") }
            // Since 1.146: the life it costs.
            if (f.lifeCosts && !copy) {
                if (c.payLife > 0 && !canPayLife(c.payLife)) { if (c !in hand && c !in command && c !in graveyard && !c.side2) rest += c; return 0 }
                lose(c.payLife + if (free) 0 else lifeDue(c))
            }
            // "As an additional cost to cast this spell, sacrifice a creature" (since 1.141): without one it isn't cast.
            var paid: Entry? = null
            if (c.castSac != null && !copy) {
                val gone = castVictims(c)
                when {
                    gone != null -> { gone.forEach { sacrificed(it) }; paid = gone.first() }
                    c.castSacOr && hand.any { it !== c } -> {
                        val held = hand.remove(c)
                        discard(1)
                        if (held) hand += c
                    }
                    else -> { if (c !in hand && c !in command && c !in graveyard) rest += c; return 0 }
                }
            }
            if (c.castDiscard > 0 && !copy) {
                val inHand = hand.remove(c)
                discard(c.castDiscard)
                if (inHand) hand += c
            }
            // Another side of a card (since 1.145): the card leaves the hand, the command zone or the graveyard.
            val held = if (c.side2 && !copy && !free) c.front else null
            val otherSide = held != null && held in hand
            if (held != null) if (fromGraveyard) leftGraveyard(listOf(held)) else takeOut(held)
            val fromHand = !copy && !fromGraveyard && c !in command && (c in hand || otherSide)
            val fromCommand = !copy && command.remove(c)
            if (fromCommand && c in leaders) commanderCasts[c] = (commanderCasts[c] ?: 0) + 1
            if (!copy) playedCard(c)
            if (!copy && !fromCommand) if (!hand.remove(c) && fromGraveyard && held == null) leftGraveyard(listOf(c))
            landDrops += c.extraLands + c.extraLandsNow
            if (!free) spellTriggered(c, x)
            if (!free) {
                // Cascade and discover (since 1.55): Apex Devastator four times, Maelstrom Nexus on the first spell each turn,
                // Monstrous Vortex on a creature spell with power 5 or more. Aurora Phoenix comes back to the hand.
                val cascades = c.cascade + if (f.cascade && spells == 1 && board.any { it.card?.cascadeFirst == true }) 1 else 0
                if (cascades > 0 && f.cascade) graveyard.filter { it.cascadeReturn }.takeIf { it.isNotEmpty() }?.let { back -> leftGraveyard(back); hand += back }
                if (f.cascade && c.creature) for (b in board.toList()) if (b.card != null && b.card!!.discoverPower in 1..c.power) reveal(c.manaValue + x)
                repeat(cascades) { reveal(c.manaValue + x - 1) }
                // Sunbird's Invocation (since 1.64).
                if (f.sunbird && fromHand) repeat(board.count { it.card?.sunbird == true }) { sunbird(c.manaValue + x) }
            }
            // Approach of the Second Sun (since 1.64): the second one cast from the hand wins; the first goes back into
            // the library seventh from the top.
            if (c.approach && !copy) {
                if (approached && fromHand) life.fill(0) else {
                    approached = true
                    rest.add(minOf(drawn + 6, rest.size), c)
                }
                return 0
            }
            // In a Maze's End deck, Gate searches bring real Gates (since 1.54).
            if (mazeDeck) {
                repeat(c.gateRamp) { putGate() }
                repeat(c.gateToHand) { fetchToHand(::wantedGate) }
                if (c.landToHand) fetchToHand { l -> if (board.none { it.card?.mazeEnd == true } && hand.none { it.mazeEnd }) l.mazeEnd else wantedGate(l) }
            }
            if (c.mana.kind == ManaOddsCalc.Kind.RAMP && !(mazeDeck && c.gateRamp > 0)) {
                // Every land it puts onto the battlefield, with landfall; Cultivate's other land goes to the hand (since 1.55).
                repeat(c.mana.amount) { rampLand(c.mana.colours, c.mana.tapped) }
                if (c.mana.toHand) fetchToHand { it.land && it.subtypes.any { s -> s in BASIC_TYPES } }
            }
            // Since 1.142 the mode is chosen now, and a copy does all the spell does (before, only its damage).
            val does = if (c.permanent) c else modeOf(c)
            val copies = copiesOf(c, does, copy) + elsewhere + copied
            if (!c.permanent) {
                repeat(1 + copies) { resolve(does, x, kick, paid) }
                if (copies > 0 && does.ritual.isNotEmpty()) repeat(copies) { pool = pool + ritualOf(does) }
                // Improvisation Capstone: the cards exiled until their mana values add up; the spells among them cast for free.
                if (c.capstone > 0 && cascading <= 6) {
                    var total = 0
                    val exiled = ArrayList<WinCard>()
                    while (total < c.capstone && drawn < rest.size) rest.removeAt(drawn).let { exiled += it; total += it.manaValue }
                    cascading++
                    exiled.filter { !it.land }.forEach { outOfExile = true; cast(it).let { o -> overrun += o } }
                    cascading--
                }
                if (c.riseAndShine > 0) board.filter { it.isA("artifact") && !it.creature && !it.isA("land") }.maxByOrNull { if (it.token) 1 else 0 }?.let {
                    it.creature = true
                    it.power = 0
                    addCounters(it, c.riseAndShine)
                }
                // Flashback and jump-start cards are exiled; the rest go to the graveyard. Paradigm: exiled, and a copy
                // cast every turn after (since 1.55).
                if (c.paradigm) { if (!copy && paradigms.none { it.name == c.name }) paradigms += c } else if (c.suspendAgain > 0 && !copy) aside += Aside(c, null, 0, c.suspendAgain) else if (!fromGraveyard && !copy) spent(c)
                return does.overrun * (1 + copies)
            }
            if (c.xDraw > 0) xDo(c, x)
            enter(c, cheated = free, cast = true, kick = kick).let { e -> if (c.xCounters > 0) addCounters(e, x / c.xCounters) }
            if (!c.legendary) repeat(copies) { if (board.size < MAX_BOARD) enter(c, cheated = true, token = true) }
            return 0
        }

        /**
         * A permanent coming onto the battlefield (cast, reanimated, flickered, copied or cheated in): its mana, its
         * enter effects and the triggers it sets off. Since 1.55 (before, part of [cast]).
         */
        fun enter(c: WinCard, cheated: Boolean, token: Boolean = false, haste: Boolean = false, extraTypes: Set<String> = emptySet(), cast: Boolean = false, kick: Boolean = false, single: Boolean = false): Entry {
            // Since 1.143: day begins with the first card that asks for it; at night a daybound card enters with its night side up.
            if (c.daybound || c.startsDay) {
                if (dayNight == 0) dayNight = DAY
                if (dayNight == NIGHT && c.daybound) return enter(c.back!!, cheated, token, haste, extraTypes, cast, kick, single)
            }
            // Phyrexian Metamorph and Auton Soldier come in as a copy of the creature worth most.
            val target = if (c.entersAsCopy && !token) board.filter { (if (c.copyOf == null) it.creature else fits(c.copyOf!!, it, null)) && it.card != null }.maxByOrNull { worth(it.card!!) + (if (c.copyOf == null) 0 else it.card!!.manaValue) - if (it.card!!.legendary) 4 else 0 }?.card else null
            val card = target ?: c
            val source = if (card.onceMana != null) null else if (card.imprintMana || card.landForMana) cardForMana(card) else when (card.mana.kind) {
                ManaOddsCalc.Kind.CREATURE -> Source(card.mana.colours, card.mana.amount, if (card.mana.haste) turn else turn + 1, creature = true)
                ManaOddsCalc.Kind.ROCK -> Source(card.mana.colours, card.mana.amount, turn)
                else -> null
            }
            source?.let { sources += it }
            val e = Entry(card, turn, card.power, card.creature, card.haste, card.double, card.types + extraTypes)
            e.token = token
            e.self = c.front ?: c
            e.cheated = cheated
            e.hasteNow = haste
            e.source = source
            e.wasCast = cast
            e.kicked = kick
            val more = card.entersCount?.let { tally(it, e) } ?: 0
            if (card.imprintSpell > 0 && !token) sceptrePick(card)?.let { hand.remove(it); e.imprint = it }
            board += e
            if (f.loyaltyMods && card.planeswalker) repeat(board.count { it !== e && it.card?.loyaltyTimes == true }) { e.loyalty *= 2 }
            addCounters(e, card.fabricate + card.entersWithCounters + more)
            if (card.aura && card.auraCounter > 0) carrier()?.let { addCounters(it, card.auraCounter) }
            if (card.animateArtifacts > 0) animateNow = card.animateArtifacts
            if (card.castTriggers.isNotEmpty()) spellTriggers = true
            if (card.castTriggers.any { it.firstOnly }) firstSpellTrigger = true
            if (card.enterTriggers.any { !it.land }) creatureTriggers = true
            if (entering > 6) return e
            entering++
            // A token copy is a token made too (Mirkwood Bats, Kambal; since 1.61).
            if (token) tokenMade(1, artifact = "Artifact" in card.types)
            // Panharmonicon (since 1.128): an artifact or creature entering triggers everything twice.
            val times = enterTimes(card.creature || "Artifact" in card.types, e)
            repeat(times) {
                if (token && card.creature) creatureTokenEntered(e)
                if (card.creature) { entered(e, false); creatureEntered(e) }
                arrived(e)
            }
            repeat(times) { card.fetchKind?.takeIf { !card.fetchTurn }?.let { fetch(it) } }
            val germ = card.equipsToken
            if (card.equipment && germ != null) {
                token(germ).also { it.gear += card; e.on = it }
            } else if (card.aura) {
                carrier(card)?.let { it.gear += card; e.on = it }
            } else if (card.equipment && board.any { it.card?.attachEntering == true }) {
                carrier(card)?.let { it.gear += card; e.on = it }
            }
            // Cloud: an Equipment onto it for free (the best one not already on it).
            if (card.attachOnEnter) board.filter { g -> g.card?.equipment == true && g.on !== e }.maxByOrNull { g -> g.card!!.bonus + (g.card!!.base ?: 0) + if (g.card!!.grantsDouble) 10 else 0 }?.let { g ->
                g.on?.gear?.remove(g.card)
                e.gear += g.card!!
                g.on = e
            }
            repeat(times + (if (f.twice) ownTimes(e) - 1 else 0)) { enterEffects(card, e) }
            if (card.chapters.isNotEmpty()) chapter(e, 0)
            // Offspring (since 1.144).
            if (kick && !token) card.offspring?.let { if (board.size < MAX_BOARD) enter(it, cheated = true, token = true) }
            entering--
            // Doubled token copies (since 1.140); of a legendary one only one would stay.
            if (token && !single && f.tokenMods) {
                val n = tokenTimes(card.creature)
                if (!card.legendary) repeat(n - 1) { if (board.size < MAX_BOARD) enter(c, cheated, true, haste, extraTypes, single = true) }
                plusTokens(n, card.creature)
            }
            return e
        }

        /** The card a Chrome Mox exiles: one with a colour the deck can spare, else the one worth least, while there are cards to go on with. Since 1.152. */
        private fun imprintPick(but: WinCard?): WinCard? = hand.filter { it !== but && !it.land && !it.isKind("artifact") && it.cost.pips.isNotEmpty() && !holding(it) }
            .takeIf { hand.size >= 4 }?.minByOrNull { (if (useful(it, spellTriggers, creatureTriggers, fodder)) 10 else 0) + worth(it) + it.manaValue }

        /** The mana of a rock that takes a card from the hand; none without the card. */
        private fun cardForMana(c: WinCard): Source? {
            if (c.landForMana) {
                val land = hand.filter { it.land }.minByOrNull { it.mana.colours.size } ?: return null
                hand.remove(land)
                graveyard += land
                fresh += land
                discarded(land)
                return Source(c.mana.colours, c.mana.amount, turn)
            }
            val card = imprintPick(c) ?: return null
            hand.remove(card)
            return Source(card.cost.pips.flatten().toSet(), c.mana.amount, turn)
        }

        /** The mana of the [n] best lands again, as far as it was used (Peregrine Drake; since 1.152). */
        private fun untapLands(n: Int) {
            val lands = board.filter { it.isA("land") }.mapNotNull { e -> e.source?.takeIf { it.from <= turn && turn <= it.until } }.sortedByDescending { it.amount }
            var used = lands.sumOf { it.amount } - pool.sumOf { it.second }
            for (s in lands.take(n)) {
                if (used <= 0) return
                pool = pool + (s.colours to minOf(s.amount, used))
                used -= s.amount
            }
        }

        /**
         * Skullclamp (since 1.152): on a creature it kills, for two cards, as long as the mana and the library last; a token
         * or a creature that isn't worth the cards.
         */
        private fun clamp(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            for (e in board.filter { (it.card?.clamp ?: 0) > 0 }) repeat(6) {
                val c = e.card!!
                if (hand.size >= 9 || rest.size - drawn < 10) return pool
                val victim = board.filter { it.creature && !it.card.leads() && it.toughness + it.counters <= 1 && it !== e.on }
                    .minByOrNull { sacrificeLoss(it) - lossPays(it) }?.takeIf { sacrificeLoss(it) - lossPays(it) <= 2 * c.clamp } ?: return@repeat
                val left = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(c.equip ?: 1, emptyList())) ?: return pool
                pool = left
                this.pool = pool
                e.on?.gear?.remove(c)
                e.on = null
                died(victim)
                draw(c.clamp)
                pool = this.pool
            }
            return pool
        }

        /** How many times "enters" triggers go for an artifact or creature entering: twice with Panharmonicon (since 1.128). */
        fun enterTimes(artifactOrCreature: Boolean, e: Entry? = null) =
            1 + (if (f.panharmonicon && artifactOrCreature) board.count { it.card?.panharmonicon == true } else 0) +
                // Since 1.141: "a permanent entering", "a land entering".
                (if (f.twice && e != null) board.sumOf { b -> b.card?.twice.orEmpty().count { it.on == On.ENTER && it.who != null && fits(it.who, e, b) && (it.need == null || met(it.need, b)) } } else 0)

        /** What a permanent does itself on entering (once more for each Panharmonicon; since 1.128 apart from [enter]). */
        fun enterEffects(card: WinCard, e: Entry) {
            val before = lostTotal
            each(card.drainOnce, 3, card)
            one(card.oneOnce, 3, card)
            card.devotion?.let { colour -> each(board.sumOf { b -> b.card?.cost?.pips?.count { colour in it } ?: 0 }, 3) }
            draw(card.drawOnce)
            card.tutor?.takeIf { card.tutorUseful && card.onEnter.search == null }?.let { tutor(it, card.tutorToTop) }
            tokens(card.tokensOnceCount, card.tokensOnce, card.token)
            makeAll(card.madeOnce)
            shards(card.shardsOnce)
            card.scaled.filter { !it.turn }.forEach { scaled(it) }
            overrun += card.overrun
            if (card.overrunPerCreature) overrun += board.count { it.creature }
            remember(card.onEnter, e, null)
            use(card.onEnter, e)
            if (card.onEnter.gainLost) gain(lostTotal - before)
            if (card.newCounters > 0) board.filter { it.creature && it.turn == turn }.forEach { addCounters(it, card.newCounters) }
            if (card.entersMinus > 0) minus(e, card.entersMinus)
            if (card.discover > 0) reveal(card.discover)
        }

        /** The creatures Niko exiled this turn, back at the end step (since 1.128). */
        val shardReturns = ArrayList<WinCard>()

        /**
         * Niko, Light of Hope (since 1.128): {2}, {T}: a nonlegendary creature of ours is exiled until the end step and the
         * Shards become copies of it. Used when the copies are worth more than the creature and Niko attacking: Shards
         * that were here at the start of the turn attack as copies (Hero of Bladehold, Hammers of Moradin, Skyhunter
         * Strike Force's lieutenant giving everyone one more melee), and every copy has the creature's
         * beginning-of-combat triggers (Nesting Dovehawk populating, which can copy a Shard copy for good). Returns the
         * mana it needs, paid once the turn's mana is known.
         */
        fun shardCopies(t: Int): Int {
            val niko = board.firstOrNull { it.card?.shardCopy == true && it.creature && it.tapped != t && it.stun == 0 && (it.turn < t || hasHaste(it)) } ?: return 0
            val shards = board.filter { it.shard && it.card == null }
            if (shards.isEmpty() || !canSpend(manaPool(), ManaOddsCalc.Cost(2, emptyList()))) return 0
            val ready = shards.count { it.turn < t }
            val open = life.count { it > 0 }
            val attackersNow = board.count { it.creature && it.turn < t && it !== niko }
            val commanderOut = board.any { it.card.leads() && !it.token }
            // What one copy (or the creature itself) adds: attacking, then what it does without attacking.
            fun attacks(c: WinCard, copies: Int): Int = c.power + (if (c.myriad) c.power * (open - 1) else 0) + (if (c.melee) open else 0) +
                (if (c.meleeOthers && (!c.meleeNeedsCommander || commanderOut)) open * (attackersNow + copies) else 0) +
                (if (c.battleCry) attackersNow + copies else 0) + c.onAttack.tokens * ((c.onAttack.token?.power ?: 1) + 1) +
                (if (c.combatDraw != 0) 2 else 0)
            fun stays(c: WinCard): Int = 5 * c.eachTurn.populate + 2 * c.eachTurn.tokens + (if (c.tokenEnterCounter) 1 else 0)
            val best = board.filter { it.creature && !it.token && !it.shard && it.card != null && !it.card!!.legendary && it !== niko }
                .maxByOrNull { e -> val c = e.card!!; ready * attacks(c, shards.size) + shards.size * stays(c) - (if (e.turn < t) attacks(c, 0) else 0) - stays(c) }
                ?: return 0
            val c = best.card!!
            val gain = ready * attacks(c, shards.size) + shards.size * stays(c) - (if (best.turn < t) attacks(c, 0) else 0) - stays(c)
            if (gain - (niko.power + niko.counters) < 2) return 0
            niko.tapped = t
            board.remove(best)
            best.source?.let { sources.remove(it) }
            board.filter { it.on === best }.forEach(::loose)
            best.gear.clear()
            shardReturns += c
            for (s in shards) {
                board.remove(s)
                board += Entry(c, s.turn, c.power, true, c.haste, c.double).also { e ->
                    e.token = true
                    e.shard = true
                    e.counters = s.counters
                }
            }
            return 2
        }

        /** The end step after Niko's ability: the copies are Shards again and the exiled creature returns (since 1.128). */
        fun endShardCopies() {
            for (e in board.filter { it.shard && it.card != null }) {
                board.remove(e)
                board += Entry(null, e.turn, 0, false, false, false, SHARD_TYPES, SHARD_SUBTYPES).also { s ->
                    s.shard = true
                    s.counters = e.counters
                }
            }
            val back = shardReturns.toList()
            shardReturns.clear()
            back.forEach { enter(it, cheated = true) }
        }

        /** Niko's Shard tokens: enchantments, which set off constellation (Archon of Sun's Grace). Since 1.128. */
        fun shards(n: Int) {
            if (n <= 0) return
            repeat(n) {
                val s = Entry(null, turn, 0, false, false, false, SHARD_TYPES, SHARD_SUBTYPES).apply { shard = true }
                board += s
                arrived(s)
            }
            tokenMade(n)
        }

        /**
         * Cascade and discover (since 1.55): cards from the top of the library until a nonland card with mana value
         * [most] or less, which is cast for free; the cards passed go to the bottom.
         */
        fun reveal(most: Int) {
            if (cascading > 6) return
            val i = (drawn until rest.size).firstOrNull { !rest[it].land && rest[it].manaValue <= most } ?: return
            val hit = rest.removeAt(i)
            val passed = rest.subList(drawn, i)
            val bottom = passed.toList()
            passed.clear()
            rest += bottom
            cascading++
            outOfExile = true; cast(hit).let { overrun += it }
            cascading--
        }

        fun manaPool(): List<Pair<Set<Char>, Int>> {
            if (f.landMore) landsTogether()
            val base = sources.filter { it.from <= turn && turn <= it.until && !it.creature }.map { it.colours to it.amount }.toMutableList()
            // Since 1.152: any colour from lands, and more from a rock with Kinnan.
            if (f.anyLands && board.any { b -> b.card?.anyLands == true && b.card!!.anyLandsNeed?.let { met(it, b) } != false }) {
                base.clear()
                for (s in sources) if (s.from <= turn && turn <= s.until && !s.creature) base += (if (board.any { it.source === s && it.isA("land") }) s.colours + own else s.colours) to s.amount
            }
            if (f.tapExtra) for (b in board) if (b.card?.tapExtra?.first == "nonland") for (e in board) if (!e.isA("land")) e.source?.takeIf { !it.creature && it.from <= turn && turn <= it.until }?.let { base += it.colours to 1 }
            // Five Hundred Year Diary ({U} for each Clue), Jaheira (tokens tap for {G}), Urza (artifacts tap for {U}),
            // Inspiring Statuary (artifacts pay generic mana). Since 1.55.
            if (!f.pool55) return base
            for (b in board) {
                val c = b.card ?: continue
                c.manaCount?.let { m ->
                    if (b.creature && (b.turn >= turn && !hasHaste(b) || b.tapped == turn) || c.land && (b.source?.from ?: Int.MAX_VALUE) > turn) return@let
                    if (m.need != null && !met(m.need, b)) return@let
                    val n = tally(m.count, b) - (if (b.source != null) c.mana.amount else 0) - m.cost
                    if (n > 0) base += m.colours to n
                }
                val (kind, colour) = c.manaPer ?: continue
                if (b.turn >= turn && c.mana.kind == ManaOddsCalc.Kind.ROCK) continue
                // Since 1.62: a mana creature (Elvish Archdruid) once it can tap, the rest of what it makes besides the
                // one it taps for as a mana creature; a land (Gaea's Cradle, Cabal Coffers) once it's untapped, less what
                // the ability costs.
                val dork = c.mana.kind == ManaOddsCalc.Kind.CREATURE && b.creature
                if (dork && b.turn >= turn && !hasHaste(b)) continue
                if (c.land && (b.source?.from ?: Int.MAX_VALUE) > turn) continue
                val n = when {
                    kind.startsWith(GRAVEYARD_KIND) -> graveyard.count { g -> g.creature && g.cost.pips.any { kind.last() in it } }
                    kind == "token" -> board.count { it.token && !it.creature && !manaToken(it) }
                    kind == "artifact" -> spareArtifacts()
                    else -> board.count { it.isA(kind) }
                } - (if (c.mana.kind == ManaOddsCalc.Kind.ROCK || c.land || dork) c.mana.amount else 0) - c.manaPerCost
                if (n > 0) base += setOf(colour) to n
            }
            if (board.any { it.card?.improvise == true }) spareArtifacts().takeIf { it > 0 }?.let { base += setOf('C') to it }
            // Since 1.142: one more for each Swamp tapped; twice as much from every permanent.
            for (b in board) b.card?.manaExtra?.let { (kind, colours) ->
                val only = b.card?.manaExtraOnly.orEmpty()
                for (e in board) if (kind == "permanent" || e.isA(kind)) e.source?.takeIf { it.from <= turn && turn <= it.until && !it.creature && (only.isEmpty() || if (only == "colorless") it.colours.none { c -> c != 'C' } else f.mainColour in it.colours) }?.let { base += colours.ifEmpty { it.colours } to 1 }
            }
            val times = board.fold(1) { n, b -> n * (b.card?.manaTimes ?: 1) }.coerceAtMost(27)
            if (times > 1) return base.map { (colours, n) -> colours to n * times }
            return base
        }

        /** Artifacts that tap for nothing else (Clues, Food, Mutagens, equipment…). */
        fun spareArtifacts() = board.count { it.isA("artifact") && !it.creature && it.source == null && !manaToken(it) }

        fun castKind(c: WinCard, kind: String?): Boolean = when (kind) {
            null, "" -> true
            CHOSEN -> f.mainType in c.subtypes
            "colorless" -> c.cost.pips.isEmpty()
            "nonartifact" -> !c.isKind("artifact")
            "historic" -> c.isKind("artifact") || c.legendary || c.isKind("saga")
            "noncreature" -> !c.creature
            "permanent" -> c.permanent
            "nonland" -> !c.land
            "nonlegendary" -> !c.legendary
            "legendary" -> c.legendary
            "instant or sorcery" -> !c.permanent && !c.land
            // Since 1.141: "Elf or Druid", "red creature", "with mana value 5 or greater".
            else -> when {
                '|' in kind -> kind.split('|').any { castKind(c, it) }
                '&' in kind -> kind.split('&').all { castKind(c, it) }
                kind.startsWith("mv:") -> c.manaValue >= kind.substring(3).toInt()
                kind.startsWith("power:") -> c.power >= kind.substring(6).toInt()
                else -> c.isKind(kind)
            }
        }

        /** A land from the hand or the graveyard onto the battlefield (On the Trail), with landfall. */
        fun landOnto(l: WinCard, tapped: Boolean) {
            val source = Source(l.mana.colours, l.mana.amount, if (tapped && board.none { it.card?.untapsLands == 1 }) turn + 1 else turn)
            sources += source
            val e = Entry(l, turn, 0, false, false, false).also { it.source = source }
            board += e
            landEntered(e)
        }

        fun gearPower(b: Entry): Pair<Int, Boolean> {
            var base = b.power + b.counters + (b.card?.powerPer?.let { count(it) } ?: 0) + (b.per?.let { count(it) } ?: 0)
            b.card?.grows?.let { all -> for (g in all) base += g.power * tally(g.count, b) }
            var plus = 0
            var double = b.double
            for (g in b.gear) {
                g.base?.let { base = maxOf(base, it) }
                plus += g.bonus
                g.gearGrow?.let { plus += it.power * tally(it.count, b) }
                plus += when (g.forEach) {
                    ForEach.COLOURS -> own.size
                    ForEach.HAND -> hand.size
                    ForEach.ARTIFACTS_ENCHANTMENTS -> board.count { it.card?.artifactOrEnchantment == true || it.isA("artifact") && !it.creature }
                    ForEach.ENCHANTMENTS -> board.count { it.card?.enchantment == true }
                    ForEach.ONE -> 1
                    null -> 0
                }
                double = double || g.grantsDouble
            }
            if (f.strikes && !double) double = (strikes[b] ?: teamStrike) > 1 || given(Word.DOUBLE, b) || f.triple && tripled(b)
            return base + plus + lordBonus(b) + emblemAnthem to double
        }

        // Since 1.148: who attacks, how hard, and what combat does to it.
        /** Whether a card gives [b] [word] now. */
        private fun given(word: Word, b: Entry): Boolean = times148(word, b, one = true) > 0

        private fun times148(word: Word, b: Entry, one: Boolean = false): Int {
            // A condition on power asks for the power again: without what cards give, so it can't go round.
            if (word !in f.words || giving) return 0
            giving = true
            var n = 0
            for (l in board) {
                val all = l.card?.gives ?: continue
                for (g in all) if (g.word == word && !g.gear && (if (g.who == null) l === b else fits(g.who, b, l)) && (g.need == null || lordMet(g.need, l))) n++
                if (one && n > 0) break
            }
            if (!one || n == 0) for (g in b.gear) for (x in g.gives) if (x.word == word && x.gear && (x.need == null || lordMet(x.need, b))) n++
            giving = false
            return n
        }

        private fun tripled(b: Entry) = b.card?.triple == true || (strikes[b] ?: 0) == 3 || teamStrike == 3 || given(Word.TRIPLE, b)

        private fun vigilant(b: Entry) = b.vigilant || b.card?.vigilance == true || given(Word.VIGILANCE, b)

        /** The combat damage a creature deals, and whether twice: its power, or its toughness when a card says so. */
        private fun hitPower(b: Entry): Pair<Int, Boolean> {
            val p = gearPower(b)
            if (!f.toughness) return p
            // One whose power grows has no toughness of its own to go by.
            val grown = b.card?.let { it.grows.isNotEmpty() || it.powerPer != null } == true || b.per != null
            val t = maxOf(if (grown) p.first else 0, b.toughness + b.counters + b.gear.sumOf { it.gearToughness } + emblemAnthem + toughBonus(b))
            return if (given(Word.TOUGHNESS, b) || t > p.first && given(Word.TOUGHER, b)) t to p.second else p
        }

        private fun toughBonus(b: Entry): Int = board.sumOf { l ->
            l.card?.toughLords?.sumOf { lord -> if ((lord.kind == null || lord.kind.split('|').any { k -> isKind(b, k) }) && !(lord.other && l === b)) lord.amount else 0 } ?: 0
        }

        /** Whether nothing keeps [b] home: defender, "can't attack unless …" and the like. */
        fun mayAttack(b: Entry): Boolean {
            if (!f.stays) return true
            val c = b.card
            if ((b.wall || c?.defender == true) && !noDefenders && b !in undefended && !given(Word.ATTACKS, b)) return false
            if (c != null && c.staysHome) {
                if (c.noAttack || c.restsAfter && b.lastAttack == turn - 1) return false
                if (c.attackNeed?.let { met(it, b) } == false) return false
            }
            return !given(Word.STAYS, b)
        }

        /** Whether [b] can attack this turn. */
        fun canHit(b: Entry) = (b.turn < turn || hasHaste(b)) && mayAttack(b)

        private fun newTurn148() {
            moreCombats.clear()
            spent.clear()
            attacksNow.clear()
            exertedNow.clear()
            firstNow.clear()
            strikes.clear()
            teamStrike = 0
            undefended.clear()
            noDefenders = false
        }

        /** The creatures that attack in this combat: all that can, or one alone when that does more. */
        private fun declare(t: Int): List<Entry> {
            var all = board.filter { b ->
                b.creature && b.tapped != t && b.stun == 0 && b.stunTurn != t && canHit(b) && !(inExtra && b.card?.noExtraAttack == true) &&
                    (combat == 1 || b !in spent && !(b.joins == t && b.turn == t && !b.haste)) && !(b.card?.newPlayers == true && (attacksNow[b] ?: 0) >= life.count { it > 0 })
            }
            if (f.stays) while (all.isNotEmpty()) {
                val ok = all.filter { b ->
                    val c = b.card ?: return@filter true
                    all.size > c.attackMates && !(c.notAlone && all.size == 1) && !(c.attackStronger && all.none { gearPower(it).first > gearPower(b).first })
                }
                if (ok.size == all.size) break
                all = ok
            }
            if (f.alone && all.size > 1) onlyOne(all)?.let { return listOf(it) }
            return all
        }

        /** The one that does more attacking alone than all of them together, if there is one. */
        private fun onlyOne(all: List<Entry>): Entry? {
            val most = life.maxOrNull() ?: return null
            fun hits(b: Entry, more: Int): Int {
                val (p, d) = hitPower(b)
                return minOf((p + overrun + (pumped[b] ?: 0) + more).coerceAtLeast(0) * (if (f.triple && tripled(b)) 3 else if (d) 2 else 1), most)
            }
            fun own(b: Entry) = b.card?.let { if (it.onAttack.any) value(it.onAttack, b).coerceAtLeast(0) else 0 } ?: 0
            val together = all.sumOf { hits(it, 0) + own(it) }
            val exalted = board.sumOf { it.card?.exalted ?: 0 }
            var best: Entry? = null
            var bestHits = together
            for (b in all) {
                if (b.card?.let { it.notAlone || it.attackMates > 0 || it.attackStronger } == true) continue
                var pump = exalted + times148(Word.EXALTED, b)
                var strike = false
                var rest = 0
                for (l in board) for (r in l.card?.reactions.orEmpty()) if (r.on == On.ALONE && fits(r.who, b, l)) for (a in r.does.all()) if (a.need == null || met(a.need!!, l)) {
                    pump += a.itPump + (if (l === b) a.selfPump else 0) + (if (a.amount?.gives == Gives.PUMP) amountOf(a.amount!!, b, b, 0) else 0) + a.itCounters
                    if (a.powerTimes == ON_IT) pump += hitPower(b).first
                    if (a.strike == ON_IT) strike = true
                    rest += 2 * a.draw + 3 * a.drainEach + a.drainOne + a.tokens + a.treasures + (if (a.extraCombat) together else 0)
                }
                val alone = hits(b, pump).let { if (strike && !hitPower(b).second) minOf(2 * it, most) else it } + own(b) + rest
                if (alone > bestHits) { best = b; bestHits = alone }
            }
            return best
        }

        /** What attacking sets off since 1.148: exalted, one alone, many together, and exerting. */
        private fun attack148(attackers: List<Entry>) {
            if (f.exerts) for (b in attackers) b.card?.exertDoes?.let { a ->
                // It stays tapped next turn, so it's for something worth that attack.
                if (b !in exertedNow && (b !in spent || value(a, b) >= hitPower(b).first)) {
                    exertedNow += b
                    act(a, b, b, attackers = attackers)
                }
            }
            if (f.alone && attackers.size == 1) {
                val b = attackers[0]
                (board.sumOf { it.card?.exalted ?: 0 } + times148(Word.EXALTED, b)).takeIf { it > 0 }?.let { pump(b, it) }
                react(On.ALONE, b, attackers = attackers)
            }
            if (f.many) for (l in board.toList()) for (m in l.card?.onMany.orEmpty()) {
                if (m.self && l !in attackers || (if (m.who == null) attackers.size else attackers.count { fits(m.who, it, l) }) < m.n) continue
                repeat(times(On.ATTACK, attackers.first(), l)) { act(m.does, l, l.takeIf { it in attackers }, attackers = attackers) }
            }
        }

        private fun untap(kind: Int, user: Entry?, who: Who?) {
            fun up(b: Entry) { spent.remove(b); if (b.tapped == turn) b.tapped = 0 }
            when (kind) {
                ON_IT -> (user?.on ?: user)?.let { up(it) }
                // In the board's order, so the same deck always gives the same answer (since 1.149).
                ON_BEST -> board.filter { it in spent }.maxByOrNull { b -> hitPower(b).let { (p, d) -> (p + (pumped[b] ?: 0)) * if (d) 2 else 1 } }?.let { up(it) }
                ON_ATTACKED -> spent.clear()
                ON_ALL -> board.forEach { if (it.creature) up(it) }
                ON_OTHERS -> board.forEach { if (it.creature && it !== user) up(it) }
                ON_KIND -> { user?.let { up(it) }; board.forEach { if (who != null && fits(who, it, user)) up(it) } }
            }
        }

        private fun effect148(a: Ability, user: Entry?) {
            val it = subject?.takeIf { e -> e in board } ?: user?.let { u -> u.on ?: u }
            if (combat > 0 && a.untap > 0) untap(a.untap, if (a.untap == ON_IT) it else user, a.untapWho)
            if (a.extraCombat) repeat(maxOf(1, a.extraTimes)) { _ -> moreCombats += Extra(a.untap, if (a.untap == ON_IT) it else user, a.untapWho) }
            when (a.strike) {
                ON_IT -> it?.let { b -> strikes[b] = maxOf(strikes[b] ?: 0, a.strikes) }
                ON_BEST -> board.filter { b -> b.creature && canHit(b) }.maxByOrNull { b -> gearPower(b).let { (p, d) -> if (d) p else 2 * p } }?.let { b -> strikes[b] = maxOf(strikes[b] ?: 0, a.strikes) }
                ON_ALL -> teamStrike = maxOf(teamStrike, a.strikes)
            }
            fun twice(b: Entry) = pump(b, (gearPower(b).first + (pumped[b] ?: 0)).coerceAtLeast(0))
            when (a.powerTimes) {
                ON_IT -> it?.let(::twice)
                ON_BEST -> board.filter { b -> b.creature && canHit(b) }.maxByOrNull { b -> gearPower(b).first + (pumped[b] ?: 0) }?.let(::twice)
                ON_ALL -> board.filter { b -> b.creature }.forEach(::twice)
            }
            when (a.freeDefender) {
                ON_IT -> user?.let { b -> undefended += b }
                ON_BEST -> board.filter { b -> b.creature && !mayAttack(b) && isKind(b, "defender") }.maxByOrNull { b -> hitPower(b).first }?.let { b -> undefended += b }
                ON_ALL -> noDefenders = true
            }
            if (a.wheel > 0) wheel(a)
        }

        /** What it would do for this turn's attack, or the cards a new hand has more. */
        private fun value148(a: Ability, user: Entry?): Int {
            fun hits(b: Entry) = if (b.creature && b.tapped != turn && canHit(b)) hitPower(b).let { (p, d) -> if (d) 2 * p else p } else 0
            var n = 0
            if (a.extraCombat) n += maxOf(1, a.extraTimes) * when (a.untap) {
                0 -> board.sumOf { if (vigilant(it)) hits(it) else 0 }
                ON_IT -> user?.let { hits(it.on ?: it) } ?: 0
                ON_BEST -> board.maxOfOrNull { hits(it) } ?: 0
                ON_OTHERS -> board.sumOf { if (it !== user) hits(it) else 0 }
                else -> board.sumOf { hits(it) }
            }
            if (a.strike > 0) {
                fun more(b: Entry) = hitPower(b).let { (p, d) -> if (hits(b) == 0) 0 else if (a.strikes == 3) (if (f.triple && tripled(b)) 0 else p) else if (d) 0 else p }
                n += when (a.strike) {
                    ON_IT -> user?.let { more(it.on ?: it) } ?: 0
                    ON_BEST -> board.maxOfOrNull { more(it) } ?: 0
                    else -> board.sumOf { more(it) }
                }
            }
            n += when (a.powerTimes) {
                0 -> 0
                ON_IT -> user?.let { hits(it.on ?: it) } ?: 0
                ON_BEST -> board.maxOfOrNull { hits(it) } ?: 0
                else -> board.sumOf { hits(it) }
            }
            if (a.freeDefender > 0) {
                fun kept(b: Entry) = if (b.creature && (b.turn < turn || hasHaste(b)) && b.tapped != turn && isKind(b, "defender") && !mayAttack(b)) hitPower(b).first.coerceAtLeast(0) else 0
                n += when (a.freeDefender) {
                    ON_IT -> user?.let(::kept) ?: 0
                    ON_BEST -> board.maxOfOrNull { kept(it) } ?: 0
                    else -> board.sumOf { kept(it) }
                }
            }
            if (a.wheel > 0) n += 2 * (wheelCards(a, hand.size) - hand.size)
            return n
        }

        private fun wheelCards(a: Ability, had: Int) = if (a.wheelDraw == AS_MANY) had else a.wheelDraw

        /** A new hand is for more cards than the one it takes (or as many, when discarding does something here). */
        private fun wheelPays(c: WinCard): Boolean {
            val had = hand.size - if (c in hand) 1 else 0
            val more = wheelCards(c.onEnter, had) - had
            return more >= 2 || c.combo || more >= 0 && c.onEnter.wheel == DISCARDED && had >= 3 && board.any { it.card?.let { p -> p.monument || p.discardToken > 0 } == true }
        }

        private fun wheel(a: Ability) {
            val had = hand.size
            val n = wheelCards(a, had)
            if (a.wheelMay && n <= had) return
            if (a.wheel == DISCARDED) discard(had) else {
                val back = hand + if (a.wheel == SHUFFLED) graveyard.toList() else emptyList()
                hand.clear()
                if (a.wheel == SHUFFLED) leftGraveyard(graveyard.toList())
                val library = (rest.subList(drawn, rest.size).toList() + back).shuffled(random)
                while (rest.size > drawn) rest.removeAt(rest.size - 1)
                rest += library
            }
            draw(n)
            if (a.wheelAll) life.indices.filter { life[it] > 0 }.forEach { oppDraw(it, n) }
        }

        /** An ability's discarded cards: one to spare, or the whole hand when it's worth less than what comes of it. */
        private fun canDiscard(a: Ability, user: Entry): Boolean = when (a.discardCost) {
            0 -> true
            ALL -> value(a, user) > 2 * hand.size || a.turn > 0 && hand.size <= 2
            else -> if (a.discardKind != null) discardOf(a.discardKind!!) != null else spareCard() != null
        }

        /** The card of a [kind] to discard for an ability: the least useful, in a deck that brings creatures back the best one it can't cast yet. */
        private fun discardOf(kind: String): WinCard? = hand.filter { castKind(it, kind) }.let { all ->
            (if (reanimator) all.filter { it.creature && it.manaValue > manaNow() + 1 }.maxByOrNull { worth(it) } else null) ?: all.minByOrNull { worth(it) + it.manaValue }
        }

        private fun payDiscard(a: Ability) {
            val c = a.discardKind?.let { discardOf(it) } ?: return if (a.discardCost > 0) { discard(a.discardCost); Unit } else Unit
            hand.remove(c)
            graveyard += c
            fresh += c
            discarded(c)
        }

        /** What the lords on the battlefield give this creature (since 1.55). */
        fun lordBonus(b: Entry): Int = chosenBonus(b) + if (!f.lords) 0 else board.sumOf { l ->
            l.card?.lords?.sumOf { lord ->
                val fits = if (lord.who != null) b.creature && fits(lord.who, b, l) else lord.kind == null || lord.kind.split('|').any { k -> if (k == "token") b.token else if (k == CHOSEN) b.isA(f.mainType) else if (k == "commander") b.card.leads() && !b.token else b.isA(k) }
                if (fits && !(lord.other && l === b) && (!lord.self || l === b) && (lord.need == null || lordMet(lord.need, l)))
                    lord.amount * (lord.per?.let { tally(it, if (it.tally == Tally.SHARED || it.tally == Tally.GEAR && it.other) b else l) } ?: 1) else 0
            } ?: 0
        }

        /** A lord's condition: "a creature with power 4 or greater" looks at the power without lords, so it can't go round. */
        private fun lordMet(need: Need, lord: Entry): Boolean {
            val before = lording
            lording = true
            return met(need, lord).also { lording = before }
        }

        /**
         * Renewed Solidarity (since 1.70): the creature type chosen is the one the deck's tokens share most; its creatures get
         * +1/+0, and at the end step each token of it that entered this turn is copied.
         */
        val chosenType: String? by lazy {
            (hand + rest + leaders).flatMap { c -> listOfNotNull(c.token, c.xToken) + c.effects().mapNotNull { it.token } }
                .flatMap { it.subtypes }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        }

        fun chosenBonus(b: Entry): Int {
            if (!f.chosenPump) return 0
            val kind = chosenType ?: return 0
            return if (b.creature && b.isA(kind)) board.sumOf { it.card?.chosenPump ?: 0 } else 0
        }

        fun copyNewTokens(t: Int) {
            val kind = chosenType ?: return
            repeat(board.count { it.card?.copyNewTokens == true }) {
                for (e in board.filter { it.token && it.creature && it.turn == t && it.isA(kind) }.toList()) {
                    token(e.power, TokenKind(e.power, e.types, e.subtypes, e.flying, e.per, toughness = e.toughness, toxic = e.toxic)).also { it.decayed = e.decayed }
                }
            }
        }

        /** The city's blessing: ten permanents once, kept for the rest of the game (since 1.61). */
        var blessing = false

        fun blessed(): Boolean {
            if (!blessing && board.size >= ASCEND) blessing = true
            return blessing
        }

        /** Haste from the creature, its gear, or another card ("creatures you control have haste", riot, Chainer…). */
        fun hasHaste(b: Entry) = b.haste || b.hasteNow || b.gear.any { it.grantsHaste } || f.yardHaste && graveyard.any { c -> c.yardHaste?.let { k -> board.any { it.isA(k) } } == true } || f.hasteFor && board.any { h ->
            when (val k = h.card?.hasteFor) {
                null -> false
                "creature" -> true
                "nontoken" -> !b.token
                "flying" -> b.flying
                "cheated" -> b.cheated
                else -> b.isA(k)
            }
        }

        /** Plays up to [turns] turns; the turn the game is won, or 0. */
        fun play(turns: Int): Int {
            // [round] is the turn that's reported; [t] also counts the extra turns taken in it (since 1.140).
            var round = 0
            var t = 0
            if (f.startsOut) hand.filter { it.startsOut }.forEach { hand.remove(it); enter(it, cheated = true) }
            while (t < turns + MAX_EXTRA) {
                inExtra = extraTurns > 0
                if (inExtra) extraTurns-- else if (round == turns) break else round++
                t++
                turn = t
                doomed = inExtra && dooms > 0
                if (doomed) dooms--
                late = false
                quick = false
                moreBeginnings = 0
                moreUpkeeps = if (f.upkeeps) board.sumOf { b -> b.card?.let { c -> c.upkeepsMore + (if (c.upkeepUntapped && b in spent) 1 else 0) } ?: 0 } else 0
                life.copyInto(lifeThen)
                hitNow.fill(false)
                // Only our own turns' spells are known: none brings the night, two or more the day (since 1.143).
                if (f.dayNight && dayNight != 0) if (dayNight == DAY && spells == 0) becomes(NIGHT) else if (dayNight == NIGHT && spells >= 2) becomes(DAY)
                timesDone.clear()
                spells = 0
                overrun = 0
                doubleFor.clear()
                discardsThisTurn = 0
                leaveDrawn = false
                graveyardCasts = 0
                fresh.clear()
                leftThisTurn = false
                equipFreeUsed = false
                if (f.combat148) newTurn148()
                attackedWith = 0
                diedNow = 0
                gainedNow = 0
                lostNow = 0
                infectNow = false
                pumped.clear()
                subject = null
                bestTrigger = null
                bestTriggerWorth = 0
                animateNow = 0
                // Lands entering this turn start with none of Lotus Cobra's mana made (since 1.124).
                landfallManaNow = 0
                // Creature lands turn back into lands (since 1.124).
                manlands.forEach { it.creature = false; it.power = 0 }
                manlands.clear()
                newTurn()
                if (f.bounce) sources.removeAll { it.until < t && board.none { b -> b.source === it } }
                board.forEach { e -> e.card?.creatureFromGraveyard?.takeIf { it > 0 }?.let { e.creature = graveyard.size >= it } }
                // Depletion lands without counters left, and the lands sacrificed to Lotus Field, go (since 1.69).
                board.filter { e -> e.source?.let { it.until < t } == true }.forEach { sacrificed(it) }
                // A stun counter comes off instead of untapping (Baloth Prime).
                board.filter { it.stun > 0 && it.turn < t }.forEach { it.stun--; it.stunTurn = t }
                // This turn's mana can already pay for the upkeep's "you may pay" (since 1.140).
                pool = manaPool()
                val untapped = pool.sumOf { it.second }
                upkeep(again = false)?.let { return if (it) round else 0 }
                while (moreUpkeeps > 0) { moreUpkeeps--; upkeep(again = true)?.let { return if (it) round else 0 } }
                firstOfDrawStep = true
                draw((if (f.lifeCards && board.any { it.card?.skipDraw == true }) 0 else 1) + board.sumOf { (it.card?.drawTurn ?: 0) + (it.card?.eachDrawStep ?: 0) })
                firstOfDrawStep = false
                board.toList().forEach { b -> b.card?.let { c -> c.scaled.filter { it.turn && it.what == Effect.DRAW }.forEach { scaled(it) } } }
                board.toList().forEach { b -> b.card?.takeIf { it.fetchTurn }?.fetchKind?.let { fetch(it) } }
                // Sagas get a lore counter after the draw step (since 1.69).
                for (e in board.filter { it.card?.chapters?.isNotEmpty() == true && it.turn < t }.toList()) chapter(e, t - e.turn)
                // Niko (since 1.128): Shards become copies of a creature before combat, paid from this turn's mana below,
                // so their beginning-of-combat triggers (Nesting Dovehawk's populate) go with the rest.
                val shardSpent = if (f.shardCopies) shardCopies(t) else 0
                if (f.eachTurn) board.toList().forEach { b -> b.card?.let { c -> if (c.eachTurn.any) repeat(ownTimes(b)) { use(c.eachTurn, b) } } }
                // Paradigm (since 1.55): a free copy of each one that has resolved, at the beginning of the first main phase.
                for (c in paradigms.toList()) cast(c, copy = true).let { overrun += it }
                // Maze's End goes first, so it can come back as this turn's land.
                // Paid again from this turn's pool once the land is down (its own {C} is gone with it).
                var mazeSpent = 0
                if (mazeDeck) maze(manaPool())?.let { mazeSpent = 3 }
                if (byMaze) return round
                landDrops = 1 + board.sumOf { it.card?.extraLands ?: 0 } +
                    board.count { e -> e.card?.stationLands?.let { e.charge >= it } == true }
                playLand()
                // Lotus Cobra (since 1.124): the mana the lands that enter this turn make comes with them.
                val early = untapped - pool.sumOf { it.second }
                pool = extraLands(manaPool()) + chapterMana
                if (early > 0) pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(early, emptyList())) ?: emptyList()
                chapterMana.clear()
                val had = if (f.pain) pool.sumOf { it.second } else 0
                // An ability a chapter grants (Urza's Saga's Construct): its cost and the Saga's own mana for its {T}.
                for ((a, e) in granted) if (e in board) ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(a.cost.generic + 1, a.cost.pips))?.let { pool = it; use(a, e) }
                granted.clear()
                if (mazeSpent > 0) pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(mazeSpent, emptyList())) ?: emptyList()
                if (shardSpent > 0) pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(shardSpent, emptyList())) ?: emptyList()
                // With Amulet of Vigor and the like it comes in untapped and can go again.
                if (mazeDeck && mazeSpent > 0) maze(pool)?.let { pool = it }
                if (byMaze) return round
                instantsCast = 0
                // With a "first spell each turn" trigger, the biggest spell goes first: an X spell with all the mana
                // when that's bigger (since 1.54).
                val bigX = if (firstSpellTrigger) xSpell(pool) else null
                val biggest = if (bigX == null) 0 else (hand + command).filter { !it.land && canSpend(pool, costOf(it)) && !it.xBurn }.maxOfOrNull { it.manaValue } ?: 0
                if (bigX != null && bigX.second >= 2 && bigX.first.manaValue + bigX.second > biggest) {
                    spend(pool, costOf(bigX.first))
                    burnAll()
                    cast(bigX.first, x = bigX.second)
                    pool = emptyList()
                    if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                } else if (firstSpellTrigger) {
                    for (c in (hand + command).filter { !it.land && !it.xBurn }.sortedByDescending { it.manaValue }) {
                        val left = spend(pool, costOf(c), c.manaValue) ?: continue
                        pool = left
                        cast(c).let { overrun += it }
                        break
                    }
                }
                for (c in handSides().filter { it.mana.kind in RAMP_KINDS && !holding(it) && sacrificeReady(it) }.sortedBy { it.manaValue }) {
                    if (!held(c) || !sacrificeReady(c)) continue
                    val full = kickedLeft(c)
                    pool = full ?: spend(pool, costOf(c), c.manaValue) ?: continue
                    cast(c, kick = full != null)
                }
                comboTurn(round, turns)?.let { return it }
                // An X spell that finishes the opponents goes first (since 1.54).
                xSpell(pool)?.let { (c, x) ->
                    val copies = if (board.any { it.card?.copiesFirst == true } && instantsCast == 0) 2 else 1
                    if (if (c.xOne > 0) xKills(c, x) >= life.count { it > 0 } else x * copies >= (life.filter { it > 0 }.maxOrNull() ?: 0)) {
                        burnAll()
                        cast(c, x = x)
                        pool = emptyList()
                        if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                    }
                }
                if (f.ways) pool = waysFirst(pool)
                // Main phase: everything that helps, the most expensive first; the commander before the rest. The
                // mana only goes down, so one pass is enough unless a card drew more or brought a new trigger.
                castMain()
                freeEach()
                if (f.graveyardCasts) pool = fromGraveyard(pool)
                if (f.ways) pool = waysLater(pool)
                if (f.halves) pool = halvesLater(pool)
                // Since 1.69: Soul Immolation, Mizzix's Mastery.
                pool = blightX(pool)
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                pool = mizzix(pool)
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                // With spell triggers, rituals left are cast for them; their mana goes on to what follows (since 1.62).
                if (f.rituals && spellTriggers) for (r in hand.filter { it.ritual.isNotEmpty() && sacrificeReady(it) && ritualOf(it).sumOf { m -> m.second } >= it.manaValue }.toList()) {
                    pool = (spend(pool, costOf(r), r.manaValue) ?: continue) + ritualOf(r)
                    cast(r)
                }
                pool = extraLands(pool)
                // A Siege bringing out a creature with mana value X or less, X the mana left (Invasion of Ikoria; since 1.63).
                if (f.xCreature) hand.firstOrNull { it.xCreature != null }?.let { c ->
                    val left = ManaOddsCalc.pay(pool + treasurePool(), costOf(c)) ?: return@let
                    val x = left.sumOf { it.second }
                    val found = xCreatureTarget(c, x)?.takeIf { worth(it) >= 4 } ?: return@let
                    burnAll()
                    cast(c, x = x)
                    pool = emptyList()
                    if (found in graveyard) leftGraveyard(listOf(found)) else rest.removeAt((drawn until rest.size).first { rest[it] === found })
                    enter(found, cheated = true)
                }
                // What's left of the mana goes into an X spell (since 1.54), or one making tokens (since 1.55).
                for (tokens in if (f.xTokens) listOf(false, true) else listOf(false)) xSpell(pool, tokens)?.takeIf { if (it.first.xOne > 0) xWorth(it.first, it.second) else it.second >= (if (tokens) 2 else 3) }?.let { (c, x) ->
                    burnAll()
                    cast(c, x = x)
                    pool = emptyList()
                    if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                }
                if (f.planeswalkers) pool = loyalty(pool)
                if (f.abilities) pool = abilities(pool)
                if (f.sneak) pool = sneakAttack(pool)
                pool = equip(pool)
                if (f.clamps) pool = clamp(pool)
                if (f.abilities) pool = landAbilities(pool)
                if (f.ways || f.classes || f.rise) pool = waysLast(pool)
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                // A combo finished during the main phase (a tutor, a draw, cascade, a reanimation) counts this turn,
                // not at next turn's check.
                comboTurn(round, turns)?.let { return it }
                // The cards on the battlefield (not lands or plain tokens), looked through by what follows (since 1.55).
                val live = board.filter { it.card != null && !it.card!!.land }
                for (b in live) {
                    val c = b.card ?: continue
                    // Since 1.62: upkeep triggers of a card that came in this turn wait for the next upkeep; combat and end
                    // step ones go this turn, with what they do besides damage and tokens.
                    if (b.turn == t && c.earlyTrigger && !c.lateTrigger && !c.tapTurn) continue
                    if (b.turn == t && c.lateTrigger && !c.earlyTrigger) {
                        if (c.eachTurn.any) repeat(ownTimes(b)) { use(c.eachTurn, b) }
                        draw(c.drawLate)
                    }
                    repeat(ownTimes(b)) { each(c.drainTurn, 3, c); one(c.oneTurn, 3, c) }
                    // Quintorius, Loremaster: its token needs such a card in the graveyard to exile.
                    val need = c.tokensNeed
                    if (c.tokensTurn > 0 && (need == null || graveyard.any { g -> g.permanent.not() || (!g.creature && !g.land) }.also { ok ->
                            if (ok) leftGraveyard(listOf(graveyard.first { g -> !g.creature && !g.land }))
                        })
                    ) tokens(c.tokensTurnCount, c.tokensTurn, c.token)
                    makeAll(c.madeTurn)
                    c.scaled.filter { it.turn && it.what != Effect.DRAW }.forEach { scaled(it) }
                }
                // Crackling Perimeter: the Gates not needed for mana deal 1 damage each (since 1.54).
                if (mazeDeck && board.any { it.card?.gatePing == true }) {
                    val n = minOf(count("gate"), pool.sumOf { it.second })
                    each(n, 2)
                    pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(n, emptyList())) ?: pool
                }
                // With Mirkwood Bats or Marionette Master: Treasures, Food and Maps sacrificed (since 1.61).
                if (f.sacrificePayoffs) pool = sacrificeForPayoffs(pool)
                // Mutagens and Clues with the mana left, Shimmer Dragon's draws (since 1.55); Landers too (since 1.124).
                if (f.landers) pool = useLanders(pool)
                if (f.mutagens) pool = useMutagens(pool)
                if (f.clues) pool = crackClues(pool)
                if (f.drawnBonus && board.any { it.card?.tapTwoDraw == true }) draw(minOf(4, spareArtifacts() / 2))
                sacrificeForValue(t)
                // Tangletrove Kelp's Clues and Cyberdrive Awakener's artifacts attack as creatures this turn.
                val kelp = if (!f.animate) 0 else board.mapNotNull { it.card?.animateClues?.takeIf { n -> n > 0 } }.maxOrNull() ?: 0
                val animated = if (!f.animate) emptyList() else board.filter { e ->
                    !e.creature && e.isA("artifact") && !e.isA("land") && e.turn < t && (kelp > 0 && e.art == "clue" || animateNow > 0 && e.source == null && !manaToken(e))
                }
                animated.forEach { it.creature = true; it.power = if (kelp > 0 && it.art == "clue") kelp else animateNow }
                // Creature lands (since 1.124): the mana left over makes them creatures for the turn, one more generic
                // than their cost (their own mana is already in the pool).
                for (e in board.filter { it.card?.manland != null && it.turn < t && it.tapped != t }) {
                    val (cost, power) = e.card!!.manland!!
                    pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(cost.generic + 1, cost.pips)) ?: continue
                    e.creature = true
                    e.power = power
                    manlands += e
                }
                if (f.gates) for (b in board.toList()) b.card?.let { c -> repeat(ownTimes(b)) { use(c.onCombat, b) } }
                station(t)
                val crewed = crew(t)
                // Since 1.134: The Warring Triad is a creature only with eight cards in the graveyard.
                board.forEach { e -> e.card?.creatureFromGraveyard?.takeIf { it > 0 }?.let { e.creature = graveyard.size >= it } }
                if (f.ninjutsu) ninjutsu(t)
                val drawnThen = drawn
                val handThen = hand.size
                val poolThen = pool.sumOf { it.second }
                val tokensThen = board.count { manaToken(it) }
                fleeting = 0
                val fought = fight(t, live)
                // Mana that isn't kept is gone after combat, as far as it wasn't used in it.
                minOf(fleeting, pool.sumOf { it.second } - poolThen).takeIf { it > 0 }?.let { pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(it, emptyList())) ?: pool }
                animated.forEach { it.creature = false; it.power = 0 }
                crewed.forEach { it.creature = false }
                if (fought == null) return if (dead()) 0 else round
                if (f.tapLater || f.alone) pool = tapEach(pool, after = true)
                if (f.exerts) for (b in exertedNow) if (b in board && b in spent) b.stun = maxOf(b.stun, 1)
                // Since 1.149: steps added after combat, then the second main phase, when combat gave it something to do.
                while (moreUpkeeps > 0) { moreUpkeeps--; upkeep(again = true)?.let { return if (it) round else 0 } }
                if (moreBeginnings > 0) beginAgain()?.let { return if (it) round else 0 }
                if (f.afterCombat) for (b in live) if (b in board) b.card?.let { c -> if (c.postCombat.any) repeat(ownTimes(b)) { use(c.postCombat, b) } }
                late = true
                if (drawn != drawnThen || hand.size > handThen || pool.sumOf { it.second } > poolThen || board.count { manaToken(it) } > tokensThen || f.waits || f.doom && hand.any { it.onEnter.doom }) {
                    secondMain()
                    if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                    comboTurn(round, turns)?.let { return it }
                }
                while (moreBeginnings > 0) {
                    beginAgain()?.let { return if (it) round else 0 }
                    quick = true
                    secondMain()
                    if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                }
                // Then Sneak Attack's creatures go and end-step draws
                // (since 1.55).
                if (f.afterCombat) {
                    board.filter { it.sacrificeAtEnd }.forEach { e -> board.remove(e); e.source?.let { sources.remove(it) }; left(e, artifact = "Artifact" in e.types) }
                    // U.S.S. Farragut's creature goes to the bottom of the library, which draws a card (since 1.124).
                    board.filter { it.bottomAtEnd }.forEach { e ->
                        board.remove(e)
                        e.source?.let { sources.remove(it) }
                        e.self?.let { c -> rest += c }
                        draw(1)
                    }
                    if (tokensThisTurn) draw(live.count { it.card?.endDrawIfToken == true })
                }
                if (f.pain) painful(had, minOf(had, pool.sumOf { it.second }))
                // Since 1.152: the mana left untaps a Mana Vault.
                if (f.onceStays) for (b in board) if (b.usedUp && b.card!!.onceUntap > 0) ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(b.card!!.onceUntap, emptyList()))?.let { pool = it; b.usedUp = false }
                if (f.winLife) for (b in board.toList()) b.card?.let { c ->
                    if (c.winEnd && c.winLife?.let { met(it, b) } == true) { byCombo = true; return round }
                    if (c.fellLife != null && b.creature && (b.turn < t || hasHaste(b)) && met(c.fellLife!!, b)) life.indices.maxByOrNull { life[it] }?.let { life[it] = 0; knockout = true }
                }
                if (f.gates || f.lifeSteps) for (b in board.toList()) b.card?.let { c -> repeat(ownTimes(b)) { use(c.onEndStep, b) } }
                if (f.rise) rise(On152.END)
                // Since 1.152: lands left untapped make Treasures; what the opponents lost, once more.
                if (f.landTreasures && board.any { it.card?.landTreasures == true }) treasures(minOf(pool.sumOf { it.second } - board.count { it.treasure }, board.count { it.isA("land") && it.tapped != turn }).coerceAtLeast(0))
                if (f.lossAgain) repeat(board.count { it.card?.lossAgain == true }) {
                    for (i in life.indices) (lifeThen[i] - life[i]).takeIf { it > 0 && life[i] > 0 }?.let { n -> life[i] -= n; dealt[3] += n.toLong(); lost(n) }
                }
                if (monarch == US) draw(1)
                if (f.lifeCards) board.mapNotNull { it.card?.lifeCards }.maxOrNull()?.let { most ->
                    while (hand.size < most && drawn < rest.size && canPayLife(1)) { lose(1); drawOne() }
                }
                if (f.ways) waysEnd()
                // The end step (since 1.134): Gau's damage when a card left the graveyard; Braids sacrificing a spare permanent.
                if (leftThisTurn) board.filter { it.card?.endPowerDamage == true }.forEach { each(gearPower(it).first, 3) }
                for (b in board.filter { it.card?.braids == true }) {
                    val spare = board.filter { it.token && !it.card.leads() }.minByOrNull { sacrificeLoss(it) }
                        ?: board.filter { it.isA("land") }.takeIf { it.size >= 7 }?.firstOrNull { it.source?.colours?.size == 1 }
                        ?: break
                    sacrificed(spare)
                    val open = life.count { it > 0 }
                    each(2, 3)
                    draw(open)
                }
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                // Niko's Shards turn back into Shards (keeping their counters) and the creature it exiled returns (since 1.128).
                if (shardReturns.isNotEmpty() || board.any { it.shard && it.card != null }) endShardCopies()
                // The end step (since 1.70): Renewed Solidarity's copies; with Wilderness Reclamation the lands untap for Clues
                // and abilities without {T}.
                if (board.any { it.card?.copyNewTokens == true }) copyNewTokens(t)
                if (f.depths) thaw()
                if (laterBack.isNotEmpty()) laterBack.toList().let { all -> laterBack.clear(); for (c in all) if (board.size < MAX_BOARD) enter(c, cheated = true) }
                if (board.any { it.card?.untapLandsEnd == true }) {
                    var lands: List<Pair<Set<Char>, Int>> = board.filter { it.isA("land") }.mapNotNull { e -> e.source?.takeIf { it.from <= t && t <= it.until } }
                        .map { it.colours to it.amount }
                    if (f.clues) lands = crackClues(lands)
                    if (f.abilities) abilities(lands, taps = false)
                }
                if (f.freeSac) sacrificeForDeaths()
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                // Since 1.149: an end step more; the turn that loses the game; down to seven cards.
                if (f.endsMore) repeat(minOf(board.sumOf { it.card?.endsMore ?: 0 }, 1)) { endAgain() }
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
                if (doomed && !cantLose()) return 0
                endLent()
                trim()
                // The opponents' turns: their draw steps with Howling Mine and the like, and what that sets off.
                if (extraTurns == 0 && round < turns) opponentTurns()
                if (life.all { it <= 0 } || dead()) return if (dead()) 0 else round
            }
            return 0
        }

        /** The turn a combo that's ready wins (0: none that's still played), or null when there's none. */
        private fun comboTurn(round: Int, turns: Int): Int? = when (comboReady(potential(pool))) {
            ComboKind.WINS, ComboKind.LOOP -> { byCombo = true; round }
            // Endless tokens attack and win the turn after.
            ComboKind.TOKENS -> { byCombo = true; if (extraTurns > 0) round else if (round < turns) round + 1 else 0 }
            null -> null
        }

        /** An upkeep, [again] when it isn't the turn's first (since 1.149). True when it wins the game, false when it's lost. */
        private fun upkeep(again: Boolean): Boolean? {
            // The upkeep (since 1.55): Mechanized Production and Hellkite Tyrant win; Walking Archive; "each upkeep".
            if (f.eachUpkeep) for (m in board.filter { it.card?.mechanized == true }.toList()) {
                val kind = board.filter { it.art != null }.groupingBy { it.art!! }.eachCount().maxByOrNull { it.value }?.key ?: continue
                make(kind, 1)
                if (board.count { it.art == kind } >= 8) { byCombo = true; return true }
            }
            // Since 1.146: enough life wins.
            if (f.winLife && board.any { b -> (again || b.turn < turn) && b.card?.let { c -> !c.winEnd && c.winLife?.let { met(it, b) } == true } == true }) { byCombo = true; return true }
            if (f.rise) rise(On152.UPKEEP)
            if (f.gates || f.lifeSteps) for (b in board.filter { again || it.turn < turn }.toList()) b.card?.let { c -> repeat(ownTimes(b)) { use(c.onUpkeep, b) } }
            if (dead()) return false
            if (f.eachUpkeep) {
                board.mapNotNull { it.card?.artifactWin?.takeIf { w -> w > 0 } }.minOrNull()?.let { if (count("artifact") >= it) { byCombo = true; return true } }
                board.filter { it.card?.eachUpkeepDraws == true }.sumOf { it.counters }.takeIf { it > 0 }?.let { draw(it) }
                board.toList().forEach { b -> b.card?.let { if (it.eachUpkeep.any) use(it.eachUpkeep, b) } }
            }
            if (f.ways) suspended()
            if (again) stepAgain(UPKEEP)
            if (initiative) venture(under = true)
            return if (dead()) false else if (life.all { it <= 0 }) true else null
        }

        /** What the main phase casts: everything that helps, the most expensive first; then what lets a big hand stay. */
        private fun castMain() {
            castAll()
            if (!f.handMax || quick || hand.size <= HAND_SIZE + 1 || handMost() > hand.size) return
            val c = hand.filter { it.permanent && !it.land && (it.noHandMax || it.handMore > 0 || it.handMax > HAND_SIZE) && !holding(it) }.minByOrNull { it.manaValue } ?: return
            pool = spend(pool, costOf(c), c.manaValue) ?: return
            cast(c)
        }

        private fun castAll() {
            if (f.spellLands) spellSides(pool)
            freeEach()
            var options = mainOptions()
            var i = 0
            while (i < options.size) {
                val c = options[i]
                if (c.onEnter.wheel > 0 && !wheelPays(c)) {
                    i++
                    continue
                }
                val here = held(c)
                val full = if (here) kickedLeft(c) else null
                var left = full ?: if (here && (!c.kickOnly || spellTriggers)) spend(pool, costOf(c), c.manaValue) else null
                // A ritual when its mana pays for it (since 1.62).
                if (left == null && f.rituals && here && !c.kickOnly) ritualFor(pool, c)?.let { p ->
                    pool = p
                    left = spend(p, costOf(c), c.manaValue)
                }
                // Since 1.153: mana for life, cards and counters.
                if (left == null && f.manaFor && here && !c.kickOnly) fundFor(pool, c)?.let { p ->
                    pool = p
                    left = spend(p, costOf(c), c.manaValue)
                }
                if (left == null) {
                    i++
                    continue
                }
                pool = left
                val before = hand.size
                val triggers = spellTriggers to creatureTriggers
                cast(c, kick = full != null).let { overrun += it }
                pool = extraLands(pool)
                if (c.side2 && c.front!!.half == Half.ADVENTURE) fromAside(c.front!!.manaValue)
                if (hand.size >= before || triggers != (spellTriggers to creatureTriggers)) {
                    options = mainOptions()
                    i = 0
                } else {
                    i++
                }
            }
        }

        // Since 1.149: the turn after combat.

        /** What turn-by-turn effects of one step do when that step comes again. */
        private fun stepAgain(step: Int) {
            for (b in board.toList()) b.card?.takeIf { it.steps == step && b in board }?.let { c ->
                repeat(ownTimes(b)) {
                    if (c.eachTurn.any) use(c.eachTurn, b)
                    each(c.drainTurn, 3, c)
                    one(c.oneTurn, 3, c)
                }
                draw(c.drawTurn)
                if (c.tokensTurn > 0 && c.tokensNeed == null) tokens(c.tokensTurnCount, c.tokensTurn, c.token)
                makeAll(c.madeTurn)
                c.scaled.filter { it.turn }.forEach { scaled(it) }
            }
        }

        /** A beginning phase more: everything untaps, an upkeep and a draw step. As [upkeep]. */
        private fun beginAgain(): Boolean? {
            moreBeginnings--
            val untapped = if (f.upkeeps) board.count { it.card?.upkeepUntapped == true && it in spent } else 0
            spent.clear()
            board.forEach { it.tapped = 0 }
            pool = manaPool()
            repeat(1 + untapped) { upkeep(again = true)?.let { return it } }
            firstOfDrawStep = true
            draw((if (f.lifeCards && board.any { it.card?.skipDraw == true }) 0 else 1) + board.sumOf { it.card?.eachDrawStep ?: 0 })
            firstOfDrawStep = false
            stepAgain(DRAW_STEP)
            return if (dead()) false else if (life.all { it <= 0 }) true else null
        }

        private fun endAgain() {
            for (b in board.toList()) b.card?.let { c -> if (c.onEndStep.any || c.onEndStep.loses) repeat(ownTimes(b)) { use(c.onEndStep, b) } }
            if (monarch == US) draw(1)
            stepAgain(END_STEP)
        }

        /**
         * The main phase after combat: a land still to play, what the cards drawn and the mana made in combat bring, and the
         * cards that waited for it. No equipping, and nothing that only helps an attack.
         */
        private fun secondMain() {
            if (!quick) pool = extraLands(pool)
            castMain()
            if (!quick) {
                freeEach()
                if (f.graveyardCasts) pool = fromGraveyard(pool)
                if (f.ways) pool = waysLater(pool)
                if (f.halves) pool = halvesLater(pool)
                pool = extraLands(pool)
                for (tokens in if (f.xTokens) listOf(false, true) else listOf(false)) xSpell(pool, tokens)?.let { (c, x) ->
                    if (c.xOne > 0 && !xWorth(c, x)) return@let
                    if (c.xOne == 0 && x < (if (tokens) 2 else 3) && (tokens || x < (life.maxOrNull() ?: 0))) return@let
                    burnAll()
                    cast(c, x = x)
                    pool = emptyList()
                }
                if (f.planeswalkers) pool = loyalty(pool)
            }
            if (f.abilities) {
                pool = abilities(pool, taps = false)
                pool = tapEach(pool, after = true)
            }
            if (f.clues) pool = crackClues(pool)
        }

        /** Whether a card is better cast after combat: what it asks for isn't there yet, and something is going to attack. */
        private fun waitsNow(c: WinCard): Boolean = !(c.creature && c.haste) && c.onEnter.parts.none { p -> p.need?.let { met(it, null) } == true } &&
            board.any { it.creature && it.tapped != turn && it.stun == 0 && canHit(it) && hitPower(it).first > 0 }

        /** Discards down to the maximum hand size, what's least useful first. */
        private fun trim() {
            if (hand.size <= 2) return
            val most = handMost()
            while (hand.size > most) {
                val soon = sources.count { !it.creature } + 2
                val lands = hand.count { it.land }
                val c = hand.minBy { keepWorth(it, soon, lands) }
                hand.remove(c)
                graveyard += c
                fresh += c
                discarded(c)
            }
        }

        private fun handMost(): Int {
            if (handFree || handFreeTurn == turn) return Int.MAX_VALUE
            var most = HAND_SIZE
            var more = 0
            for (b in board) b.card?.let { c ->
                if (c.noHandMax && c.noHandNeed?.let { met(it, b) } != false) return Int.MAX_VALUE
                if (c.handMax > 0) most = c.handMax
                more += c.handMore
            }
            return (most + more).coerceAtLeast(0)
        }

        private fun keepWorth(c: WinCard, soon: Int, lands: Int): Int = when {
            c.combo -> 1000
            c.noHandMax || c.handMore > 0 -> 70
            // Enough lands for the turns to come.
            c.land -> if (lands <= 1) 60 else if (lands == 2 && sources.size < 7) 40 else 5
            reanimator && c.creature && c.manaValue > soon -> -worth(c)
            c.flashbackCost != null -> 3
            c.pumpSpell || c.xBurn || c.xLast || c.ritual.isNotEmpty() -> 15
            !useful(c, spellTriggers, creatureTriggers, fodder) -> 0
            else -> 20 + minOf(3 * c.manaValue + worth(c), 40) - (if (c.manaValue > soon) 8 * (c.manaValue - soon) else 0)
        }

        private fun cantLose() = f.noLose && board.any { it.card?.cantLose == true }

        /**
         * Whether an extra turn that loses the game at its end is worth it: the creatures there are finish everyone, in this
         * turn's attack if it's still to come and the next one (a tenth less than they should), or the game can't be lost.
         */
        private fun doomPays(): Boolean {
            if (cantLose()) return true
            val left = life.copyOf()
            fun attack(who: List<Entry>) {
                for (p in who.map { b -> hitPower(b).let { (p, d) -> (if (f.triple && tripled(b)) 3 * p else if (d) 2 * p else p) * 9 / 10 } }.sortedByDescending { it }) {
                    if (p <= 0) return
                    val open = left.indices.filter { left[it] > 0 }
                    if (open.isEmpty()) return
                    val i = open.filter { left[it] <= p }.maxByOrNull { left[it] } ?: open.minBy { left[it] }
                    left[i] -= p
                }
            }
            if (!late) attack(board.filter { it.creature && it.tapped != turn && it.stun == 0 && canHit(it) })
            attack(board.filter { it.creature && it.stun == 0 && mayAttack(it) && !it.sacrificeAtEnd && !it.decayed && it.card?.noExtraAttack != true })
            return left.all { it <= 0 }
        }

        // The monarch, the initiative and dungeons.

        private fun effect149(a: Ability) {
            if (a.crownThem) {
                life.indices.filter { life[it] > 0 }.minByOrNull { life[it] }?.let { monarch = it }
                if (a.crownLate) noCrown = turn
            }
            if (a.crown) crowned()
            if (a.initiative) {
                initiative = true
                fire(Event.INITIATIVE)
                venture(under = true)
            }
            repeat(a.venture) { venture(under = false) }
            moreBeginnings = minOf(moreBeginnings + a.beginMore, 5)
            moreUpkeeps += a.upkeepMore
            if (a.handFree == 1) handFree = true else if (a.handFree == 2) handFreeTurn = turn
        }

        private fun value149(a: Ability): Int = (if (a.crown && monarch != US && noCrown != turn) 8 else 0) + (if (a.initiative) (if (initiative) 5 else 9) else 0) + 3 * a.venture +
            6 * a.beginMore + 2 * a.upkeepMore + (if (a.handFree > 0 && !handFree) 1 else 0)

        private fun fire(e: Event) {
            for (b in board.toList()) b.card?.events?.forEach { (on, does) -> if (on == e) repeat(ownTimes(b)) { use(does, b) } }
        }

        private fun crowned() {
            if (noCrown == turn || monarch == US) return
            monarch = US
            fire(Event.CROWN)
        }

        /**
         * The next room: of the dungeon we're in, else the first one of the Undercity ([under]) or of Lost Mine of
         * Phandelver. The way through is the one that does most here.
         */
        private fun venture(under: Boolean) {
            if (venturing > 8) return
            venturing++
            val city = undercity > 0 || mine == 0 && under
            if (city) undercity = nextInCity() else mine = if (mine == 0) 1 else if (mine == 1) (if (board.count { it.creature } < 2) 2 else 3) else if (mine <= 3) 4 else 5
            fire(Event.VENTURE)
            val times = 1 + board.count { it.card?.roomsTwice == true && (it.creature || leaders.any { l -> board.any { b -> b.card === l } }) }
            repeat(times) { if (city) cityRoom(undercity) else mineRoom(mine) }
            if (city && undercity == LAST_CITY || !city && mine == LAST_MINE) {
                if (city) undercity = 0 else mine = 0
                dungeonsDone++
                fire(Event.DUNGEON)
            }
            venturing--
        }

        /** Lost Mine of Phandelver: Goblin Lair (2) or Mine Tunnels (3), Dark Pool (4), Temple of Dumathoin (5). */
        private fun mineRoom(room: Int) {
            when (room) {
                2 -> tokens(1, 1, TokenKind(1, CREATURE_TOKEN, setOf("Goblin")))
                3 -> treasures(1)
                4 -> { each(1, 3); gain(1) }
                5 -> draw(1)
            }
        }

        /** Secret Entrance (1); Forge (2), Trap! (3), Archives (4), or without a creature Lost Well (5), Stash (6), Catacombs (7); the Throne (8). */
        private fun nextInCity() = when (undercity) {
            0 -> 1
            1 -> if (board.any { it.creature }) 2 else 5
            4, 7 -> LAST_CITY
            else -> undercity + 1
        }

        private fun cityRoom(room: Int) {
            when (room) {
                1 -> fetchToHand { it.land && it.subtypes.any { s -> s in BASIC_TYPES } }
                2 -> bestForCounters()?.let { addCounters(it, 2) }
                3 -> one(5, 3)
                4 -> draw(1)
                6 -> treasures(1)
                7 -> tokens(1, 4, TokenKind(4, CREATURE_TOKEN, setOf("Skeleton"), toughness = 1))
                LAST_CITY -> (drawn until minOf(rest.size, drawn + 10)).filter { rest[it].creature }.maxByOrNull { worth(rest[it]) }?.let { i ->
                    addCounters(enter(rest.removeAt(i), cheated = true), 3)
                }
            }
        }

        /** What a card does at the beginning of combat, for the combats after the first (since 1.148). */
        private fun combatStarts(live: List<Entry>) {
            if (f.gates) for (b in board.toList()) b.card?.let { c -> repeat(ownTimes(b)) { use(c.onCombat, b) } }
            if (f.rise) rise(On152.COMBAT)
            for (b in live) b.card?.takeIf { it.combatLines && !it.otherLines && b in board }?.let { c ->
                repeat(ownTimes(b)) {
                    if (c.eachTurn.any) use(c.eachTurn, b)
                    each(c.drainTurn, 3, c)
                    one(c.oneTurn, 3, c)
                }
                if (c.tokensTurn > 0 && c.tokensNeed == null) tokens(c.tokensTurnCount, c.tokensTurn, c.token)
                makeAll(c.madeTurn)
            }
        }

        /**
         * The combats of a turn, one after the other (since 1.148; before, an extra one doubled the damage of the first): every
         * one with its own attackers, triggers and damage, what lasts until end of turn kept. Returns whether anything attacked;
         * null when the game is over.
         */
        private fun fight(t: Int, live: List<Entry>): Boolean? {
            val extra = HashMap<Entry, Int>()
            val doubled = HashSet<Entry>()
            val joined = HashSet<Entry>()
            var fought = false
            var most = 0
            combat = 1
            while (true) {
                fought = (oneCombat(t, live, extra, doubled, joined) ?: return null.also { combat = 0 }) || fought
                most = maxOf(most, attackedWith)
                val next = moreCombats.removeFirstOrNull() ?: break
                if (++combat > MAX_COMBATS) break
                if (next.untap > 0) untap(next.untap, next.user, next.who)
                combatStarts(live)
            }
            combat = 0
            attackingNow = emptyList()
            attackedWith = most
            return fought
        }

        private fun oneCombat(t: Int, live: List<Entry>, extra: HashMap<Entry, Int>, doubled: HashSet<Entry>, joined: HashSet<Entry>): Boolean? {
            val attackers = declare(t)
            if (combat > 1 && attackers.isEmpty()) return false
            attackingNow = attackers
            for (b in attackers) {
                b.lastAttack = t
                attacksNow[b] = (attacksNow[b] ?: 0) + 1
                if (!f.vigilance || !vigilant(b)) spent += b
            }
            // Twenty-Toed Toad (since 1.69).
            if (attackers.any { b -> b.card?.toadWin == true && b.counters >= 20 } || hand.size >= 20 && attackers.any { it.card?.toadWin == true }) {
                life.fill(0)
                return null
            }
            attackedWith = attackers.size
            // Gogo (since 1.134): a copy of the best other attacker, both +2/+0.
            for (g in attackers.filter { it.card?.gogo == true }) {
                val best = attackers.filter { it !== g && it.card?.gogo != true }.maxByOrNull { gearPower(it).first } ?: continue
                extra[g] = (extra[g] ?: 0) + gearPower(best).first - gearPower(g).first + 2
                extra[best] = (extra[best] ?: 0) + 2
            }
            if (attackers.isNotEmpty()) {
                val carrier = carrier()
                val hit = carrier?.takeIf { it in attackers } ?: attackers.maxBy { it.power + it.gear.size }
                if (f.doubles && live.any { it.card?.attackDouble == true }) doubled += hit
                val targeted = if (f.doubles) live.sumOf { it.card?.targetedBonus ?: 0 } else 0
                // Basilisk Gate: {2}, {T}: +X/+X, X the Gates (since 1.54).
                if (mazeDeck && board.any { it.card?.gatePump == true }) ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(3, emptyList()))?.let {
                    pool = it
                    extra[hit] = (extra[hit] ?: 0) + count("gate")
                }
                for (c in handSides().filter { it.pumpSpell }.sortedWith(compareByDescending<WinCard> { it.pumpDouble }.thenByDescending { it.pump })) {
                    if (c.side2 && !held(c)) continue
                    // Akroma's Will (since 1.69): when the attackers hit hard enough.
                    if (c.teamDouble && (doubleFor.contains("creature") || attackers.sumOf { hitPower(it).first } < 6)) continue
                    var left = spend(pool, if (c.kickPump) costOf(c) + c.kick!! else costOf(c)) ?: continue
                    val x = if (c.pumpX) left.sumOf { it.second }.also { left = emptyList() } else 0
                    pool = left
                    cast(c)
                    extra[hit] = (extra[hit] ?: 0) + c.pump + x + targeted
                    if (c.pumpDouble) doubled += hit
                    if (c.teamDouble) doubleFor += "creature"
                }
                // Pumps paid with the mana left (Lathliss, Bladewing, firebreathing), since 1.55.
                if (f.pumps) pool = activatedPumps(pool, attackers, extra)
                if (f.combat148) attack148(attackers)
                // Attack triggers (since 1.55): the attacker's own (Teval, Cloud, Archon), equipped creature's, any
                // creature of a kind's (Utvara), and "whenever you attack" (Varina, Temmet).
                if (f.attack55) for (b in attackers) {
                    b.card?.let { c ->
                        val n = times(On.ATTACK, b, b)
                        if (!c.onAttackEquipped) repeat(n) { act(c.onAttack, b, b, attackers = attackers, own = true) }
                        overrun += c.attackOverrun * n
                        if (c.onAttack.selfPump > 0 && (c.onAttack.needsPower == 0 || board.any { o -> o.creature && gearPower(o).first >= c.onAttack.needsPower })) {
                            extra[b] = (extra[b] ?: 0) + c.onAttack.selfPump * n
                        }
                        for (p in c.onAttack.parts) if (p.selfPump > 0 && p.sacFirst == null && p.need?.let { met(it, b) } != false) extra[b] = (extra[b] ?: 0) + p.selfPump * n
                    }
                    b.gear.filter { it.onAttackEquipped }.forEach { g -> repeat(times(On.ATTACK, b, gearEntry(b, g))) { act(g.onAttack, b, b, attackers = attackers, own = true) } }
                }
                if (f.attack55) for (s in live) s.card?.let { c ->
                    if (c.onYouAttack.any && (c.onYouAttack.perKind == null || attackers.any { a -> a.isA(c.onYouAttack.perKind!!) })) repeat(times(On.ATTACK, attackers.first(), s)) { use(c.onYouAttack, s, attackers) }
                    c.kindAttack?.let { k -> attackers.filter { it.isA(k) }.forEach { a -> repeat(times(On.ATTACK, a, s)) { use(c.onKindAttack, s, attackers) } } }
                }
                // Since 1.141: "whenever a creature you control attacks", once for each or for all of them.
                if (f.attackReactions) {
                    for (b in attackers) react(On.ATTACK, b, attackers = attackers)
                    reactOnce(On.ATTACK, attackers.map { it to 0 }, attackers)
                    for (s in live) if (s.card?.sharedAttack == true && s in board) for (b in attackers) {
                        pump(b, attackers.count { it !== b && it.subtypes.any { k -> k in b.subtypes } } * times(On.ATTACK, b, s))
                    }
                }
            }
            // Tokens that came in tapped and attacking (Endless Foot Assault) fight too; Proft's Eidetic Memory's
            // counters, Knowledge Is Power, Raphael (since 1.55).
            val sent = if (f.sieges && attackers.isNotEmpty()) besiege(attackers, extra) else emptySet()
            val fighters = (if (sent.isEmpty()) attackers else attackers.filter { it !in sent }) + board.filter { it.joins == t && it !in attackers && joined.add(it) }.onEach { spent += it }
            if (f.drawnBonus && fighters.isNotEmpty() && drawnThisTurn > 1) board.filter { it.card?.combatCountersDrawn == true }.forEach { _ -> bestForCounters()?.let { addCounters(it, drawnThisTurn - 1) } }
            val drawnBonus = if (f.drawnBonus) live.count { it.card?.drawnAnthem == true } * drawnThisTurn else 0
            val allDouble = f.doubles && live.any { it.card?.attackersDouble == true }
            val counteredDouble = f.doubles && live.any { it.card?.doubleCountered == true }
            // Each attacker's damage, kept apart: a creature attacks one player (since 1.56).
            // Each hit with its toxic (since 1.69).
            val hits = ArrayList<Pair<Int, Int>>()
            // Sage of the Maze: a land becomes a 2X/2X with haste, X the Gates (since 1.54).
            if (combat == 1) live.firstNotNullOfOrNull { b -> b.card?.animates?.takeIf { b.turn < t && b.tapped != t } }?.let { hits += count(it.per) * it.factor to 0 }
            var draws = 0
            val lossTimes = lossX()
            val dealtNow = HashMap<Entry, Int>()
            val fromCommanders = IntArray(leaders.size)
            val fromCommandersToxic = IntArray(leaders.size)
            val infectCommanders = IntArray(leaders.size)
            val infected = ArrayList<Int>()
            val linked = ArrayList<Int>()
            val lifeBefore = if (f.lossGain || f.lossDraw) life.sumOf { it.coerceAtLeast(0) } else 0
            // Haunted One: a commander attacking gives it and the creatures sharing a type with it +2/+0 (since 1.55).
            val background = if (f.doubles) live.sumOf { it.card?.background ?: 0 } else 0
            val pumpedTypes = if (background > 0) attackers.filter { it.card.leads() }.flatMap { it.subtypes }.toSet() else emptySet()
            val myriadKinds = if (f.myriadFor) live.mapNotNull { it.card?.myriadFor } else emptyList()
            fun hasMyriad(b: Entry) = b.card?.myriad == true || myriadKinds.any { b.isA(it) && b.card?.legendary != true }
            // Legend rule (CR 704.5j): a myriad copy of a legendary permanent shares its name, so all but one die as
            // a state-based action before combat damage. They still enter, so their ETB effects fire, and their deaths
            // fire death triggers; they just never deal damage. The original always survives (the sensible choice).
            // The defending player is approximated as the first living opponent, as in the myriad branch below.
            fun legendaryMyriadCopies(b: Entry) {
                val c = b.card ?: return
                repeat((life.count { it > 0 } - 1).coerceAtLeast(0)) { died(enter(c, cheated = true, token = true)) }
            }
            // Melee and battle cry (since 1.128). The attackers are spread over the opponents, so melee counts as many
            // opponents as there are attackers (all of them with myriad). Each lieutenant on the battlefield gives every
            // other creature one more melee; tokens put in attacking didn't attack, so they get no melee.
            var meleeGivers = 0
            var meleeX = 0
            var battleCries = 0
            if (f.attackPumps && attackers.isNotEmpty()) {
                val commanderOut = board.any { it.card.leads() && !it.token }
                meleeGivers = board.count { it.creature && it.card?.meleeOthers == true && (!it.card!!.meleeNeedsCommander || commanderOut) }
                val open = life.count { it > 0 }
                meleeX = if (attackers.any { hasMyriad(it) }) open else minOf(open, attackers.size)
                battleCries = attackers.sumOf { if (it.card?.battleCry == true) times(On.ATTACK, it, it) else 0 }
            }
            val lifeWas = life.copyOf()
            for (b in fighters) {
                val (power, double) = hitPower(b)
                val bg = if (pumpedTypes.isNotEmpty() && b.subtypes.any { it in pumpedTypes }) background else 0
                val ds = double || allDouble || b in doubled || doubleFor.any { k -> k == "creature" || b.isA(k) }
                val attacked = b in attackers
                val melee = if (!attacked) 0 else ((if (b.card?.melee == true) 1 else 0) + meleeGivers -
                    (if (b.card?.meleeOthers == true && b.creature && meleeGivers > 0 && (!b.card!!.meleeNeedsCommander || board.any { it.card.leads() && !it.token })) 1 else 0)) * meleeX
                val cry = battleCries - if (attacked && b.card?.battleCry == true) times(On.ATTACK, b, b) else 0
                fun hit(bonus: Int) = damaged((power + overrun + bg + drawnBonus + cry + bonus + (extra[b] ?: 0) + (pumped[b] ?: 0)).coerceAtLeast(0), b.card, creature = true, combat = true) * (if (f.triple && tripled(b)) 3 else if (ds) 2 else 1) *
                    (if (counteredDouble && b.counters > 0) 2 else 1)
                val p = hit(melee)
                if (f.afterCombat && p > 0) dealtNow[b] = p
                val k = b.card?.let { leaders.indexOf(it.front ?: it) }?.takeIf { !b.token } ?: -1
                // Since 1.140: lifelink, and infect: poison instead of life (a commander's is commander damage too).
                if (f.life && p > 0 && hasLifelink(b)) linked += p
                if (hasInfect(b)) {
                    if (k >= 0) infectCommanders[k] += p
                    else if (hasMyriad(b) && b.card?.legendary != true) life.indices.filter { life[it] > 0 }.forEach { i -> poisoned(i, p) }
                    else infected += p
                } else when {
                    k >= 0 -> {
                        fromCommanders[k] += p
                        fromCommandersToxic[k] += toxic(b)
                        if (hasMyriad(b)) legendaryMyriadCopies(b)
                    }
                    // Myriad: it and its copies attack each opponent once; the copies have no melee bonus (since 1.128).
                    // A legendary one's copies die to the legend rule before damaging (their ETB and death triggers
                    // still fire), but the original itself still deals its damage like any other attacker.
                    hasMyriad(b) -> {
                        if (b.card?.legendary == true) {
                            legendaryMyriadCopies(b)
                            hits += p to toxic(b)
                        } else {
                            val copy = hit(0)
                            val tx = toxic(b)
                            life.indices.filter { life[it] > 0 }.forEachIndexed { n, i ->
                                val d = (if (n == 0) p else copy) * lossTimes
                                life[i] -= d
                                dealt[0] += d.toLong()
                                if (tx > 0 && life[i] > 0) { poison[i] += tx; if (poison[i] >= POISON) life[i] = 0 }
                            }
                        }
                    }
                    else -> hits += p to toxic(b)
                }
                b.card?.combatDraw?.takeIf { it != 0 && p > 0 }?.let { draws += (if (it == MANA_VALUE) p else it) * ownTimes(b) }
            }
            // Infect first: ten poison counters are quicker than the life that's left. Onto the opponent it finishes, else
            // the one with the most poison.
            infectCommanders.forEachIndexed { k, p ->
                if (p <= 0) return@forEachIndexed
                val i = life.indices.filter { life[it] > 0 }.maxByOrNull { 100 * poison[it] + commanderDamage[k][it] } ?: return@forEachIndexed
                commanderDamage[k][i] += p
                dealt[1] += p.toLong()
                if (commanderDamage[k][i] >= COMMANDER_LETHAL) { life[i] = 0; knockout = true } else poisoned(i, p, count = false)
            }
            for (p in infected.sortedByDescending { it }) {
                if (p <= 0) break
                val open = life.indices.filter { life[it] > 0 }
                if (open.isEmpty()) break
                poisoned(open.filter { poison[it] + p >= POISON }.minByOrNull { poison[it] } ?: open.maxBy { poison[it] }, p)
            }
            // Each commander keeps hitting the player it has hurt most; the rest finishes whoever is lowest.
            fromCommanders.forEachIndexed { k, p ->
                if (p <= 0) return@forEachIndexed
                val i = life.indices.filter { life[it] > 0 }.maxByOrNull { commanderDamage[k][it] } ?: return@forEachIndexed
                life[i] -= p * lossTimes
                commanderDamage[k][i] += p
                dealt[1] += p.toLong()
                // Toxic on a commander: the poison counters come with the commander damage.
                if (fromCommandersToxic[k] > 0 && life[i] > 0) {
                    poison[i] += fromCommandersToxic[k]
                    if (poison[i] >= POISON) life[i] = 0
                }
                if (commanderDamage[k][i] >= COMMANDER_LETHAL) {
                    life[i] = 0
                    knockout = true
                }
            }
            // Until 1.56 all of it was added up and spread over the opponents, so one huge creature (Jumbo Cactuar)
            // knocked out all three. Now the biggest go first, each onto the opponent with the most life it finishes,
            // or else the one with the least life.
            for ((p, toxic) in hits.sortedByDescending { it.first }) {
                if (p <= 0) break
                val open = life.indices.filter { life[it] > 0 }
                if (open.isEmpty()) break
                val i = open.filter { life[it] <= p * lossTimes }.maxByOrNull { life[it] } ?: open.minBy { life[it] }
                life[i] -= p * lossTimes
                dealt[0] += p.toLong()
                if (toxic > 0 && life[i] > 0) {
                    poison[i] += toxic
                    if (poison[i] >= POISON) life[i] = 0
                }
            }
            for (i in life.indices) if (life[i] < lifeWas[i]) {
                hitNow[i] = true
                // Our creature's damage takes the crown back.
                if (monarch == i) crowned()
            }
            fighting = true
            if (f.lossGain || f.lossDraw) (lifeBefore - life.sumOf { it.coerceAtLeast(0) }).takeIf { it > 0 }?.let { lost(it) }
            fighting = false
            linked.forEach { gain(it) }
            // Decayed tokens are sacrificed after they attack (since 1.70).
            fighters.filter { it.decayed && it in board }.forEach { sacrificed(it) }
            if (life.all { it <= 0 } || dead()) return null
            // "Whenever one or more creatures you control deal combat damage to a player" (Professional Face-Breaker,
            // Ongoing Investigation, Heroes in a Half Shell), Ray Fillet (since 1.55).
            if (f.afterCombat && fighters.isNotEmpty()) for (s in live) s.card?.let { c ->
                if (c.onAnyHit.any) {
                    val hitters = fighters.filter { f -> c.onAnyHit.hitKinds?.split('|')?.any { f.isA(it) } ?: true }
                    if (hitters.isNotEmpty()) {
                        repeat(ownTimes(s)) { act(c.onAnyHit, s, null, hitters.sumOf { dealtNow[it] ?: 0 }, fighters) }
                        if (c.onAnyHit.countersHit > 0) hitters.filter { it in board }.forEach { addCounters(it, c.onAnyHit.countersHit) }
                    }
                }
                if (c.counteredHitDraw) draws += fighters.count { it.counters > 0 }
            }
            draw(minOf(draws, MAX_COMBAT_DRAW))
            // What attackers do on dealing combat damage (Archpriest of Shadows; since 1.55).
            if (f.afterCombat) {
                for (b in attackers) b.card?.let { c ->
                    if (!c.onHit.any || b in sent) return@let
                    // "You may pay {2}. When you do" (Terra; since 1.134): from the mana left, and only when it brings something.
                    if (c.onHit.payFirst > 0) {
                        if (c.onHit.reanimate > 0 && reanimationWorth(c.onHit, b) <= 0) return@let
                        pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(c.onHit.payFirst, emptyList())) ?: return@let
                    }
                    repeat(ownTimes(b)) { act(c.onHit, b, b, dealtNow[b] ?: 0, attackers, own = true) }
                }
                // Since 1.141: "whenever a creature you control deals combat damage to a player", and Equipment's own.
                for ((b, p) in fighters.mapNotNull { e -> dealtNow[e]?.let { e to it } }) {
                    for (g in b.gear.toList()) if (g.onHit.any && g.onHit.payFirst == 0) repeat(ownTimes(gearEntry(b, g))) { act(g.onHit, b, b, p, attackers, own = true) }
                    if (On.HIT in f.reactions) react(On.HIT, b, p, attackers)
                }
                if (On.HIT in f.reactions) reactOnce(On.HIT, fighters.mapNotNull { e -> dealtNow[e]?.let { e to it } }, attackers)
            }
            return attackers.isNotEmpty() || fighters.isNotEmpty()
        }


        /**
         * With Mirkwood Bats, Marionette Master or Marionette Apprentice on the battlefield, artifacts are worth sacrificing
         * (since 1.61): the Treasures left after the spells (their mana stays in the pool), spare artifact tokens to Sai's
         * draw, then Food ({2}; Nuka-Cola Vending Machine makes a tapped Treasure for each) and Maps ({1}) with the mana
         * left. Clues follow as before. Creature tokens are kept to attack.
         */
        fun sacrificeForPayoffs(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            if (board.none { it.card?.sacrificePayoff == true }) return pool
            val two = board.any { it.card?.treasureDouble == true }
            for (e in board.filter { it.treasure && it.tapped != turn }) {
                board.remove(e)
                left(e, artifact = true)
                pool = pool + (own.ifEmpty { setOf('C') } to if (two) 2 else 1)
            }
            // Sai: the tokens that do least on their own first (Food, Maps…), Clues last.
            for (b in board.toList()) {
                val (cost, n) = b.card?.sacArtifactsDraw ?: continue
                repeat(10) {
                    val spare = board.filter { it.token && !it.creature && it.art != null && !it.treasure }.sortedBy { if (it.art == "clue") 1 else 0 }.take(n)
                    if (spare.size < n) return@repeat
                    pool = ManaOddsCalc.pay(pool, cost) ?: return@repeat
                    spare.forEach { board.remove(it); left(it, artifact = true) }
                    draw(1)
                }
            }
            for (e in board.filter { it.art == "food" && !manaToken(it) }) {
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(2, emptyList())) ?: break
                board.remove(e)
                left(e, artifact = true)
                val before = board.toHashSet()
                treasures(board.count { it.card?.foodTreasure == true })
                board.filter { it.treasure && it !in before }.forEach { it.tapped = turn }
            }
            for (e in board.filter { it.art == "map" }) {
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(1, emptyList())) ?: break
                board.remove(e)
                left(e, artifact = true)
            }
            return pool
        }

        /** Mutagens: {1}, {T}, sacrifice: a +1/+1 counter on the creature that attacks best (Mutagen Man: free). Since 1.55. */
        fun useMutagens(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            val free = board.any { it.card?.text?.contains("activated abilities of artifact tokens you control cost {1} less") == true }
            for (e in board.filter { it.art == "mutagen" }.toList()) {
                val target = bestForCounters() ?: break
                if (!free) pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(1, emptyList())) ?: break
                board.remove(e)
                left(e, artifact = true)
                addCounters(target, 1)
            }
            return pool
        }

        /**
         * Landers (since 1.124): {2}, {T}, sacrifice for a basic land onto the battlefield tapped, with landfall, with the
         * mana left.
         */
        fun useLanders(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            for (e in board.filter { it.art == "lander" && it.tapped != turn }.toList()) {
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(2, emptyList())) ?: break
                board.remove(e)
                left(e, artifact = true)
                rampLand(own, tapped = true)
            }
            return pool
        }

        /**
         * Clues: {2}, sacrifice: draw a card, with the mana left (not with Tangletrove Kelp or Mechanized Production, which
         * want them). Tireless Tracker, Ulvenwald Mysteries and the like. Since 1.55.
         */
        fun crackClues(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            if (board.any { (it.card?.animateClues ?: 0) > 0 || it.card?.mechanized == true }) return pool
            for (e in board.filter { it.art == "clue" }.toList()) {
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(2, emptyList())) ?: break
                board.remove(e)
                left(e, artifact = true)
                for (b in board.toList()) b.card?.let { c -> if (c.onClueSac.any) use(c.onClueSac, b) }
                draw(1)
            }
            return pool
        }

        /** Casting creatures from the graveyard (Rivaz, Chainer, Gravecrawler) and flashback, with the mana left. Since 1.55. */
        fun fromGraveyard(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            val allowed = board.mapNotNull { it.card?.castFromGraveyard }
            fun permits(k: String, c: WinCard) = when {
                k == "fresh" -> c.creature && c in fresh
                k.startsWith("permanent:") -> c.permanent && !c.land && c.manaValue <= k.substringAfter(':').toInt()
                else -> c.creature && (k == "creature" || c.isKind(k))
            }
            // Unearth (since 1.134): for one turn, with haste, when its own ability brings back something worth it or it hits hard.
            for (c in graveyard.filter { it.unearthCost != null }.toList()) {
                val worthIt = c.taps.any { it.reanimate > 0 && reanimationWorth(it) >= 5 } || c.power >= 4
                if (!worthIt) continue
                pool = spend(pool, c.unearthCost!!) ?: continue
                leftGraveyard(listOf(c))
                graveyardEntered(listOf(enter(c, cheated = true, haste = true).also { it.sacrificeAtEnd = true; it.exileOnLeave = true }))
            }
            // Aftermath and disturb (since 1.145): the other side, then into exile.
            if (f.halves) for (c in graveyard.filter { it.after != null || it.disturb != null }.sortedByDescending { it.manaValue }) {
                val side = c.after ?: c.back ?: continue
                if (!useful(side, spellTriggers, creatureTriggers, fodder) || !ready(side) || side.aura && board.none { it.creature }) continue
                pool = spend(pool, if (c.after != null) costOf(side, fromGraveyard = true) else wayCost(c, c.disturb!!, side), side.manaValue) ?: continue
                val before = board.toHashSet()
                this.pool = pool
                overrun += cast(side, fromGraveyard = true)
                pool = this.pool
                board.filter { it !in before && it.card === side }.forEach { it.exileOnLeave = true }
                if (side.creature) graveyardEntered(board.filter { it !in before && it.card === side })
            }
            for (c in graveyard.sortedByDescending { worth(it) + it.manaValue }.toList()) {
                val viaPermission = graveyardCasts < allowed.size && allowed.any { k -> permits(k, c) }
                val self = c.selfFromGraveyard?.let { k -> board.any { it.isA(k) } } == true
                if (c !in graveyard) continue
                val flash = c.flashbackCost
                // Since 1.152: escape, and what lets every card of a kind be cast from there.
                val way = if (viaPermission || self || flash != null || !f.yardCasts || !useful(c, spellTriggers, creatureTriggers, fodder) || !ready(c)) null else yardWay(c)
                val escape = c.escape?.takeIf { !viaPermission && !self && graveyard.size > it.second && useful(c, spellTriggers, creatureTriggers, fodder) }
                val cost = when {
                    escape != null -> wayCost(c, escape.first)
                    way != null -> costOf(c, fromGraveyard = true)
                    viaPermission || self -> costOf(c, fromGraveyard = true)
                    flash != null && canPayLife(c.flashbackLife) && ready(c) && useful(c, spellTriggers, creatureTriggers, fodder) -> flash
                    else -> continue
                }
                if (!useful(c, spellTriggers, creatureTriggers, fodder) && !self) continue
                val left = spend(pool, cost, c.manaValue) ?: continue
                pool = left
                if (escape != null) leftGraveyard(graveyard.filter { it !== c }.sortedBy { digWorth(it, true) + (if (it.wantsYard) 10 else 0) }.take(escape.second))
                else if (way != null) payYard(way.first, way.second, c)
                else if (viaPermission) graveyardCasts++ else if (!self) lose(c.flashbackLife)
                if (flash != null && !viaPermission && !self && c.flashbackCost === c.cost) discard(1)
                val before = board.toSet()
                cast(c, fromGraveyard = true)
                if (c.creature) graveyardEntered(board.filter { it !in before && it.card === c })
            }
            return pool
        }

        // Since 1.144: cards played face down, for another cost, later or a second time.

        /** Cards in exile to be cast: for [cost] (null: their own) from turn [from] on, or once [time] counters are gone. */
        private class Aside(val card: WinCard, val cost: ManaOddsCalc.Cost?, val from: Int, var time: Int = 0)
        private val aside = ArrayList<Aside>()

        /** The mana the lands and rocks can make in a turn. */
        private fun manaNow() = sources.sumOf { if (it.from <= turn && turn <= it.until) it.amount else 0 }

        /** Another cost of a card, with the tax and what makes its own cost less. */
        private fun wayCost(c: WinCard, cost: ManaOddsCalc.Cost, version: WinCard = c): ManaOddsCalc.Cost {
            val tax = if (c in leaders && c in command) 2 * (commanderCasts[c] ?: 0) else 0
            val less = if (f.costChanges && !c.noCost) costOf(version).generic - version.cost.generic - (if (version === c) tax else 0) else 0
            return ManaOddsCalc.Cost((cost.generic + less.coerceAtMost(0) + tax).coerceAtLeast(0), cost.pips)
        }

        private var downCasts = 0
        private var downCastTurn = 0

        private fun downCost(c: WinCard): ManaOddsCalc.Cost {
            val cost = wayCost(c, c.down!!.cost, c.down!!)
            if (!f.downLess) return cost
            val first = downCastTurn != turn || downCasts == 0
            val less = board.sumOf { b -> b.card?.let { if (it.downLessFirst && !first) 0 else it.downLess } ?: 0 }
            return ManaOddsCalc.Cost((cost.generic - less).coerceAtLeast(0), cost.pips)
        }

        /** Something of ours wants creatures face down or turned up. */
        private fun downWanted() = board.any { b -> b.card?.let { c -> c.downLess > 0 || c.reactions.any { r -> r.on == On.UP || r.who.kinds.any { FACE_DOWN in it } } } == true }

        /** Better cast face down and turned up: it does something then that it doesn't do when it's cast. */
        private fun downFirst(c: WinCard) = c.downCast && c.up != null &&
            (effectScore(c.turnDoes) >= 3 && !c.onEnter.any && c.up!!.mana.manaValue + 3 <= maxOf(manaNow(), c.cost.manaValue) || downWanted())

        /** [c] leaves the hand (or the command zone) to be played as something else. */
        private fun takeOut(c: WinCard) {
            if (command.remove(c)) commanderCasts[c] = (commanderCasts[c] ?: 0) + 1 else hand.remove(c)
        }

        /** Casts [c] as [version]; the permanent it is. */
        private fun castAs(c: WinCard, version: WinCard): Entry? {
            // Cast as itself, [cast] takes it out.
            if (version !== c) takeOut(c)
            val before = board.toHashSet()
            overrun += cast(version)
            return board.firstOrNull { it !in before && it.card === version }
        }

        private fun faceDown(a: Ability, user: Entry?) {
            fun put(c: WinCard) {
                if (board.size >= MAX_BOARD) return
                val e = enter(c.down ?: return, cheated = true)
                e.manifested = true
                if (a.manifestCounters > 0) addCounters(e, a.manifestCounters)
                val gear = user?.card
                if (a.manifestGear && gear != null && (gear.equipment || gear.aura || gear.gearBonus) && e in board) {
                    user.on?.gear?.remove(gear)
                    e.gear += gear
                    user.on = e
                }
            }
            repeat(a.manifest) {
                if (drawn >= rest.size) return@repeat
                val first = rest[drawn++]
                val other = if (a.dread && drawn < rest.size) rest[drawn++] else null
                fun hidden(c: WinCard) = if (c.creature) worth(c) + 2 else 0
                val pick = if (other != null && hidden(other) > hidden(first)) other else first
                if (other != null) (if (pick === first) other else first).let {
                    if (board.any { b -> b.card?.dreadToHand == true }) hand += it else { graveyard += it; fresh += it }
                }
                put(pick)
            }
            repeat(a.manifestHand) {
                // The biggest creature that can't be cast soon, else the card that's least use.
                val c = hand.filter { !it.combo && it.creature && it.manaValue > manaNow() }.maxByOrNull { it.manaValue } ?: spareCard() ?: return@repeat
                if (hand.remove(c)) put(c)
            }
            if (a.turnUp) board.filter { it.card?.name == FACE_DOWN && it.card?.back?.permanent == true }.maxByOrNull { upGain(it) }?.takeIf { upGain(it) > 0 }?.let { faceUp(it) }
        }

        /** What turning a face-down creature up gains. */
        private fun upGain(e: Entry): Int {
            val c = e.card?.takeIf { it.name == FACE_DOWN }?.back ?: return 0
            // A token that copies it is only the 2/2.
            if (!c.permanent || e.token) return 0
            return c.side - 4 + 2 * effectScore(c.turnDoes) + (if (c.megamorph) 2 else 0) + (if (On.UP in f.reactions) 3 * board.sumOf { b -> b.card?.reactions?.count { it.on == On.UP } ?: 0 } else 0)
        }

        private fun faceUp(e: Entry) {
            val c = e.card!!.back!!
            turnOver(e)
            if (e !in board) return
            if (c.megamorph) addCounters(e, 1)
            react(On.UP, e)
        }

        private fun upPaid(c: WinCard, cost: WayCost, pay: Boolean): Boolean {
            if (cost.show != null && hand.none { h -> h.cost.pips.any { cost.show in it } }) return false
            if (cost.discard > 0 && spareCard() == null || !canPayLife(cost.life)) return false
            if (pay) lose(cost.life)
            if (pay && cost.discard > 0) discard(cost.discard)
            return true
        }

        private fun turnUps(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            pool = start
            for (e in board.filter { it.card?.name == FACE_DOWN }.sortedByDescending { upGain(it) }) {
                if (e !in board || upGain(e) <= 0) continue
                val c = e.card!!.back!!
                val own = if (e.manifested && c.creature && !c.noCost) WayCost(c.cost) else null
                val cost = listOfNotNull(c.up, own).filter { upPaid(c, it, pay = false) && canSpend(pool, it.mana) }.minByOrNull { it.mana.manaValue + 2 * it.discard } ?: continue
                pool = spend(pool, cost.mana, 0) ?: continue
                upPaid(c, cost, pay = true)
                faceUp(e)
            }
            return pool
        }

        /** Casts what's in exile and can be cast now, of at least mana value [least]. */
        private fun fromAside(least: Int) {
            for (a in aside.filter { it.time == 0 && it.from <= turn && it.card.manaValue >= least }.sortedByDescending { it.card.manaValue }) {
                val c = a.card
                if (!ready(c)) continue
                pool = spend(pool, a.cost?.let { wayCost(c, it) } ?: costOf(c, fromGraveyard = true), c.manaValue) ?: continue
                aside.remove(a)
                hand += c
                outOfExile = true
                overrun += cast(c)
            }
        }

        /** Before the main phase's spells: what turns up and what was set aside, mutating, and bestowing when it hits at once. */
        private fun waysFirst(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            pool = start
            val biggest = (hand + command).filter { !it.land && !it.noCost && canSpend(pool, costOf(it)) }.maxOfOrNull { it.manaValue } ?: 0
            if (aside.isNotEmpty()) fromAside(biggest)
            if (f.mutate) for (c in (hand + command).filter { it.mutate != null }) mutate(c)
            if (f.auras) for (c in hand.filter { it.bestow != null }) {
                val (cost, aura) = c.bestow!!
                if (!aura.gearBonus || cost.manaValue < biggest || carrier(aura)?.let { it.turn < turn || hasHaste(it) } != true) continue
                pool = spend(pool, wayCost(c, cost), c.manaValue) ?: continue
                castAs(c, aura)
            }
            if (f.faceDown && downWanted()) {
                pool = turnUps(pool)
                castDown()
            }
            return pool
        }

        private fun castDown() {
            for (c in (hand + command).filter { it.downCast && !holding(it) }.sortedByDescending { it.side }) {
                if (c !in hand && c !in command) continue
                pool = spend(pool, downCost(c), 0) ?: continue
                downCasts = if (downCastTurn == turn) downCasts + 1 else 1
                downCastTurn = turn
                castAs(c, c.down!!)
            }
        }

        /** With the mana the main phase left: turning up, the cheaper ways to cast, and the graveyard. */
        private fun waysLater(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            pool = start
            if (f.faceDown) pool = turnUps(pool)
            if (aside.isNotEmpty()) fromAside(0)
            val mana = manaNow()
            for (c in (hand + command).filter { it.hasWays && !it.land && !holding(it) }.sortedByDescending { it.manaValue }) {
                if (c !in hand && c !in command) continue
                // How many turns away its own cost is, about.
                val away = if (c.noCost) 99 else costOf(c).manaValue - mana
                c.prototype?.let { (cost, small) ->
                    if (away >= 2) spend(pool, wayCost(c, cost), small.manaValue)?.let { pool = it; castAs(c, small) }
                }
                if (c !in hand && c !in command) continue
                c.impending?.let { (cost, waits) ->
                    if (away >= 1) spend(pool, wayCost(c, cost), c.manaValue)?.let { pool = it; castAs(c, waits)?.time = c.impendingTime }
                }
                if (c !in hand && c !in command) continue
                c.bestow?.let { (cost, aura) ->
                    if (aura.gearBonus && carrier(aura) != null) spend(pool, wayCost(c, cost), c.manaValue)?.let { pool = it; castAs(c, aura) }
                }
                if (c !in hand && c !in command) continue
                c.evoke?.let { cost ->
                    // A big body is worth waiting for, unless it brings cards.
                    val brings = enterWorth(c) + value(c.onEnter)
                    if (away >= 2 && brings >= 4 && (brings >= 2 * c.power || c.drawOnce + c.onEnter.draw > 0)) spend(pool, wayCost(c, cost), c.manaValue)?.let { pool = it; castAs(c, c)?.let { e -> sacrificed(e) } }
                }
                if (c !in hand) continue
                c.warp?.let { cost ->
                    if (c.haste || !c.creature || enterWorth(c) + value(c.onEnter) >= 2 || creatureTriggers || spellTriggers) spend(pool, wayCost(c, cost), c.manaValue)?.let { pool = it; castAs(c, c)?.warped = true }
                }
            }
            if (f.faceDown) { castDown(); pool = turnUps(pool) }
            for (c in graveyard.filter { it.again != null || it.encore != null }.sortedByDescending { worth(it) }) {
                val open = life.count { it > 0 }
                val encore = c.encore?.takeIf { (c.power + enterWorth(c)) * open >= 4 }
                if (encore != null) {
                    pool = spend(pool, encore, 0) ?: continue
                    leftGraveyard(listOf(c))
                    repeat(if (c.legendary) 1 else open) { if (board.size < MAX_BOARD) enter(c, cheated = true, token = true, haste = true).sacrificeAtEnd = true }
                    continue
                }
                val (cost, copy) = c.again ?: continue
                if (cost.discard > 0 && spareCard() == null || !canPayLife(cost.life)) continue
                pool = spend(pool, cost.mana, 0) ?: continue
                lose(cost.life)
                if (cost.discard > 0) discard(cost.discard)
                leftGraveyard(listOf(c))
                enter(copy, cheated = true, token = true)
            }
            return pool
        }

        /** With the last of the mana: levels, and the cards set aside for a later turn. */
        private fun waysLast(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            pool = start
            if (f.rise) rise(On152.PAY)
            if (f.classes) for (e in board.toList()) {
                val c = e.card?.let { it.front ?: it } ?: continue
                while (true) {
                    val (n, cost) = c.classCosts.firstOrNull { it.first > maxOf(1, e.level) } ?: break
                    pool = ManaOddsCalc.pay(pool, cost) ?: break
                    e.level = n
                    c.levels.firstOrNull { it.first == n }?.let { reshape(e, it.second) }
                    c.classDoes.filter { it.first == n }.forEach { use(it.second, e) }
                }
            }
            for (e in board.filter { it.card?.let { c -> (c.front ?: c).levelCost != null } == true }.sortedByDescending { it.level }) {
                val c = e.card!!.let { it.front ?: it }
                while (e in board && c.levels.any { it.first > e.level }) {
                    pool = ManaOddsCalc.pay(pool, c.levelCost!!) ?: break
                    e.level++
                    c.levels.lastOrNull { it.first <= e.level }?.second?.takeIf { it !== e.card }?.let { reshape(e, it) }
                }
            }
            val mana = manaNow()
            for (c in hand.filter { !it.combo && (it.suspend != null || it.plot != null || it.foretell != null) }.sortedByDescending { it.manaValue }) {
                val wanted = c.permanent || useful(c, spellTriggers, creatureTriggers, fodder) || c.onTick.any
                if (!wanted) continue
                val away = if (c.noCost) 99 else costOf(c).manaValue - mana
                val s = c.suspend
                if (s != null) {
                    if (s.first > away + 1) continue
                    val left = spend(pool, s.second, 0) ?: continue
                    // X time counters: what's left of the mana, and not for ever.
                    val x = if (s.first > 0) s.first else left.sumOf { it.second }.coerceAtMost(4)
                    if (x == 0) { pool = left; continue }
                    pool = if (s.first > 0) left else ManaOddsCalc.pay(left, ManaOddsCalc.Cost(x, emptyList())) ?: left
                    hand.remove(c)
                    aside += Aside(c, ManaOddsCalc.Cost(0, emptyList()), 0, x)
                } else if (c.plot != null) {
                    pool = ManaOddsCalc.pay(pool, c.plot!!) ?: continue
                    hand.remove(c)
                    aside += Aside(c, ManaOddsCalc.Cost(0, emptyList()), turn + 1)
                    use(c.onPlot)
                } else {
                    if (c.foretell!!.manaValue > c.cost.manaValue + 1) continue
                    pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(2, emptyList())) ?: continue
                    hand.remove(c)
                    aside += Aside(c, c.foretell, turn + 1)
                }
            }
            return pool
        }

        /** The upkeep: a time counter comes off each suspended card, and the last one casts it. */
        private fun suspended() {
            for (a in aside.filter { it.time > 0 }) {
                a.time--
                use(a.card.onTick)
                if (a.time > 0) continue
                use(a.card.onLastTick)
                aside.remove(a)
                hand += a.card
                val before = board.toHashSet()
                outOfExile = true
                overrun += cast(a.card)
                board.filter { it !in before && it.card === a.card && it.creature }.forEach { it.haste = true }
            }
        }

        /** The end step: warped cards go into exile to be cast again; a time counter comes off what's still impending. */
        private fun waysEnd() {
            for (e in board.filter { it.warped }) {
                e.warped = false
                board.remove(e)
                e.source?.let { sources.remove(it) }
                ungear(e)
                e.on?.gear?.remove(e.card!!)
                e.self?.let { aside += Aside(it, null, turn + 1) }
            }
            for (e in board.filter { it.time > 0 }) if (--e.time == 0) e.card?.front?.let { reshape(e, it) }
        }

        // Since 1.145: Rooms, prepared spells, craft and battles.

        /** The door of a Room that's still locked. */
        private fun locked(e: Entry): WinCard? {
            val c = e.card ?: return null
            val front = c.front ?: c
            if (front.whole == null || c === front.whole) return null
            return if (c === front) front.other else front
        }

        private fun doorGain(e: Entry): Int {
            val door = locked(e) ?: return 0
            return (door.front ?: door).whole!!.side - e.card!!.side + door.onUnlock.all().sumOf(::effectScore) + (if (On.UNLOCK in f.reactions) 2 else 0)
        }

        private fun openDoor(e: Entry) {
            val door = locked(e) ?: return
            reshape(e, (door.front ?: door).whole!!)
            if (door.onUnlock.any) use(door.onUnlock, e)
            react(On.UNLOCK, e)
        }

        /** With the mana left: a Room's other door, a prepared creature's spell, and crafting an artifact into its back. */
        private fun halvesLater(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            pool = start
            for (e in board.filter { it.prepared && it.card?.prepared != null }) {
                val spell = e.card!!.prepared!!
                if (!useful(spell, spellTriggers, creatureTriggers, fodder) || !ready(spell)) continue
                pool = spend(pool, costOf(spell), spell.manaValue) ?: continue
                e.prepared = false
                overrun += cast(spell, copy = true)
            }
            for (e in board.filter { locked(it) != null }.sortedByDescending { doorGain(it) }) {
                if (e !in board || doorGain(e) <= 0) continue
                pool = spend(pool, locked(e)!!.cost, 0) ?: continue
                openDoor(e)
            }
            for (e in board.filter { it.card?.craft != null && !it.token }) if (e in board) craft(e)
            return pool
        }

        /** Exiles [e] and what it's crafted with (the graveyard's cards first, then what's worth least), and returns it turned over. */
        private fun craft(e: Entry) {
            val c = e.card!!
            val craft = c.craft!!
            val back = c.back ?: return
            val cards = graveyard.filter { g -> craft.kinds.any { k -> k == "permanent" || g.isKind(k) } }.sortedByDescending { if (back.craftPower) it.power else 0 }
            val fromYard = if (back.craftPower) cards else cards.take(craft.n)
            val fromBoard = if (fromYard.size >= craft.n) emptyList() else board.filter { b -> b !== e && b.on == null && !b.card.leads() && craft.kinds.any { k -> isKind(b, k) || b.isA(k) } }
                .sortedBy { sacrificeLoss(it) }.take(craft.n - fromYard.size)
            if (fromYard.size + fromBoard.size < craft.n) return
            val power = if (back.craftPower) fromYard.sumOf { it.power } + fromBoard.sumOf { it.power } else 0
            if (back.side + back.sideEnter + 2 * power - c.side - fromBoard.sumOf { sacrificeLoss(it) } <= 0) return
            pool = spend(pool, craft.cost, 0) ?: return
            if (fromYard.isNotEmpty()) leftGraveyard(fromYard)
            for (b in fromBoard) {
                board.remove(b)
                b.source?.let { sources.remove(it) }
                ungear(b)
            }
            val before = board.toHashSet()
            turnOver(e, anew = true)
            if (power > 0) board.firstOrNull { it !in before && it.card === back }?.let { it.power += power; it.toughness = maxOf(it.toughness, power) }
        }

        /**
         * The attackers that go for a Siege instead of a player: as few as take its last defense counters, when what's on
         * the back is worth as much as the damage and no opponent can be knocked out. A defeated Siege's back is cast.
         */
        private fun besiege(attackers: List<Entry>, extra: Map<Entry, Int>): Set<Entry> {
            val gone = HashSet<Entry>()
            fun hits(b: Entry) = gearPower(b).let { (p, double) -> (p + overrun + (extra[b] ?: 0) + (pumped[b] ?: 0)).coerceAtLeast(0) * (if (double) 2 else 1) }
            for (s in board.filter { it.defense > 0 && it.card?.back != null }.sortedByDescending { it.card!!.back!!.let { b -> b.side + b.sideEnter } }) {
                val free = attackers.filter { it !in gone && it in board && hits(it) > 0 }
                val all = free.sumOf { hits(it) }
                val back = s.card!!.back!!
                if (all < s.defense || back.side + back.sideEnter < s.defense || all >= (life.filter { it > 0 }.minOrNull() ?: 0)) continue
                val enough = free.filter { hits(it) >= s.defense }.minByOrNull { hits(it) }
                val sent = if (enough != null) listOf(enough) else {
                    var left = s.defense
                    free.sortedByDescending { hits(it) }.takeWhile { b -> (left > 0).also { left -= hits(b) } }
                }
                gone += sent
                s.defense = 0
                board.remove(s)
                spellTriggered(back, 0)
                overrun += cast(back, free = true)
            }
            return gone
        }

        /** [c] mutates onto the creature of ours that makes the most of it. */
        private fun mutate(c: WinCard) {
            val on = board.filter { it.creature && !it.token && it.card?.stats != null && !it.isA("human") && it.self != null && it.card?.name != FACE_DOWN }
                
                .maxByOrNull { 3 * (c.power - it.power).coerceAtLeast(0) + (if (canHit(it)) 3 else 0) + it.card!!.onMutate.sumOf { a -> value(a, it) } } ?: return
            // Power stays, what mutating does is once.
            val gain = 3 * (c.power - on.power).coerceAtLeast(0) + (c.onMutate + on.card!!.onMutate).sumOf { value(it, on) }
            // Often a creature of its own is better, above all when that can be cast now.
            if (gain <= 0 || holding(c) || gain < (if (canSpend(pool, costOf(c))) 3 else 2) * c.power) return
            val host = on.card!!
            val top = if (c.power >= on.power) c to host else host to c
            val both = mutated.getOrPut(top) { f.merger?.invoke(top.first, top.second) } ?: return
            pool = spend(pool, wayCost(c, c.mutate!!), c.manaValue) ?: return
            takeOut(c)
            spellTriggered(c, 0)
            on.under += c
            on.mutations++
            reshape(on, both)
            for (a in both.onMutate) use(a, on)
        }

        /** Each planeswalker uses one loyalty ability: a − one when it pays off now, else the + one (since 1.55). */
        fun loyalty(pool: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            for (pw in board.filter { it.card?.planeswalker == true && it.card!!.loyalties.isNotEmpty() && it.loyal != turn }.toList()) {
                val options = pw.card!!.loyalties.filter { (cost, a) -> pw.loyalty + cost >= 0 && abilityReady(a, pw) }
                val plus = options.filter { it.first >= 0 }.maxByOrNull { value(it.second) }
                // An ultimate (−6 or more) may use the last loyalty (since 1.63).
                val minus = options.filter { it.first < 0 && (pw.loyalty + it.first > 0 || it.second.doubleStrikeFor != null || it.first <= -6) }.maxByOrNull { value(it.second) }
                val pick = if (minus != null && (plus == null || value(minus.second) >= value(plus.second) + 3)) minus else plus ?: continue
                pw.loyalty += pick.first
                pw.loyal = turn
                use(pick.second, pw)
                // A planeswalker at 0 loyalty dies; a commander goes back to the command zone like any other leader.
                if (pw.loyalty <= 0) died(pw)
            }
            return pool
        }

        /** Whether an ability can do something now. */
        /** What an ability costs now, with Training Grounds and the like: never less than one mana. */
        private fun abilityCost(a: Ability, b: Entry): ManaOddsCalc.Cost {
            if (!f.abilityLess || a.cost.generic == 0) return a.cost
            var less = 0
            for (e in board) for ((who, n) in e.card?.abilityLess.orEmpty()) if (fits(who, b, e)) less += n
            return if (less == 0) a.cost else ManaOddsCalc.Cost((a.cost.generic - less).coerceAtLeast(if (a.cost.pips.isEmpty()) 1 else 0), a.cost.pips)
        }

        fun abilityReady(a: Ability, user: Entry): Boolean = when {
            // Since 1.143: turned over only for a better side.
            a.turn > 0 && (turnGain(user, a) <= 0 || !turnReady(a)) -> false
            a.need != null && !met(a.need!!, user) -> false
            a.marksCost > user.marks -> false
            a.payEnergy > energy + a.energy -> false
            a.selfHaste && !(user.turn == turn && !hasHaste(user) && mayAttack(user) && user.power + user.counters > a.cost.manaValue) -> false
            !affords(a) -> false
            a.sacFirst != null && !a.any -> false
            a.swapLife && (life.maxOrNull() ?: 0) <= myLife -> false
            a.pay != null && !canSpend(pool, a.pay!!) -> false
            a.polymorph > 0 -> board.any { it.creature && it.token } || a.polymorph != ALL && board.any { it.creature && it !== user && !it.card.leads() && it.power <= 2 }
            // Since 1.152.
            a.hidden && user.hidden == null -> false
            a.fromHand != null && handPick(a.fromHand!!) == null -> false
            a.reanimate > 0 -> if (a.reanimateKind == "land") graveyard.any { it.land } else reanimationWorth(a, user) >= 4
            a.copyExiled -> board.count { it.token && "Artifact" in it.types } >= 2 && graveyard.any { it.creature || "Artifact" in it.types }
            a.copyArtifactToken -> board.any { it.token && "Artifact" in it.types }
            a.doubleStrikeFor != null -> board.filter { it.creature && it.isA(a.doubleStrikeFor!!) && canHit(it) }.sumOf { gearPower(it).first } >= 6
            a.fromExiled -> user.exiled.isNotEmpty()
            a.exileGraveyard > 0 && !a.copyExiled -> graveyard.size >= a.exileGraveyard && (board.any { it.card?.leaveToken != null || it.card?.leaveDraw == true } || a.tokens > 0)
            a.sacrificeForToken > 0 -> board.any { it.creature && !it.card.leads() && it.power < a.sacrificeForToken }
            a.flicker > 0 -> board.any { it.creature && !it.token && it.card?.let { c -> enterWorth(c) > 0 } == true }
            a.copies > 0 -> board.any { it.creature }
            a.sawInHalf -> board.any { e -> e.creature && !e.token && e.card?.let { c -> enterWorth(c) >= 3 } == true }
            a.copyArtifact -> board.any { it.isA("artifact") && !it.isA("land") }
            // Since 1.142.
            a.choices.isNotEmpty() -> modesOpen(a, user).isNotEmpty()
            a.copyWho != null -> copyTarget(a.copyWho!!, user) != null
            a.copyTrigger -> bestTrigger != null
            a.freeCast > 0 -> freePick(a.freeCast, a.freeKind) != null
            a.amount?.of == Of.COUNT -> a.parts.isNotEmpty() || amountOf(a.amount!!, user, null, 0) > 0
            // Since 1.148: a new hand only for more cards, strength only for who can attack.
            a.wheel > 0 -> value148(a, user) > 0
            a.any148 -> value(a, user) > 0
            a.any149 || a.any153 -> value(a, user) > 0
            a.back != null -> a.draw > 0 || backWorth(a.back!!) > 0
            else -> a.any
        }

        /** Roughly what an ability is worth (to pick one). */
        fun value(a: Ability, user: Entry? = null, about: Entry? = null): Int = (if (a.parts.isEmpty()) 0 else a.parts.sumOf { p -> if (p.need?.let { met(it, null) } != false) value(p, user, about) else 0 }) +
            // Since 1.144.
            (if (a.any144) (3 + a.manifestCounters) * (a.manifest + a.manifestHand) + (if (a.turnUp) board.maxOfOrNull { upGain(it) }?.coerceAtLeast(0) ?: 0 else 0) else 0) +
            // Since 1.152.
            (if (a.any153) value153(a, user) else 0) +
            (if (a.any152) value152(a, user, about) + (a.back?.let { backWorth(it) } ?: 0) + (if (a.entomb > 0 && reanimator) 4 else 0) + (a.dig?.let { d -> minOf(d.take, 1 + (d.count?.let { tally(it, user) } ?: d.top) / 3).let { if (d.field) 6 * it else 2 * it } } ?: 0) + 2 * (a.impulseCount?.let { tally(it, user) } ?: a.impulse) + (if (a.topOnto != null) 3 else 0) else 0) +
            // Since 1.146.
            (if (a.any146) (if (a.digLife) myLife / 2 else 0) + (if (a.doubleLife || a.lifeTo > myLife) 2 else 0) + (if (a.swapLife) ((life.maxOrNull() ?: 0) - myLife).coerceAtLeast(0) else 0) else 0) +
            // Since 1.145.
            (if (a.any145) (if (a.prepare && user?.prepared == false) user.card?.prepared?.let { spellWorth(it) } ?: 0 else 0) + (if (a.unlock) board.maxOfOrNull { doorGain(it) } ?: 0 else 0) else 0) +
            // Since 1.143.
            (if (a.any143 && user != null) (if (a.turn > 0) turnGain(user, a).coerceAtLeast(0) else 0) + (if (a.marks != 0 && turnGain(user, a) > 0) 2 else 0) else 0) +
            // Since 1.141: amounts that depend on a creature, counters, lands.
            amountWorth(a.amount, user, about) + a.selfCounters + a.countersTarget + a.itCounters + (if (a.countersAll > 0) a.countersAll * board.count { it.creature } else 0) + 3 * a.landRamp +
            (if (a.countersOn > 0) a.countersOn * board.count { fits(a.countersWho!!, it, user) } else 0) + 2 * a.draw + 3 * a.drainEach + a.drainOne + a.tokens * tokenWorth(a.token) + a.treasures + a.artifacts +
            a.lootDraw + a.mill / 2 + (if (a.reanimate > 0) reanimationWorth(a) else 0) + a.toHand * 2 +
            (if (a.copyExiled) graveyard.filter { it.creature || "Artifact" in it.types }.maxOfOrNull { worth(it) } ?: 0 else 0) +
            (if (a.copyArtifactToken) 2 else 0) + (if (a.polymorph > 0) 6 else 0) + a.copies * 4 + a.flicker * 3 +
            // Since 1.124: Saw in Half's two copies, Planar Genesis's land or card.
            (if (a.sawInHalf) 8 else 0) + 2 * a.digLand +
            (if (a.doubleStrikeFor != null) board.filter { it.creature && it.isA(a.doubleStrikeFor!!) }.sumOf { gearPower(it).first } else 0) +
            (if (a.sacrificeForToken > 0) a.sacrificeForToken - 1 else 0) + a.exileGraveyard * (if (board.any { it.card?.leaveToken != null }) 2 else 0) +
            (if (a.copyArtifact) 2 + (board.filter { it.card != null && it.isA("artifact") }.maxOfOrNull { artifactCopyWorth(it.card!!) } ?: 0) else 0) +
            a.populate * 2 +
            // Since 1.63: proliferate, poison (a sure knockout with proliferate to follow), an emblem for every creature.
            a.proliferate * proliferateWorth() + (if (a.poison + a.poisonTo > 0) (if (f.proliferate) 15 else 3) else 0) +
            a.emblemAnthem * 2 * board.count { it.creature } +
            // Since 1.69: Alquist Proft's X draws.
            (if (a.drawX) 6 else 0) +
            // Since 1.140.
            20 * a.extraTurns + (if (a.drawGreatest) 2 * greatestPower() else 0) + (if (a.gainLife > 0 && f.life) 1 else 0) +
            (if (a.doubleAll) board.filter { it.creature }.sumOf { it.counters } else 0) + (if (a.pumpGreatest) greatestPower() * board.count { it.creature && it.turn < turn } else 0) +
            // Since 1.142.
            (if (a.any142) value142(a, user) else 0) + (if (a.teamPump > 0) a.teamPump * board.count { it.creature && canHit(it) } else 0) + a.selfPump + (if (a.any148) value148(a, user) else 0) + (if (a.any149) value149(a) else 0)

        private fun value142(a: Ability, user: Entry?): Int = (if (a.choices.isEmpty()) 0 else modesOpen(a, user).sumOf { value(it, user, subject) }) +
            (a.search?.let { if (it.to == To.FIELD) 8 else 4 * it.n } ?: 0) + 2 * a.landsToHand + (if (a.copyWho != null) (if (a.copyAll) board.filter { fits(a.copyWho!!, it, user) }.sumOf { copyWorth(it) } else copyTarget(a.copyWho!!, user)?.let { a.copyTimes * copyWorth(it) } ?: 0) else 0) +
            (if (a.copyIt || a.copyOn) 4 else 0) + a.bestPump + (if (a.bestHaste) board.filter { it.creature && it.turn == turn && !hasHaste(it) }.maxOfOrNull { it.power + it.counters } ?: 0 else 0) +
            (if (a.teamHaste) board.sumOf { if (it.creature && it.turn == turn && !hasHaste(it)) it.power + it.counters else 0 } else 0) + (if (a.itHaste) 1 else 0) +
            (if (a.freeCast > 0) 2 * (freePick(a.freeCast, a.freeKind)?.manaValue ?: 0) else 0) + (if (a.copyTrigger) bestTriggerWorth else 0)

        /**
         * Tap abilities and abilities paid with mana (since 1.55): each permanent uses its best one when it pays; a
         * creature that does doesn't attack (unless the ability is worth less than its power). Abilities without {T}
         * (Varina's Zombies) go again while the mana lasts.
         */
        fun abilities(start: List<Pair<Set<Char>, Int>>, taps: Boolean = true): List<Pair<Set<Char>, Int>> {
            var pool = start
            // A land's token ability (Mirrex, Castle Ardenvale; since 1.70): its cost and the land's own mana for its {T}.
            if (taps) for (b in board.filter { it.card?.landTaps?.isNotEmpty() == true && it.tapped != turn && (it.source?.from ?: Int.MAX_VALUE) <= turn }) {
                val a = b.card!!.landTaps.filter { it.tokens > 0 }.maxByOrNull { value(it) } ?: continue
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(a.cost.generic + 1, a.cost.pips)) ?: continue
                b.tapped = turn
                use(a, b)
            }
            if (taps) pool = tapEach(pool, after = false)
            if (f.topLife) castTopForLife()
            for (b in board.toList()) {
                val c = b.card ?: continue
                for (a in c.activated) repeat(if (a.ownCounters > 0 && a.cost.manaValue == 0) b.counters else if (a.payLife > 0 && a.cost.manaValue == 0) 15 else 3) {
                    if (a.payLife > 0 && a.oncePerTurn && (b to a) in firedThisTurn) return@repeat
                    if (late && a.passing) return@repeat
                    if (b !in board || b.card !== c || !abilityReady(a, b) || !canDiscard(a, b)) return@repeat
                    if (a.exhaust && (b to a) in exhausted) return@repeat
                    if (a.exileGraveyard > 0 && graveyard.size < a.exileGraveyard) return@repeat
                    if (!canSpend(pool, abilityCost(a, b)) || !costPaid(a, b, pay = false)) return@repeat
                    pool = spend(pool, abilityCost(a, b)) ?: return@repeat
                    payDiscard(a)
                    costPaid(a, b, pay = true)
                    if (a.payLife > 0 && a.oncePerTurn) firedThisTurn.add(b to a)
                    if (a.exhaust) exhausted += b to a
                    if (a.exileGraveyard > 0) leftGraveyard(graveyard.sortedBy { if (it.creature) worth(it) + 10 else 0 }.take(a.exileGraveyard))
                    val copy = Ability().also { x -> x.tokens = a.tokens; x.token = a.token; x.draw = a.draw; x.drainEach = a.drainEach; x.drainOne = a.drainOne; x.treasures = a.treasures; x.artifacts = a.artifacts }
                    use(if (a.exileGraveyard > 0) copy else a, b)
                    pool = copyAbility(a, b, pool)
                    if (a.sacrificeSelf && b in board) sacrificed(b)
                    subject = null
                }
            }
            return pool
        }

        /** The abilities with {T}: before combat (a creature that does more by attacking keeps it for that), or [after] it. */
        private fun tapEach(start: List<Pair<Set<Char>, Int>>, after: Boolean): List<Pair<Set<Char>, Int>> {
            var pool = start
            val hasteAbilities = board.any { it.card?.abilityHaste == true }
            for (b in board.toList()) {
                val c = b.card ?: continue
                if (b !in board || c.taps.isEmpty() || b.tapped == turn) continue
                if (b.creature && b.turn >= turn && !hasHaste(b) && !hasteAbilities) continue
                // Since 1.148: after combat it costs no attack; one with vigilance does both.
                if (after && (b in spent || !b.creature)) continue
                val attack = if (b.creature && !after && mayAttack(b)) hitPower(b).first else 0
                val both = !after && f.tapLater && b.creature && canHit(b) && vigilant(b)
                val pick = c.taps.filter { !it.bestPumpX && !(both && !it.forCombat) && !(after && it.forCombat) && abilityReady(it, b) && canDiscard(it, b) && canSpend(pool, abilityCost(it, b)) && costPaid(it, b, pay = false) &&
                    (!it.exhaust || (b to it) !in exhausted) &&
                    (!it.drawX || pool.sumOf { m -> m.second } - it.cost.manaValue >= 2) }
                    .maxByOrNull { value(it, b) } ?: continue
                if (b.creature && attack > 2 && value(pick, b) < attack) continue
                // Since 1.142: no attack given up for haste nobody needs, a copy of nothing and the like.
                if (b.creature && pick.any142 && value(pick, b) < maxOf(1, attack)) continue
                pool = spend(pool, abilityCost(pick, b)) ?: continue
                payDiscard(pick)
                costPaid(pick, b, pay = true)
                b.tapped = turn
                pool = drawX(pick, pool)
                if (pick.exhaust) exhausted += b to pick
                use(pick, b)
                pool = copyAbility(pick, b, pool)
                // Since 1.134: it sacrificed itself to pay (Priest of Fell Rites), after choosing what comes back.
                if (pick.sacrificeSelf && b in board) sacrificed(b)
                subject = null
            }
            return pool
        }

        /** What lands do besides mana and tokens, and "+X/+0", with the mana left after the spells and equipping (since 1.142). */
        fun landAbilities(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            for (b in board.filter { it.card?.landTaps?.isNotEmpty() == true && it.tapped != turn && (it.source?.from ?: Int.MAX_VALUE) <= turn }) {
                val a = b.card!!.landTaps.filter { !it.bestPumpX && abilityReady(it, b) && value(it, b) > 0 && canSpend(pool, it.cost) && canDiscard(it, b) && (!it.sacrificeSelf || sources.count { s -> !s.creature } > (if (it.search != null) 4 else 6)) && costPaid(it, b, pay = false) }.maxByOrNull { value(it, b) } ?: continue
                pool = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(a.cost.generic + 1, a.cost.pips)) ?: continue
                payDiscard(a)
                costPaid(a, b, pay = true)
                b.tapped = turn
                use(a, b)
                if (a.sacrificeSelf && b in board) sacrificed(b)
                subject = null
            }
            for (b in board.toList()) {
                val a = (b.card?.landTaps.orEmpty() + b.card?.taps.orEmpty()).firstOrNull { it.bestPumpX } ?: continue
                if (b.tapped == turn || b.isA("land") && (b.source?.from ?: Int.MAX_VALUE) > turn || b.creature && b.turn >= turn && !hasHaste(b)) continue
                val left = ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(a.cost.generic + (if (b.isA("land")) 1 else 0), a.cost.pips)) ?: continue
                val x = left.sumOf { it.second }
                val best = board.filter { it !== b && it.creature && it.tapped != turn && canHit(it) }.maxByOrNull { gearPower(it).first } ?: continue
                if (x < 2) continue
                b.tapped = turn
                pump(best, x)
                pool = emptyList()
            }
            return pool
        }

        /** "Whenever you activate an ability, you may pay {2}. If you do, copy it" (since 1.142). */
        private fun copyAbility(a: Ability, user: Entry, start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            if (!f.copyAbility || user !in board && a.selfCounters > 0) return start
            val cost = board.firstNotNullOfOrNull { it.card?.copyAbilityPay } ?: return start
            if (value(a, user) < 2) return start
            val left = ManaOddsCalc.pay(start, cost) ?: return start
            use(a, user)
            return left
        }

        /**
         * An ability's sacrifice, blight or counter cost (since 1.69): whether something can pay it and the ability is worth
         * what it costs, and with [pay] paying it. Sacrificed: what's worth least (tokens, then the creatures whose death
         * sets off most); blight: the creature [minusOwnTarget] picks.
         */
        fun costPaid(a: Ability, user: Entry, pay: Boolean): Boolean {
            // Since 1.146: the life it costs, below what we'd keep only to finish the opponents. Cards for life while the hand has room.
            if (a.payLife > 0 && !pay) {
                val finish = a.drainEach + a.drainOne > 0 && life.filter { it > 0 }.let { open -> open.all { it <= a.drainEach } || open.size == 1 && open[0] <= a.drainOne } && myLife - a.payLife >= lifeLeast() && !fixedLife()
                if (!finish && !canPayLife(a.payLife) || a.draw > 0 && hand.size >= 10) return false
            }
            // Since 1.152: its own counters, for more than they're worth on it or to finish an opponent; others tapped for it.
            if (a.ownCounters > 0) {
                if (user.counters < a.ownCounters) return false
                val times = if (a.cost.manaValue == 0) user.counters / a.ownCounters else 1
                val wins = a.drainOne + a.drainEach > 0 && life.sumOf { it.coerceAtLeast(0) }.let { left -> times * a.drainOne >= left || times * a.drainEach >= life.max() }
                if (!pay && !wins && value(a, user) <= a.ownCounters + (if (user.power + user.counters <= a.ownCounters) 2 else 0)) return false
                if (pay) user.counters -= a.ownCounters
            }
            a.tapSome?.let { (n, who) ->
                val idle = board.filter { it !== user && fits(who, it, user) && it.tapped != turn && it.source == null && !it.treasure && (!it.creature || (it !in spent) && (late || !canHit(it) || it.power + it.counters <= 0)) }
                if (idle.size < n) return false
                if (pay) idle.sortedBy { it.power }.take(n).forEach { it.tapped = turn }
            }
            a.pod?.let { k ->
                if (pay) return@let
                if (board.none { podGain(k, it, a, user) > 0 }) return false
            }
            if (a.payLife > 0 && a.selfPump > 0 && !(user.creature && user.tapped != turn && (user.turn < turn || hasHaste(user)))) return false
            val gain = value(a, user)
            if (a.payLife > 0 && gain <= 0) return false
            // Since 1.134: sacrificing itself (paid by the caller after the ability) only when what comes back is worth more.
            if (a.sacrificeSelf && selfLoss(user) >= gain) return false
            if (a.pod != null) {
                if (pay) board.maxByOrNull { podGain(a.pod!!, it, a, user) }?.let { sacrificed(it); subject = it }
            } else a.sacrificeCost?.let { kind ->
                val victim = board.filter { e -> e !== user && !e.card.leads() && sacrificeKind(e, kind) }
                    .minByOrNull { lossFor(a, it) - (if (a.amount != null) value(a, user, it) else 0) } ?: return false
                if (lossFor(a, victim) >= (if (a.amount != null) value(a, user, victim) else gain)) return false
                if (pay) { sacrificed(victim); subject = victim }
            }
            // Since 1.141: "sacrifice a Goblin", "sacrifice two artifacts".
            a.sacWho?.let { who ->
                val gone = victims(who, a.sacCount, user, a = a) { value(a, user, it) / a.sacCount } ?: return false
                if (pay) { gone.forEach { sacrificed(it) }; subject = gone.first() }
            }
            if (a.blightCost > 0) {
                val target = minusOwnTarget(a.blightCost, may = false) ?: return false
                val loss = minOf(a.blightCost, (target.power + target.counters).coerceAtLeast(0)) - (if (minusWorth()) 2 * a.blightCost else 0)
                if (loss >= gain) return false
                if (pay) minus(target, a.blightCost)
            }
            if (a.counterCost > 0) {
                val from = board.filter { it.creature && it.counters > 0 }.minByOrNull { if (it.card.leads()) 1 else 0 } ?: return false
                if (pay) from.counters--
            }
            if (pay && a.payLife > 0) lose(a.payLife)
            if (pay) user.marks -= a.marksCost
            return true
        }

        /** What a permanent sacrificing itself loses: next to nothing for an artifact that does nothing else (Wayfarer's Bauble). */
        private fun selfLoss(e: Entry): Int {
            val c = e.card ?: return sacrificeLoss(e)
            val idle = !e.creature && e.source == null && !c.equipment && !c.aura && c.reactions.isEmpty() && c.castTriggers.isEmpty() && c.anthem == 0 &&
                c.lords.isEmpty() && c.drawTurn + c.drainTurn + c.oneTurn + c.tokensTurn == 0 && c.effects().count { it.any } <= 1
            return if (idle) 1 else sacrificeLoss(e) - lossPays(e)
        }

        /**
         * What sacrificing [e] for [a] loses, less what its death gives. For damage a creature that can attack counts for the
         * turns to come too, unless the damage finishes a player (since 1.141).
         */
        private fun lossFor(a: Ability, e: Entry): Int {
            val loss = sacrificeLoss(e) - lossPays(e)
            if (!e.creature || a.draw + a.tokens + a.treasures + a.reanimate + a.selfCounters > 0) return loss
            val each = a.drainEach + (a.amount?.takeIf { it.gives == Gives.EACH }?.let { amountOf(it, null, e, 0) } ?: 0)
            val one = a.drainOne + (a.amount?.takeIf { it.gives == Gives.ONE }?.let { amountOf(it, null, e, 0) } ?: 0)
            if (each + one == 0) return loss
            if (life.any { it > 0 && it <= each + one }) return loss - 20
            // The damage it would still deal by attacking until the opponents are out, against what it deals now.
            return if ((e.power + e.counters).coerceAtLeast(0) * turnsLeft() >= one + each * life.count { it > 0 }) 1000 else loss
        }

        /** About how many turns the creatures on the battlefield still need. */
        private fun turnsLeft(): Int = (life.sumOf { it.coerceAtLeast(0) } / board.sumOf { if (it.creature) (it.power + it.counters).coerceAtLeast(0) else 0 }.coerceAtLeast(1)).coerceIn(1, 10)

        fun sacrificeKind(e: Entry, kind: String) = when (kind) {
            "creature" -> e.creature
            "artifact" -> e.isA("artifact") && !e.isA("land") && !e.creature && e.on == null
            else -> e.art == kind
        }

        /** What sacrificing [e] to an ability loses: a creature's worth, a spare token next to nothing, a mana rock its mana. */
        fun sacrificeLoss(e: Entry): Int = when {
            f.dieBack && backHow(e).let { it != null && it != BackHow.LATER } -> 0
            e.creature -> keepWorth(e) - (if (deathDrains(e, true) > 0) 2 else 0)
            e.token -> if (manaToken(e) || e.art == "clue") 1 else 0
            else -> 3 + 2 * (e.source?.amount ?: 0)
        }

        /** "{X}…: draw X cards" (Alquist Proft, since 1.69): X is the mana left, up to five. */
        fun drawX(a: Ability, pool: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            if (!a.drawX) return pool
            val x = minOf(5, pool.sumOf { it.second })
            draw(x)
            return ManaOddsCalc.pay(pool, ManaOddsCalc.Cost(x, emptyList())) ?: emptyList()
        }

        /** Sneak Attack: a creature from the hand that couldn't be cast comes in with haste and goes at the end of the turn. */
        fun sneakAttack(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            val cost = board.firstNotNullOfOrNull { it.card?.sneakCost } ?: return pool
            for (c in hand.filter { it.creature && (it.power >= 3 || enterWorth(it) >= 3) }.sortedByDescending { worth(it) }) {
                pool = spend(pool, cost) ?: break
                hand.remove(c)
                enter(c, cheated = true, haste = true).sacrificeAtEnd = true
            }
            return pool
        }

        /** Pumps paid with the mana left, the most damage per mana first (since 1.55). */
        fun activatedPumps(start: List<Pair<Set<Char>, Int>>, attackers: List<Entry>, extra: HashMap<Entry, Int>): List<Pair<Set<Char>, Int>> {
            var pool = start
            // Since 1.152: all the mana for a Mirror Entity, when that's more than the creatures hit for.
            board.firstOrNull { it.card?.baseX != null }?.let { b ->
                val x = potential(pool).sumOf { it.second }
                val gain = baseGain(attackers.filter { fits(b.card!!.baseX!!, it, b) }, x)
                if (x > 0 && gain > 0) spend(pool, ManaOddsCalc.Cost(x, emptyList()))?.let { pool = it; base(b.card!!.baseX!!, x, b) }
            }
            val pumps = board.flatMap { b -> b.card?.pumps.orEmpty().map { b to it } }
            if (pumps.isEmpty()) return pool
            repeat(20) {
                val best = pumps.map { (b, p) ->
                    val gain = if (p.kind == null) (if (b in attackers) p.amount else 0) else p.amount * attackers.count { it.isA(p.kind) }
                    Triple(b, p, gain)
                }.filter { it.third > 0 && canSpend(pool, it.second.cost) }.maxByOrNull { it.third * 10 / maxOf(1, it.second.cost.manaValue) } ?: return pool
                pool = spend(pool, best.second.cost) ?: return pool
                val (b, p, _) = best
                if (p.kind == null) extra[b] = (extra[b] ?: 0) + p.amount
                else attackers.filter { it.isA(p.kind) }.forEach { extra[it] = (extra[it] ?: 0) + p.amount }
            }
            return pool
        }

        /**
         * Sacrifice abilities (Baba Lysaga): tapped once a turn when they can be, sacrificing the cheapest permanents that
         * cover enough card types: Food, Clue and Treasure tokens first, then creature tokens, spare lands, then cards.
         */
        fun sacrificeForValue(t: Int) {
            val hasteAbilities = board.any { it.card?.abilityHaste == true }
            // Marvin has the abilities of the other creatures (since 1.54).
            val shared = board.firstNotNullOfOrNull { it.card?.sacrifice }
            var untaps = board.count { it.card?.untapsOther == true }
            var liquimetal = board.count { it.card?.liquimetal == true }
            for (user in board.toList()) {
                val ability = user.card?.sacrifice ?: shared?.takeIf { user.card?.copiesAbilities == true } ?: continue
                if (user !in board || !(user.turn < t || user.haste || hasteAbilities || user.gear.any { it.grantsHaste })) continue
                // Instill Energy on it untaps it once; Patriar's Seal, Thousand-Year Elixir or Tyvar untap one creature each.
                var uses = 1 + (if (user.gear.any { it.untapsOwn }) 1 else 0)
                while (uses > 0) {
                    val usedLiquimetal = sacrificeOnce(user, ability, liquimetal > 0) ?: break
                    if (usedLiquimetal) liquimetal--
                    uses--
                    if (uses == 0 && untaps > 0) {
                        untaps--
                        uses++
                    }
                }
            }
        }

        /**
         * One use of a sacrifice ability: whether Liquimetal had to make one of the permanents an artifact, or null when
         * there's nothing good enough to sacrifice.
         */
        fun sacrificeOnce(user: Entry, ability: SacrificeAbility, liquimetal: Boolean): Boolean? {
            val t = turn
            val lands = board.count { LAND_TYPE in it.types }
            fun cost(e: Entry): Int = when {
                e.token && !e.creature && LAND_TYPE !in e.types -> 0
                e.token && e.creature -> 1 + (e.power + e.counters) / 2
                LAND_TYPE in e.types && !e.creature -> if (lands > 5) 2 else 8
                else -> 3 + (e.card?.manaValue ?: 0) + e.power + e.counters + 4 * e.gear.size +
                    (if (e.card?.let { it.anthem > 0 || it.castTriggers.isNotEmpty() || it.enterTriggers.isNotEmpty() || it.drawTurn > 0 || it.artifactDrain || it.sacCounters } == true) 4 else 0)
            }
            val candidates = board.filter { it !== user && it.types.isNotEmpty() && !it.card.leads() && it.on == null }
                .sortedBy(::cost).take(8)
            val artifactBit = 1 shl cardTypes.indexOf("Artifact")
            // Liquimetal Coating can make one of them an artifact.
            val free = if (liquimetal) artifactBit else 0
            val masks = IntArray(candidates.size) { i -> candidates[i].types.fold(0) { m, ty -> m or (1 shl cardTypes.indexOf(ty)) } }
            if (Integer.bitCount(masks.fold(free) { a, m -> a or m }) < ability.types) return null
            val costs = IntArray(candidates.size) { cost(candidates[it]) }
            // The cheapest set of up to [count] permanents covering enough types (at most 8 to choose from).
            var best = 0
            var bestCost = Int.MAX_VALUE
            var bestMask = 0
            fun search(from: Int, picked: Int, mask: Int, total: Int, size: Int) {
                if (total >= bestCost) return
                if (Integer.bitCount(mask or free) >= ability.types) {
                    best = picked
                    bestCost = total
                    bestMask = mask
                    return
                }
                if (size == ability.count) return
                for (i in from until candidates.size) search(i + 1, picked or (1 shl i), mask or masks[i], total + costs[i], size + 1)
            }
            search(0, 0, 0, 0, 0)
            if (bestCost == Int.MAX_VALUE) return null
            val usedLiquimetal = liquimetal && Integer.bitCount(bestMask) < ability.types
            val chosen = candidates.filterIndexed { i, _ -> best and (1 shl i) != 0 }
            for (e in chosen) {
                board.remove(e)
                e.source?.let { sources.remove(it) }
                board.filter { it.on === e }.forEach(::loose)
                left(e, artifact = "Artifact" in e.types || usedLiquimetal && e === chosen.first())
            }
            user.tapped = t
            each(ability.drain, 3)
            draw(ability.draw)
            return usedLiquimetal
        }

        /** A sacrificed permanent: what the deck's cards do about it (since 1.54); its card goes to the graveyard (1.55). */
        fun left(e: Entry, artifact: Boolean, sacrificed: Boolean = true) {
            val land = LAND_TYPE in e.types
            if (e.creature) diedNow++
            if (sacrificed) react(On.SACRIFICE, e)
            react(On.DIE, e)
            if (f.gains) gainOn(GainOn.DIE, e)
            for (b in board.toList()) {
                val c = b.card ?: continue
                if (artifact && c.artifactDrain) one(b.power + b.counters, 3)
                if (land && c.landLeavesToken > 0) token(c.landLeavesToken)
                if (land && c.landSacToken > 0) {
                    token(c.landSacToken)
                    // "… and untap this creature": a stun counter comes off instead.
                    if (b.stun > 0) { b.stun--; b.stunTurn = turn }
                }
                if (c.sacCounters) board.filter { it.creature }.forEach { addCounters(it, 1) }
                if (e.token) each(c.tokenDrain, 3)
                if ((e.creature || artifact) && b !== e) each(c.dieDrain * (if (e.creature) times(On.DIE, e, b) else ownTimes(b)), 3)
            }
            e.card?.leavesToken?.takeIf { it > 0 }?.let { token(it) }
            // A creature dying (since 1.64): Blood Artist and the like, its own "this creature or another"; one with a -1/-1
            // counter: Blowfly Infestation, The Scorpion God.
            if (f.deaths && e.creature) {
                // Since 1.70: "when this creature dies" (Doomed Traveler, Atsushi), a token copy (Vaultborn Tyrant), Wilhelt.
                e.card?.let { c ->
                    if (c.onDeath.any) repeat(times(On.DIE, e, e)) { act(c.onDeath, e, e) }
                    if (c.deathCopy && !e.token) enter(c, cheated = true, token = true)
                }
                if (!e.decayed) for (b in board.toList()) b.card?.deathToken?.let { (kind, k) ->
                    if (b !== e && (kind == null || e.isA(kind))) repeat(times(On.DIE, e, b)) { token(k.power, k).also { it.decayed = b.card!!.deathTokenDecayed } }
                }
                if (life.any { it > 0 }) {
                    each(deathDrains(e, true), 3)
                    one(deathDrains(e, false), 3)
                    draw(deathDrains(e, null) / 2)
                    if (f.deathLife) for (b in board.toList()) if ((b.card?.deathLife ?: 0) > 0 && b.card!!.deathDrains.any { d -> !(b === e && d.another && !d.self) && !(d.nontoken && e.token) && (d.kind == null || e.isA(d.kind)) }) lose(b.card!!.deathLife, damage = true)
                    e.card?.deathDrains?.forEach { d -> if (d.self || !d.another) repeat(times(On.DIE, e, e)) { if (d.each) each(d.amount, 3) else one(d.amount, 3); draw(d.draw) } }
                }
                if (e.minus > 0) for (b in board.toList()) b.card?.let { c ->
                    if (c.minusDeathDraw) draw(1)
                    if (c.minusDeathSpread) minusTarget(1)
                }
            }
            // Since 1.153: undying, persist and the like.
            val again = backHow(e)
            if (!e.token && !e.exileOnLeave) e.self?.let { if (it in leaders) command += it else graveyard += it }
            if (again != null) e.self?.let { comeBack(it, again) }
            // The other cards of a creature that mutated.
            if (f.mutate && !e.exileOnLeave) for (u in e.under) if (u in leaders) command += u else graveyard += u
        }

        /** The lands still to play this turn: one, and more with Azusa, Exploration or Explore (since 1.62). */
        var landDrops = 0

        /**
         * Plays the extra land drops left, with the mana of those that come in untapped added to [start]. Since 1.62;
         * since 1.124 also the mana Lotus Cobra and the like make for the lands that just entered.
         */
        fun extraLands(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            while (landDrops > 0 && ((if (f.fromTop) pull(land = true) else Unit).let { hand.any { it.land } } || landsBack() && graveyard.any { it.land })) {
                val s = playLand() ?: break
                if (s.from <= turn) pool = pool + (s.colours to s.amount)
            }
            if (landfallManaNow > 0) { pool = pool + (own.ifEmpty { setOf('C') } to landfallManaNow); landfallManaNow = 0 }
            return pool
        }

        /**
         * Casts the ritual that makes [c] payable (Dark Ritual for a {4}{B} with three lands); the mana left with the
         * ritual's added, or null when no ritual does it. Since 1.62.
         */
        fun ritualFor(pool: List<Pair<Set<Char>, Int>>, c: WinCard): List<Pair<Set<Char>, Int>>? {
            // Since 1.152: a creature exiled from the hand for its mana.
            for (r in hand.filter { it.handMana != null && it !== c && it.manaValue < c.manaValue + 2 }) {
                if (ManaOddsCalc.pay(potential(pool) + r.handMana!!, costOf(c)) == null) continue
                hand.remove(r)
                return pool + r.handMana!!
            }
            for (r in hand.filter { it.ritual.isNotEmpty() && it !== c && sacrificeReady(it) && ritualOf(it).sumOf { m -> m.second } > it.manaValue }.sortedBy { it.manaValue }) {
                val mana = ritualOf(r)
                val test = ManaOddsCalc.pay(potential(pool), costOf(r)) ?: continue
                if (ManaOddsCalc.pay(test + mana, costOf(c)) == null) continue
                val left = spend(pool, costOf(r), r.manaValue) ?: continue
                cast(r)
                return left + mana
            }
            return null
        }

        /**
         * Spell // land cards in hand become their spell (Malakir Rebirth) when the deck has lands enough: three on the
         * battlefield and five counting the other lands in hand, and the spell is worth casting now. Since 1.62.
         */
        fun spellSides(pool: List<Pair<Set<Char>, Int>>) {
            val onBoard = board.count { it.isA("land") }
            if (onBoard < 3) return
            for (l in hand.filter { it.spellSide != null }.toList()) {
                val side = l.spellSide!!
                if (onBoard + hand.count { it.land && it.spellSide == null } < 5) return
                if (!useful(side, spellTriggers, creatureTriggers, fodder) || !ready(side) || !canSpend(pool, costOf(side))) continue
                hand.remove(l)
                hand += side
            }
        }

        fun playLand(): Source? {
            // As for the commander odds (since 1.71): the one adding the most missing colours ({C} isn't one), untapped
            // when its mana would be used this turn, else one that enters tapped.
            val have = HashSet<Char>()
            sources.forEach { have += it.colours }
            // Spell // land cards last: they may be cast as spells later (since 1.62).
            // Lotus Field waits until there are lands to sacrifice to it (since 1.69). The board is counted once, and only
            // when a land in the hand sacrifices some: with none, every land passes whatever the count is.
            val landsOnBoard = if (hand.any { it.land && (it.mana.sacrificesLands > 0 || it.bounce) })
                board.count { e -> e.isA("land") && (e.source?.until ?: 0) > turn } else 0
            if (f.fromTop) pull(land = true)
            val lands = (pulled?.takeIf { it.land && it in hand }?.let { listOf(it) } ?: hand).filter { it.land && landsOnBoard >= (if (it.bounce) 1 else it.mana.sacrificesLands) }
            val names = if (mazeDeck) gateNames() else emptySet()
            // A Maze's End deck plays Maze's End, then Gates with new names (since 1.54). With Crucible of Worlds a land
            // can come from the graveyard (since 1.55).
            val fromYard = if (lands.isEmpty() && landsBack()) graveyard.firstOrNull { it.land } else null
            // The lands an "enters tapped unless …" land sees are the same for every land played now, and only a land that
            // enters tapped reads them: worked out once, on first use (the board doesn't change before the land is picked).
            val out by lazy(LazyThreadSafetyMode.NONE) { landsOut() }
            // The hand without the land, which only a land that reveals one to come in untapped (Game Trail) reads.
            fun untappedNow(l: WinCard) = untapped(l, { out }, { hand.toMutableList().also { h -> h.remove(l) } })
            val land = (if (mazeDeck) lands.firstOrNull { it.mazeEnd } ?: lands.firstOrNull { "Gate" in it.subtypes && it.name !in names } else null)
                // Since 1.149: Reliquary Tower when there would be too many cards to keep.
                ?: (if (f.handMax && hand.size > HAND_SIZE + 1 && handMost() < Int.MAX_VALUE) lands.firstOrNull { it.noHandMax } else null)
                ?: lands.takeIf { it.isNotEmpty() }?.let { l ->
                    val costs = (hand.filter { !it.land } + command).map { it.cost }
                    ManaOddsCalc.chooseLand(
                        l, { it.mana }, { untappedNow(it) }, have, { manaPool() }, costs,
                        last = { it.spellSide != null || it.other != null }, sink = { manaSink() },
                    )
                }
                ?: fromYard ?: return null
            val up = untappedNow(land) && (land.enterLife == 0 || canPayLife(land.enterLife).also { if (it) lose(land.enterLife) })
            // A fetch land goes for its life.
            if (land.fetchLife in 1 until myLife) lose(land.fetchLife)
            if (f.elsewhere) (lent.any { it.first === land }).let { if (it || land === fromYard) fromElsewhere(land, it, land === fromYard, 0) }
            if (land === fromYard) leftGraveyard(listOf(land)) else { hand.remove(land); playedCard(land) }
            landDrops--
            // Since 1.69: lands making more than one mana (Lotus Field), for as long as their depletion counters last.
            // Lotus Field: the lands sacrificed to it are tapped for mana first, and gone next turn.
            repeat(land.mana.sacrificesLands) {
                board.filter { it.isA("land") && (it.source?.until ?: 0) > turn }.minByOrNull { it.source!!.colours.size * 10 + it.source!!.amount }?.let { it.source!!.until = turn }
            }
            val from = if (up) turn else turn + 1
            val source = Source(land.mana.colours, land.mana.amount, from, until = if (land.mana.uses > 0) from + land.mana.uses - 1 else Int.MAX_VALUE)
            sources += source
            val e = Entry(land, turn, 0, false, false, false).also { it.source = source }
            board += e
            makeAll(land.madeOnce)
            landEntered(e)
            if (land.bounce) bounceLand(e)
            if (land.chapters.isNotEmpty()) chapter(e, 0)
            // A fetch land and the land it finds both set off landfall (since 1.62).
            if (land.fetchLand) landEntered(e)
            return source
        }

        /** A land goes back to the hand for [e] (since 1.152): one with its own card, tapped for its mana first; the plainest one. */
        private fun bounceLand(e: Entry) {
            val back = board.filter { it !== e && it.isA("land") && it.card != null && (it.source?.until ?: 0) > turn }
                .minByOrNull { b -> b.source!!.amount * 10 + b.source!!.colours.size + (if (b.card!!.landTaps.isNotEmpty() || b.card!!.manaCount != null || b.card!!.manaPer != null) 20 else 0) } ?: return
            board.remove(back)
            // Its mana is still there this turn.
            back.source!!.until = turn
            hand += back.self ?: back.card!!
        }

        /**
         * The first combo that can be finished now: its missing cards at hand (or in the command zone) with the mana to
         * cast them, its {T} pieces out since last turn, the creatures and enablers it needs on the battlefield, and for
         * a loop a card that turns it into life loss (castable with it when it isn't out yet). Null when there's none.
         * Since 1.121 each piece has to be in a place Commander Spellbook allows ([ComboPlan.zones]): one that must enter
         * and is already out only counts when a blink card makes it enter again.
         */
        fun comboReady(pool: List<Pair<Set<Char>, Int>>): ComboKind? {
            if (combos.isEmpty()) return null
            val there = board.mapNotNull { it.card?.key }.toSet()
            val at = (hand + command).associateBy { it.key }
            val inHand = hand.map { it.key }.toSet()
            val yard = graveyard.map { it.key }.toSet()
            val library = (drawn until rest.size).map { rest[it].key }.toSet()
            for (combo in combos) {
                val cast = ArrayList<WinCard>()
                val ready = combo.keys.all { k ->
                    val z = combo.zones[k]
                    when {
                        z == null -> k in there || at[k]?.also { cast += it } != null
                        k in there -> 'B' in z || k in combo.reenterKeys && reentry(k)?.also { cast += it } != null
                        k in at && ('H' in z || 'C' in z || 'B' in z) -> { cast += at.getValue(k); true }
                        'G' in z && k in yard -> true
                        'L' in z && k in library -> true
                        // Dramatic Reversal exiled by Isochron Scepter as it enters: the Scepter is cast now.
                        'E' in z -> combo.exiledBy[k]?.let { x -> k in inHand && x in combo.keys && x !in there } == true
                        else -> false
                    }
                }
                if (!ready) continue
                if (graveyard.count { it.key !in combo.keys } < combo.graveyardCards) continue
                if (combo.opponentCreature && turn < OPPONENTS_HAVE_CREATURES) continue
                if (combo.keys.any { k -> at[k]?.tapPiece == true && k !in there }) continue
                if (board.any { e -> e.card?.let { it.key in combo.keys && it.tapPiece } == true && e.turn >= turn && !e.haste }) continue
                if (board.count { it.creature && it.card?.key !in combo.keys } < combo.creatures) continue
                if (combo.enablers.any { words ->
                        board.none { e -> e.card?.let { c -> c.key !in combo.keys && !c.land && words.any { it in c.text } } == true }
                    }
                ) continue
                if (combo.kind == ComboKind.LOOP && combo.keys.none { it in combo.payoffs } && combo.payoffs.none { it in there }) {
                    cast += hand.filter { it.key in combo.payoffs }.minByOrNull { it.manaValue } ?: continue
                }
                var p: List<Pair<Set<Char>, Int>>? = pool
                for (c in cast.distinct().sortedByDescending { it.manaValue }) p = p?.let { ManaOddsCalc.pay(it, costOf(c)) }
                // The mana Commander Spellbook says the combo needs, which may be more than casting what's missing.
                if (p != null && combo.manaNeeded != null && ManaOddsCalc.pay(pool, combo.manaNeeded) == null) continue
                if (p != null) return combo.kind
            }
            return null
        }

        /**
         * How a must-enter combo piece that is already out enters again (since 1.121): an empty list for a blink at the
         * end step from the battlefield (Teleportation Circle, Thassa), the blink card to cast with the combo (Ephemerate),
         * or null when it can't.
         */
        fun reentry(key: String): List<WinCard>? {
            val e = board.firstOrNull { it.card?.key == key }?.takeIf { it.creature && !it.token } ?: return null
            if (board.any { b -> b !== e && (b.card?.eachTurn?.flicker ?: 0) > 0 }) return emptyList()
            return hand.filter { it.onEnter.flicker > 0 && it.key != key }.minByOrNull { it.manaValue }?.let { listOf(it) }
        }

        /**
         * Whether a combo piece that has to enter during its combo (Commander Spellbook lists it as in hand) waits in hand
         * or the command zone: while the rest of that combo is on the battlefield, in hand or in the command zone (or
         * starts in the graveyard, library or exile), and none of its other must-enter pieces has come in already, unless
         * that one can be blinked. Since 1.120.
         */
        fun holding(c: WinCard): Boolean {
            if (!c.combo) return false
            val out = board.mapNotNull { it.card?.key }.toSet()
            val sight = out + hand.map { it.key } + command.map { it.key }
            return combos.any { p ->
                c.key in p.handKeys && c.key !in out && p.keys.all { it in sight || p.offHand(it) } &&
                    p.handKeys.none { it in out && it !in p.reenterKeys }
            }
        }

        /**
         * A tutor finds the missing piece (of the types it can find) of the combo closest to done; for a loop also the
         * card that makes it win. Into the hand, or on top of the library for Vampiric Tutor and the like. Since 1.142
         * the best other card when there's no combo to finish.
         */
        fun tutor(types: Set<String>, toTop: Boolean) {
            fun ok(c: WinCard) = types.isEmpty() || c.types.any { it in types }
            val i = comboPiece(::ok) ?: bestInLibrary(field = false, ::ok) ?: return
            val card = rest.removeAt(i)
            if (toTop) rest.add(drawn, card) else hand += card
        }

        /** Where in the library a missing piece of the combo closest to done is. */
        private fun comboPiece(ok: (WinCard) -> Boolean): Int? {
            if (combos.isEmpty()) return null
            val have = (board.mapNotNull { it.card } + hand + command)
            val haveKeys = have.map { it.key }.toSet()
            val out = board.mapNotNull { it.card?.key }.toSet()
            // A combo whose must-enter piece is already on the battlefield can't be finished (since 1.120), unless a
            // blink brings it in again; pieces that start in the graveyard, library or exile aren't fetched (since 1.121).
            val wanted = combos.filter { p -> p.handKeys.none { it in out && it !in p.reenterKeys } }.map { p ->
                val missing = (p.keys - haveKeys).filterNot(p::offHand).toMutableSet()
                if (p.kind == ComboKind.LOOP && p.keys.none { it in p.payoffs } && haveKeys.none { it in p.payoffs }) missing += PAYOFF
                p to missing
            }.filter { it.second.isNotEmpty() }.sortedBy { it.second.size }
            for ((plan, missing) in wanted) return (drawn until rest.size).firstOrNull { i ->
                val c = rest[i]
                (c.key in missing || PAYOFF in missing && c.key in plan.payoffs) && ok(c)
            } ?: continue
            return null
        }

        /**
         * Moves equipment onto the carrier, the biggest bonus first, while the mana lasts. Since 1.55 with Puresteel
         * Paladin's equip {0}, Bladehold War-Whip's {1} less and Forge Anew's first equip for {0}.
         */
        fun equip(start: List<Pair<Set<Char>, Int>>): List<Pair<Set<Char>, Int>> {
            var pool = start
            if (carrier() == null) return pool
            val loose = board.filter { e -> e.card?.let { it.equipment && it.gearBonus && it.equip != null } == true && e.on !== carrier(e.card) }
                .sortedByDescending { e -> e.card!!.let { it.bonus + (if (it.grantsDouble) 10 else 0) + (it.base ?: 0) } }
            val zero = board.any { it.card?.equipZero == true } && board.count { it.isA("artifact") } >= 3
            for (e in loose) {
                val card = e.card ?: continue
                var cost = card.equip ?: continue
                if (card.equipFor.isNotEmpty()) carrier(card)?.let { to -> card.equipFor.filter { (who, _) -> fits(who, to, null) }.minOfOrNull { it.second }?.let { cost = minOf(cost, it) } }
                cost -= board.filter { it !== e }.sumOf { it.card?.equipLess ?: 0 }
                if (zero) cost = 0
                if (cost > 0 && !equipFreeUsed && board.any { it.card?.firstEquipFree == true }) { cost = 0; equipFreeUsed = true }
                if (cost > 0) pool = spend(pool, ManaOddsCalc.Cost(cost, emptyList())) ?: continue
                val target = carrier(card) ?: continue
                e.on?.gear?.remove(card)
                target.gear += card
                e.on = target
            }
            return pool
        }

        companion object {
            val RAMP_KINDS = setOf(ManaOddsCalc.Kind.ROCK, ManaOddsCalc.Kind.CREATURE, ManaOddsCalc.Kind.RAMP)
            const val LAND_TYPE = "Land"
            /** Opponents are taken to have a creature (for combos that need one) from this turn. */
            const val OPPONENTS_HAVE_CREATURES = 4
            const val MAZE_GATES = 10
            const val ASCEND = 10
            /** Stands for "a card that turns the loop into life loss" among a combo's missing cards. */
            const val PAYOFF = "\u0000payoff"
            val LAND = setOf(LAND_TYPE)
            val CREATURE_TOKEN = setOf("Creature")
            val ARTIFACT_TOKEN = setOf("Artifact")
            /** Niko's Shard tokens (since 1.128). */
            val SHARD_TYPES = setOf("Enchantment")
            val SHARD_SUBTYPES = setOf("Shard")
            val BASIC_TYPES = setOf("Plains", "Island", "Swamp", "Mountain", "Forest")
            val PERMANENT_TYPES = setOf("Artifact", "Creature", "Enchantment", "Planeswalker", "Battle", "Land")
            val COLOUR_WORDS = mapOf("white" to 'W', "blue" to 'U', "black" to 'B', "red" to 'R', "green" to 'G')
        }
    }
}

/**
 * The win turns, kept in a file on the phone (not synced, not in the database) by deck, with a fingerprint of
 * what they were worked out from, so they're only worked out again when the deck, its card details or its
 * combos change. Since 1.52.
 */
class WinOddsStore(private val dir: File, private val db: AppDatabase) {
    @Serializable
    private data class Saved(val key: String, val odds: WinOdds)

    private val file get() = File(dir, "win_odds.json")
    private val mutex = Mutex()
    private var saved: MutableMap<String, Saved>? = null
    private val serializer = MapSerializer(String.serializer(), Saved.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The win turn of these cards, worked out in the background unless kept from before; null for decks without a
     * commander. The app's power level for the deck ([AppPower]) follows it (since 1.66).
     */
    suspend fun get(deckId: Long, cards: List<StatsCard>, identity: String, salt: SaltCard?): WinOdds? {
        if (cards.none { it.commander }) {
            if (cards.isNotEmpty()) WinTurns.put(deckId, null)
            return null
        }
        // Stopped when the one asking stops waiting (the deck page was left; since 1.122): nothing is kept then.
        kept(deckId, cards, identity, salt)?.let { odds ->
            WinTurns.put(deckId, odds)
            return odds
        }
        val odds = withContext(Dispatchers.Default) {
            val job = coroutineContext[kotlinx.coroutines.Job]
            WinOddsCalc.calculate(cards, identity, salt?.allCombos.orEmpty(), stop = { job?.isActive == false })
                .also { if (job?.isActive == false) throw kotlinx.coroutines.CancellationException("Win turn stopped") }
        }
        if (odds != null) keep(deckId, cards, identity, salt, odds)
        WinTurns.put(deckId, odds)
        if (odds != null) onWorkedOut?.invoke(deckId, odds)
        return odds
    }

    /** Hears a win turn the phone just worked out itself (not one kept or taken from the website): sent up. Since 1.123. */
    var onWorkedOut: ((Long, WinOdds) -> Unit)? = null

    private suspend fun keep(deckId: Long, cards: List<StatsCard>, identity: String, salt: SaltCard?, odds: WinOdds) = mutex.withLock {
        val all = saved ?: mutableMapOf()
        all[deckId.toString()] = Saved(fingerprint(cards, identity, salt?.allCombos.orEmpty()), odds)
        saved = all
        withContext(Dispatchers.IO) { runCatching { file.writeText(json.encodeToString(serializer, all)) } }
    }

    /**
     * Keeps the website's win turn for [deck] as if worked out here (its list, colours and rating were checked to be
     * the phone's), so it isn't played again. False for a deck without a commander. Since 1.123.
     */
    suspend fun adopt(deck: Deck, odds: WinOdds): Boolean {
        val cards = db.cardInfoDao().deckStats(deck.archidektId)
        if (cards.none { it.commander }) return false
        keep(deck.archidektId, cards, deck.colorIdentity, SaltCard.decode(deck.saltCard), odds)
        WinTurns.put(deck.archidektId, odds)
        return true
    }

    /** The win turn kept from before for exactly these cards, without working it out. */
    private suspend fun kept(deckId: Long, cards: List<StatsCard>, identity: String, salt: SaltCard?): WinOdds? {
        val key = fingerprint(cards, identity, salt?.allCombos.orEmpty())
        return load()[deckId.toString()]?.takeIf { it.key == key }?.odds
    }

    /** The same for a deck that isn't on screen (the bracket cards), reading its cards from the database. */
    suspend fun forDeck(deck: Deck): WinOdds? =
        get(deck.archidektId, db.cardInfoDao().deckStats(deck.archidektId), deck.colorIdentity, SaltCard.decode(deck.saltCard))

    /**
     * Fills in the app's power level of [deck] when its win turn is kept from before (quick); false when it would have
     * to be worked out (a deck without cards or a commander has none to work out: true). Since 1.66.
     */
    suspend fun fillKept(deck: Deck): Boolean {
        val cards = db.cardInfoDao().deckStats(deck.archidektId)
        if (cards.none { it.commander }) {
            if (cards.isNotEmpty()) WinTurns.put(deck.archidektId, null)
            return true
        }
        val salt = SaltCard.decode(deck.saltCard)
        val odds = kept(deck.archidektId, cards, deck.colorIdentity, salt) ?: return false
        WinTurns.put(deck.archidektId, odds)
        return true
    }

    private suspend fun load(): Map<String, Saved> = mutex.withLock {
        saved ?: withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString(serializer, file.readText()).toMutableMap() }.getOrDefault(mutableMapOf())
        }.also { saved = it }
    }

    companion object {
        private val webJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /**
         * [odds] as the website keeps a win turn (web/winodds-kt Website.kt webWinOddsJson: the odds plus what its pages
         * show), for sending one worked out on the phone. Since 1.123.
         */
        fun toWebJson(odds: WinOdds): String = kotlinx.serialization.json.buildJsonObject {
            put("odds", webJson.encodeToJsonElement(WinOdds.serializer(), odds))
            put("label", kotlinx.serialization.json.JsonPrimitive(odds.label))
            put("fourInTen", kotlinx.serialization.json.JsonPrimitive(odds.fourInTen))
            put("usual", kotlinx.serialization.json.JsonPrimitive(odds.usual))
            put("nineInTen", kotlinx.serialization.json.JsonPrimitive(odds.nineInTen))
            put("firstWin", kotlinx.serialization.json.JsonPrimitive(odds.firstWin))
            put("windowStart", kotlinx.serialization.json.JsonPrimitive(odds.window.first))
            put("windowEnd", kotlinx.serialization.json.JsonPrimitive(odds.window.last))
            put("damageText", kotlinx.serialization.json.JsonPrimitive(odds.damageText))
            put("comboShare", kotlinx.serialization.json.JsonPrimitive(odds.comboShare))
            put("mazeShare", kotlinx.serialization.json.JsonPrimitive(odds.mazeShare))
        }.toString()

        /** The odds in a win turn the website kept ([toWebJson]'s shape); null when it has none or can't be read. */
        fun fromWebJson(text: String): WinOdds? = runCatching {
            val odds = (webJson.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject)?.get("odds") ?: return null
            webJson.decodeFromJsonElement(WinOdds.serializer(), odds)
        }.getOrNull()

        fun fingerprint(cards: List<StatsCard>, identity: String, combos: List<SaltCombo>): String {
            val text = buildString {
                append(WinOddsCalc.VERSION).append('|').append(identity).append('|')
                cards.sortedWith(compareBy({ it.name }, { it.scryfallId })).forEach { append(it.toString()).append('\n') }
                combos.forEach { append(it.cards).append(it.results).append(it.needsBoard).append(it.prerequisites).append(it.zones).append(it.manaNeeded).append(it.reenters).append(it.exiledBy).append('\n') }
            }
            return MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
