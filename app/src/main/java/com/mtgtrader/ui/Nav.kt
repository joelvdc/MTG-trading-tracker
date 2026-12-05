package com.mtgtrader.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material3.IconButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mtgtrader.container
import com.mtgtrader.data.CardTarget
import com.mtgtrader.data.DeckLinks
import com.mtgtrader.data.PriceUpdateState
import kotlinx.coroutines.launch

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("trades", "Trades", Icons.Default.SwapHoriz),
    Tab("collection", "Collection", Icons.Default.CollectionsBookmark),
    Tab("scans", "Scan", Icons.Default.CameraAlt),
    Tab("decks", "Decks", Icons.Default.Style),
    Tab("games", "Games", Icons.Default.Casino),
)

/** Settings (since 1.47 behind a gear at the top of every tab, to make room for the Games tab). */
@Composable
fun SettingsButton(nav: NavController) {
    IconButton(onClick = { nav.navigate("settings") { launchSingleTop = true } }) { Icon(Icons.Default.Settings, "Settings") }
}

private fun NavController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

fun NavController.openSearch(target: CardTarget, query: String? = null) {
    val q = query?.let { "&query=${Uri.encode(it)}" } ?: ""
    navigate("search?target=${Uri.encode(target.encode())}$q")
}

fun NavController.openScanner(target: CardTarget) = navigate("scan?target=${Uri.encode(target.encode())}")

/**
 * Leaves the screen for a Back or Done button, once: a second quick tap while the screen is already
 * closing would otherwise also close the one underneath (and could leave the tabs in a muddle).
 * Returns whether it left.
 */
fun NavController.safePopBackStack(): Boolean =
    currentBackStackEntry?.lifecycle?.currentState == androidx.lifecycle.Lifecycle.State.RESUMED && popBackStack()

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val c = LocalContext.current.container
    LaunchedEffect(Unit) {
        c.updater.schedule()
        c.appScope.launch { c.updater.autoUpdate() }
        c.sync.onAppStart()
        c.appScope.launch { c.switches.refreshIfDue(c.http) }
        c.appScope.launch { c.gameChangers.load() }
        c.appScope.launch { c.backups.dailyIfDue() }
        c.appScope.launch { c.setIcons.load() }
        c.appScope.launch {
            c.exchangeRates.load()
            c.exchangeRates.rates.value?.perEuro?.get("USD")?.let { com.mtgtrader.data.Pricing.usdPerEuro = it }
            // With the dollar rate known, today's value includes TCGplayer's and Card Kingdom's (since 1.29).
            runCatching { c.priceSources.loadOwned(); c.history.record() }
            // The home-screen widgets, with today's value (since 1.77).
            runCatching { com.mtgtrader.widget.MtgWidgets.refresh(c.appContext) }
        }
        c.appScope.launch {
            if (c.settings.cardDetailsVersion < 1 && c.repo.backfillFinishDetails()) c.settings.cardDetailsVersion = 1
        }
    }
    val shared by c.sharedText.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(shared) {
        val text = shared ?: return@LaunchedEffect
        c.sharedText.value = null
        val archidekt = "archidekt" in text.lowercase()
        val user = if (archidekt) Regex("""\S*archidekt\.com/\S+""", RegexOption.IGNORE_CASE).find(text)?.value?.let(DeckLinks::archidektUser) else null
        when {
            !archidekt || (DeckLinks.archidektId(text) == null && user == null) ->
                Toast.makeText(context, "Only Archidekt deck or profile links can be shared to MTG Trader", Toast.LENGTH_LONG).show()
            DeckLinks.archidektId(text) == null -> {
                nav.openTab("decks")
                nav.navigate("decks/user?name=${Uri.encode(user)}")
            }
            c.decks.import(text) -> nav.openTab("decks")
            else -> Toast.makeText(context, "Wait for the current import to finish", Toast.LENGTH_LONG).show()
        }
    }
    // A price alert's notification: the Collection tab, where the wishlist opens the card (since 1.37).
    val openWish by c.openWish.collectAsStateWithLifecycle()
    LaunchedEffect(openWish) { if (openWish != null) nav.openTab("collection") }
    // A home-screen widget (since 1.77): the Value screen, or the wishlist (which the collection screen opens).
    val openScreen by c.openScreen.collectAsStateWithLifecycle()
    LaunchedEffect(openScreen) {
        when (openScreen) {
            "value" -> {
                c.openScreen.value = null
                nav.openTab("collection")
                nav.navigate("value")
            }
            "wishlist" -> nav.openTab("collection")
        }
    }
    OlderPhoneDialog()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val topLevel = tabs.any { it.route == route }
    val priceState by c.prices.state.collectAsStateWithLifecycle()
    val scanCount by remember { c.db.scanDao().observeCount() }.collectAsStateWithLifecycle(0)
    // Coming back online (e.g. onto Wi-Fi) is a good moment for an update that couldn't run before.
    val reconnects by c.network.reconnects.collectAsStateWithLifecycle()
    LaunchedEffect(reconnects) { if (reconnects > 0) c.appScope.launch { c.updater.autoUpdate() } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (topLevel) {
                Column {
                    val sourceState by c.priceSources.status.collectAsStateWithLifecycle()
                    // Retry on a failed download does what Settings' "Update prices now" does (since 1.90).
                    val retry: () -> Unit = {
                        c.appScope.launch {
                            val ok = c.prices.refresh()
                            runCatching { c.priceSources.refresh() }
                            if (ok) c.updater.afterUpdate()
                        }
                    }
                    PriceStatusStrip(priceState, onRetry = retry.takeIf { !sourceState.running })
                    SourceStatusStrip(sourceState, onRetry = retry.takeIf { priceState !is PriceUpdateState.Running })
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { nav.openTab(tab.route) },
                                icon = {
                                    if (tab.route == "scans" && scanCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$scanCount") } }) { Icon(tab.icon, null) }
                                    } else {
                                        Icon(tab.icon, null)
                                    }
                                },
                                label = { Text(tab.label, maxLines = 1) },
                            )
                        }
                    }
                }
            }
        },
    ) { pad ->
        // Reopened after Android closed the app in the background: don't come back straight into the camera.
        LaunchedEffect(Unit) {
            if (nav.currentDestination?.route?.startsWith("scan?") == true) nav.popBackStack()
        }
        NavHost(nav, startDestination = "trades", modifier = Modifier.padding(pad)) {
            composable("trades") { TradesListScreen(nav) }
            composable("collection") { CollectionScreen(nav) }
            composable("scans") { ScansScreen(nav) }
            composable("decks") { DecksScreen(nav) }
            // The life tracker and game records (since 1.47).
            composable("games") { GamesScreen(nav) }
            composable("games/new?rematch={rematch}", arguments = listOf(navArgument("rematch") { type = NavType.BoolType; defaultValue = false })) {
                GameSetupScreen(nav, it.arguments?.getBoolean("rematch") == true)
            }
            composable("games/add") { GameSetupScreen(nav, rematch = false, addPast = true) }
            composable("games/play") { TrackerScreen(nav) }
            composable("games/all") { GamesListScreen(nav) }
            composable("games/stats") { GameStatsScreen(nav) }
            composable("games/players") { PlayersScreen(nav) }
            composable("games/settings") { TrackerSettingsScreen(nav) }
            composable(
                "games/game/{uid}?fresh={fresh}",
                arguments = listOf(navArgument("uid") { type = NavType.StringType }, navArgument("fresh") { type = NavType.BoolType; defaultValue = false }),
            ) { GameDetailScreen(nav, it.arguments?.getString("uid").orEmpty(), it.arguments?.getBoolean("fresh") == true) }
            composable(
                "decks/user?name={name}",
                arguments = listOf(navArgument("name") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) {
                ImportUserScreen(nav, it.arguments?.getString("name"))
            }
            composable("deck/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                DeckScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable("deck/{id}/categories", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                DeckCategoriesScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable("deck/{id}/primer", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                PrimerScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            // Upgrades from the owner's spare cards, picked by the website's AI (since 1.125).
            composable("deck/{id}/upgrades", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                UpgradesScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable("deck/{id}/missing", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                MissingCardsScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable("decks/shared") { SharedCardsScreen(nav) }
            composable("decks/recs") { AllDeckRecommendationsScreen(nav) }
            composable("decks/print") { PrintCardsScreen(nav) }
            composable("decks/cards") { AllRuleZeroCardsScreen(nav) }
            composable("deck/{id}/recs", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                RecommendationsScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable("tradebinder") { TradeBinderScreen(nav) }
            composable("browse") { BrowseCardsScreen(nav) }
            // The collection's sort and "Find these cards" (since 1.104).
            composable("sort") { SortScreen(nav) }
            composable("findcards?deck={deck}", arguments = listOf(navArgument("deck") { type = NavType.LongType; defaultValue = 0L })) {
                FindCardsScreen(nav, it.arguments?.getLong("deck") ?: 0L)
            }
            composable("value") { ValueScreen(nav) }
            composable("stats") { StatsScreen(nav) }
            composable("orderimport?uri={uri}", arguments = listOf(navArgument("uri") { type = NavType.StringType })) {
                OrderImportScreen(nav, Uri.parse(it.arguments?.getString("uri").orEmpty()))
            }
            composable("ordercheck?uri={uri}", arguments = listOf(navArgument("uri") { type = NavType.StringType })) {
                PackageCheckScreen(nav, Uri.parse(it.arguments?.getString("uri").orEmpty()))
            }
            composable("purchaseprices") { PurchasePricesScreen(nav) }
            composable("orders?open={open}", arguments = listOf(navArgument("open") { type = NavType.LongType; defaultValue = -1L })) {
                OrdersScreen(nav, it.arguments?.getLong("open")?.takeIf { id -> id > 0 })
            }
            composable(
                "precon?local={local}",
                arguments = listOf(navArgument("local") { type = NavType.BoolType; defaultValue = false }),
            ) { PreconScreen(nav, it.arguments?.getBoolean("local") == true) }
            composable("settings") { SettingsScreen(nav) }
            composable("settings/{cat}") { e ->
                SettingsCategory.of(e.arguments?.getString("cat"))?.let { SettingsCategoryScreen(nav, it) }
            }
            composable("backups") { BackupsScreen(nav) }
            composable("trade/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                TradeEditorScreen(nav, it.arguments?.getLong("id") ?: 0L)
            }
            composable(
                "search?target={target}&query={query}",
                arguments = listOf(
                    navArgument("target") { type = NavType.StringType; defaultValue = "collection" },
                    navArgument("query") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                SearchScreen(
                    nav,
                    CardTarget.decode(it.arguments?.getString("target") ?: "collection"),
                    it.arguments?.getString("query"),
                )
            }
            composable(
                "scan?target={target}",
                arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "collection" }),
            ) {
                ScannerScreen(nav, CardTarget.decode(it.arguments?.getString("target") ?: "collection"))
            }
            // The rules chat (since 1.125): about a card a window asked about, or a chat kept on the phone.
            composable(
                "ruleschat?name={name}&id={id}&chat={chat}",
                arguments = listOf(
                    navArgument("name") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("chat") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                RulesChatScreen(nav, it.arguments?.getString("name"), it.arguments?.getString("id"), it.arguments?.getString("chat"))
            }
        }
    }
}

/** TCGplayer's and Card Kingdom's download, like [PriceStatusStrip]: progress while it runs, a note when it failed. Since 1.30. */
@Composable
internal fun SourceStatusStrip(state: com.mtgtrader.data.PriceSourceStore.SourceStatus, onRetry: (() -> Unit)? = null) {
    when {
        state.running -> Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(state.message ?: "Downloading TCGplayer's and Card Kingdom's prices…", style = MaterialTheme.typography.labelMedium)
                val p = state.progress
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        state.error != null -> FailedStrip("Price download failed (${state.error}). It tries again in a few hours.", onRetry)
    }
}

@Composable
private fun PriceStatusStrip(state: PriceUpdateState, onRetry: (() -> Unit)?) {
    when (state) {
        is PriceUpdateState.Running -> Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(state.message, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        is PriceUpdateState.Failed -> FailedStrip("Price update failed: ${state.message}.", onRetry)
        PriceUpdateState.Idle -> {}
    }
}

/** A failed price download's note, with a Retry button (while another download runs, [onRetry] is null: no button). Since 1.90. */
@Composable
private fun FailedStrip(message: String, onRetry: (() -> Unit)?) {
    Surface(color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)) { Text("Retry") }
            }
        }
    }
}
