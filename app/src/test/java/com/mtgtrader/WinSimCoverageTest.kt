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
        """^(?:flash|flying|reach|menace|deathtouch|first strike|trample|defender|hexproof(?: from [^,]+)?|shroud|indestructible|fear|intimidate|shadow|skulk|horsemanship|islandwalk|swampwalk|forestwalk|mountainwalk|plainswalk|changeling|devoid|protection from [^,]+|ward[^,]*|convoke|partner)(?:[,;] (?:flash|flying|reach|menace|deathtouch|first strike|trample|defender|hexproof(?: from [^,]+)?|shroud|indestructible|fear|intimidate|shadow|skulk|horsemanship|islandwalk|swampwalk|forestwalk|mountainwalk|plainswalk|changeling|devoid|protection from [^,]+|ward[^,]*|convoke|partner))*${'$'}""",
        // Spells that can't be countered.
        """^(?:this spell|[^.]*spells you (?:cast|control)) can't be (?:countered|copied)[^.]*\.${'$'}""",
        // A choice without an effect of its own.
        """^as [^.]+ enters(?: or is turned face up)?, choose (?:an? |two )(?:creature types?|colors?|opponent|basic land types?|card types?|nonland card name|player)[^.]*\.${'$'}""",
        // Removal, theft and counterspells: there are no opponents' cards here.
        """^(?:•\s*)?(?:(?:when(?:ever)?|at the beginning of) (?!you)[^,.]+, |\{[^:]*: |channel — [^:]*: )?(?:you may )?(?:destroy|exile|counter|tap|gain control of) (?:up to (?:one|two|three|x) )?(?:other )?(?:target|all|each|another target) (?!.*(?:you control|you own|your graveyard|you may cast|you may play|creature or player|for each|return|manifest|untap|counter on))[^.]*\.(?: (?:it|they|that \w+|its controller|their controllers?|that \w+'s controller|activate only|this ability|then that \w+) [^.]*\.)*${'$'}""",
        // Damage to creatures only.
        """^(?:•\s*)?(?!.*(?:player|opponent|you control))(?:(?:when|whenever) this [^,.]+, )?(?:this \w+|[A-Z][^.,]*|it) deals? (?:\S+|damage equal to [^.]+?) (?:damage )?to (?:target|each|up to (?:one|two) target) (?:other )?(?:(?:attacking|blocking|tapped|nonland|other) )*(?:creature|planeswalker|creature or planeswalker)(?: [^.]*)?\.${'$'}""",
        // Blocking, prevention and protection.
        """^(?:•\s*)?(?!.*(?:draw|create|\+\d|haste|double strike|counter on|unless|\bif\b))[^.]*(?:regenerate|prevent (?:all|the next|half)|prevent \d+ of|can't be blocked|can't block|can't attack (?:you|or block)|can't be the target|damage can't be prevented|gains? (?:hexproof|indestructible|protection))[^.]*\.${'$'}""",
        // What the opponents do in their turns, and what happens to a blocker.
        """^(?:(?:when|whenever) (?:an opponent (?!loses|is dealt)|an? [\w ]*(?:an opponent|your opponents) controls? |one or more [\w ]*(?:an opponent|your opponents) controls? |[^,.]* (?:attacks?|damage to|damage is dealt to) you\b(?! control)|this creature (?:blocks|is dealt damage|becomes the target))|if an opponent would|your opponents can't|each opponent can't|at the beginning of combat on each opponent's turn|untap [^.]*during each other player's untap step)""",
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
        assertTrue("Lines the win turn no longer reads (${lost.size}):\n" + lost.take(40).joinToString("\n"), lost.isEmpty())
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
}
