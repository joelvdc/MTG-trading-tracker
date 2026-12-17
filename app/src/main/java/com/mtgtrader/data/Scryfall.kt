package com.mtgtrader.data

import android.os.SystemClock
import com.mtgtrader.USER_AGENT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class ScryImageUris(
    val small: String? = null,
    val normal: String? = null,
    /** Just the art; the life tracker's backgrounds (since 1.47). */
    @SerialName("art_crop") val artCrop: String? = null,
)

@Serializable
data class ScryFace(
    val name: String = "",
    @SerialName("image_uris") val imageUris: ScryImageUris? = null,
    @SerialName("type_line") val typeLine: String = "",
    @SerialName("oracle_text") val oracleText: String? = null,
    val colors: List<String>? = null,
    @SerialName("mana_cost") val manaCost: String? = null,
    /** Since 1.44, for the deck stats. */
    val power: String? = null,
    val toughness: String? = null,
    /** A planeswalker's starting loyalty ("4", "X"). Since 1.55, for the win turn. */
    val loyalty: String? = null,
    /** A battle's defense. Since 1.81, for the card text. */
    val defense: String? = null,
)

/** A card linked to another, e.g. a token it makes ("token") or a helper card like The Monarch ("combo_piece"). Since 1.44. */
@Serializable
data class ScryPart(
    val id: String,
    val component: String = "",
    val name: String = "",
    @SerialName("type_line") val typeLine: String = "",
)

@Serializable
data class ScryPrices(
    val eur: String? = null,
    @SerialName("eur_foil") val eurFoil: String? = null,
    /** TCGplayer's market prices in US dollars. Since 1.29. */
    val usd: String? = null,
    @SerialName("usd_foil") val usdFoil: String? = null,
    @SerialName("usd_etched") val usdEtched: String? = null,
)

/** Where to buy the card; the app uses TCGplayer's link. Since 1.29. */
@Serializable
data class ScryPurchaseUris(val tcgplayer: String? = null)

@Serializable
data class ScryCard(
    val id: String,
    val name: String,
    val set: String,
    @SerialName("set_name") val setName: String = "",
    @SerialName("collector_number") val collectorNumber: String = "",
    val rarity: String = "",
    val lang: String = "en",
    @SerialName("released_at") val releasedAt: String? = null,
    @SerialName("cardmarket_id") val cardmarketId: Int? = null,
    @SerialName("image_uris") val imageUris: ScryImageUris? = null,
    @SerialName("card_faces") val cardFaces: List<ScryFace>? = null,
    val prices: ScryPrices = ScryPrices(),
    @SerialName("purchase_uris") val purchaseUris: ScryPurchaseUris? = null,
    val finishes: List<String> = emptyList(),
    @SerialName("promo_types") val promoTypes: List<String> = emptyList(),
    val digital: Boolean = false,
    /** Name printed on this card instead of its real name, e.g. "Barrow-Downs" for Bojuka Bog (LTC). */
    @SerialName("flavor_name") val flavorName: String? = null,
    @SerialName("type_line") val typeLine: String = "",
    /** e.g. "{2}{B}"; "{2}{B} // {B}" for split and adventure cards; absent for double-faced ones (see [cardFaces]). Since 1.43. */
    @SerialName("mana_cost") val manaCost: String? = null,
    /** "normal", "token", "double_faced_token", "transform"…; the CardTrader import uses it to spot tokens. Since 1.26. */
    val layout: String = "",
    val cmc: Double = 0.0,
    @SerialName("oracle_id") val oracleId: String? = null,
    val colors: List<String>? = null,
    @SerialName("color_identity") val colorIdentity: List<String> = emptyList(),
    /** EDHREC's popularity rank (1 = most played in Commander). */
    @SerialName("edhrec_rank") val edhrecRank: Int? = null,
    /** This printing isn't the card's first. */
    val reprint: Boolean = false,
    @SerialName("oracle_text") val oracleText: String? = null,
    /** The colours of mana the card can make ("C" for colourless), each once, e.g. ["B", "C", "G"] for Twilight Mire. Since 1.44. */
    @SerialName("produced_mana") val producedMana: List<String>? = null,
    /** Tokens and helper cards the card makes, and other cards it's linked to. Since 1.44. */
    @SerialName("all_parts") val allParts: List<ScryPart>? = null,
    val power: String? = null,
    val toughness: String? = null,
    /** A planeswalker's starting loyalty ("4", "X"). Since 1.55, for the win turn. */
    val loyalty: String? = null,
    /** A battle's defense. Since 1.81, for the card text. */
    val defense: String? = null,
    /** Format → "legal", "not_legal", "banned" or "restricted". Since 1.81. */
    val legalities: Map<String, String> = emptyMap(),
) {
    /** Rules text of every face. */
    val fullText: String get() = oracleText ?: cardFaces?.joinToString("\n") { it.oracleText.orEmpty() }.orEmpty()

    val image: String? get() = imageUris?.normal ?: cardFaces?.firstOrNull()?.imageUris?.normal

    /** "Barrow-Downs (Bojuka Bog)" for cards printed under another name, else just the name. */
    val displayName get() = flavorName?.let { "$it ($name)" } ?: name
    val hasFoil get() = "foil" in finishes
    val hasEtched get() = "etched" in finishes
    val hasNonFoil get() = "nonfoil" in finishes || finishes.isEmpty()

    fun toRef() = CardRef(
        scryfallId = id,
        name = name,
        setCode = set,
        setName = setName,
        collectorNumber = collectorNumber,
        rarity = rarity,
        imageUrl = image,
        cardmarketId = cardmarketId,
        fallbackEur = prices.eur?.toDoubleOrNull(),
        fallbackEurFoil = prices.eurFoil?.toDoubleOrNull(),
        hasNonFoil = hasNonFoil,
        hasFoil = hasFoil,
        foilType = FoilTypes.pick(promoTypes),
        hasEtched = hasEtched,
        flavorName = flavorName,
    )
}

/** Scryfall's published rate limits (scryfall.com/docs/api/rate-limits). */
object ScryfallLimits {
    const val MAX_RETRIES = 2

    /** Scryfall shuts an app out for 30 seconds after a 429. */
    private const val DEFAULT_WAIT_MS = 30_000L

    private val slowPaths = listOf("/cards/search", "/cards/named", "/cards/random", "/cards/collection")

    /** Endpoints limited to 2 requests/second; the rest allow 10/second. */
    fun isSlow(path: String) = slowPaths.any { path == it || path.startsWith("$it/") }

    /** How long to wait after a 429: the server's Retry-After (seconds) when given, else 30 seconds. */
    fun retryDelayMs(retryAfter: String?): Long =
        retryAfter?.trim()?.toLongOrNull()?.takeIf { it in 1..300 }?.times(1000) ?: DEFAULT_WAIT_MS
}

/** One page of Browse cards. */
data class BrowsePage(val cards: List<ScryCard>, val total: Int, val hasMore: Boolean)

/** A name suggestion: a card name, or a flavor name ("Barrow-Downs") printed on some copies of [realName]. */
data class NameSuggestion(val label: String, val realName: String? = null)

@Serializable
private data class ScryList(
    val data: List<ScryCard> = emptyList(),
    @SerialName("total_cards") val totalCards: Int = 0,
    @SerialName("has_more") val hasMore: Boolean = false,
    @SerialName("next_page") val nextPage: String? = null,
)

/** A search page with only the card names, for [ScryfallApi.namesMatching]. */
@Serializable
private data class ScryNameList(
    val data: List<ScryName> = emptyList(),
    @SerialName("has_more") val hasMore: Boolean = false,
    @SerialName("next_page") val nextPage: String? = null,
)

@Serializable
private data class ScryName(val name: String)

/** The names of the cards matching a search: [complete] is false when there were more pages than were read. */
data class NameMatches(val names: List<String>, val complete: Boolean)

/** One of Scryfall's rulings on a card: [publishedAt] is "2024-01-01". Since 1.81. */
@Serializable
data class ScryRuling(
    val source: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val comment: String = "",
)

@Serializable
private data class ScryRulingList(val data: List<ScryRuling> = emptyList())

@Serializable
private data class ScryCatalog(val data: List<String> = emptyList())

@Serializable
data class ScrySet(
    val code: String,
    @SerialName("icon_svg_uri") val iconSvgUri: String? = null,
    val name: String = "",
    /** "2013-11-01". Since 1.21, for the collection stats. */
    @SerialName("released_at") val releasedAt: String? = null,
)

@Serializable
private data class ScrySetList(val data: List<ScrySet> = emptyList())

/** Keeps calls at least [gapMs] apart. */
private class Throttle(private val gapMs: Long) {
    private val lock = Mutex()
    private var lastCall = 0L

    suspend fun waitTurn() = lock.withLock {
        val wait = lastCall + gapMs - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        lastCall = SystemClock.elapsedRealtime()
    }
}

/**
 * Minimal Scryfall REST client with a descriptive User-Agent, as Scryfall asks. Its rate limits
 * are 2 requests/second for search, named, random and collection lookups and 10/second for
 * everything else, so each group has its own throttle. A 429 (too many requests) is waited out
 * and retried rather than failing straight away.
 */
class ScryfallApi(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val fast = Throttle(110)
    private val slow = Throttle(550)
    private val base = "https://api.scryfall.com/".toHttpUrl()

    /** Returns the body, or null on 404. Throws [IOException] on other failures. */
    private suspend fun call(url: HttpUrl, postJson: String? = null): String? {
        val throttle = if (ScryfallLimits.isSlow(url.encodedPath)) slow else fast
        var retries = 0
        while (true) {
            throttle.waitTurn()
            val builder = Request.Builder().url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
            if (postJson != null) builder.post(postJson.toRequestBody("application/json".toMediaType()))
            val (code, body, retryAfter) = withContext(Dispatchers.IO) {
                http.newCall(builder.build()).execute().use { r ->
                    Triple(r.code, if (r.isSuccessful) r.body?.string() else null, r.header("Retry-After"))
                }
            }
            when {
                code in 200..299 -> return body
                code == 404 -> return null
                code == 429 && retries < ScryfallLimits.MAX_RETRIES -> {
                    retries++
                    delay(ScryfallLimits.retryDelayMs(retryAfter))
                }
                code == 429 -> throw IOException("Scryfall is busy (too many requests); try again in a minute")
                else -> throw IOException("Scryfall error $code")
            }
        }
    }

    private fun url(path: String, vararg query: Pair<String, String?>): HttpUrl {
        val b = base.newBuilder()
        path.split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        query.forEach { (k, v) -> if (v != null) b.addQueryParameter(k, v) }
        return b.build()
    }

    suspend fun autocomplete(query: String): List<String> {
        val body = call(url("cards/autocomplete", "q" to query)) ?: return emptyList()
        return json.decodeFromString<ScryCatalog>(body).data
    }

    /**
     * Flavor names containing [query], with the real card name, e.g. "Barrow" → ("Barrow-Downs", "Bojuka Bog").
     * Autocomplete only knows real names, but Scryfall's `name:` search also matches flavor names.
     */
    suspend fun flavorNames(query: String): List<NameSuggestion> {
        val q = query.replace("\"", "").trim()
        if (q.length < 3) return emptyList()
        val body = call(url("cards/search", "q" to "name:\"$q\" game:paper", "unique" to "prints")) ?: return emptyList()
        return json.decodeFromString<ScryList>(body).data
            .mapNotNull { c -> c.flavorName?.takeIf { it.contains(q, ignoreCase = true) }?.let { NameSuggestion(it, c.name) } }
            .distinctBy { it.label.lowercase() }
    }

    /** Gets every card Scryfall sends (with their TCGplayer prices), see [PriceSourceStore.fromScryfall]. Since 1.29. */
    var onCards: (suspend (List<ScryCard>) -> Unit)? = null

    private suspend fun <T> seen(result: T): T {
        val cards = when (result) {
            is ScryCard -> listOf(result)
            is List<*> -> result.filterIsInstance<ScryCard>()
            else -> emptyList()
        }
        if (cards.isNotEmpty()) runCatching { onCards?.invoke(cards) }
        return result
    }

    /** All paper printings of a card, newest first. */
    suspend fun prints(name: String): List<ScryCard> {
        val all = printsExact(name)
        // Double-faced cards: exact search may only match the front face's name.
        return if (all.isEmpty() && " // " in name) printsExact(name.substringBefore(" // ")) else all
    }

    private suspend fun printsExact(name: String): List<ScryCard> {
        val out = mutableListOf<ScryCard>()
        var next: HttpUrl? = url(
            "cards/search",
            "q" to "!\"$name\" game:paper",
            "unique" to "prints",
            "order" to "released",
            "dir" to "desc",
            "include_extras" to "true",
        )
        var pages = 0
        while (next != null && pages < 5) {
            val body = call(next) ?: break
            val list = json.decodeFromString<ScryList>(body)
            out += list.data
            next = if (list.hasMore) list.nextPage?.toHttpUrl() else null
            pages++
        }
        return seen(out)
    }

    /** Every paper printing of the card (or token) with this oracle id, newest first; first page (175) only. Since 1.44. */
    suspend fun printsOfOracle(oracleId: String): List<ScryCard> {
        val body = call(
            url("cards/search", "q" to "oracleid:$oracleId game:paper", "unique" to "prints", "order" to "released", "dir" to "desc", "include_extras" to "true")
        ) ?: return emptyList()
        return json.decodeFromString<ScryList>(body).data
    }

    /** A random card matching [query], e.g. "is:commander" for the life tracker's backgrounds. Since 1.47. */
    suspend fun random(query: String): ScryCard? {
        val body = call(url("cards/random", "q" to query)) ?: return null
        return json.decodeFromString<ScryCard>(body)
    }

    /**
     * Browse cards (since 1.131): one page (175 cards, one printing each) of a search, sorted, paper cards only, with
     * Scryfall's count of matching cards and whether there is a next page. An empty page for "no cards found"; a
     * search Scryfall can't read fails with its own message.
     */
    suspend fun browse(query: String, order: BrowseOrder, page: Int, dir: String = order.dir): BrowsePage {
        val u = url("cards/search", "q" to "($query) game:paper", "unique" to "cards", "order" to order.key, "dir" to dir, "page" to page.toString())
        val body = call(u) ?: return BrowsePage(emptyList(), 0, false)
        val list = json.decodeFromString<ScryList>(body)
        return BrowsePage(seen(list.data.filter { !it.digital }), list.totalCards, list.hasMore)
    }

    /** Free-form Scryfall search (e.g. `set:mkm`), first page only. */
    suspend fun search(query: String): List<ScryCard> {
        val body = call(url("cards/search", "q" to "$query game:paper", "order" to "name")) ?: return emptyList()
        return seen(json.decodeFromString<ScryList>(body).data)
    }

    /** Every card (one printing each) matching a search, over up to [maxPages] pages of 175. */
    suspend fun searchAll(query: String, maxPages: Int = 6): List<ScryCard> {
        val out = mutableListOf<ScryCard>()
        var next: HttpUrl? = url("cards/search", "q" to "$query game:paper", "unique" to "cards")
        var pages = 0
        while (next != null && pages < maxPages) {
            val body = call(next) ?: break
            val list = json.decodeFromString<ScryList>(body)
            out += list.data
            next = if (list.hasMore) list.nextPage?.toHttpUrl() else null
            pages++
        }
        return seen(out)
    }

    /**
     * The names of the cards (one each) matching a search, over up to [maxPages] pages of 175, for the collection's
     * search (since 1.133); no paper-only limit, as the search is about cards owned. Empty for "no cards found".
     */
    suspend fun namesMatching(query: String, maxPages: Int): NameMatches {
        val out = mutableListOf<String>()
        var next: HttpUrl? = url("cards/search", "q" to query, "unique" to "cards")
        var pages = 0
        while (next != null && pages < maxPages) {
            val body = call(next) ?: break
            val list = json.decodeFromString<ScryNameList>(body)
            out += list.data.map { it.name }
            next = if (list.hasMore) list.nextPage?.toHttpUrl() else null
            pages++
        }
        return NameMatches(out, next == null)
    }

    /** Every set Scryfall knows, including promo and token sets. */
    suspend fun sets(): List<ScrySet> {
        val body = call(url("sets")) ?: return emptyList()
        return json.decodeFromString<ScrySetList>(body).data
    }

    suspend fun fuzzy(name: String, set: String? = null): ScryCard? {
        val body = call(url("cards/named", "fuzzy" to name, "set" to set)) ?: return null
        return seen(json.decodeFromString<ScryCard>(body))
    }

    suspend fun bySetNumber(set: String, number: String): ScryCard? {
        val body = call(url("cards/${set.lowercase()}/$number")) ?: return null
        return seen(json.decodeFromString<ScryCard>(body))
    }

    /** One printing by its Scryfall id; null when Scryfall doesn't know it. Since 1.81. */
    suspend fun byId(id: String): ScryCard? {
        val body = call(url("cards/$id")) ?: return null
        return seen(json.decodeFromString<ScryCard>(body))
    }

    /** Scryfall's rulings on a card, in the order Scryfall sends them (oldest first); empty when none. Since 1.81. */
    suspend fun rulings(id: String): List<ScryRuling> {
        val body = call(url("cards/$id/rulings")) ?: return emptyList()
        return json.decodeFromString<ScryRulingList>(body).data
    }

    /** The printing behind one of Cardmarket's product numbers; null when Scryfall doesn't know it. Since 1.32. */
    suspend fun byCardmarketId(id: Int): ScryCard? {
        val body = call(url("cards/cardmarket/$id")) ?: return null
        return seen(json.decodeFromString<ScryCard>(body))
    }

    /**
     * Batch lookup (max 75 identifiers per call). Each identifier is one of
     * {"id"}, {"set","collector_number"} or {"name"} as Scryfall expects.
     * [onProgress] gets (identifiers looked up so far, total) after each batch.
     */
    suspend fun collection(identifiers: List<JsonObject>, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<ScryCard> {
        val out = mutableListOf<ScryCard>()
        var done = 0
        for (chunk in identifiers.chunked(75)) {
            val payload = buildJsonObject { put("identifiers", JsonArray(chunk)) }.toString()
            call(url("cards/collection"), payload)?.let { out += json.decodeFromString<ScryList>(it).data }
            done += chunk.size
            onProgress(done, identifiers.size)
        }
        return seen(out)
    }

    companion object {
        fun idIdentifier(id: String) = buildJsonObject { put("id", id) }
        fun setNumberIdentifier(set: String, number: String) = buildJsonObject {
            put("set", set.lowercase()); put("collector_number", number)
        }
        fun nameIdentifier(name: String) = buildJsonObject { put("name", name) }
        fun oracleIdentifier(oracleId: String) = buildJsonObject { put("oracle_id", oracleId) }
    }
}
