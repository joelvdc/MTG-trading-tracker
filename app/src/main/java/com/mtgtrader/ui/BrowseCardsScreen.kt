package com.mtgtrader.ui

import com.mtgtrader.data.Money
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mtgtrader.container
import com.mtgtrader.data.BrowseFilters
import com.mtgtrader.data.BrowseOrder
import com.mtgtrader.data.BrowseQuery
import com.mtgtrader.data.ColorMode
import com.mtgtrader.data.DeckUsage
import com.mtgtrader.data.Finish
import com.mtgtrader.data.OwnedFilter
import com.mtgtrader.data.RecCard
import com.mtgtrader.data.RecView
import com.mtgtrader.data.ScryCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** With "I own" or "I don't own", Scryfall pages read for one answer at most (175 cards each), as on the website. */
private const val OWNED_PAGES = 4
/** With the owned filter, stop reading pages once this many cards are found. */
private const val OWNED_ENOUGH = 60

private fun ScryCard.asRec() = RecCard(name = name, card = toRef(), typeLine = typeLine, cmc = cmc, releasedAt = releasedAt)

private fun String.cap() = replaceFirstChar { it.uppercase() }

/**
 * Browse cards (since 1.131): every Magic card from Scryfall, with a search box, filters and a sort order, as a grid of
 * pictures or a list; a card opens the same window as a recommendation (text, rulings, prices, add to a deck or the
 * wishlist). The website's /cards page is the same.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseCardsScreen(nav: NavController) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val recView by c.settings.recView.collectAsStateWithLifecycle()
    val priceType by c.settings.priceType.collectAsStateWithLifecycle()
    val decks by remember { c.db.deckDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val ownUser by c.settings.ownArchidektUser.collectAsStateWithLifecycle()
    val usage by remember(ownUser) { c.db.deckDao().observeUsage(ownUser.trim()) }.collectAsStateWithLifecycle(emptyList())
    val usageByName = remember(usage) { DeckUsage.byName(usage) }
    val ownedList by remember { c.db.collectionDao().observeOwnedByName() }.collectAsStateWithLifecycle(emptyList())
    val owned = remember(ownedList) { ownedList.groupBy { nameKey(it.name) }.mapValues { (_, v) -> v.sumOf { it.qty } } }

    var filters by remember { mutableStateOf(BrowseFilters()) }
    var cards by remember { mutableStateOf<List<RecCard>>(emptyList()) }
    var total by remember { mutableStateOf<Int?>(null) }
    var nextPage by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<RecCard?>(null) }
    // Which search the cards on screen belong to: an older answer arriving late is dropped.
    var asked by remember { mutableStateOf("") }

    val query = remember(filters, Money.display) { BrowseQuery.build(filters, Money.display.perEuro) }
    val key = "$query|${filters.order}|${filters.dir}|${filters.owned}"

    /** Reads from Scryfall page [start] on (more pages with the owned filter); adds to the list when [more]. */
    suspend fun load(start: Int, more: Boolean) {
        val mine = key
        loading = true
        error = null
        try {
            val found = mutableListOf<RecCard>()
            var page = start
            var next: Int?
            var count: Int
            while (true) {
                val got = c.scryfall.browse(query, filters.order, page, filters.dir)
                count = got.total
                found += got.cards.map { it.asRec() }.filter {
                    val n = owned[nameKey(it.name)] ?: 0
                    when (filters.owned) {
                        OwnedFilter.ALL -> true
                        OwnedFilter.YES -> n > 0
                        OwnedFilter.NO -> n == 0
                    }
                }
                next = if (got.hasMore) page + 1 else null
                if (next == null || filters.owned == OwnedFilter.ALL || found.size >= OWNED_ENOUGH || page - start + 1 >= OWNED_PAGES) break
                page = next
            }
            if (asked != mine) return
            cards = if (more) (cards + found).distinctBy { it.card?.scryfallId } else found
            total = count
            nextPage = next
        } catch (e: CancellationException) {
            // Stopped on purpose (a newer search, or the screen closed): not an error to show (fixed in 1.132).
            throw e
        } catch (e: Exception) {
            if (asked != mine) return
            error = if (e.message?.contains("400") == true) "Scryfall couldn't read that search." else e.message ?: "The search did not work."
        } finally {
            if (asked == mine) loading = false
        }
    }

    // A new search half a second after the last change.
    LaunchedEffect(key) {
        asked = key
        // The old search's next page isn't read for this one.
        nextPage = null
        if (query.isEmpty()) {
            cards = emptyList(); total = null; nextPage = null; error = null; loading = false
            return@LaunchedEffect
        }
        delay(500)
        load(1, false)
    }

    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    // Near the end of what's loaded: the next page.
    val nearEnd by remember(recView) {
        derivedStateOf {
            val (last, count) = if (recView == RecView.IMAGES) gridState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) to it.totalItemsCount }
            else listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) to it.totalItemsCount }
            count > 0 && last >= count - 6
        }
    }
    // The page is read in the screen's own scope: this effect starts again when [loading] changes, which would
    // otherwise stop the reading it just began (until 1.131 that showed "The coroutine scope left the composition").
    LaunchedEffect(nearEnd, nextPage, loading) {
        val n = nextPage
        if (nearEnd && n != null && !loading && error == null) {
            loading = true
            scope.launch { load(n, true) }
        }
    }

    val shownCards = remember(cards, filters.text) { BrowseQuery.nameFirst(cards, filters.text) { it.name } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Browse cards") },
                navigationIcon = { IconButton(onClick = { nav.safePopBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { c.settings.setRecView(if (recView == RecView.IMAGES) RecView.LIST else RecView.IMAGES) }) {
                        if (recView == RecView.IMAGES) Icon(Icons.AutoMirrored.Filled.ViewList, "Show as a list") else Icon(Icons.Default.GridView, "Show as pictures")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(
                value = filters.text,
                onValueChange = { filters = filters.copy(text = it) },
                placeholder = { Text("Card name or rules text") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (filters.text.isNotEmpty()) IconButton(onClick = { filters = filters.copy(text = "") }) { Icon(Icons.Default.Clear, "Clear") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { showFilters = true }) {
                    BadgedBox(badge = { if (filters.filterCount > 0) Badge { Text("${filters.filterCount}") } }) {
                        Icon(Icons.Default.FilterList, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Filters")
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    TextButton(onClick = { sortOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(filters.order.label)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        BrowseOrder.entries.forEach { o ->
                            DropdownMenuItem(text = { Text(o.label) }, onClick = { filters = filters.sortedBy(o); sortOpen = false })
                        }
                    }
                }
                // The sort direction (since 1.132): the arrow shows the order now, a tap turns it round.
                IconButton(onClick = { filters = filters.copy(descending = !filters.descending) }) {
                    Icon(
                        if (filters.descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                        if (filters.descending) "Descending order, tap for ascending" else "Ascending order, tap for descending",
                    )
                }
                Spacer(Modifier.weight(1f))
                total?.let {
                    Text(
                        if (filters.owned == OwnedFilter.ALL) "%,d cards".format(it) else "${cards.size} shown",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            when {
                query.isEmpty() -> Unit
                cards.isEmpty() && !loading && total != null && error == null -> EmptyState("No cards found", "")
                recView == RecView.IMAGES -> LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(110.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shownCards.size, key = { shownCards[it].card?.scryfallId ?: shownCards[it].name }) { i ->
                        val card = shownCards[i]
                        RecImageTile(card, owned[nameKey(card.name)] ?: 0) { opened = card }
                    }
                    if (nextPage != null) item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.size(1.dp)) }
                }
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
                    items(shownCards, key = { it.card?.scryfallId ?: it.name }) { card ->
                        RecRow(card, owned[nameKey(card.name)] ?: 0, null, priceType, null, onImage = { opened = card }) { opened = card }
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            BrowseFilterSheet(filters, onChange = { filters = it }, onDone = { showFilters = false })
        }
    }

    opened?.let { card ->
        RecCardDialog(
            card, null, owned[nameKey(card.name)] ?: 0, null, priceType, decks,
            using = usageByName[nameKey(card.name)] ?: emptyList(),
            onDismiss = { opened = null },
            onAskRules = if (rulesAiOffered()) ({ opened = null; nav.openRulesChat(card.name, card.card?.scryfallId) }) else null,
            onAddToDeck = { d ->
                opened = null
                scope.launch {
                    val added = card.card?.let { c.repo.addToDeck(d.archidektId, it, Finish.NONFOIL) }
                    snackbar.showSnackbar(if (added != null) "${card.name} added to ${d.name}" else "${d.name} can't take new cards here")
                }
            },
            onAddToMaybe = { d ->
                opened = null
                scope.launch {
                    val added = card.card?.let { c.repo.addToMaybeboard(d.archidektId, it, Finish.NONFOIL) }
                    snackbar.showSnackbar(if (added != null) "${card.name} added to ${d.name}'s maybeboard" else "${d.name} can't take new cards here")
                }
            },
            onWishlist = {
                opened = null
                scope.launch {
                    card.card?.let { c.repo.addToWishlist(it) }
                    snackbar.showSnackbar("${card.name} added to the wishlist")
                }
            },
        )
    }
}

/** The filters, as chips: colours and how they count, type, mana value, rarity, format, set, price and owned. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowseFilterSheet(f: BrowseFilters, onChange: (BrowseFilters) -> Unit, onDone: () -> Unit) {
    @Composable
    fun Heading(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))

    @Composable
    fun <T> Chips(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onPick: (T) -> Unit) =
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o -> FilterChip(selected = selected(o), onClick = { onPick(o) }, label = { Text(label(o)) }) }
        }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Heading("Colours")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("W", "U", "B", "R", "G", "C").forEach { col ->
                FilterChip(
                    selected = col in f.colors,
                    onClick = { onChange(f.copy(colors = if (col in f.colors) f.colors - col else f.colors + col)) },
                    label = { ManaSymbol(col, 18.dp) },
                )
            }
        }
        Chips(ColorMode.entries, { it == f.colorMode }, { it.label }) { onChange(f.copy(colorMode = it)) }
        Heading("Type")
        Chips(listOf("") + BrowseQuery.TYPES, { it == f.type }, { if (it.isEmpty()) "All" else it.cap() }) { onChange(f.copy(type = it)) }
        Heading("Mana value")
        Chips(listOf("", "0", "1", "2", "3", "4", "5", "6", "7"), { it == f.mv }, { if (it.isEmpty()) "Any" else if (it == "7") "7+" else it }) { onChange(f.copy(mv = it)) }
        Heading("Rarity")
        Chips(listOf("") + BrowseQuery.RARITIES, { it == f.rarity }, { if (it.isEmpty()) "Any" else it.cap() }) { onChange(f.copy(rarity = it)) }
        Heading("Legal in")
        Chips(listOf("") + BrowseQuery.FORMATS, { it == f.format }, { if (it.isEmpty()) "Any" else it.cap() }) { onChange(f.copy(format = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(f.set, { onChange(f.copy(set = it)) }, label = { Text("Set code") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(
                f.maxPrice, { onChange(f.copy(maxPrice = it)) }, label = { Text("Max price (${Money.symbol})") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
            )
        }
        Heading("Owned")
        Chips(OwnedFilter.entries, { it == f.owned }, { it.label }) { onChange(f.copy(owned = it)) }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onChange(BrowseFilters(text = f.text, order = f.order, descending = f.descending)) }, enabled = f.filterCount > 0) { Text("Clear filters") }
            TextButton(onClick = onDone) { Text("Done") }
        }
    }
}
