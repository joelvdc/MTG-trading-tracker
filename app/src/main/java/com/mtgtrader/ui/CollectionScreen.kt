@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mtgtrader.ui

import com.mtgtrader.data.plural
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mtgtrader.container
import com.mtgtrader.data.Binder
import com.mtgtrader.data.CardTarget
import com.mtgtrader.data.CollectionRow
import com.mtgtrader.data.CollectionView
import com.mtgtrader.data.CsvImportProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import com.mtgtrader.data.PriceSet
import com.mtgtrader.data.PriceType
import com.mtgtrader.data.WishlistRow
import android.content.Intent
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TaskAlt
import kotlinx.coroutines.CoroutineScope
import com.mtgtrader.data.CollectionFilter
import com.mtgtrader.data.CardQuery
import com.mtgtrader.data.CardText
import com.mtgtrader.data.CollectionSearch
import com.mtgtrader.data.LookupProblem
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mtgtrader.data.AppCurrency
import com.mtgtrader.data.Marks
import com.mtgtrader.data.MtgRepository.Bought

/** A binder-bar selection: null is "All cards", [Binder.UNSORTED] is cards outside binders, [WISHLIST] the wishlist. */
private typealias BinderSel = Long?

/** The wishlist's place in the binder bar (binder ids are positive). */
private const val WISHLIST = -2L

@Composable
fun CollectionScreen(nav: NavController) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val rows by remember { c.db.collectionDao().observeAll() }.collectAsStateWithLifecycle(null)
    val binders = rememberBinders()
    val priceType by c.settings.priceType.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    val sortSpec by c.settings.collectionSort.collectAsStateWithLifecycle()
    var sorting by remember { mutableStateOf(false) }
    var filterText by rememberSaveable { mutableStateOf("") }
    val cardFilter = remember(filterText) { CollectionFilter.decode(filterText) }
    var filtering by remember { mutableStateOf(false) }
    val ownUser by c.settings.ownArchidektUser.collectAsStateWithLifecycle()
    val deckNameList by remember(ownUser) { c.db.deckDao().observeCardNames(ownUser.trim()) }.collectAsStateWithLifecycle(emptyList())
    val deckNames = remember(deckNameList) { deckNameList.map { it.substringBefore(" // ").lowercase() }.toSet() }
    // Which active decks use each card, for the Deck column, the Deck sort and "used by deck" (since 1.107).
    val deckCardList by remember(ownUser) { c.db.deckDao().observeActiveDeckCards(ownUser.trim()) }.collectAsStateWithLifecycle(emptyList())
    val deckUse = remember(deckCardList) { com.mtgtrader.data.DeckUses.of(deckCardList) }
    val activeDeckNames = remember(deckCardList) { deckCardList.map { it.deck }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER) }
    val details by c.cardDetails.progress.collectAsStateWithLifecycle()
    // Scryfall's search words in the search box (since 1.133): see CollectionSearch.
    val searchText = filter.trim()
    val parsedSearch = remember(searchText) { if (CardQuery.looksLikeQuery(searchText)) CardQuery.parse(searchText, copies = true) else null }
    val searchQuery = parsedSearch as? CardQuery.Query
    val needsText = searchQuery != null && CardQuery.usesCardText(searchText)
    var cardTexts by remember { mutableStateOf<Map<String, CardText>>(emptyMap()) }
    val gameChangerNames by c.gameChangers.names.collectAsStateWithLifecycle()
    // Scryfall's answers, for the cards they were asked about.
    var lookupAnswers by remember { mutableStateOf<Pair<List<String>, Map<String, Set<String>>>>(emptyList<String>() to emptyMap()) }
    var lookupError by remember { mutableStateOf<String?>(null) }
    var lookingUp by remember { mutableStateOf(false) }
    var tradeBinderId by remember { mutableStateOf(c.settings.tradeBinderId) }
    LaunchedEffect(binders) { tradeBinderId = c.tradeBinder.binder()?.id ?: 0L }
    val wishRows by remember { c.db.wishlistDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    var editingWish by remember { mutableStateOf<WishlistRow?>(null) }
    // Wishlist price alerts (since 1.37): the prices found for each card, and what they're compared with.
    val wishPrices by remember { c.db.wishPriceDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val wishPriceById = remember(wishPrices) { wishPrices.associateBy { it.wishId } }
    // The price alerts reached on this phone (since 1.77).
    val alertEvents by c.alertHistory.events.collectAsStateWithLifecycle()
    var alertHistoryOpen by remember { mutableStateOf(false) }
    val alertSource by c.settings.priceSource.collectAsStateWithLifecycle()
    val alertType by c.settings.alertPriceType.collectAsStateWithLifecycle()
    val ctOn by c.settings.cardTraderOn.collectAsStateWithLifecycle()
    val ctLanguage by c.settings.ctLanguage.collectAsStateWithLifecycle()
    val ctCondition by c.settings.ctCondition.collectAsStateWithLifecycle()
    val ctZeroOnly by c.settings.ctZeroOnly.collectAsStateWithLifecycle()
    val ctStatus by c.cardTrader.status.collectAsStateWithLifecycle()
    val alertBasis = com.mtgtrader.data.PriceAlerts.basis(alertSource, alertType)
    val ctFilter = if (ctOn && ctStatus.hasToken) com.mtgtrader.data.CtFilter(ctLanguage, ctCondition, ctZeroOnly) else null
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scope.launch { snackbar.showSnackbar("Notifications are off for MTG Trader, so price alerts can't show") }
    }
    var selected by rememberSaveable { mutableStateOf<BinderSel>(null) }
    // Opened from the stats screen with a filter.
    val jump by c.collectionJump.collectAsStateWithLifecycle()
    LaunchedEffect(jump) {
        val j = jump ?: return@LaunchedEffect
        c.collectionJump.value = null
        filterText = j.filter.encode()
        filter = ""
        selected = j.binderId
    }
    // A price alert's notification opens its card on the wishlist (since 1.37).
    val openWish by c.openWish.collectAsStateWithLifecycle()
    LaunchedEffect(openWish, wishRows) {
        val id = openWish ?: return@LaunchedEffect
        val row = wishRows.firstOrNull { it.item.id == id } ?: return@LaunchedEffect
        c.openWish.value = null
        selected = WISHLIST
        editingWish = row
    }
    // The "Wishlist" home-screen widget (since 1.77).
    val openScreen by c.openScreen.collectAsStateWithLifecycle()
    LaunchedEffect(openScreen) {
        if (openScreen != "wishlist") return@LaunchedEffect
        c.openScreen.value = null
        selected = WISHLIST
    }
    var viewMenu by remember { mutableStateOf(false) }
    val view by c.settings.collectionView.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CollectionRow?>(null) }
    var naming by remember { mutableStateOf<Binder?>(null) }
    var creating by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // Selecting cards (since 1.38): the picked stacks, or wishlist cards on the wishlist, by id.
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    fun stopSelecting() { selecting = false; picked = emptySet() }
    fun togglePick(id: Long) { picked = if (id in picked) picked - id else picked + id }
    androidx.activity.compose.BackHandler(enabled = selecting) { stopSelecting() }
    var foldToBuy by rememberSaveable { mutableStateOf(false) }
    var foldOrdered by rememberSaveable { mutableStateOf(false) }
    var foldReceived by rememberSaveable { mutableStateOf(true) }
    val wishSectionsOn by c.settings.wishSections.collectAsStateWithLifecycle()
    val binderOrder by c.settings.binderOrder.collectAsStateWithLifecycle()
    var arranging by remember { mutableStateOf(false) }
    val toCollection by c.settings.receivedToCollection.collectAsStateWithLifecycle()
    val swipeRight by c.settings.swipeRight.collectAsStateWithLifecycle()
    val swipeLeft by c.settings.swipeLeft.collectAsStateWithLifecycle()
    var moving by remember { mutableStateOf<List<Long>?>(null) }
    var giving by remember { mutableStateOf<List<Long>?>(null) }
    var editingMany by remember { mutableStateOf<List<Long>?>(null) }
    var deletingMany by remember { mutableStateOf<List<com.mtgtrader.data.CollectionItem>?>(null) }
    var receivingOwned by remember { mutableStateOf<List<Pair<com.mtgtrader.data.WishlistItem, Int>>?>(null) }
    var exportIds by remember { mutableStateOf<Set<Long>?>(null) }
    // Export CSV asks for the format first (since 1.78): the app's own, or Archidekt's (all, or only what's new).
    var exportChoosing by remember { mutableStateOf(false) }
    var archidektOnlyNew by remember { mutableStateOf(false) }
    // A received wishlist card on its way into the collection (since 1.39).
    var addingWish by remember { mutableStateOf<com.mtgtrader.data.WishlistItem?>(null) }
    var wishCurrency by remember { mutableStateOf<Triple<com.mtgtrader.data.WishlistItem, WishToCollection, List<AppCurrency>>?>(null) }

    /** Moves a received wishlist card into the collection; a joined price typed in two currencies is kept in [currency]. */
    suspend fun addWish(w: com.mtgtrader.data.WishlistItem, v: WishToCollection, currency: AppCurrency?) {
        val binderId = c.repo.resolve(v.binder)
        val undo = c.repo.wishToCollection(w.id, v.card!!, v.finish, v.condition, v.language, v.quantity, binderId, v.price, v.typed, currency)
        if (snackbar.showUndo("${v.quantity}× ${w.card.displayName} added to ${binderName(binderId, c.db.binderDao().all())}")) undo()
    }
    // The cards on screen, for "Select all shown".
    val shownIds = remember { mutableStateOf(setOf<Long>()) }
    /** Runs a change that can be undone, then offers Undo (nothing when it changed nothing). */
    fun undoable(message: (Int) -> String, change: suspend () -> Pair<Int, com.mtgtrader.data.UndoAction>) {
        scope.launch {
            val (n, undo) = change()
            if (n > 0 && snackbar.showUndo(message(n))) undo()
        }
    }

    // A deleted binder (or one merged away) drops back to "All cards".
    LaunchedEffect(binders, selected) {
        val s = selected
        if (s != null && s != Binder.UNSORTED && s != WISHLIST && binders.isNotEmpty() && binders.none { it.id == s }) selected = null
    }
    val currentBinder = binders.firstOrNull { it.id == selected }
    val wish = selected == WISHLIST
    var sharing by remember { mutableStateOf(false) }
    // Syncs, gets the website's share link and opens the share sheet; a snackbar says what went wrong.
    fun shareFromWebsite(kind: String, target: String, subject: String) {
        if (sharing) return
        sharing = true
        scope.launch {
            shareLink(context, c, kind, target, subject)?.let { snackbar.showSnackbar(it) }
            sharing = false
        }
    }
    LaunchedEffect(selected) { stopSelecting() }
    val addTarget = if (wish) CardTarget.Wishlist else CardTarget.Collection(selected ?: Binder.UNSORTED)
    val wishOwned = remember(wishRows, rows) { c.repo.wishlistOwned(wishRows.map { it.item }, rows.orEmpty().map { it.item }) }

    val csvImport by c.repo.csvImport.collectAsStateWithLifecycle()
    val csvImportResult by c.repo.csvImportResult.collectAsStateWithLifecycle()
    LaunchedEffect(csvImportResult) {
        val msg = csvImportResult ?: return@LaunchedEffect
        c.repo.consumeCsvImportResult()
        snackbar.showSnackbar(msg)
    }
    // An order file (CardTrader's Excel, Cardmarket's CSV) opens the import screen to choose what to add. Since 1.26.
    val orderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) nav.navigate("orderimport?uri=${android.net.Uri.encode(uri.toString())}")
    }
    // One or several order files, to set what was paid for cards already in the collection. Since 1.32.
    val pricePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            PickedOrderFiles.uris = uris
            nav.navigate("purchaseprices")
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val appContext = context.applicationContext
            val started = c.repo.startCsvImport(
                readText = {
                    withContext(Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    } ?: ""
                },
                defaultBinder = selected ?: Binder.UNSORTED,
            )
            if (!started) scope.launch { snackbar.showSnackbar("An import is already running") }
        }
    }
    // The selected stacks as CSV (since 1.38).
    val selectedExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val ids = exportIds
        if (uri != null && ids != null) scope.launch {
            val csv = c.repo.exportCollectionCsv(priceType, null, ids)
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } }
            Toast.makeText(context, "${plural(ids.size, "stack")} exported", Toast.LENGTH_SHORT).show()
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val csv = c.repo.exportCollectionCsv(priceType, selected)
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } }
            Toast.makeText(context, "Collection exported", Toast.LENGTH_SHORT).show()
        }
    }

    val archidektExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val binder = selected
        val onlyNew = archidektOnlyNew && binder == null
        if (uri != null) scope.launch {
            val all = com.mtgtrader.data.ArchidektExport.lines(c.db.collectionDao().all().filter { binder == null || it.binderId == binder })
            val dir = context.filesDir
            val lines = if (onlyNew) com.mtgtrader.data.ArchidektExport.since(all, com.mtgtrader.data.ArchidektExport.lastExport(dir)) else all
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(com.mtgtrader.data.ArchidektExport.csv(lines).toByteArray()) } != null }.getOrDefault(false)
            }
            if (!ok) {
                Toast.makeText(context, "Couldn't write the file", Toast.LENGTH_LONG).show()
                return@launch
            }
            // The next "only what's new" starts from here (whole-collection exports only).
            if (binder == null) withContext(Dispatchers.IO) { com.mtgtrader.data.ArchidektExport.saveExport(dir, com.mtgtrader.data.ArchidektExport.snapshotOf(all)) }
            val copies = lines.sumOf { it.quantity }
            Toast.makeText(
                context,
                if (copies == 0) "Nothing new since the last export (an empty file was saved)" else "${plural(copies, "card")} exported for Archidekt",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    if (exportChoosing) {
        val binder = selected
        val name = if (binder == null) "mtg-collection" else "mtg-" + binderName(binder, binders).replace(Regex("[^A-Za-z0-9]+"), "-").lowercase()
        ExportCsvDialog(
            wholeCollection = binder == null,
            lastExport = remember { com.mtgtrader.data.ArchidektExport.lastExport(context.filesDir)?.at },
            onDismiss = { exportChoosing = false },
            onFull = { exportChoosing = false; exporter.launch("$name.csv") },
            onArchidekt = { onlyNew ->
                exportChoosing = false
                archidektOnlyNew = onlyNew
                archidektExporter.launch("$name-archidekt" + (if (onlyNew) "-new" else "") + ".csv")
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (selecting) {
                val pickedRows = if (wish) wishRows.filter { it.item.id in picked }.map { it.asCollectionRow() } else rows.orEmpty().filter { it.item.id in picked }
                SelectionTopBar(
                    pickedRows.sumOf { it.item.quantity }, pickedRows.sumOf { (it.unitPrice(priceType) ?: 0.0) * it.item.quantity },
                    onClose = { stopSelecting() },
                ) {
                    var more by remember { mutableStateOf(false) }
                    val ids = picked.toList()
                    if (wish) {
                        val pickedWish = wishRows.filter { it.item.id in picked }.map { it.item }
                        val anyWanted = pickedWish.any { it.receivedAt == null }
                        IconButton(onClick = { undoable({ "${plural(it, "card")} marked as ordered" }) { c.repo.setWishlistOrdered(ids, System.currentTimeMillis()).also { stopSelecting() } } }, enabled = anyWanted) {
                            Icon(WishActionIcons.ordered, "Mark as ordered")
                        }
                        IconButton(onClick = { undoable({ "${plural(it, "card")} marked as received" }) { c.repo.receiveWishlist(ids, toCollection).also { stopSelecting() } } }, enabled = anyWanted) {
                            Icon(WishActionIcons.received, "Mark as received")
                        }
                        IconButton(onClick = { undoable({ "${plural(it, "card")} deleted from the wishlist" }) { c.repo.deleteWishlistItems(ids).also { stopSelecting() } } }, enabled = ids.isNotEmpty()) {
                            Icon(WishActionIcons.delete, "Delete")
                        }
                        IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ScreenMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = { Text("Back on the wishlist") }, leadingIcon = { Icon(WishActionIcons.back, null) },
                                enabled = pickedWish.any { it.receivedAt != null },
                                onClick = { more = false; undoable({ "${plural(it, "card")} back on the wishlist" }) { c.repo.unreceiveWishlist(ids).also { stopSelecting() } } },
                            )
                            DropdownMenuItem(
                                text = { Text("Not ordered") }, leadingIcon = { Icon(Icons.Default.Clear, null) },
                                enabled = pickedWish.any { it.orderedAt != null && it.receivedAt == null },
                                onClick = { more = false; undoable({ "${plural(it, "card")} no longer marked as ordered" }) { c.repo.setWishlistOrdered(ids, null).also { stopSelecting() } } },
                            )
                            DropdownMenuItem(
                                text = { Text("Share as a list") }, leadingIcon = { Icon(Icons.Default.Share, null) }, enabled = ids.isNotEmpty(),
                                onClick = {
                                    more = false
                                    shareText(context, "MTG wishlist", pickedWish.joinToString("\n") { "${it.quantity} ${it.card.name}" })
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Select all shown") }, leadingIcon = { Icon(Icons.Default.Check, null) },
                                onClick = { more = false; picked = shownIds.value },
                            )
                        }
                    } else {
                        IconButton(onClick = { moving = ids }, enabled = ids.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Move to binder") }
                        IconButton(onClick = { giving = ids }, enabled = ids.isNotEmpty()) { Icon(Icons.Default.SwapHoriz, "Add to a trade") }
                        IconButton(onClick = { deletingMany = rows.orEmpty().filter { it.item.id in picked }.map { it.item } }, enabled = ids.isNotEmpty()) {
                            Icon(Icons.Default.Delete, "Delete")
                        }
                        IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ScreenMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = { Text("Edit condition, language, price…") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, enabled = ids.isNotEmpty(),
                                onClick = { more = false; editingMany = ids },
                            )
                            DropdownMenuItem(
                                text = { Text("Share as a list") }, leadingIcon = { Icon(Icons.Default.Share, null) }, enabled = ids.isNotEmpty(),
                                onClick = { more = false; shareText(context, "MTG cards", c.repo.stacksText(rows.orEmpty().filter { it.item.id in picked }.map { it.item })) },
                            )
                            DropdownMenuItem(
                                text = { Text("Copy as a list") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, enabled = ids.isNotEmpty(),
                                onClick = {
                                    more = false
                                    val text = c.repo.stacksText(rows.orEmpty().filter { it.item.id in picked }.map { it.item })
                                    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("MTG cards", text))
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Export as CSV") }, leadingIcon = { Icon(Icons.Default.FileDownload, null) }, enabled = ids.isNotEmpty(),
                                onClick = { more = false; exportIds = picked; selectedExporter.launch("mtg-selected.csv") },
                            )
                            DropdownMenuItem(
                                text = { Text("Select all shown") }, leadingIcon = { Icon(Icons.Default.Check, null) },
                                onClick = { more = false; picked = shownIds.value },
                            )
                        }
                    }
                }
            } else TopAppBar(
                title = { Text("Collection") },
                actions = {
                    IconButton(onClick = { viewMenu = true }) { Icon(viewIcon(view), "View") }
                    ScreenMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
                        CollectionView.entries.forEach { v ->
                            DropdownMenuItem(
                                text = { Text(v.label, fontWeight = if (v == view) FontWeight.Bold else null) },
                                leadingIcon = { Icon(viewIcon(v), null) },
                                onClick = { viewMenu = false; c.settings.setCollectionView(v) },
                            )
                        }
                        if (wish) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Ordered cards in their own section") },
                                leadingIcon = { Checkbox(wishSectionsOn, onCheckedChange = null) },
                                onClick = { viewMenu = false; c.settings.setWishSections(!wishSectionsOn) },
                            )
                        }
                    }
                    IconButton(onClick = { filtering = true }) {
                        BadgedBox(badge = { if (cardFilter.count > 0) Badge { Text("${cardFilter.count}") } }) { Icon(Icons.Default.FilterList, "Filter") }
                    }
                    IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    ScreenMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Select cards") },
                            leadingIcon = { Icon(Icons.Default.Checklist, null) },
                            onClick = { menu = false; selecting = true },
                        )
                        if (wish) {
                            val wanted = wishRows.filter { it.item.receivedAt == null }
                            DropdownMenuItem(
                                text = { Text("Mark all ordered cards as received") },
                                leadingIcon = { Icon(Icons.Default.TaskAlt, null) },
                                enabled = wanted.any { it.item.orderedAt != null },
                                onClick = {
                                    menu = false
                                    undoable({ "${plural(it, "card")} marked as received" }) { c.repo.receiveWishlist(c.repo.orderedWishlistIds(), toCollection) }
                                },
                            )
                            val anyOwned = wanted.any { (wishOwned[it.item.id]?.gotSince ?: 0) > 0 }
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Mark the cards I now own as received")
                                        if (!anyOwned) Text("None of your wishlist cards is in your collection yet", style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Inventory, null) },
                                enabled = anyOwned,
                                onClick = { menu = false; scope.launch { receivingOwned = c.repo.ownedSinceAdding() } },
                            )
                            DropdownMenuItem(
                                text = { Text("Clear received cards") },
                                leadingIcon = { Icon(Icons.Default.DeleteSweep, null) },
                                enabled = wishRows.any { it.item.receivedAt != null },
                                onClick = { menu = false; undoable({ "${plural(it, "received card")} cleared" }) { c.repo.clearReceived() } },
                            )
                            DropdownMenuItem(
                                text = { Text("Share the wishlist as text") },
                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                enabled = wanted.any { it.item.orderedAt == null },
                                onClick = {
                                    menu = false
                                    shareText(context, "MTG wishlist", wishShareText(wishRows))
                                },
                            )
                            // Since 1.91: a read-only page on the website (cards still wanted, with prices; no notes,
                            // alerts or orders), switched off in the website's Settings → Shared links.
                            DropdownMenuItem(
                                text = { Text("Share wishlist link") },
                                leadingIcon = { Icon(Icons.Default.Link, null) },
                                onClick = { menu = false; shareFromWebsite("wishlist", "", "MTG Trader: my wishlist") },
                            )
                            // Since 1.77: the alerts this phone has seen reached.
                            DropdownMenuItem(
                                text = { Text("Alert history") },
                                leadingIcon = { Icon(Icons.Default.History, null) },
                                onClick = { menu = false; alertHistoryOpen = true },
                            )
                            HorizontalDivider()
                        }
                        MenuHeading("Binders")
                        DropdownMenuItem(
                            text = { Text("New binder") },
                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                            onClick = { menu = false; creating = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Arrange binders…") },
                            leadingIcon = { Icon(Icons.Default.SwapVert, null) },
                            onClick = { menu = false; arranging = true },
                        )
                        if (currentBinder != null) {
                            DropdownMenuItem(
                                text = { Text("Rename “${currentBinder.name}”") },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                onClick = { menu = false; naming = currentBinder },
                            )
                            DropdownMenuItem(
                                text = { Text("Merge “${currentBinder.name}” into…") },
                                leadingIcon = { Icon(Icons.Default.CallMerge, null) },
                                onClick = { menu = false; merging = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete “${currentBinder.name}”") },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menu = false; deleting = true },
                            )
                        }
                        if (selected == Binder.UNSORTED) {
                            DropdownMenuItem(
                                text = { Text("Move all Unsorted cards to…") },
                                leadingIcon = { Icon(Icons.Default.CallMerge, null) },
                                onClick = { menu = false; merging = true },
                            )
                        }
                        MenuHeading("Cards")
                        DropdownMenuItem(
                            text = { Text("Browse cards") },
                            leadingIcon = { Icon(Icons.Default.ImageSearch, null) },
                            onClick = { menu = false; nav.navigate("browse") },
                        )
                        if (!wish) {
                            DropdownMenuItem(
                                text = { Text("Find cards…") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                onClick = { menu = false; nav.navigate("findcards?deck=0") },
                            )
                            DropdownMenuItem(
                                text = { Text("Sort the collection…") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null) },
                                onClick = { menu = false; nav.navigate("sort") },
                            )
                            DropdownMenuItem(
                                text = { Text("Trade binder") },
                                leadingIcon = { Icon(Icons.Default.SwapHoriz, null) },
                                onClick = { menu = false; nav.navigate("tradebinder") },
                            )
                            DropdownMenuItem(
                                text = { Text("Value over time") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ShowChart, null) },
                                onClick = { menu = false; nav.navigate("value") },
                            )
                            MenuHeading("Orders")
                            DropdownMenuItem(
                                text = { Text("Orders") },
                                leadingIcon = { Icon(Icons.Default.ReceiptLong, null) },
                                onClick = { menu = false; nav.navigate("orders") },
                            )
                            DropdownMenuItem(
                                text = { Text("Import an order…") },
                                leadingIcon = { Icon(Icons.Default.FileUpload, null) },
                                onClick = { menu = false; orderPicker.launch(arrayOf("*/*")) },
                            )
                            DropdownMenuItem(
                                text = { Text("Add a preconstructed deck…") },
                                leadingIcon = { Icon(Icons.Default.Style, null) },
                                onClick = { menu = false; nav.navigate("precon") },
                            )
                            DropdownMenuItem(
                                text = { Text("Purchase prices from orders…") },
                                leadingIcon = { Icon(Icons.Default.Payments, null) },
                                onClick = { menu = false; pricePicker.launch(arrayOf("*/*")) },
                            )
                            MenuHeading("Import and share")
                            DropdownMenuItem(
                                text = { Text("Import CSV…") },
                                leadingIcon = { Icon(Icons.Default.FileUpload, null) },
                                onClick = { menu = false; importer.launch(arrayOf("*/*")) },
                            )
                            DropdownMenuItem(
                                text = { Text("Export CSV…") },
                                leadingIcon = { Icon(Icons.Default.FileDownload, null) },
                                onClick = { menu = false; exportChoosing = true },
                            )
                            // Read-only pages on the website (the link comes from there; switched off in its Settings).
                            if (currentBinder != null || selected == Binder.UNSORTED) DropdownMenuItem(
                                text = { Text("Share this binder") },
                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = {
                                    menu = false
                                    val target = if (selected == Binder.UNSORTED) "~" else currentBinder?.uid
                                    if (target == null) scope.launch { snackbar.showSnackbar("This binder isn't synced yet. Sync (Settings → Sync), then try again.") }
                                    else shareFromWebsite("binder", target, "MTG Trader: ${currentBinder?.name ?: Binder.UNSORTED_NAME}")
                                },
                            )
                            else DropdownMenuItem(
                                text = { Text("Share collection") },
                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = { menu = false; shareFromWebsite("collection", "", "MTG Trader: my collection") },
                            )
                        }
                    }
                    SettingsButton(nav)
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = { nav.openScanner(addTarget) }) {
                    Icon(Icons.Default.CameraAlt, "Scan cards")
                }
                ExtendedFloatingActionButton(
                    onClick = { nav.openSearch(addTarget) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Add card") },
                )
            }
        },
    ) { pad ->
        val all = rows
        if (all == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val counts = remember(all) { all.groupBy { it.item.binderId }.mapValues { (_, r) -> r.sumOf { it.item.quantity } } }
        val barKeys = remember(binders, binderOrder, tradeBinderId) { com.mtgtrader.data.BinderOrder.arrange(binders, binderOrder, tradeBinderId) }
        val wishById = remember(wishRows) { wishRows.associateBy { it.item.id } }
        LaunchedEffect(needsText, all.size, wishRows.size) {
            if (!needsText) return@LaunchedEffect
            runCatching { c.cardDetails.fillText() }
            cardTexts = c.db.cardInfoDao().collectionText().associateBy { it.scryfallId }
        }
        val pricing = listOf(com.mtgtrader.data.Pricing.source, com.mtgtrader.data.Pricing.others, com.mtgtrader.data.Pricing.usdPerEuro)
        val inBinder = remember(all, wishRows, selected) {
            val source = if (wish) wishRows.map { it.asCollectionRow() } else all
            source.filter { r -> wish || selected == null || r.item.binderId == selected }
        }
        // With Scryfall's words: each row's card as the search sees it, and the cards still waiting for Scryfall.
        val searchCards = remember(inBinder, searchQuery, cardTexts, priceType, pricing, gameChangerNames) {
            if (searchQuery == null) null
            else inBinder.map { CollectionSearch.queryCard(it, cardTexts[it.item.card.scryfallId], priceType, gameChangerNames) }
        }
        val lookupNames = remember(searchCards, searchQuery) {
            if (searchQuery == null || searchCards == null || searchQuery.lookups.isEmpty()) emptyList()
            else searchCards.filter { CardQuery.matchState(searchQuery, it) == null }.map { it.name }.distinct().sorted()
        }
        LaunchedEffect(searchQuery?.lookups, lookupNames) {
            lookupError = null
            val q = searchQuery ?: return@LaunchedEffect
            if (q.lookups.isEmpty()) return@LaunchedEffect
            kotlinx.coroutines.delay(600)
            lookingUp = true
            try {
                lookupAnswers = lookupNames to CollectionSearch.lookUp(c.scryfall, q, lookupNames)
            } catch (e: LookupProblem) {
                lookupError = e.message
            } finally {
                lookingUp = false
            }
        }
        val inView = remember(inBinder, filter, searchQuery, searchCards, lookupAnswers, lookupNames) {
            val f = filter.trim()
            when {
                searchQuery != null && searchCards != null -> {
                    val answers = if (lookupAnswers.first == lookupNames) lookupAnswers.second.filterKeys { it in searchQuery.lookups } else emptyMap()
                    inBinder.filterIndexed { n, _ -> CardQuery.matches(searchQuery, searchCards[n], answers) }
                }
                parsedSearch != null -> inBinder // a search that doesn't parse: its message shows under the box
                else -> inBinder.filter { r ->
                    f.isEmpty() || r.item.card.name.contains(f, true) || r.item.card.flavorName?.contains(f, true) == true ||
                        r.item.card.setCode.equals(f, true) || r.item.card.setName.contains(f, true) ||
                        (r.item.foil && r.item.card.finishName(r.item.finish).contains(f, true)) ||
                        (r.item.signed && f.equals("signed", true)) || (r.item.altered && f.equals("altered", true))
                }
            }
        }
        // Sorting and filtering by value follow the price source and its prices (since 1.29).
        val shown = remember(inView, cardFilter, sortSpec, priceType, deckNames, deckUse, pricing) {
            val filtered = if (cardFilter.isEmpty) inView else inView.filter { cardFilter.matches(it, priceType, deckNames, deckUse) }
            filtered.sortedWith(sortSpec.comparator(priceType, deckUse))
        }
        val ownedSets = remember(all) {
            all.groupBy { it.item.card.setCode.lowercase() }.map { (code, r) -> OwnedSet(code, r.first().item.card.setName, r.sumOf { it.item.quantity }) }
                .sortedBy { it.name.lowercase() }
        }
        val languages = remember(all) { all.map { it.item.language }.distinct().sorted() }
        if (filtering) {
            FilterDialog(
                cardFilter, ownedSets, languages,
                deckNames = activeDeckNames,
                count = { f -> inView.filter { f.matches(it, priceType, deckNames, deckUse) }.sumOf { it.item.quantity } },
                onDismiss = { filtering = false },
            ) { filtering = false; filterText = if (it.isEmpty) "" else it.encode() }
        }
        androidx.compose.runtime.SideEffect { shownIds.value = shown.map { it.item.id }.toSet() }
        val totalCards = shown.sumOf { it.item.quantity }
        val totalValue = shown.sumOf { (it.unitPrice(priceType) ?: 0.0) * it.item.quantity }

        Column(Modifier.padding(pad)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "all") {
                    FilterChip(selected = selected == null, onClick = { selected = null }, label = { Text("All · ${counts.values.sum()}") })
                }
                // In the order arranged (since 1.39): Unsorted, the wishlist and the binders.
                items(barKeys, key = { it }) { k ->
                    val b = com.mtgtrader.data.BinderOrder.binderOf(k, binders)
                    when {
                        k == com.mtgtrader.data.BinderOrder.UNSORTED -> FilterChip(
                            selected = selected == Binder.UNSORTED,
                            onClick = { selected = Binder.UNSORTED },
                            label = { Text("${Binder.UNSORTED_NAME} · ${counts[Binder.UNSORTED] ?: 0}") },
                        )
                        k == com.mtgtrader.data.BinderOrder.WISHLIST -> FilterChip(
                            selected = wish,
                            onClick = { selected = WISHLIST },
                            label = { Text("Wishlist · ${wishRows.filter { it.item.receivedAt == null }.sumOf { it.item.quantity }}") },
                            leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) },
                        )
                        b != null -> FilterChip(
                            selected = selected == b.id,
                            onClick = { selected = b.id },
                            label = { Text("${b.name} · ${counts[b.id] ?: 0}") },
                            leadingIcon = if (b.id == tradeBinderId) ({ Icon(Icons.Default.SwapHoriz, null, Modifier.size(18.dp)) }) else null,
                        )
                    }
                }
                item(key = "new") {
                    AssistChip(
                        onClick = { creating = true },
                        label = { Text("New binder") },
                        leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                    )
                }
            }
            csvImport?.let { p -> CsvImportCard(p) }
            details?.let { (d, t) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                    Text(
                        "Getting card details for sorting and filters: ${"%,d".format(d)} of ${"%,d".format(t)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(progress = { if (t == 0) 0f else d.toFloat() / t }, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
                }
            }
            if (wish) {
                Text(
                    wishTotalLine(shown.filter { wishById[it.item.id]?.item?.receivedAt == null }, { id -> wishById[id]?.item?.orderedAt != null }, priceType),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().clickable { nav.navigate("value") }.padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // One line whatever the numbers: the longest wording that fits.
                    val cards = "%,d".format(totalCards)
                    val unique = "%,d".format(shown.size)
                    FittingText(
                        listOf(
                            "$cards ${if (totalCards == 1) "card" else "cards"} · $unique unique · ${Fmt.money(totalValue)} (${priceType.short})",
                            "$cards cards · $unique unique · ${Fmt.money(totalValue)}",
                            "$cards cards · $unique unique · ${Fmt.wholeMoney(totalValue)}",
                            "$cards cards · ${Fmt.wholeMoney(totalValue)}",
                            "$cards cards · ${Fmt.shortMoney(totalValue)}",
                            "$cards · ${Fmt.shortMoney(totalValue)}",
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected != null && selected == tradeBinderId) {
                        Spacer(Modifier.width(6.dp))
                        SmallAction("Update", Icons.Default.SwapHoriz) { nav.navigate("tradebinder") }
                    }
                    IconButton(onClick = { nav.navigate("value") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ShowChart, "Value over time", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { nav.navigate("stats") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.PieChart, "Collection stats", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            SearchField(
                filter, { filter = it }, "Search name, set or t:creature o:draw",
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                isError = parsedSearch is CardQuery.Error || lookupError != null,
            )
            val searchNote = (parsedSearch as? CardQuery.Error)?.error ?: lookupError
                ?: if (lookingUp) "Looking up ${searchQuery?.lookups.orEmpty().joinToString(", ")} on Scryfall…" else null
            if (searchNote != null) {
                Text(
                    searchNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (parsedSearch is CardQuery.Error || lookupError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 24.dp, end = 16.dp, bottom = 2.dp),
                )
            }
            ActiveFilterChips(cardFilter, ownedSets, activeDeckNames, onChange = { filterText = if (it.isEmpty) "" else it.encode() }, onEdit = { filtering = true })
            when {
                wish && wishRows.isEmpty() -> EmptyState(
                    "Your wishlist is empty",
                    "Add cards you want with “Add card” or the scanner, or from a deck's “Cards I'm missing”. " +
                        "Cards on your wishlist get a ★ when someone offers them in a trade.",
                )
                all.isEmpty() && !wish -> EmptyState(
                    "Your collection is empty",
                    "Add cards with search or the scanner, import a ManaBox CSV from the ⋮ menu, or complete a trade to fill it automatically.",
                )
                shown.isEmpty() && !cardFilter.isEmpty -> EmptyState(
                    "No cards match the filter",
                    "Remove a filter chip above, or tap one to change the filter.",
                )
                shown.isEmpty() && filter.isBlank() -> EmptyState(
                    if (selected == Binder.UNSORTED) "No unsorted cards" else "This binder is empty",
                    "Add cards here with search or the scanner, send scanned cards here from the Scan tab, or move cards in from another binder.",
                )
                else -> {
                    fun binderOf(row: CollectionRow) = when {
                        wish -> wishById[row.item.id]?.let { wishLabel(it.item, wishOwned[row.item.id]) }
                        selected == null && row.item.binderId != Binder.UNSORTED -> binderName(row.item.binderId, binders)
                        else -> null
                    }
                    fun noteOf(row: CollectionRow) =
                        if (wish) wishById[row.item.id]?.let { wishPriceLine(it.item, wishPriceById[it.item.id], alertBasis, ctFilter) } else null
                    fun open(row: CollectionRow) {
                        if (wish) editingWish = wishById[row.item.id] else editing = row
                    }
                    // The decks that use the card (since 1.107): when the sort is by deck, or a deck's filter is on.
                    val showDecks = sortSpec.levels.any { it.field == com.mtgtrader.data.SortField.DECK } || !cardFilter.deck.isNullOrBlank()
                    fun decksOf(row: CollectionRow) =
                        if (showDecks) com.mtgtrader.data.DeckUses.decksOf(com.mtgtrader.data.frontName(row.item.card.name), deckUse)
                            .takeIf { it.isNotEmpty() }?.joinToString(", ") else null
                    // The wishlist's "Ordered" box on each card (since 1.36); null outside the wishlist, so no box shows.
                    fun orderedOf(row: CollectionRow): Boolean? = if (wish) wishById[row.item.id]?.item?.orderedAt != null else null
                    fun setOrdered(row: CollectionRow, on: Boolean) {
                        val w = wishById[row.item.id]?.item ?: return
                        scope.launch {
                            c.repo.setWishlistOrdered(w.id, if (on) System.currentTimeMillis() else null)
                            val name = w.card.displayName
                            if (snackbar.showUndo(if (on) "$name marked as ordered" else "$name no longer marked as ordered")) {
                                c.repo.setWishlistOrdered(w.id, w.orderedAt)
                            }
                        }
                    }
                    // What a swipe does to a collection card (chosen in Settings, since 1.38).
                    fun swipe(row: CollectionRow, action: com.mtgtrader.data.SwipeAction) {
                        val item = row.item
                        val name = item.card.displayName
                        when (action) {
                            com.mtgtrader.data.SwipeAction.MOVE_TO_BINDER -> moving = listOf(item.id)
                            com.mtgtrader.data.SwipeAction.ADD_TO_TRADE -> giving = listOf(item.id)
                            com.mtgtrader.data.SwipeAction.TRADE_BINDER -> {
                                if (tradeBinderId <= 0) scope.launch { snackbar.showSnackbar("Make a trade binder first: ⋮ → Make a trade binder…") }
                                else {
                                    val out = item.binderId == tradeBinderId
                                    undoable({ if (out) "$name taken out of the trade binder" else "$name put in the trade binder" }) {
                                        c.repo.moveStacks(listOf(item.id), if (out) Binder.UNSORTED else tradeBinderId)
                                    }
                                }
                            }
                            com.mtgtrader.data.SwipeAction.ONE_MORE ->
                                undoable({ "$name: ${item.quantity} → ${item.quantity + 1}" }) { c.repo.changeQuantity(item.id, 1).let { (it.first?.let { 1 } ?: 0) to it.second } }
                            com.mtgtrader.data.SwipeAction.ONE_LESS ->
                                undoable({ if (item.quantity > 1) "$name: ${item.quantity} → ${item.quantity - 1}" else "$name removed" }) {
                                    c.repo.changeQuantity(item.id, -1).let { (it.first?.let { 1 } ?: 0) to it.second }
                                }
                            com.mtgtrader.data.SwipeAction.ADD_TO_WISHLIST -> scope.launch {
                                val r = c.repo.addToWishlist(item.card, item.finish)
                                if (snackbar.showUndo("$name added to the wishlist")) c.repo.undoAdd(r)
                            }
                            com.mtgtrader.data.SwipeAction.NOTHING -> {}
                        }
                    }
                    @Composable
                    fun swipesFor(row: CollectionRow): Pair<SwipeSpec?, SwipeSpec?> {
                        val w = wishById[row.item.id]?.item
                        if (wish && w != null) {
                            val name = w.card.displayName
                            val (r, l) = wishSwipes(
                                w,
                                onRight = {
                                    when {
                                        // Its copies are in the collection already (an order, or added when received): just off the wishlist.
                                        w.receivedAt != null && w.receivedFrom != null ->
                                            undoable({ "$name is in the collection already (${w.receivedFrom}): taken off the wishlist" }) { c.repo.deleteWishlistItems(listOf(w.id)) }
                                        w.receivedAt != null -> addingWish = w
                                        w.orderedAt != null ->
                                            undoable({ "$name marked as received" + if (toCollection && !w.card.isPending) " and added to the collection" else "" }) { c.repo.receiveWishlist(listOf(w.id), toCollection) }
                                        else -> undoable({ "$name marked as ordered" }) { c.repo.setWishlistOrdered(listOf(w.id), System.currentTimeMillis()) }
                                    }
                                },
                                onLeft = { undoable({ "$name deleted from the wishlist" }) { c.repo.deleteWishlistItems(listOf(w.id)) } },
                            )
                            return r to l
                        }
                        fun spec(a: com.mtgtrader.data.SwipeAction, look: Pair<androidx.compose.ui.graphics.vector.ImageVector, Color>) =
                            if (a == com.mtgtrader.data.SwipeAction.NOTHING) null else SwipeSpec(a.label.removeSuffix("…"), look.first, look.second) { swipe(row, a) }
                        return spec(swipeRight, swipeLook(swipeRight)) to spec(swipeLeft, swipeLook(swipeLeft))
                    }
                    fun pick(row: CollectionRow) = togglePick(row.item.id)
                    fun startPicking(row: CollectionRow) {
                        if (!selecting) { selecting = true; picked = setOf(row.item.id) } else togglePick(row.item.id)
                    }
                    @Composable
                    fun CardRow(row: CollectionRow) {
                        val received = wish && wishById[row.item.id]?.item?.receivedAt != null
                        val ordered = if (selecting || received) null else orderedOf(row)
                        val isPicked = selecting && row.item.id in picked
                        val click = { if (selecting) pick(row) else open(row) }
                        val (right, left) = swipesFor(row)
                        when (view) {
                            CollectionView.LIST -> SwipeRow(right, left, enabled = !selecting) {
                                CollectionRowView(row, priceType, binderOf(row), ordered, { setOrdered(row, it) }, noteOf(row), isPicked, { startPicking(row) }, decks = decksOf(row), click)
                            }
                            CollectionView.COMPACT -> SwipeRow(right, left, enabled = !selecting) {
                                Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                                    CompactRow(row, priceType, binderOf(row), ordered, { setOrdered(row, it) }, noteOf(row), isPicked, { startPicking(row) }, decks = decksOf(row), click)
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                            }
                            // Picture tiles are too small to swipe: a long press selects.
                            CollectionView.GRID -> CardTile(row, priceType, binderOf(row), ordered, { setOrdered(row, it) }, noteOf(row), isPicked, { startPicking(row) }, decks = decksOf(row), click)
                        }
                    }
                    // The wishlist in sections (since 1.38); the collection is one section without a header.
                    val sections = if (wish) wishSections(shown, { wishById[it]?.item }, wishSectionsOn) else listOf(WishSection("all", null, shown))
                    fun folded(key: String) = when (key) {
                        "tobuy" -> foldToBuy
                        "ordered" -> foldOrdered
                        "received" -> foldReceived
                        else -> false
                    }
                    fun toggle(key: String) = when (key) {
                        "tobuy" -> foldToBuy = !foldToBuy
                        "ordered" -> foldOrdered = !foldOrdered
                        "received" -> foldReceived = !foldReceived
                        else -> {}
                    }
                    when (view) {
                        CollectionView.LIST, CollectionView.COMPACT -> LazyColumn(
                            contentPadding = if (view == CollectionView.LIST) PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 150.dp)
                            else PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 150.dp),
                            verticalArrangement = Arrangement.spacedBy(if (view == CollectionView.LIST) 6.dp else 0.dp),
                        ) {
                            for (sec in sections) {
                                sec.title?.let { t ->
                                    item(key = "section-${sec.key}") { SectionHeader(t, sec.rows.sumOf { it.item.quantity }, folded(sec.key)) { toggle(sec.key) } }
                                }
                                if (!folded(sec.key)) items(sec.rows, key = { it.item.id }) { row -> CardRow(row) }
                            }
                        }
                        CollectionView.GRID -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(112.dp),
                            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 150.dp),
                        ) {
                            for (sec in sections) {
                                sec.title?.let { t ->
                                    item(key = "section-${sec.key}", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                        SectionHeader(t, sec.rows.sumOf { it.item.quantity }, folded(sec.key)) { toggle(sec.key) }
                                    }
                                }
                                if (!folded(sec.key)) gridItems(sec.rows, key = { it.item.id }) { row -> CardRow(row) }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { row -> CollectionCardDialog(row, nav, snackbar, scope) { editing = null } }
    if (sorting) SortDialog(sortSpec, onDismiss = { sorting = false }) { sorting = false; c.settings.setCollectionSort(it) }

    editingWish?.let { row ->
        WishlistDialog(
            row, wishOwned[row.item.id], priceType,
            WishAlertInfo(wishPriceById[row.item.id], alertBasis, ctFilter, ctNeedsToken = ctOn && !ctStatus.hasToken, history = alertEvents.filter { it.wishId == row.item.id }),
            onDismiss = { editingWish = null },
            // The rules chat about the wishlist card on show (since 1.125), only when the website's AI can answer.
            onAskRules = if (rulesAiOffered()) ({ editingWish = null; nav.openRulesChat(row.item.card.name, row.item.card.scryfallId) }) else null,
            onSave = { updated ->
                editingWish = null
                // A new level asks for notifications (Android 13 and later), and looks the card's prices up.
                if (updated.alertBelow != null && row.item.alertBelow == null && android.os.Build.VERSION.SDK_INT >= 33 && !c.wishWatch.notifier.allowed()) {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                scope.launch {
                    // Ticked "Received" in the window: marked like a swipe (also into the collection if chosen; since 1.38).
                    val receiving = updated.receivedAt != null && row.item.receivedAt == null
                    c.repo.updateWishlistItem(updated.copy(notes = updated.notes?.trim()?.ifEmpty { null }, receivedAt = if (receiving) null else updated.receivedAt))
                    if (receiving) {
                        val (_, undo) = c.repo.receiveWishlist(listOf(updated.id), toCollection)
                        if (snackbar.showUndo("${updated.card.displayName} marked as received")) undo()
                    } else if (updated != row.item) c.appScope.launch { runCatching { c.wishWatch.check(notify = false, only = setOf(updated.id)) } }
                }
            },
            onDelete = {
                editingWish = null
                scope.launch {
                    c.repo.deleteWishlistItem(row.item.id)
                    if (snackbar.showUndo("${row.item.card.displayName} taken off the wishlist")) c.repo.restoreWishlistItem(row.item)
                }
            },
        )
    }

    // The wishlist's "Alert history" (since 1.77): tapping a line opens its card, like an alert's notification.
    if (alertHistoryOpen) {
        AlertHistoryDialog(
            alertEvents,
            wishRows.map { it.item.id }.toSet(),
            onDismiss = { alertHistoryOpen = false },
            onOpen = { id ->
                alertHistoryOpen = false
                c.openWish.value = id
            },
        )
    }

    // Swiping and selecting (since 1.38).
    moving?.let { ids ->
        val one = if (ids.size == 1) rows.orEmpty().firstOrNull { it.item.id == ids[0] }?.item else null
        val cards = one?.quantity ?: rows.orEmpty().filter { it.item.id in ids }.sumOf { it.item.quantity }
        MoveToBinderDialog(
            if (one != null) "Move ${one.card.displayName}" else "Move ${plural(cards, "card")}", one?.quantity ?: 1,
            onDismiss = { moving = null },
        ) { choice, copies ->
            moving = null
            stopSelecting()
            scope.launch {
                val binderId = c.repo.resolve(choice)
                val (n, undo) = if (one != null && copies < one.quantity) c.repo.moveCopies(one.id, binderId, copies) else c.repo.moveStacks(ids, binderId)
                if (n > 0 && snackbar.showUndo("Moved ${plural(n, "card")} to ${binderName(binderId, c.db.binderDao().all())}")) undo()
            }
        }
    }
    giving?.let { ids ->
        val one = if (ids.size == 1) rows.orEmpty().firstOrNull { it.item.id == ids[0] }?.item else null
        GiveInTradeDialog(
            if (one != null) "Give ${one.card.displayName} in a trade" else "Give ${plural(rows.orEmpty().filter { it.item.id in ids }.sumOf { it.item.quantity }, "card")} in a trade",
            one?.quantity ?: 1,
            onDismiss = { giving = null },
        ) { tradeId, copies ->
            giving = null
            stopSelecting()
            scope.launch {
                val (_, n, undo) = c.repo.stacksToTrade(ids, tradeId, if (one != null) copies else null)
                if (snackbar.showUndo("Added ${plural(n, "card")} to the trade")) undo()
            }
        }
    }
    editingMany?.let { ids ->
        EditStacksDialog(ids.size, onDismiss = { editingMany = null }) { condition, language, price, typed ->
            editingMany = null
            stopSelecting()
            undoable({ "${plural(it, "stack")} changed" }) { c.repo.editStacks(ids, condition, language, price, typed) }
        }
    }
    deletingMany?.let { items ->
        DeleteStacksDialog(items, onDismiss = { deletingMany = null }) {
            deletingMany = null
            stopSelecting()
            undoable({ "${plural(it, "card")} deleted" }) { c.repo.deleteStacks(items.map { it.id }) }
        }
    }
    if (arranging) {
        val keys = com.mtgtrader.data.BinderOrder.arrange(binders, binderOrder, tradeBinderId)
        ArrangeBindersDialog(keys, { k -> barLabel(k, binders, tradeBinderId) }, onDismiss = { arranging = false }) {
            arranging = false
            c.settings.setBinderOrder(it)
        }
    }
    addingWish?.let { w ->
        val name = w.card.displayName
        AddWishToCollectionDialog(
            w, wishOwned[w.id]?.gotSince ?: 0, rows.orEmpty().map { it.item },
            onDismiss = { addingWish = null },
            onTakeOff = {
                addingWish = null
                undoable({ "$name taken off the wishlist" }) { c.repo.deleteWishlistItems(listOf(w.id)) }
            },
        ) { v ->
            addingWish = null
            scope.launch {
                // Paid in another currency than the stack it joins: which one to keep (since 1.60).
                val mixed = c.repo.joinCurrencies(listOf(Bought(v.card!!, v.finish, v.condition, v.language, Marks.NONE, v.price, v.typed)), v.binder)
                if (mixed.isEmpty()) addWish(w, v, null) else wishCurrency = Triple(w, v, mixed)
            }
        }
    }
    wishCurrency?.let { (w, v, currencies) ->
        JoinCurrencyDialog(currencies, onDismiss = { wishCurrency = null }) { cur ->
            wishCurrency = null
            scope.launch { addWish(w, v, cur) }
        }
    }
    receivingOwned?.let { got ->
        ReceiveOwnedDialog(got, onDismiss = { receivingOwned = null }) {
            receivingOwned = null
            undoable({ "${plural(it, "card")} marked as received" }) { c.repo.receiveOwned() }
        }
    }

    if (creating) {
        BinderNameDialog(null, onDismiss = { creating = false }) { name ->
            creating = false
            scope.launch { selected = c.repo.createBinder(name) }
        }
    }
    naming?.let { b ->
        BinderNameDialog(b, onDismiss = { naming = null }) { name ->
            naming = null
            scope.launch { c.repo.renameBinder(b.id, name) }
        }
    }
    if (merging) {
        val from = selected ?: Binder.UNSORTED
        val fromName = binderName(from, binders)
        MergeBinderDialog(from, rows?.filter { it.item.binderId == from }?.sumOf { it.item.quantity } ?: 0, onDismiss = { merging = false }) { into, deleteSource ->
            merging = false
            scope.launch {
                c.repo.mergeBinder(from, into, deleteSource)
                selected = into
                snackbar.showSnackbar("Moved the cards of $fromName into ${binderName(into, binders)}")
            }
        }
    }
    if (deleting && currentBinder != null) {
        val b = currentBinder
        DeleteBinderDialog(b, rows?.filter { it.item.binderId == b.id }?.sumOf { it.item.quantity } ?: 0, onDismiss = { deleting = false }) { deleteCards ->
            deleting = false
            scope.launch {
                c.repo.deleteBinder(b.id, deleteCards)
                selected = null
                snackbar.showSnackbar("Binder “${b.name}” deleted")
            }
        }
    }
}

/** Progress of a running CSV import; lookups are paced to Scryfall's rate limit, so big files take a minute or two. */
@Composable
private fun CsvImportCard(p: CsvImportProgress) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                if (p.total == 0) "Importing CSV…"
                else "Importing CSV: looking up cards on Scryfall, ${"%,d".format(p.done)} of ${"%,d".format(p.total)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (p.total == 0) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            else LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Text(
                "You can keep using the app meanwhile.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun viewIcon(v: CollectionView): ImageVector = when (v) {
    CollectionView.LIST -> Icons.AutoMirrored.Filled.ViewList
    CollectionView.COMPACT -> Icons.Default.ViewHeadline
    CollectionView.GRID -> Icons.Default.GridView
}

/** One text line per stack: quantity, name, set and finish, price of one card (and the stack total); on the wishlist, its "Ordered" box. */
@Composable
internal fun CompactRow(
    row: CollectionRow,
    priceType: PriceType,
    binder: String?,
    ordered: Boolean? = null,
    onOrdered: (Boolean) -> Unit = {},
    /** A second line under the card: on the wishlist, its prices for alerts (since 1.37). */
    note: String? = null,
    /** Picked while selecting cards; a long press starts selecting (since 1.38). */
    picked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** The decks that use the card, ", "-joined: shown when sorting by deck or filtering by one (since 1.107). */
    decks: String? = null,
    onClick: () -> Unit,
) {
    val item = row.item
    val unit = row.unitPrice(priceType)
    Row(
        Modifier.fillMaxWidth().pickedBackground(picked).combinedClickable(onLongClick = onLongClick, onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).alpha(orderedAlpha(ordered)), verticalAlignment = Alignment.CenterVertically) {
            if (picked) PickedMark(Modifier.padding(end = 6.dp))
            Text(
                "${item.quantity}×",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(item.card.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(
                    item.card.setLabel,
                    if (item.foil) item.card.finishName(item.finish) else null,
                    "signed".takeIf { item.signed },
                    "altered".takeIf { item.altered },
                    item.condition.takeIf { it != "NM" && it.isNotEmpty() },
                    item.language.takeIf { it != "EN" },
                    binder,
                ).joinToString(" · ")
                Text(details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                decks?.let { DeckLine(it) }
                note?.let { NoteLine(it) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(approx(row) + Fmt.money(unit), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                ConditionNote(row)
                if (item.quantity > 1) {
                    Text("${Fmt.money(unit?.let { it * item.quantity })} total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ordered?.let { OrderedBox(it, onOrdered, caption = false) }
    }
}

/** A big card picture with its quantity and finish, price of one card, trend and name underneath; on the wishlist, its "Ordered" box. */
@Composable
internal fun CardTile(
    row: CollectionRow,
    priceType: PriceType,
    binder: String?,
    ordered: Boolean? = null,
    onOrdered: (Boolean) -> Unit = {},
    /** A second line under the card: on the wishlist, its prices for alerts (since 1.37). */
    note: String? = null,
    /** Picked while selecting cards; a long press starts selecting (since 1.38). */
    picked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** The decks that use the card, ", "-joined: shown when sorting by deck or filtering by one (since 1.107). */
    decks: String? = null,
    onClick: () -> Unit,
) {
    val item = row.item
    val unit = row.unitPrice(priceType)
    val fade = orderedAlpha(ordered)
    Column(
        Modifier.clip(RoundedCornerShape(8.dp)).pickedBackground(picked).combinedClickable(onLongClick = onLongClick, onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(63f / 88f)) {
            Box(
                Modifier.matchParentSize().alpha(fade).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Text("🃏", fontSize = 32.sp)
                item.card.imageUrl?.let { RetryingImage(it, Modifier.fillMaxSize(), contentDescription = item.card.displayName, contentScale = ContentScale.Crop) }
                if (item.quantity > 1) {
                    Text(
                        "×${item.quantity}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (item.foil || item.marks.any) {
                    Column(Modifier.align(Alignment.BottomStart).padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FinishTag(item.card, item.finish)
                        MarksTags(item.signed, item.altered)
                    }
                }
            }
            if (picked) PickedMark(Modifier.align(Alignment.TopStart).padding(4.dp))
            // Not faded, on a soft round backing, so the box shows clearly on any card art.
            ordered?.let {
                Box(Modifier.align(Alignment.BottomEnd).padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))) {
                    OrderedBox(it, onOrdered, caption = false)
                }
            }
        }
        Column(Modifier.alpha(fade), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(approx(row) + Fmt.money(unit), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
            ConditionNote(row)
            TrendBadge(row.trend)
            if (item.quantity > 1) {
                Text("×${item.quantity} · ${Fmt.money(unit?.let { it * item.quantity })}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(item.card.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(item.card.setLabel, binder).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            decks?.let { DeckLine(it) }
            note?.let { NoteLine(it) }
        }
    }
}

/** The decks that use a card, ", "-joined, under its name (since 1.107). */
@Composable
private fun DeckLine(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun CollectionRowView(
    row: CollectionRow,
    priceType: PriceType,
    binder: String?,
    ordered: Boolean? = null,
    onOrdered: (Boolean) -> Unit = {},
    /** A second line under the card: on the wishlist, its prices for alerts (since 1.37). */
    note: String? = null,
    /** Picked while selecting cards; a long press starts selecting (since 1.38). */
    picked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** The decks that use the card, ", "-joined: shown when sorting by deck or filtering by one (since 1.107). */
    decks: String? = null,
    onClick: () -> Unit,
) {
    val item = row.item
    val unit = row.unitPrice(priceType)
    Card(
        Modifier.clip(CardDefaults.shape).combinedClickable(onLongClick = onLongClick, onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = if (picked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).alpha(orderedAlpha(ordered)), verticalAlignment = Alignment.CenterVertically) {
                if (picked) PickedMark(Modifier.padding(end = 8.dp))
                CardThumb(item.card.imageUrl, width = 40)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${item.quantity}× ${item.card.displayName}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SetLine(item.card)
                        FinishTag(item.card, item.finish)
                        MarksTags(item.signed, item.altered)
                        if (item.condition.isNotEmpty()) Tag(item.condition)
                        if (item.language != "EN") Tag(item.language)
                    }
                    binder?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    decks?.let { DeckLine(it) }
                    note?.let { NoteLine(it, maxLines = 2) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(approx(row) + Fmt.money(unit), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    ConditionNote(row)
                    TrendBadge(row.trend)
                    if (item.quantity > 1) Text("${Fmt.money(unit?.let { it * item.quantity })} total", style = MaterialTheme.typography.bodySmall)
                }
            }
            ordered?.let {
                Spacer(Modifier.width(4.dp))
                OrderedBox(it, onOrdered, caption = true)
            }
        }
    }
}

/** A wishlist card's price line (see [wishPriceLine]). Since 1.37. */
@Composable
private fun NoteLine(text: String, maxLines: Int = 1) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/**
 * The wishlist's "Ordered, on its way" box on a card in the list, tapped without opening the card.
 * [caption] puts a small "Ordered" under it where there's room. Since 1.36.
 */
@Composable
internal fun OrderedBox(ordered: Boolean, onChange: (Boolean) -> Unit, caption: Boolean) {
    val label = if (ordered) "Ordered, on its way" else "Not ordered yet"
    if (!caption) {
        Checkbox(ordered, onChange, Modifier.semantics { contentDescription = label })
        return
    }
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).toggleable(ordered, role = Role.Checkbox, onValueChange = onChange)
            .semantics { contentDescription = label }.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The whole column is the tap target; the box only shows the state.
        Checkbox(ordered, onCheckedChange = null, Modifier.padding(top = 10.dp, bottom = 6.dp))
        Text(
            "Ordered",
            style = MaterialTheme.typography.labelSmall,
            color = if (ordered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * An ordered wishlist card is faded (all but its box), gently: it's taken care of, no longer something
 * still to buy. Since 1.36.
 */
@Composable
internal fun orderedAlpha(ordered: Boolean?): Float =
    animateFloatAsState(if (ordered == true) 0.45f else 1f, label = "ordered").value

/** "EX 85%" under a price that was lowered for the copy's condition, so an adjusted price can always be told apart. Since 1.33. */
@Composable
internal fun ConditionNote(row: CollectionRow) {
    row.conditionNote?.let { Tag(it) }
}

/** "≈" when the chosen price source has no price for the card, so Cardmarket's stands in. Since 1.29. */
internal fun approx(row: CollectionRow) = if (row.isApprox) "≈" else ""

/** What a place in the binder bar is called, for "Arrange binders…". */
private fun barLabel(key: String, binders: List<Binder>, tradeBinderId: Long): String = when (key) {
    com.mtgtrader.data.BinderOrder.UNSORTED -> Binder.UNSORTED_NAME
    com.mtgtrader.data.BinderOrder.WISHLIST -> "★ Wishlist"
    else -> com.mtgtrader.data.BinderOrder.binderOf(key, binders)?.let { if (it.id == tradeBinderId) "⇄ ${it.name}" else it.name } ?: key
}

/**
 * Export CSV's choices (since 1.78): the app's own file (everything it knows, ManaBox's column names), or a file for
 * Archidekt's importer ("ManaBox – Single folder") with the whole collection or only what was added since this
 * phone's last export for Archidekt.
 */
@Composable
private fun ExportCsvDialog(wholeCollection: Boolean, lastExport: Long?, onDismiss: () -> Unit, onFull: () -> Unit, onArchidekt: (onlyNew: Boolean) -> Unit) {
    var archidekt by remember { mutableStateOf(false) }
    var onlyNew by remember { mutableStateOf(lastExport != null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export CSV") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Format", style = MaterialTheme.typography.titleSmall)
                RadioRow("MTG Trader (full)", !archidekt) { archidekt = false }
                RadioRow("Archidekt (ManaBox – Single folder)", archidekt) { archidekt = true }
                Text(
                    if (archidekt) "On archidekt.com: Collection → Import → choose the \"ManaBox – Single folder\" preset. Binders are merged; prices and notes stay in the app."
                    else "Every detail the app keeps, binders, prices and notes included. ManaBox reads it too.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (archidekt && wholeCollection) {
                    Spacer(Modifier.height(8.dp))
                    Text("Which cards", style = MaterialTheme.typography.titleSmall)
                    RadioRow("Everything", !onlyNew) { onlyNew = false }
                    RadioRow("Only cards added since the last export", onlyNew) { onlyNew = true }
                    Text(
                        (lastExport?.let { "Last export for Archidekt from this phone: ${Fmt.dateTime(it)}. " } ?: "No export for Archidekt from this phone yet, so that's everything. ") +
                            "New cards and extra copies are included; cards removed since aren't, so remove those on Archidekt by hand.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (archidekt) onArchidekt(onlyNew && wholeCollection) else onFull() }) { Text("Export") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
