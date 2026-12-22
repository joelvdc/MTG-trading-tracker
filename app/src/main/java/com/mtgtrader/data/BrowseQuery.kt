package com.mtgtrader.data

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Browse cards (since 1.131): the filters turned into one Scryfall search. The website's `web/src/lib/browse.ts`
 * builds the same search; BrowseQueryTest and the website's test/browse.test.ts check both with the same cases.
 */
data class BrowseFilters(
    val text: String = "",
    /** Any of W U B R G C. */
    val colors: Set<String> = emptySet(),
    val colorMode: ColorMode = ColorMode.INCLUDES,
    /** "", or one of [BrowseQuery.TYPES]. */
    val type: String = "",
    /** "", "0"…"6", or "7" for 7 and more. */
    val mv: String = "",
    val rarity: String = "",
    /** A set code ("mh3"), as typed. */
    val set: String = "",
    val format: String = "",
    /** Highest price in the app's currency (since 1.147; euros before), as typed ("" for no limit). */
    val maxPrice: String = "",
    val owned: OwnedFilter = OwnedFilter.ALL,
    val order: BrowseOrder = BrowseOrder.NAME,
    /** Highest, last or newest first (since 1.132); picking an order sets its usual direction ([BrowseOrder.dir]). */
    val descending: Boolean = false,
) {
    /** Scryfall's sort direction: "asc" or "desc". */
    val dir: String get() = if (descending) "desc" else "asc"

    /** Sorted by [o] in its usual direction. */
    fun sortedBy(o: BrowseOrder) = copy(order = o, descending = o.dir == "desc")

    /** How many filters besides the text and the sort order are set (the Filters button's badge). */
    val filterCount: Int
        get() = listOf(colors.isNotEmpty(), type.isNotEmpty(), mv.isNotEmpty(), rarity.isNotEmpty(), set.isNotBlank(), format.isNotEmpty(), maxPrice.isNotBlank(), owned != OwnedFilter.ALL).count { it }
}

enum class ColorMode(val label: String) { INCLUDES("Including"), EXACTLY("Exactly"), IDENTITY("Fits identity") }

enum class OwnedFilter(val label: String) { ALL("Owned or not"), YES("I own"), NO("I don't own") }

/** Scryfall's sort orders, each with its usual direction ([dir]): cheapest, lowest mana value, most popular and newest first. */
enum class BrowseOrder(val key: String, val label: String, val dir: String) {
    NAME("name", "Name", "asc"),
    PRICE("eur", "Price", "asc"),
    MANA_VALUE("cmc", "Mana value", "asc"),
    POPULARITY("edhrec", "Popularity (EDHREC)", "asc"),
    NEWEST("released", "Newest", "desc"),
}

object BrowseQuery {
    val TYPES = listOf("creature", "legendary creature", "instant", "sorcery", "artifact", "enchantment", "planeswalker", "land", "battle")
    val RARITIES = listOf("common", "uncommon", "rare", "mythic")
    val FORMATS = listOf("commander", "standard", "pioneer", "modern", "legacy", "vintage", "pauper", "brawl")

    /** Typed text that already uses Scryfall's search words (t:, o:, mv<=3, !"Name", …) goes to Scryfall as it is. */
    private val syntax = Regex("[:<>=!]")
    private val words = Regex("\"[^\"]*\"|\\S+")

    /** One word or "a quoted phrase" of plain text: in the name or in the rules text. */
    private fun plainPart(w: String): String {
        val v = w.removePrefix("\"").removeSuffix("\"").replace("\"", "").replace("\\", "")
        if (v.isEmpty()) return ""
        val q = if (v.any { it.isWhitespace() }) "\"$v\"" else v
        return "(name:$q or o:$q)"
    }

    /**
     * Plain search words: the cards whose name has every word come first (Scryfall can't rank, and "sol ring" also finds
     * cards that only mention "sol" in their text), each group in the order given. Text with Scryfall's own words is
     * left as it is. The website's nameFirst does the same.
     */
    fun <T> nameFirst(cards: List<T>, text: String, nameOf: (T) -> String): List<T> {
        val t = text.trim().lowercase()
        if (t.isEmpty() || syntax.containsMatchIn(t)) return cards
        val ws = words.findAll(t).map { it.value.replace("\"", "") }.filter { it.isNotEmpty() }.toList()
        val (hit, rest) = cards.partition { c -> ws.all { nameOf(c).lowercase().contains(it) } }
        return hit + rest
    }

    /** The Scryfall search for [f] (without the sort order); "" when nothing is asked for. */
    fun build(f: BrowseFilters, perEuro: Double = 1.0): String {
        val parts = mutableListOf<String>()
        val text = f.text.trim().take(300)
        if (text.isNotEmpty()) {
            if (syntax.containsMatchIn(text)) parts += "($text)"
            else words.findAll(text).map { plainPart(it.value) }.filter { it.isNotEmpty() }.forEach { parts += it }
        }
        val colors = "WUBRGC".map { it.toString() }.filter { it in f.colors }
        if (colors.isNotEmpty()) {
            // Colourless only makes sense on its own.
            val c = colors.joinToString("").lowercase()
            parts += if ("C" in colors) {
                if (f.colorMode == ColorMode.IDENTITY) "id:c" else "c:c"
            } else when (f.colorMode) {
                ColorMode.IDENTITY -> "id<=$c"
                ColorMode.EXACTLY -> "c=$c"
                ColorMode.INCLUDES -> "c>=$c"
            }
        }
        if (f.type in TYPES) parts += f.type.split(" ").joinToString(" ") { "t:$it" }
        if (f.mv.matches(Regex("[0-7]"))) parts += if (f.mv == "7") "mv>=7" else "mv=${f.mv}"
        if (f.rarity in RARITIES) parts += "r:${f.rarity}"
        val set = f.set.trim().lowercase()
        if (set.matches(Regex("[a-z0-9]{2,6}"))) parts += "s:$set"
        if (f.format in FORMATS) parts += "f:${f.format}"
        val max = f.maxPrice.trim().replace(",", ".").toDoubleOrNull()
        // Scryfall's prices are euros.
        if (max != null && max >= 0) parts += "eur<=" + BigDecimal(max / perEuro).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        return parts.joinToString(" ")
    }
}
