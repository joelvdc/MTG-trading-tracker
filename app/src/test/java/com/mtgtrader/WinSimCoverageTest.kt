package com.mtgtrader

import com.mtgtrader.data.StatsCard
import com.mtgtrader.data.WinOddsCalc
import java.io.File
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The win turn's safety net (since 1.140): about 11,300 cards (since 1.153; the most played Commander cards and those of a number of
 * real decks), read line by line. A line is "read" when leaving it out changes what the win turn knows about the card.
 * The lines about winning that aren't read are listed in win-sim-unread.txt; the test fails when a line that was read no
 * longer is. It never goes online.
 *
 * After an intended change: RECORD_WIN_SIM=1 ./gradlew testDebugUnitTest --tests "*WinSimCoverageTest*", then look at the
 * difference in git. That also writes docs/win-turn-coverage.md, what is missing by mechanic.
 */
class WinSimCoverageTest {

    @Serializable
    private data class Card(
        val name: String, val cmc: Double = 0.0, val type: String = "", val cost: String = "", val produced: String = "",
        val text: String = "", val pt: String? = null, val loyalty: String? = null, val back: String? = null,
    )

    private val own = setOf('W', 'U', 'B', 'R', 'G')

    private val cards by lazy {
        val text = GZIPInputStream(javaClass.getResourceAsStream("/win-sim-cards.json.gz")!!).readBytes().decodeToString()
        Json.decodeFromString(ListSerializer(Card.serializer()), text)
    }

    /** Words of a line that can matter for the turn a deck wins. */
    private val matters = Regex(
        "damage|draw|token|monarch|initiative|venture into|dungeon|maximum hand size|additional (upkeep|beginning|main)|postcombat|defender|can.t attack|exalted|attacks? alone|vigilance|exert|untap (all|each|it|that|this|target)|combat phase|(double|triple) strike|discards? (their|your) hand|\\bpays? .*\\blife|life total|life you|lost life|or (less|more) life|loses? the game|\\+\\d+/|\\+x/|counter|loses? |double|additional|extra turn|onto the battlefield|add \\{|win the game|" +
            "from your graveyard|costs? .*less|gain.* life|infect|toxic|instead|haste|copy|search your library|without paying|lifelink|transform|convert|daybound|" +
            "prepared|unlock|^(disturb|craft with|aftermath)\\b|manifest|cloak|face up|face-down|time counter|^(mega)?morph|^(disguise|evoke|warp|impending|suspend|foretell|plot|prototype|offspring|bestow|mutate|level up|embalm|eternalize|encore)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Lines that can't matter for that turn: nobody stops us and the opponents' cards aren't there. Since 1.152. */
    private val cantMatter = listOf(
        // A plain mana ability: known from the colours the card makes.
        """^(?!.*(?:for each|equal to|\bx\b|activate only if|additional|instead|devotion))(?:[\w' ]+ — )?(?:\{[^}]+\},? )*\{t\}(?:, pay \d+ life)?: add [^.]+\.(?: (?:this|it) (?:land|artifact|creature|deals) [^.]*\.| spend this mana only [^.]+\.)?${'$'}""",
        // Keywords that only matter in a fight with other creatures.
        """^(?:vigilance|flash|flying|reach|menace|deathtouch|first strike|trample|defender|hexproof(?: from [^,]+)?|shroud|indestructible|fear|intimidate|shadow|skulk|horsemanship|islandwalk|swampwalk|forestwalk|mountainwalk|plainswalk|changeling|devoid|protection from [^,]+|ward[^,]*|convoke|partner)(?:[,;] (?:vigilance|flash|flying|reach|menace|deathtouch|first strike|trample|defender|hexproof(?: from [^,]+)?|shroud|indestructible|fear|intimidate|shadow|skulk|horsemanship|islandwalk|swampwalk|forestwalk|mountainwalk|plainswalk|changeling|devoid|protection from [^,]+|ward[^,]*|convoke|partner))*${'$'}""",
        // Spells that can't be countered.
        """^(?:this spell|[^.]*spells you (?:cast|control)) can't be (?:countered|copied)[^.]*\.${'$'}""",
        // A choice without an effect of its own.
        """^as [^.]+ enters(?: or is turned face up)?, choose (?:an? |two )(?:creature types?|colors?|opponent|basic land types?|card types?|nonland card name|player)[^.]*\.${'$'}""",
        // Removal and counterspells: the opponents' cards never stand in our way.
        """^(?:•\s*)?(?:(?:when(?:ever)?|at the beginning of) (?!you)[^,.]+, |\{[^:]*: |channel — [^:]*: )?(?:you may )?(?:destroy|exile|counter|tap) (?:up to (?:one|two|three|x) )?(?:other )?(?:target|all|each|another target) (?!.*(?:you control|you own|your graveyard|you may cast|you may play|creature or player|for each|return|manifest|untap|counter on))[^.]*\.(?: (?:it|they|that \w+|its controller|their controllers?|that \w+'s controller|activate only|this ability|then that \w+) [^.]*\.)*${'$'}""",
        // Damage to creatures only.
        """^(?:•\s*)?(?!.*(?:player|opponent|you control))(?:(?:when|whenever) this [^,.]+, )?(?:this \w+|[A-Z][^.,]*|it) deals? (?:\S+|damage equal to [^.]+?) (?:damage )?to (?:target|each|up to (?:one|two) target) (?:other )?(?:(?:attacking|blocking|tapped|nonland|other) )*(?:creature|planeswalker|creature or planeswalker)(?: [^.]*)?\.${'$'}""",
        // Blocking, prevention and protection.
        """^(?:•\s*)?(?!.*(?:draw|create|\+\d|haste|double strike|counter on|unless|\bif\b))[^.]*(?:regenerate|prevent (?:all|the next|half)|prevent \d+ of|can't be blocked|can't block|can't attack (?:you|or block)|can't be the target|damage can't be prevented|gains? (?:hexproof|indestructible|protection))[^.]*\.${'$'}""",
        // Opponents who attack, block, target or pay for it: they never do. Since 1.154 their spells, cards, lands and creatures count.
        """^(?:(?:when|whenever) (?:an opponent (?:attacks|blocks|targets|activates|taps|searches|shuffles|gains|commits|scries|becomes)|[^,.]* (?:attacks?|damage to|damage is dealt to) you\b(?! control)|(?![^,.]*attacks or)[^,.]* blocks\b|[^,.]*becomes blocked|this creature (?:blocks|becomes the target)|[^,.]*becomes the target of a spell or ability an opponent controls)|if an opponent would|your opponents can't|each opponent can't|(?:enchanted|target) player can't|at the beginning of combat on each opponent's turn|untap [^.]*during each other player's untap step)""",
        // One spell a turn each: the second never comes.
        """^whenever (?:an opponent|another player) casts their second spell""",
        // Evasion and staying power: nobody blocks or destroys anything.
        """^(?:•\s*)?(?:\{[^:]*: )?(?!.*(?:haste|double strike|lifelink|vigilance|create|draw|counter on (?:target|each|it(?! has))|\+[1-9x]\d*/|base power|becomes|can attack|exert|instead)).{0,90}?\b(?:gains?|have|has|get \+0/\+\w+(?: and gain)?) (?:(?:flying|reach|menace|deathtouch|first strike|trample|defender|hexproof(?: from [^,.]+?)?|shroud|indestructible|fear|intimidate|shadow|skulk|horsemanship|[a-z]+walk|protection from [^,.]+?|ward(?: \{\d\}|—[^.]+)?|banding|changeling)(?:,? and |, )?)+(?: until end of turn| as long as [^.]+)?\.(?: (?:it|they|this|activate|that creature)[^.]*(?:block|sorcery|target|indestructible|hexproof|damage)[^.]*\.)*${'$'}""",
        // An opponent's creature or permanent made harmless.
        """^(?!.*(?:draw a card|create|you gain|you control|return)).*(?:\bloses? all (?:other )?(?:abilities|card types)|loses all abilities)""",
        // What opponents' cards lose or can't do.
        """^(?:\{[^:]*: )?(?:until end of turn, )?(?:creatures|permanents|spells)(?: and spells)? (?:your opponents|an opponent|target opponent) (?:control|cast)s? (?:lose|can't|that|cost|enter|don't|get -)""",
        // Back to an opponent's hand.
        """^(?:•\s*)?(?:\{[^:]*: )?return (?:up to (?:one|two|three) )?(?:target|all|each|x target) (?!.*(?:you control|your graveyard|you own|draw|create|you gain|you may))[^.]*to (?:its|their) owners?'s?'? hands?\.(?: then that.*)?${'$'}""",
        // Damage to our creatures: nobody deals any.
        """^(?:[\w' ]+ — )?whenever (?:this creature|[A-Z][\w', ]+|equipped creature|enchanted creature|an? [\w ]*you control|a creature) is dealt (?:combat |excess )?damage\b""",
        // Damage that would be dealt to us or our creatures.
        """^(?:•\s*)?(?:if (?:a source would deal |noncombat |combat )?damage would be dealt to (?:you|this|another|enchanted|equipped|a |an |[A-Z])(?!.*opponent)|if a source would deal damage to (?:you|another|a |this)[^.]*prevent|all (?:combat )?damage that would be dealt to you|whenever damage that would be dealt to you is prevented|the next time [^.]*would deal damage to you)""",
        // The game can't be lost: nobody attacks us.
        """^(?:•\s*)?(?:you can't lose the game|if you would lose the game|(?:until [^,]+, )?your life total can't change|all permanents you control phase out|target creature phases out|(?:exile|sacrifice) [^:]+: you can't lose)""",
        // Cards of an opponent that go elsewhere.
        """^if an? .*?(?:an opponent('s graveyard)?|opponents? control|graveyard from anywhere).* would (?:be put|die)|^if a (?:nontoken )?creature (?:an opponent controls )?would die, exile it instead|^if a card would be put into an opponent's graveyard""",
        // Counterspells: nothing of theirs stops us.
        """^(?:\+ \{[^}]+\} — |•\s*)?(?:\{[^:]*: |[^:]*sacrifice this \w+: )?counter (?:up to one )?target (?!.*(?:draw|create|you gain|you get|add |put a|you may cast|you may play))""",
        // Removal that gives its owner something.
        """^(?:•\s*)?(?:destroy|exile) (?:up to (?:one|two|three) )?(?:target|all|each|x target) (?!.*(?:you control|you own|your graveyard|you gain|you may|draw|you create|a copy|when you do))[^.]*\. (?:for each [^.]*, )?(?:its|their|that \w+'s) (?:controller|owner)s? [^.]*\.""",
        // Goading and forced attacks.
        """^(?:•\s*)?(?:[^.]*, )?goad (?:target|each|all|it|up to)[^.]*\.${'$'}|^[A-Z][^.]* attacks each combat if able[^.]*\.${'$'}""",
        // A permanent given up for a few life points doesn't win sooner.
        """^(?:\{[^:]*, )?sacrifice (?:this \w+|[A-Z][\w', ]+): you gain \d+ life\.${'$'}""",
        // Nobody gains life but us.
        """^(?:players|your opponents|each opponent|enchanted player) can't gain life|^if (?:a player|an opponent) would gain life|: your opponents can't gain life""",
        // Counters that only protect.
        """^[^.]*\bputs? an? (?:indestructible|shield|hexproof|deathtouch|reach|trample|flying|menace|first strike) counter on [^.]*\.${'$'}""",
        // Cards put back into the library.
        """^(?:•\s*)?(?:\{[^:]*: )?(?:(?:target player|you) )?(?:shuffles?|puts?) (?:any number of |up to \w+ )?(?:target |their )?(?:cards?|graveyard)[^.]* (?:from (?:your|a|their) graveyard )?(?:into|on the bottom of) (?:your|their|its owner's) library[^.]*\.${'$'}""",
        // A cheap way to use a card that only removes or blocks.
        """^evoke—exile an? \w+ card from your hand""",
        // Blocking more, and damage as though it weren't blocked.
        """can block an additional|as though (?:it|they) weren't blocked|assigns? (?:no )?combat damage equal to its toughness only""",
        // Ward, whatever it costs.
        "^(?:vigilance, )?ward(?: |—).*",
        // Can't be blocked: nobody blocks.
        "^(?!.*(?:gains? haste|\\+[1-9x]|counters? on (?:target|each)|draw))(?:[^,.:]* (?:can't|can’t) be blocked[^.]*\\.|(?:\\{[^:]*: )[^,.]*can't be blocked this turn[^.]*\\.)$",
        // Cards that stop spells no mana was spent on, or creatures that weren't cast: theirs, and ours are cast.
        "if no mana was spent to cast it, counter that spell|wasn't cast, exile it instead",
        // A card in hand instead of a card in play for the opponents' lands, or none at all.
        "^(?:\\{[^:]*: )?destroy target nonbasic land an opponent controls",
        // A win by drawing the last card: those decks win with a combo, and combos are counted by themselves.
        "^if you would draw a card while your library has no cards in it, you win the game",
        // Spells that can't be countered.
        "^(?!.*(?:draw|\\+\\d)).*can't be countered[^.]*\\.$",
        // The rules about legends and hand sizes of others.
        """^the \"legend rule\" doesn't apply[^.]*\.${'$'}|^each opponent's maximum hand size is reduced""",
        // Attacks on us that cost something (since 1.153).
        """^creatures can't attack you(?: or planeswalkers you control)? unless [^.]*\.${'$'}""",
        // Cards that never reach the graveyard.
        """^if [^,.]* would be put into a graveyard from anywhere, (?:exile it instead|reveal [^.]*)\.${'$'}""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** What the win turn knows about the card with this text, as field name to value. */
    private fun read(c: Card, text: String): Map<String, String> {
        val card = StatsCard(c.name, c.name, 1, c.cmc, c.type, false, c.type, c.cost, c.produced, text, null, c.pt, c.loyalty, c.back)
        val out = TreeMap<String, String>()
        dump(WinOddsCalc.classify(card, own, emptyList(), emptySet()), "", 0, out, Collections.newSetFromMap(IdentityHashMap()))
        return out
    }

    private fun dump(o: Any, prefix: String, depth: Int, out: MutableMap<String, String>, seen: MutableSet<Any>) {
        if (depth > 6 || !seen.add(o)) return
        for (f in fields(o.javaClass)) f.get(o)?.let { value(it, prefix + f.name, depth, out, seen) }
    }

    private val known = ConcurrentHashMap<Class<*>, List<java.lang.reflect.Field>>()

    /** Not the card's own text and name, nor values worked out from the others, nor whether a loss is damage (an effect by itself it isn't). */
    private fun fields(c: Class<*>) = known.getOrPut(c) {
        c.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.name !in setOf("name", "key", "frozen", "text", "index", "card", "burn", "side", "front", "combatLines", "otherLines", "steps") && "\$delegate" !in it.name }
            .onEach { it.isAccessible = true }
    }

    private fun value(v: Any, name: String, depth: Int, out: MutableMap<String, String>, seen: MutableSet<Any>) {
        when {
            v is Collection<*> -> v.forEachIndexed { i, x -> x?.let { value(it, "$name[$i]", depth, out, seen) } }
            v is Pair<*, *> -> { v.first?.let { value(it, "$name.1", depth, out, seen) }; v.second?.let { value(it, "$name.2", depth, out, seen) } }
            v is Map<*, *> -> if (v.isNotEmpty()) out[name] = v.toString()
            v !is Enum<*> && v.javaClass.name.startsWith("com.mtgtrader") -> dump(v, "$name.", depth + 1, out, seen)
            else -> v.toString().takeIf { it !in setOf("", "0", "0.0", "false") }?.let { out[name] = it }
        }
    }

    private class Line(val card: Card, val number: Int, val text: String) {
        val id get() = "${card.name} | $number | $text"
    }

    /** The lines that matter: all of them, and those the win turn doesn't read. */
    private fun lines(): Pair<Int, List<Line>> {
        val found = cards.parallelStream().map { c ->
            val full = read(c, c.text)
            val lines = c.text.split('\n')
            var all = 0
            val unread = ArrayList<Line>()
            lines.forEachIndexed { i, raw ->
                val line = raw.replace(Regex("\\([^)]*\\)"), "").trim()
                if (!matters.containsMatchIn(line) || cantMatter.any { it.containsMatchIn(line) }) return@forEachIndexed
                all++
                val without = read(c, lines.filterIndexed { j, _ -> j != i }.joinToString("\n").trim())
                if (without == full) unread += Line(c, i + 1, line)
            }
            all to unread
        }.toList()
        return found.sumOf { it.first } to found.flatMap { it.second }
    }

    @Test
    fun noLineReadBeforeIsLost() {
        assertTrue("The card file is there", cards.size > 2_500)
        val (all, unread) = lines()
        val record = System.getenv("RECORD_WIN_SIM") == "1"
        val file = File("src/test/resources/win-sim-unread.txt")
        if (record) {
            file.writeText(unread.joinToString("\n", postfix = "\n") { it.id })
            File("../docs/win-turn-coverage.md").writeText(overview(all, unread))
            return
        }
        val before = file.readLines().toSet()
        val lost = unread.map { it.id }.filter { it !in before }
        assertTrue("Lines the win turn no longer reads (${lost.size}):\n" + lost.joinToString("\n"), lost.isEmpty())
        val now = unread.map { it.id }.toSet()
        val gained = before.filter { it !in now }
        assertTrue("Lines the win turn reads now; record them (see the class comment), so they can't be lost again:\n" + gained.take(40).joinToString("\n"), gained.isEmpty())
    }

    private val mechanics = listOf(
        "Mana abilities (counted elsewhere)" to "^\\{t\\}(, [^:]*)?: add |^\\{[^:]*\\}: add ",
        "Own life gain and lifelink" to "lifelink|you gain",
        "More tokens" to "twice that many.*token|tokens? .*instead|additional .*token",
        "More counters" to "counters? .*instead",
        "More damage" to "(double|twice|triple).*damage|damage.*(instead|plus)",
        "Triggers happening twice" to "triggers? an additional time",
        "Extra turns" to "extra turn",
        "Extra combats" to "additional combat",
        "Infect, toxic, poison" to "infect|toxic|poison",
        "Own life paid or lost" to "you lose|pay .*life",
        "Removal and theft (no opponents' cards here)" to
            "counter target|destroy|exile (target|all|up to|each)|deals? \\S+ damage to (target creature|each creature|any target|target)|return target|-\\d+/-\\d+|gain control",
        "What opponents do" to "an opponent|opponents? (cast|draw|control|lose)|each player|that player|its controller",
        "Lower costs and free spells" to "costs? .*less|without paying",
        "Graveyard" to "graveyard",
        "Copies" to "copy|copies",
        "Kicker and other ways to cast" to "kick|overload|evoke|bestow|ninjutsu|embalm|encore|escape|foretell",
        "Searching the library" to "search your library",
        "Drawing cards" to "draw",
        "Pumps and counters" to "\\+\\d+/|\\+x/|counter",
        "Tokens" to "token",
        "Haste and double strike" to "haste|double strike",
        "Onto the battlefield" to "onto the battlefield",
    ).map { (name, pattern) -> name to Regex(pattern, RegexOption.IGNORE_CASE) }

    private fun overview(all: Int, unread: List<Line>): String {
        val groups = unread.groupBy { l -> mechanics.firstOrNull { it.second.containsMatchIn(l.text) }?.first ?: "Other" }
        return buildString {
            append("# What the win turn doesn't read yet\n\nWritten by `WinSimCoverageTest` (RECORD_WIN_SIM=1); don't edit by hand. ")
            append("Out of $all lines that can matter on ${cards.size} cards, ${unread.size} aren't read.\n\n")
            append("| Mechanic | Lines | Examples |\n|---|---|---|\n")
            groups.entries.sortedByDescending { it.value.size }.forEach { (name, lines) ->
                append("| $name | ${lines.size} | ${lines.map { it.card.name.substringBefore(" // ") }.distinct().take(5).joinToString("; ")} |\n")
            }
        }
    }

    // Since 1.155: no condition may be passed over.

    private val asides = Regex(" ?\\([^)]*\\)")
    private val quotes = Regex("\"[^\"]*\"")
    private val condition = listOf(
        "^(?:[^—]{1,40} — )?At [^,]+, (if ([^,]+(?:, and/or [^,]+|, or [^,]+)?), )",
        "^(?:[^—]{1,40} — )?When(?:ever)? [^,]+(?:, [^,]+)??, (if ([^,]+), )",
        "(?:\\. |: |^|• )((?:then )?if ([^,]+), )",
        "(?:^|, |\\. )(as long as ([^,]+), )",
        "((?<! for) (?:as long as|(?<!only )if) ([^,.]+))(?=\\.)",
        "( Activate only (?:as a sorcery and only )?if ([^,.]+)\\.)",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** Conditions that change nothing in these games, by reason; a line whose words or whose text match may pass over them. */
    private val harmless = mapOf(
        "What we or an opponent choose, and how the step before it went" to
            "^(?:you|they|it) (?:do|does|don't|doesn't|pay)$|^able\\b|^you paid life this way$|^the gift was promised$|^you don't cast it$|^it's an artifact card$|^you control (?:that creature|this saga)$|^it's attacking the player with the most life|is paired with another creature$",
        "A replacement with a reader of its own" to " would |^you lose the flip$|^it isn't a mana ability$|^it wasn't cast this way$|^you tap an? |^this creature hasn't been exerted this turn$|^it didn't have decayed$|or fewer [a-z]+ counters on it$|^it(?: isn't|'s not) a token$|has counters on it$|^it was an? [a-z]+ card$|^an? [a-z]+ card was (?:exiled|milled) this way$|^there are cards exiled with this enchantment$|^it's a creature$",
        "Always so when we get there" to
            "^it's your combat phase$|is attached to a creature$|in the command zone or on the battlefield$|^it's not their turn$|^it's on the battlefield$|remains on the battlefield$|^this artifact is untapped$|isn't prepared$|any rad counters$|^it doesn't have the same name as another creature you control|^it wasn't put onto the battlefield with this ability$|^that spell's mana value is 8 or less$|^you cast it(?: from your hand)?$|^(?:\\{[wubrg]\\})+ was spent to cast ",
        "It only costs us something" to "^you didn't attack with a creature this turn$|^this creature didn't attack this turn$|^you don't control an ogre$|^you don't control a creature named |^there are no echo counters on it$",
    ).mapValues { Regex(it.value, RegexOption.IGNORE_CASE) }

    /** Lines read right though the words of the condition make no difference to the reader, each with its reason. */
    private val read155 = mapOf(
        "Gray Slaad // Entropic Decay" to "menace and deathtouch don't count here",
        "Prison Barricade" to "a creature with defender",
        "Proft's Eidetic Memory" to "with one card drawn it puts no counters",
        "Bonecache Overseer" to "both halves of the \"or\" go together",
        "Happily Ever After" to "the win isn't read at all",
        "Helix Pinnacle" to "the win isn't read at all",
        "The Creation of Avacyn" to "the card it exiles is ours to choose",
        "Springheart Nantuko" to "the copy isn't made, so the Insect is",
        "Currency Converter" to "its own reader makes the right one of the two",
        "Archdruid's Charm" to "only whether the card comes in tapped",
        "Lily Bowen, Raging Grandma" to "without the condition its \"Otherwise\" isn't read either",
        "Shelinda, Yevon Acolyte" to "a counter either way",
        "Katara, Bending Prodigy" to "\"put a counter on her\" isn't read in the shorter line",
        "Worship" to "the condition is part of what the game checks for a floor under our life",
        "Strength-Testing Hammer" to "the card isn't drawn in either reading",
    )

    /** A condition that makes no difference while its effect does is one that's ignored: the card would be too good. */
    @Test
    fun noConditionIsIgnored() {
        val ignored = java.util.Collections.synchronizedList(ArrayList<String>())
        cards.parallelStream().filter { it.name !in read155 }.forEach { c ->
            val lines = c.text.split("\n")
            val whole by lazy { read(c, c.text) }
            lines.forEachIndexed { i, raw ->
                val line = raw.replace(asides, "")
                if (!line.contains("if ", true) && !line.contains("as long as ", true)) return@forEachIndexed
                fun with(l: String?) = read(c, lines.mapIndexedNotNull { k, x -> if (k == i) l else x }.joinToString("\n"))
                val seen = line.replace(quotes) { "\"" + "_".repeat(it.value.length - 2) + "\"" }
                for (re in condition) for (m in re.findAll(seen)) {
                    if (harmless.values.any { it.containsMatchIn(m.groupValues[2].trim()) }) continue
                    val at = m.groups[1]!!.range
                    val before = line.substring(0, at.first)
                    val after = line.substring(at.last + 1)
                    if (with(before + if (before.isEmpty() || before.trimEnd().last() in ".•") after.replaceFirstChar { it.uppercase() } else after) != whole) continue
                    val from = before.lastIndexOf(". ").let { if (it < 0) before.lastIndexOf(": ").let { k -> if (k < 0) 0 else k + 2 } else it + 1 }
                    val to = line.indexOf('.', maxOf(at.first, at.last - 1)).let { if (it < 0) line.length else it + 1 }
                    if (with(line.removeRange(from, to).trim().ifEmpty { null }) != whole) ignored += "${c.name}: ${m.groupValues[2]} | $line"
                }
            }
        }
        assertEquals("Conditions that make no difference", "", ignored.sorted().joinToString("\n"))
    }
}
