package com.mtgtrader.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** A deck's cover: its featured art from Archidekt, or its commander's art. */
fun deckCoverUrl(artUrl: String?, commanderScryfallId: String?): String? =
    artUrl ?: commanderScryfallId?.takeIf { it.length > 2 }?.let { id -> "https://cards.scryfall.io/art_crop/front/${id[0]}/${id[1]}/$id.jpg" }

/** A Commander deck imported from Archidekt (or made in the app), with its rating. Since version 1.6. */
@Serializable
@Entity(tableName = "decks")
data class Deck(
    @PrimaryKey val archidektId: Long,
    val name: String,
    val owner: String,
    /** "Auntie Ool, Cursewretch", or both names joined with " & " for partners. */
    val commanders: String,
    /** Scryfall id of the (first) commander, for its card image. */
    val commanderScryfallId: String?,
    /** The deck's featured art on Archidekt. */
    val artUrl: String?,
    /** Colour identity in WUBRG order, e.g. "BRG"; empty for colourless. */
    val colorIdentity: String,
    val cardCount: Int,
    val importedAt: Long = System.currentTimeMillis(),
    /** Commander Salt's id for the deck, from app versions up to 1.115 (no longer used, kept so older phones sync). */
    val saltId: String? = null,
    val powerLevel: Double? = null,
    /** Where the deck actually plays (Commander Salt's own reading). */
    val bracketRealistic: Int? = null,
    /** What the deck qualifies for by the letter of WotC's bracket rules. */
    val bracketBaseline: Int? = null,
    val saltPercent: Double? = null,
    val archetype: String? = null,
    val scoredAt: Long? = null,
    /** Why the last scoring attempt failed; null after a successful one. */
    val scoreError: String? = null,
    /** When the deck was last changed on Archidekt. Since version 1.8. */
    val archidektUpdatedAt: Long? = null,
    /** Last change in the app (also bumped when one of its cards changes); for sync. Since 1.12. */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** Power level from edhpowerlevel.com, when that's the chosen source (see [PowerSource]). Since 1.12. */
    val edhPowerLevel: Double? = null,
    val edhPowerAt: Long? = null,
    /** Why edhpowerlevel.com couldn't rate the deck last time; null after a success. */
    val edhPowerError: String? = null,
    /** What the rule-zero cards show from Commander Salt, as [SaltCard] JSON. Since 1.12. */
    val saltCard: String? = null,
    /**
     * ScrollVault's rating, with its other findings as JSON: filled by app versions up to 1.104. No longer filled or
     * shown since 1.105, kept so older phones' copies sync. Since 1.12.
     */
    val svPowerLevel: Double? = null,
    val scrollVault: String? = null,
    val svAt: Long? = null,
    val svError: String? = null,
    /** The deck's folder on Archidekt (id and name). Since 1.46. */
    val folderId: Long? = null,
    val folderName: String? = null,
    /** Who can see the deck on Archidekt: "private", "unlisted" or "public". Since 1.46. */
    val visibility: String? = null,
    /**
     * The deck's categories on Archidekt as [ArchidektCategory] JSON (which are left out of the deck, like the
     * maybeboard), plus categories made in the app that hold no cards yet. Since 1.46.
     */
    val categoryInfo: String? = null,
    /** Where a local deck came from ("Copy of Teval", "Moxfield list"…), shown under its name. Since 1.46. */
    val origin: String? = null,
    /**
     * Retired (since 1.83): kept with its page, games and stats, but out of the Decks list's groups, the seat pickers,
     * "Update all decks" and the collection checks ("in a deck", the trade binder's "keep for my decks").
     */
    @ColumnInfo(defaultValue = "0") val retired: Boolean = false,
    /**
     * The order the categories are shown in, one name per line (set by dragging them on the website, since 1.86);
     * categories not in it follow alphabetically. Kept when the deck is reloaded from Archidekt. Synced.
     */
    val categoryOrder: String? = null,
    /**
     * The deck's primer: plain text with light markdown (headings, bullets, **bold**; see [DeckNotes]). Null until
     * one is set, "" when the user cleared it.
     * Since 1.97. Synced. Kept when reloaded from Archidekt.
     */
    val primer: String? = null,
    /**
     * Notes on the deck's cards, by name ([DeckNotes.nameKey]), as [DeckNotes.encodeCardNotes] JSON.
     * Since 1.97. Synced. Kept when reloaded from Archidekt.
     */
    val cardNotes: String? = null,
    /** When the primer or the card notes were last changed (ms). Since 1.97. Synced. Kept when reloaded from Archidekt. */
    val notesAt: Long? = null,
    /**
     * The deck's changes, newest first, as [DeckHistory] JSON (a reload from Archidekt adds to it too).
     * Since 1.97. Synced.
     */
    val history: String? = null,
    /**
     * The deck's snapshots, newest first, as [DeckSnapshots] JSON (see [DeckSnapshots.take]).
     * Since 1.124. Synced. Kept when reloaded from Archidekt.
     */
    val snapshots: String? = null,
    /** When the snapshots were last changed (ms). Since 1.124. Synced. Kept when reloaded from Archidekt. */
    val snapshotsAt: Long? = null,
) {
    /** A deck made in the app (or detached from Archidekt), kept only here: its id is below zero. Since 1.46. */
    val local get() = archidektId < 0

    /** Made from a preconstructed deck: its origin says so (see [DeckEditor.fromPrecon]). Since 1.107. */
    val fromPrecon get() = origin?.startsWith("Precon") == true

    /**
     * One of the user's active decks: not retired, and local or theirs on Archidekt ([ownUser], see
     * [Settings.deckOwner]; blank = only local decks). Followed decks of other users aren't. Since 1.108.
     */
    fun isActive(ownUser: String): Boolean = !retired && (local || (ownUser.isNotBlank() && owner.equals(ownUser.trim(), ignoreCase = true)))

    /**
     * When the deck was last changed, for the "Last modified" sort: Archidekt's date for an Archidekt deck,
     * the last change in the app or on the website for a local one (any change counts, a re-score too).
     */
    val modifiedAt: Long? get() = if (local) updatedAt.takeIf { it > 0 } else archidektUpdatedAt

    val archidektUrl get() = "https://archidekt.com/decks/$archidektId"
    /** The website's estimate kept on the deck ([LocalRating]), or null before the deck was rated (since 1.116 the only rating). */
    val estimate: SaltCard? get() = SaltCard.decode(saltCard)?.takeIf { it.fromApp }

    /** Whether the deck has the website's estimate. */
    val rated get() = estimate != null

    /** The deck's estimated bracket, or null before it was rated. */
    val bracket: Int? get() = estimate?.let { it.bracket ?: bracketBaseline }

    /** The deck's cover: its featured art from Archidekt, or its commander's art. */
    val coverUrl: String?
        get() = deckCoverUrl(artUrl, commanderScryfallId)
}

/**
 * The Decks tab's three sections (since 1.46): the logged-in Archidekt user's own decks (editable), other
 * people's Archidekt decks (read only, following their owner's changes) and decks that live only in the app.
 */
enum class DeckGroup(val title: String) {
    OWN("Archidekt"),
    OTHERS("Archidekt (other users)"),
    LOCAL("MTG Trader"),
    /** Since 1.83. */
    RETIRED("Retired");

    companion object {
        /**
         * [owner] is your Archidekt username, or null when it isn't set: other users' decks are followed decks (and
         * since 1.107 hold no cards in the collection).
         */
        fun of(deck: Deck, owner: String?): DeckGroup = when {
            deck.retired -> RETIRED
            deck.local -> LOCAL
            owner != null && deck.owner.equals(owner, ignoreCase = true) -> OWN
            else -> OTHERS
        }
    }
}

/** One line of a deck's list (a card can have several, e.g. one normal and one foil copy). */
@Serializable
@Entity(
    tableName = "deck_cards",
    foreignKeys = [ForeignKey(entity = Deck::class, parentColumns = ["archidektId"], childColumns = ["deckId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("deckId")],
)
data class DeckCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deckId: Long,
    @Embedded val card: CardRef,
    val quantity: Int,
    /** The card's (first) Archidekt category, e.g. "Ramp". */
    val category: String,
    /** Card types, e.g. "Artifact Creature". */
    val types: String,
    val cmc: Double,
    val commander: Boolean,
    val foil: Boolean,
    @ColumnInfo(defaultValue = "0") val etched: Boolean = false,
    val gameChanger: Boolean = false,
    /** Added in this app (e.g. from the Scan tab) rather than on Archidekt; kept when the deck is refreshed. Since 1.7. */
    @ColumnInfo(defaultValue = "0") val addedInApp: Boolean = false,
    /**
     * In one of the deck's categories left out of the deck on Archidekt (the maybeboard, a sideboard…):
     * shown only when asked for, and never counted in the deck's cards, value or what the collection needs.
     * Since 1.42.
     */
    @ColumnInfo(defaultValue = "0") val maybeboard: Boolean = false,
    /**
     * All the card's categories on Archidekt, one per line, [category] first; empty for just [category].
     * Since 1.46 (editing keeps a card's other categories, e.g. "Maybeboard" and "Land").
     */
    @ColumnInfo(defaultValue = "''") val categories: String = "",
    /** Archidekt's id for the printing, needed to send the card to Archidekt. Since 1.46. */
    val archidektCardId: Long? = null,
    /** Archidekt's id for this line of the deck, needed to change or remove it there. Since 1.46. */
    val relationId: Long? = null,
    /** Archidekt's colour label of the line ("name,#rrggbb"), kept as it was when the line is changed. Since 1.46. */
    val label: String? = null,
    /**
     * Names this line whatever the phone, so an edit waiting to be sent still finds it after a sync has
     * rewritten the deck's cards. Lines from before 1.46 have none until the deck is reloaded. Since 1.46.
     */
    @ColumnInfo(defaultValue = "''") val lineUid: String = java.util.UUID.randomUUID().toString(),
) {
    val finish get() = Finish.of(foil, etched)
    val primaryType get() = DeckGrouping.primaryType(types)

    /** Every category of the line, [category] first. Since 1.46. */
    val categoryList: List<String> get() = categories.split('\n').filter { it.isNotBlank() }.ifEmpty { listOf(category) }

    /** The line moved to [to] as its first category, keeping its other ones. Since 1.46. */
    fun inCategory(to: String, maybe: Boolean): DeckCard {
        val rest = categoryList.drop(1).filterNot { it.equals(to, true) || it.equals(DeckEdits.MAYBEBOARD, true) }
        return copy(category = to, categories = (listOf(to) + rest).joinToString("\n"), maybeboard = maybe)
    }
}

/** Deck card joined with today's price guide entry. */
data class DeckCardRow(
    @Embedded val item: DeckCard,
    @Embedded(prefix = "pr_") val price: PriceEntity?,
) {
    fun unitPrice(type: PriceType): Double? =
        Pricing.unit(item.card.scryfallId, Finish.of(item.foil, item.etched), "NM", price?.toSet(item.foil)?.best(type) ?: item.card.fallback(item.foil))

    /** Cardmarket's trend arrow; none while another price source is chosen (since 1.29). */
    val trend: PriceTrend? get() = if (Pricing.source == PriceSource.CARDMARKET) price?.toSet(item.foil)?.trendChange else null
}

object Brackets {
    /** WotC's names for the five Commander brackets (since 14 Dec 2026, as the website's bracketName). */
    fun name(bracket: Int?): String? = when (bracket) {
        1 -> "Exhibition"
        2 -> "Battlecruiser"
        3 -> "Clash"
        4 -> "High-Power"
        5 -> "Unlimited"
        else -> null
    }

    /**
     * About how many turns of setup a player should get before losing (WotC, 14 Dec 2026; as the website's
     * bracketTurns). WotC gives no number for bracket 5. Information only: it never changes a deck's bracket.
     */
    fun turns(bracket: Int?): Int? = when (bracket) {
        1 -> 9
        2 -> 8
        3 -> 7
        4 -> 5
        else -> null
    }

    /** "around 7 turns of setup before losing", or null without a number. Since 1.156. */
    fun turnsText(bracket: Int?): String? = turns(bracket)?.let { "around $it turns of setup before losing" }
}

object DeckLinks {
    private val deckUrl = Regex("""archidekt\.com/(?:api/)?decks/(\d+)""", RegexOption.IGNORE_CASE)
    private val userUrl = Regex("""archidekt\.com/(?:u|user|users)/([A-Za-z0-9_.\-]+)""", RegexOption.IGNORE_CASE)
    private val username = Regex("""@?([A-Za-z0-9_.\-]{2,})""")

    /** The Archidekt username in a profile link like "https://archidekt.com/u/joelvdc", or a bare username. */
    fun archidektUser(text: String): String? {
        val t = text.trim()
        userUrl.find(t)?.let { m -> return m.groupValues[1].takeUnless { it.all(Char::isDigit) } }
        if ('/' in t || ' ' in t) return null
        return username.matchEntire(t)?.groupValues?.get(1)
    }

    /**
     * The Archidekt deck id in a link such as "https://archidekt.com/decks/20263351/auntie_plague",
     * including one inside shared text ("Check out my deck: https://…"), or a bare id. Null otherwise.
     */
    fun archidektId(text: String): Long? {
        val t = text.trim()
        deckUrl.find(t)?.let { return it.groupValues[1].toLongOrNull() }
        return t.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull()
    }
}

/** A public deck in an Archidekt user's deck list. */
data class ArchidektDeckSummary(
    val id: Long,
    val name: String,
    val size: Int,
    val artUrl: String?,
    /** Colours in WUBRG order, e.g. "BG". */
    val colors: String,
    val commanderFormat: Boolean,
    val folder: String?,
    val updatedAt: Long? = null,
)

/** How the Decks tab is ordered; each has its natural direction (strongest / newest first). */
enum class DeckSort(val label: String) {
    NAME("Name"),
    WIN_TURN("Win turn"),
    BRACKET("Bracket"),
    MODIFIED("Last modified");

    companion object {
        // POWER ("Power level") until 1.115 became the win turn.
        fun fromKey(key: String?) = if (key == "POWER") WIN_TURN else entries.firstOrNull { it.name == key } ?: NAME
    }
}

object DeckSorting {
    private val byName = compareBy<Deck, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

    /**
     * Sorts decks; with [reverse] the order flips (weakest / oldest / Z first). Decks without the
     * value sorted on (not scored yet, date unknown) always come last, by name.
     */
    fun sort(decks: List<Deck>, sort: DeckSort, reverse: Boolean, winTurn: (Deck) -> Int? = { WinTurns.turn(it.archidektId) }): List<Deck> {
        fun <T : Comparable<T>> by(key: (Deck) -> T?, then: Comparator<Deck> = byName): List<Deck> {
            val (known, unknown) = decks.partition { key(it) != null }
            val sorted = known.sortedWith(compareByDescending<Deck> { key(it)!! }.then(then))
            return (if (reverse) sorted.reversed() else sorted) + unknown.sortedWith(byName)
        }
        return when (sort) {
            DeckSort.NAME -> decks.sortedWith(if (reverse) byName.reversed() else byName)
            // The fastest deck first: the turn it wins 4 in 10 games by, lowest first.
            DeckSort.WIN_TURN -> by({ winTurn(it)?.let { t -> -t } })
            // The bracket, then the win turn (fastest first) to break ties.
            DeckSort.BRACKET -> by({ it.bracket }, compareBy<Deck> { winTurn(it) ?: Int.MAX_VALUE }.then(byName))
            DeckSort.MODIFIED -> by({ it.modifiedAt })
        }
    }

    /** Archidekt's timestamps, e.g. "2026-06-15T12:50:03.042057Z", as epoch milliseconds. */
    fun parseTime(s: String?): Long? = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
}

object DeckToCollection {
    const val ADDED_IN_APP = "Added in app"

    private val BASICS = listOf("Plains", "Island", "Swamp", "Mountain", "Forest", "Wastes").let { b ->
        (b + b.map { "Snow-Covered $it" }).map { it.lowercase() }.toSet()
    }

    fun isBasic(name: String) = name.lowercase() in BASICS

    /**
     * How many copies of each deck line to add. With [onlyMissing], copies you already own in any
     * printing ([ownedByName], keyed by lower-case name) are left out.
     */
    fun plan(cards: List<DeckCard>, ownedByName: Map<String, Int>, onlyMissing: Boolean, skipBasics: Boolean): List<Pair<DeckCard, Int>> {
        val left = HashMap(ownedByName)
        return cards.mapNotNull { c ->
            if (skipBasics && isBasic(c.card.name)) return@mapNotNull null
            var n = c.quantity
            if (onlyMissing) {
                val key = c.card.name.lowercase()
                val have = left[key] ?: 0
                val used = minOf(have, n)
                left[key] = have - used
                n -= used
            }
            if (n > 0) c to n else null
        }
    }
}

/** A card (by name) in one deck. */
data class DeckUse(val name: String, val deckId: Long, val deckName: String, val quantity: Int, val imageUrl: String?)

/** The decks each card is in, keyed by lower-case name; basic lands left out. */
object DeckUsage {
    fun byName(uses: List<DeckUse>): Map<String, List<DeckUse>> =
        uses.filterNot { DeckToCollection.isBasic(it.name) }.groupBy { it.name.lowercase() }
}

enum class DeckGroupBy(val label: String) { CATEGORY("Category"), TYPE("Card type"), MANA_VALUE("Mana value"), COLOUR("Colour") }

/** How cards are ordered within a deck page's section (since 1.85, like the website). */
enum class DeckCardSort(val label: String) { MANA_VALUE("Mana value"), NAME("Name") }

data class DeckSection(val title: String, val rows: List<DeckCardRow>) {
    val count get() = rows.sumOf { it.item.quantity }
}

object DeckGrouping {
    /** Order of type sections, as deckbuilders list them. A card goes under the first type it has. */
    val TYPE_ORDER = listOf("Creature", "Planeswalker", "Battle", "Land", "Instant", "Sorcery", "Artifact", "Enchantment", "Kindred")

    private val plural = mapOf(
        "Creature" to "Creatures", "Planeswalker" to "Planeswalkers", "Battle" to "Battles", "Land" to "Lands",
        "Instant" to "Instants", "Sorcery" to "Sorceries", "Artifact" to "Artifacts", "Enchantment" to "Enchantments",
        "Kindred" to "Kindred", "Other" to "Other",
    )

    fun primaryType(types: String): String {
        val words = types.split(' ')
        return TYPE_ORDER.firstOrNull { it in words } ?: "Other"
    }

    private val COLOUR_ORDER = listOf('W', 'U', 'B', 'R', 'G')
    private val COLOUR_TITLES = mapOf('W' to "White", 'U' to "Blue", 'B' to "Black", 'R' to "Red", 'G' to "Green")
    const val MULTICOLOUR = "Multicolour"
    const val COLOURLESS = "Colourless"

    /** The colours in a mana cost ("{2}{W}{U/B}" gives "WUB", in WUBRG order), like the website's costColours. */
    fun costColours(cost: String?): String {
        val found = Regex("""\{([^}]+)\}""").findAll(cost ?: "")
            .flatMap { m -> m.groupValues[1].uppercase().split('/').asSequence() }
            .mapNotNull { p -> p.singleOrNull()?.takeIf { it in COLOUR_ORDER } }
            .toSet()
        return COLOUR_ORDER.filter { it in found }.joinToString("")
    }

    /** One colour by name, several as Multicolour, none as Colourless. */
    fun colourTitle(colours: String): String =
        if (colours.isEmpty()) COLOURLESS else if (colours.length == 1) COLOUR_TITLES.getValue(colours[0]) else MULTICOLOUR

    /** A section's cards by mana value (then name) or by name; [descending] turns it round. */
    fun sortRows(rows: List<DeckCardRow>, sort: DeckCardSort, descending: Boolean): List<DeckCardRow> {
        val byName = compareBy<DeckCardRow, String>(String.CASE_INSENSITIVE_ORDER) { it.item.card.name }
        val cmp = if (sort == DeckCardSort.MANA_VALUE) compareBy<DeckCardRow> { it.item.cmc }.then(byName) else byName
        return rows.sortedWith(if (descending) cmp.reversed() else cmp)
    }

    /** A deck's [Deck.categoryOrder] as a list (lower case, for matching). */
    fun categoryOrder(raw: String?): List<String> =
        raw.orEmpty().split("\n").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

    /** [Deck.categoryOrder] for these category names, in this order (null when empty). */
    fun encodeCategoryOrder(names: List<String>): String? =
        names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.joinToString("\n").ifEmpty { null }

    /**
     * Commander(s) first, then the categories in [order] (a deck's own order, see [categoryOrder]) and the rest
     * alphabetically, the card types in [TYPE_ORDER], mana values rising, or colours in WUBRG order then multicolour
     * and colourless (from [colours], a card's mana cost colours); each section sorted by [sort]. The same layout as
     * the website's deck page.
     */
    fun sections(
        rows: List<DeckCardRow>,
        by: DeckGroupBy,
        sort: DeckCardSort = DeckCardSort.NAME,
        descending: Boolean = false,
        order: List<String> = emptyList(),
        colours: (DeckCardRow) -> String = { "" },
    ): List<DeckSection> {
        val (commanders, rest) = rows.partition { it.item.commander }
        val groups = when (by) {
            DeckGroupBy.CATEGORY -> rest.groupBy { it.item.category }.toSortedMap(String.CASE_INSENSITIVE_ORDER).toList()
                .sortedBy { (name, _) -> order.indexOf(name.lowercase()).let { if (it < 0) order.size else it } }
            DeckGroupBy.TYPE -> rest.groupBy { it.item.primaryType }.toList()
                .sortedBy { (type, _) -> TYPE_ORDER.indexOf(type).let { if (it < 0) TYPE_ORDER.size else it } }
                .map { (type, list) -> (plural[type] ?: type) to list }
            DeckGroupBy.MANA_VALUE -> rest.groupBy { maxOf(0, kotlin.math.floor(it.item.cmc).toInt()) }.toSortedMap().toList()
                .map { (v, list) -> "Mana value $v" to list }
            DeckGroupBy.COLOUR -> rest.groupBy { colours(it) }.toList()
                .sortedBy { (c, _) -> if (c.length == 1) COLOUR_ORDER.indexOf(c[0]) else if (c.isEmpty()) COLOUR_ORDER.size + 1 else COLOUR_ORDER.size }
                .groupBy({ colourTitle(it.first) }, { it.second }).map { (title, lists) -> title to lists.flatten() }
        }
        return buildList {
            if (commanders.isNotEmpty()) add(DeckSection(if (commanders.size > 1) "Commanders" else "Commander", sortRows(commanders, sort, descending)))
            groups.forEach { (title, list) -> add(DeckSection(title, sortRows(list, sort, descending))) }
        }
    }
}
