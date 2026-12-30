package com.mtgtrader.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Everything that syncs between phones (not prices or images, which each phone fetches itself),
 * in a form that doesn't depend on either phone's database: rows have no local ids, binders are
 * referred to by their sync id (null = Unsorted), and lists are sorted, so two copies with the
 * same content are equal.
 */
@Serializable
data class SyncData(
    val binders: List<Binder> = emptyList(),
    val collection: List<SyncStack> = emptyList(),
    val trades: List<SyncTrade> = emptyList(),
    val decks: List<SyncDeck> = emptyList(),
    val scans: List<ScannedCard> = emptyList(),
    /** Since 1.16; older versions leave it out (and don't delete anything from it). */
    val wishlist: List<WishlistItem> = emptyList(),
    /** Since 1.33 (file format 3). */
    val orders: List<PurchaseOrder> = emptyList(),
    /** The life tracker's players, friends' decks and games; since 1.47 (file format 10). */
    val players: List<Player> = emptyList(),
    val friendDecks: List<FriendDeck> = emptyList(),
    val games: List<GameRecord> = emptyList(),
    val deletions: List<SyncDeletion> = emptyList(),
    val prefs: SyncPrefs = SyncPrefs(),
    /** Games paused to be continued on any phone; since 1.51 (file format 11). */
    val pausedGames: List<PausedGame> = emptyList(),
) {
    /** Nothing of the user's own (players don't count: the app makes "Me" itself). The wishlist and what follows since 1.158. */
    val isEmpty get() = binders.isEmpty() && collection.isEmpty() && trades.isEmpty() && decks.isEmpty() && scans.isEmpty() &&
        wishlist.isEmpty() && orders.isEmpty() && friendDecks.isEmpty() && games.isEmpty() && pausedGames.isEmpty()

    /** Sorted into the canonical order (see [SyncData]). */
    fun sorted() = copy(
        binders = binders.sortedBy { it.uid },
        collection = collection.sortedBy { it.item.uid },
        trades = trades.map { it.sorted() }.sortedBy { it.trade.uid },
        decks = decks.map { it.sorted() }.sortedBy { it.deck.archidektId },
        scans = scans.sortedBy { it.uid },
        wishlist = wishlist.sortedBy { it.uid },
        orders = orders.sortedBy { it.uid },
        players = players.sortedBy { it.uid },
        friendDecks = friendDecks.sortedBy { it.uid },
        games = games.sortedBy { it.uid },
        deletions = deletions.sortedBy { it.uid },
        pausedGames = pausedGames.sortedBy { it.uid },
    )
}

/** A collection stack and the binder it's in. */
@Serializable
data class SyncStack(val item: CollectionItem, val binder: String? = null)

@Serializable
data class SyncTrade(val trade: Trade, val binder: String? = null, val items: List<SyncTradeItem> = emptyList()) {
    fun sorted() = copy(items = items.sortedWith(compareBy({ it.item.side }, { it.item.addedAt }, { it.item.card.scryfallId }, { it.item.foil }, { it.item.etched }, { it.item.condition }, { it.item.language }, { it.item.quantity })))
}

/** A trade line and, for given cards, the binder they came from. */
@Serializable
data class SyncTradeItem(val item: TradeItem, val appliedBinder: String? = null)

@Serializable
data class SyncDeck(val deck: Deck, val cards: List<DeckCard> = emptyList()) {
    fun sorted() = copy(cards = cards.sortedWith(compareBy({ it.card.scryfallId }, { it.foil }, { it.etched }, { it.addedInApp }, { it.category }, { it.quantity }, { it.commander })))
}

@Serializable
data class SyncPrefs(val updatedAt: Long = 0, val values: Map<String, String> = emptyMap()) {
    /** These settings, plus any [other] has that these don't. */
    fun withMissing(other: SyncPrefs) = if (other.values.keys.all { it in values }) this else copy(values = other.values + values)

    companion object {
        /** The trade binder's sync id (its binder's uid). Since 1.79. */
        const val TRADE_BINDER = "tradeBinder"
        /** The declined trade binder suggestions (the trade_skips table), newline-joined. Since 1.80. */
        const val TRADE_SKIPS = "tradeSkips"
        /** The collection sort's three binders, by their sync id (their binder's uid). Since 1.104. */
        const val SORT_TOP = "sortTop"
        const val SORT_MID = "sortMid"
        const val SORT_BULK = "sortBulk"
        /** The collection sort's levels, as [SortLevelsCodec] lines with each binder's uid, and the Decks binder's uid. Since 1.107. */
        const val SORT_LEVELS = "sortLevels"
        const val SORT_DECKS = "sortDecks"
    }
}

/** The file kept on Nextcloud. */
@Serializable
data class SyncFile(
    val format: Int = FORMAT,
    val app: String = "MTG Trader",
    val writtenAt: Long = 0,
    val writtenBy: String = "",
    val data: SyncData = SyncData(),
) {
    companion object {
        /**
         * 2 since 1.27: signed and altered copies are stacks of their own, which older versions would
         * merge with the plain ones (losing the marks), so they refuse the file and ask to be updated.
         * 3 since 1.33: remembered orders, which an older version would write back without.
         * 4 since 1.35: wishlist cards marked as ordered, which an older version would write back unmarked.
         * 5 since 1.37: price alert levels on wishlist cards, which an older version would write back without.
         * 6 since 1.38: wishlist cards marked as received, which an older version would show as still wanted.
         * 7 since 1.39: alert levels in the currency typed and received cards' collection links, which an older
         * version would read as euros and lose.
         * 8 since 1.42: decks' maybeboard cards, which an older version would count as part of the deck.
         * 9 since 1.46: local decks and deck editing (cards' Archidekt categories and ids, decks' folders), which an
         * older version would write back without, so the changes couldn't be sent to Archidekt.
         * 10 since 1.47: the life tracker's players, friends' decks and games, which an older version would write
         * back without.
         * 11 since 1.51: paused games, which an older version would write back without (so they'd vanish).
         * 12 since 1.60: purchase and agreed prices as typed in kroner or dollars, which an older version would write
         * back without.
         * 13 since 1.83: retired decks, which an older version would write back as not retired.
         * 14 since 1.86: decks' own category order, which an older version would write back without; and the local
         * maybeboard of decks from Archidekt (cards added in the app), which an older version drops on a reload.
         * 15 since 1.97: deck primer, card notes, notesAt and history; prefs cardTags and deckPackages.
         * 16 since 1.103: scans' purchasePrice, paidTyped and paidCurrency.
         * 17 since 1.124: decks' snapshots and snapshotsAt, which an older version would write back without.
         */
        const val FORMAT = 17
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /**
         * The phone that wrote [file], if it still runs a version from before [FORMAT] and isn't this
         * phone: the file isn't the one this phone wrote or read last ([lastEtag]), and it names another
         * device than [me]. Since 1.27.
         */
        fun olderWriter(file: SyncFile, etag: String?, lastEtag: String?, me: String): String? =
            if (file.format < FORMAT && etag != lastEtag && file.writtenBy != me) file.writtenBy.ifBlank { "Another phone" } else null

        fun encode(file: SyncFile): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(json.encodeToString(serializer(), file).toByteArray(Charsets.UTF_8)) }
            return out.toByteArray()
        }

        fun decode(bytes: ByteArray): SyncFile {
            val text = GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }.toString(Charsets.UTF_8)
            val file = json.decodeFromString(serializer(), text)
            if (file.format > FORMAT) throw SyncException("The synced copy was written by a newer version of the app. Update the app on this phone.")
            return file
        }
    }
}

class SyncException(message: String) : Exception(message)

/**
 * Two phones' copies of a deck. The decklist (and the rest read from Archidekt with it) comes from
 * the copy loaded from the newer Archidekt version, so an old list can't come back just because the
 * other phone changed something on its copy later, like a score or a power level rating. Each score
 * (Commander Salt, edhpowerlevel.com) comes from whichever copy got it last, as long
 * as it was made after that list was loaded; older ones belong to an older list.
 *
 * Since 1.97 the deck's primer, its cards' notes and when they changed come from whichever copy changed
 * them last ([Deck.notesAt]; none counts as older than any time, and on a tie the list's copy wins), so
 * notes made on either phone are kept. The history comes with the list's copy, like the cards.
 * Since 1.124 the snapshots and when they changed come from whichever copy changed them last, the same
 * way ([Deck.snapshotsAt]).
 */
object DeckMerge {
    private val newerList = compareBy<SyncDeck>(
        { it.deck.archidektUpdatedAt ?: Long.MIN_VALUE },
        { it.deck.importedAt },
        // Same Archidekt version: the later change, e.g. cards added in the app.
        { it.deck.updatedAt },
    )

    /** [b] wins a complete tie. */
    fun merge(a: SyncDeck, b: SyncDeck): SyncDeck {
        val (list, other) = if (newerList.compare(b, a) >= 0) b to a else a to b
        val d = list.deck
        val o = other.deck
        val since = d.importedAt
        fun pick(ownAt: Long?, theirAt: Long?): Deck =
            if (theirAt != null && theirAt >= since && theirAt > (ownAt ?: Long.MIN_VALUE)) o else d
        val salt = pick(d.scoredAt, o.scoredAt)
        val edh = pick(d.edhPowerAt, o.edhPowerAt)
        val sv = pick(d.svAt, o.svAt)
        // The primer and the card notes belong together: whichever copy changed them last wins (a tie keeps the list's).
        val notes = if ((o.notesAt ?: Long.MIN_VALUE) > (d.notesAt ?: Long.MIN_VALUE)) o else d
        // The snapshots and when they changed belong together too, the same way.
        val snaps = if ((o.snapshotsAt ?: Long.MIN_VALUE) > (d.snapshotsAt ?: Long.MIN_VALUE)) o else d
        val merged = d.copy(
            saltId = salt.saltId,
            powerLevel = salt.powerLevel,
            bracketRealistic = salt.bracketRealistic,
            bracketBaseline = salt.bracketBaseline,
            saltPercent = salt.saltPercent,
            archetype = salt.archetype,
            scoredAt = salt.scoredAt,
            scoreError = salt.scoreError,
            saltCard = salt.saltCard,
            edhPowerLevel = edh.edhPowerLevel,
            edhPowerAt = edh.edhPowerAt,
            edhPowerError = edh.edhPowerError,
            svPowerLevel = sv.svPowerLevel,
            scrollVault = sv.scrollVault,
            svAt = sv.svAt,
            svError = sv.svError,
            primer = notes.primer,
            cardNotes = notes.cardNotes,
            notesAt = notes.notesAt,
            snapshots = snaps.snapshots,
            snapshotsAt = snaps.snapshotsAt,
            updatedAt = maxOf(d.updatedAt, o.updatedAt),
        )
        return SyncDeck(merged, list.cards)
    }
}

/**
 * What to do the first time this phone syncs and both it and the synced copy already hold data. In
 * the texts, "{place}" is "Nextcloud" or "your account" (since 1.79).
 */
enum class FirstSync(private val labelText: String, private val explanationText: String) {
    MERGE("Merge both", "Keep everything from this phone and from {place}. The same card in the same binder is kept once."),
    USE_REMOTE("Use the copy in {place}", "Replace what's on this phone with the copy in {place}."),
    USE_LOCAL("Start from this phone", "Replace the copy in {place} (and so on your other phones) with what's on this phone."),
    ;

    fun label(place: String = "Nextcloud") = labelText.replace("{place}", place)
    fun explanation(place: String = "Nextcloud") = explanationText.replace("{place}", place)
}

/**
 * Merges this phone's data with the copy on Nextcloud, item by item: the most recently changed
 * version of an item wins, and a deletion wins over changes made before it. Both phones arrive at
 * the same result, so syncing again changes nothing.
 */
object SyncMerge {
    /** Deletions are remembered this long; a phone that's been offline longer may bring items back. */
    const val KEEP_DELETIONS_MS = 180L * 24 * 60 * 60 * 1000

    fun deckKey(archidektId: Long) = "deck:$archidektId"

    fun merge(local: SyncData, remote: SyncData?, now: Long, first: FirstSync? = null): SyncData {
        if (remote == null) return clean(local, now)
        return when (first) {
            FirstSync.USE_REMOTE -> clean(remote, now)
            // Everything only on Nextcloud is deleted, so other phones drop it too.
            FirstSync.USE_LOCAL -> {
                val keep = uids(local)
                val gone = uids(remote).filter { it !in keep }.map { SyncDeletion(it, now) }
                clean(local.copy(deletions = local.deletions + gone), now)
            }
            FirstSync.MERGE, null -> clean(combine(local, remote), now)
        }
    }

    private fun uids(d: SyncData): Set<String> = buildSet {
        d.binders.forEach { b -> b.uid?.let(::add) }
        d.collection.forEach { s -> s.item.uid?.let(::add) }
        d.trades.forEach { t -> t.trade.uid?.let(::add) }
        d.scans.forEach { s -> s.uid?.let(::add) }
        d.wishlist.forEach { w -> w.uid?.let(::add) }
        d.orders.forEach { o -> o.uid?.let(::add) }
        d.players.forEach { p -> p.uid?.let(::add) }
        d.friendDecks.forEach { f -> f.uid?.let(::add) }
        d.games.forEach { g -> g.uid?.let(::add) }
        d.pausedGames.forEach { p -> p.uid?.let(::add) }
        d.decks.forEach { add(deckKey(it.deck.archidektId)) }
    }

    /** Union of both, keeping the newer version of items on both sides (Nextcloud's on a tie). */
    private fun combine(local: SyncData, remote: SyncData): SyncData {
        fun <T> newest(a: List<T>, b: List<T>, key: (T) -> String?, at: (T) -> Long): List<T> {
            val out = LinkedHashMap<String, T>()
            for (x in a) out[key(x) ?: continue] = x
            for (x in b) {
                val k = key(x) ?: continue
                val mine = out[k]
                if (mine == null || at(x) >= at(mine)) out[k] = x
            }
            return out.values.toList()
        }
        val deletions = (local.deletions + remote.deletions).groupBy { it.uid }.map { (_, d) -> d.maxBy { it.deletedAt } }
        return SyncData(
            binders = newest(local.binders, remote.binders, { it.uid }, { it.updatedAt }),
            collection = newest(local.collection, remote.collection, { it.item.uid }, { it.item.updatedAt }),
            trades = newest(local.trades, remote.trades, { it.trade.uid }, { it.trade.updatedAt }),
            decks = (local.decks + remote.decks).groupBy { it.deck.archidektId }.map { (_, copies) ->
                // Nextcloud's copy second, so it wins a complete tie like everywhere else.
                if (copies.size == 1) copies[0] else DeckMerge.merge(copies[0], copies[1])
            },
            scans = newest(local.scans, remote.scans, { it.uid }, { it.updatedAt }),
            wishlist = newest(local.wishlist, remote.wishlist, { it.uid }, { it.updatedAt }),
            orders = newest(local.orders, remote.orders, { it.uid }, { it.updatedAt }),
            players = newest(local.players, remote.players, { it.uid }, { it.updatedAt }),
            friendDecks = newest(local.friendDecks, remote.friendDecks, { it.uid }, { it.updatedAt }),
            games = newest(local.games, remote.games, { it.uid }, { it.updatedAt }),
            deletions = deletions,
            // The newer settings win; a setting only the other side knows (e.g. one added in a newer version) is kept. Since 1.79.
            prefs = if (remote.prefs.updatedAt >= local.prefs.updatedAt) remote.prefs.withMissing(local.prefs) else local.prefs.withMissing(remote.prefs),
            pausedGames = newest(local.pausedGames, remote.pausedGames, { it.uid }, { it.updatedAt }),
        )
    }

    /**
     * Applies deletions, folds binders with the same name into one, keeps one stack per card and
     * binder, points references to missing binders at Unsorted and forgets old deletions.
     */
    private fun clean(d: SyncData, now: Long): SyncData {
        val deleted = d.deletions.associate { it.uid to it.deletedAt }.toMutableMap()
        val revived = mutableSetOf<String>()
        fun alive(uid: String?, updatedAt: Long): Boolean {
            if (uid == null) return false
            val at = deleted[uid] ?: return true
            return (updatedAt > at).also { if (it) revived += uid }
        }
        fun bury(uid: String?, updatedAt: Long) {
            if (uid == null) return
            deleted[uid] = maxOf(deleted[uid] ?: 0, now, updatedAt)
            revived -= uid
        }

        // Binders: one per name (the oldest), the others' cards move into it.
        val remap = HashMap<String, String>()
        val binders = d.binders.filter { alive(it.uid, it.updatedAt) }
            .groupBy { it.name.trim().lowercase() }
            .map { (_, same) ->
                val keep = same.minWith(compareBy<Binder>({ it.createdAt }, { it.uid }))
                for (b in same) if (b !== keep) { remap[b.uid!!] = keep.uid!!; bury(b.uid, b.updatedAt) }
                keep
            }
        val binderIds = binders.mapNotNull { it.uid }.toSet()
        fun binder(uid: String?): String? = uid?.let { remap[it] ?: it }?.takeIf { it in binderIds }

        // Collection: one stack per printing, finish, condition, language, signed/altered and binder (the newest), as
        // the database's unique index. Before 1.81 signed and altered were left out, so a signed and a plain stack of
        // the same card in the same binder became one at sync.
        val collection = d.collection.filter { alive(it.item.uid, it.item.updatedAt) }
            .map { it.copy(binder = binder(it.binder)) }
            .groupBy { s -> listOf(s.item.card.scryfallId, s.item.foil, s.item.etched, s.item.condition, s.item.language, s.item.signed, s.item.altered, s.binder) }
            .map { (_, same) ->
                val keep = same.maxWith(compareBy<SyncStack>({ it.item.updatedAt }, { it.item.uid }))
                for (s in same) if (s !== keep) bury(s.item.uid, s.item.updatedAt)
                keep
            }

        val trades = d.trades.filter { alive(it.trade.uid, it.trade.updatedAt) }
            .map { t -> t.copy(binder = binder(t.binder), items = t.items.map { it.copy(appliedBinder = binder(it.appliedBinder)) }) }
        val decks = d.decks.filter { alive(deckKey(it.deck.archidektId), it.deck.updatedAt) }
        val scans = d.scans.filter { alive(it.uid, it.updatedAt) }
        val wishlist = d.wishlist.filter { alive(it.uid, it.updatedAt) }
        // The same order read on two phones before they synced is kept once (the one changed last).
        val orders = d.orders.filter { alive(it.uid, it.updatedAt) }
            .groupBy { o -> o.number?.let { listOf(o.shop, it) } ?: listOf(o.uid) }
            .map { (_, same) ->
                val keep = same.maxWith(compareBy<PurchaseOrder>({ it.updatedAt }, { it.uid }))
                for (o in same) if (o !== keep) bury(o.uid, o.updatedAt)
                keep
            }

        // Players: the owner ("me") once, the one made first, so two phones that each made one end up with one.
        val players = d.players.filter { alive(it.uid, it.updatedAt) }.let { list ->
            val mes = list.filter { it.me }
            if (mes.size <= 1) list
            else {
                val keep = mes.minWith(compareBy<Player>({ it.createdAt }, { it.uid }))
                for (p in mes) if (p !== keep) bury(p.uid, p.updatedAt)
                list.filter { !it.me || it === keep }
            }
        }
        val friendDecks = d.friendDecks.filter { alive(it.uid, it.updatedAt) }
        val games = d.games.filter { alive(it.uid, it.updatedAt) }
        // A paused game continued on one phone is gone from the others too (its deletion wins).
        val pausedGames = d.pausedGames.filter { alive(it.uid, it.updatedAt) }

        val cutoff = now - KEEP_DELETIONS_MS
        val deletions = deleted.filter { (uid, at) -> uid !in revived && at >= cutoff }.map { (uid, at) -> SyncDeletion(uid, at) }
        return SyncData(binders, collection, trades, decks, scans, wishlist, orders, players, friendDecks, games, deletions, d.prefs, pausedGames).sorted()
    }
}
