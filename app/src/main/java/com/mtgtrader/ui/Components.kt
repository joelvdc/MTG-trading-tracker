package com.mtgtrader.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import coil.network.HttpException
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.Autorenew
import com.mtgtrader.container
import com.mtgtrader.data.Balance
import com.mtgtrader.data.Binder
import com.mtgtrader.data.CONDITIONS
import com.mtgtrader.data.CardRef
import com.mtgtrader.data.Finish
import com.mtgtrader.data.LANGUAGES
import com.mtgtrader.data.Money
import com.mtgtrader.data.PriceSet
import com.mtgtrader.data.PriceTrend
import com.mtgtrader.data.PriceType
import com.mtgtrader.data.Verdict
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import com.mtgtrader.data.TypedPrice

object Fmt {
    /** Amounts are in euros; they're shown in the chosen currency (see [Money], since 1.28). */
    fun money(v: Double?): String = if (v == null) "—" else Money.format(v)
    /** A price kept in euros that was typed as [typed]: as typed while the app shows that currency (since 1.60). */
    fun paid(v: Double?, typed: TypedPrice?): String = if (v == null) "—" else Money.format(v, typed)
    fun signedMoney(v: Double): String = (if (v > 0.004) "+" else if (v < -0.004) "−" else "") + Money.format(abs(v))
    fun date(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    /** "Oct 15" for a day this year, the full date otherwise; for short labels. Since 1.36. */
    fun shortDate(ms: Long, now: Long = System.currentTimeMillis()): String {
        val year = { t: Long -> java.util.Calendar.getInstance().apply { timeInMillis = t }.get(java.util.Calendar.YEAR) }
        if (year(ms) != year(now)) return date(ms)
        val locale = Locale.getDefault()
        return java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMd"), locale).format(Date(ms))
    }
    fun dateTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

    /** Parses "3,50" or "3.50"; null for blank/invalid. */
    fun parseMoney(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

    /** An amount typed in the display currency ("3,50"), in euros; null for blank/invalid. Since 1.28. */
    fun parseMoneyEur(s: String): Double? = parseMoney(s)?.let(Money::toEur)

    /** "€10,005": no cents. Since 1.23. */
    fun wholeMoney(v: Double): String = Money.format(v, decimals = 0)

    /** "€10k", "€1.2M": for tight spaces; small amounts keep their cents. Since 1.23. */
    fun shortMoney(v: Double): String = Money.short(v)
}

/**
 * Shows the first of [variants] (longest to shortest) that fits on one line; the last one is cut
 * with "…" if even that doesn't fit. Since 1.23.
 */
@Composable
fun FittingText(variants: List<String>, style: TextStyle, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) {
    var index by remember(variants) { mutableIntStateOf(0) }
    Text(
        variants[index],
        style = style,
        fontWeight = fontWeight,
        maxLines = 1,
        softWrap = false,
        overflow = if (index == variants.lastIndex) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { r -> if (r.hasVisualOverflow && index < variants.lastIndex) index++ },
        modifier = modifier,
    )
}

/**
 * A slim, rounded search field (lighter than a full outlined text field), used for every search and
 * filter box. [onSearch] runs on the keyboard's search key; [isError] outlines it in red; [trailing]
 * adds a button after the clear button. Since 1.23.
 */
@Composable
fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    trailing: (@Composable () -> Unit)? = null,
    /** For the text itself, e.g. a focus requester. */
    fieldModifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (isError) Modifier.border(1.5.dp, MaterialTheme.colorScheme.error, shape) else Modifier)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = if (onSearch != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Default,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = fieldModifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Clear, "Clear", Modifier.size(20.dp)) }
        }
        trailing?.invoke()
    }
}

/** Card image; with [enlargeable], tapping it opens the full-screen [CardImageDialog]. */
@Composable
fun CardThumb(url: String?, modifier: Modifier = Modifier, width: Int = 44, enlargeable: Boolean = false) {
    var enlarged by remember { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        modifier
            .width(width.dp)
            .height((width * 88 / 63).dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (enlargeable && url != null) Modifier.clickable(onClickLabel = "Enlarge card image") { enlarged = true } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        // No image, or it couldn't be loaded (yet): show a card symbol rather than an empty box.
        if (url == null || failed) Text("🃏", fontSize = (width / 2.5f).sp)
        if (url != null) RetryingImage(url, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) { failed = it }
    }
    if (enlarged && url != null) CardImageDialog(url) { enlarged = false }
}

private data class ImageFailure(val missing: Boolean, val atReconnect: Int)

/** Pauses between retries of a failed image; the last one repeats while the image is on screen. */
private val RETRY_DELAYS_MS = longArrayOf(1_500, 3_000, 6_000, 12_000, 30_000, 60_000)

/**
 * Loads an image and keeps trying if that fails: after a growing pause, and at once when the phone
 * reconnects. On its own the image loader never retries a failed load (and while offline it only
 * answers from cache), so a short network drop used to leave cards and set symbols blank. An image
 * that doesn't exist on the server (HTTP 404) isn't retried.
 */
@Composable
fun RetryingImage(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    colorFilter: ColorFilter? = null,
    onFailedChange: (Boolean) -> Unit = {},
) {
    val reconnects by LocalContext.current.container.network.reconnects.collectAsStateWithLifecycle()
    var attempt by remember(url) { mutableIntStateOf(0) }
    var failure by remember(url) { mutableStateOf<ImageFailure?>(null) }
    LaunchedEffect(failure, reconnects) {
        val f = failure ?: return@LaunchedEffect
        if (f.missing) return@LaunchedEffect
        if (reconnects == f.atReconnect) delay(RETRY_DELAYS_MS[minOf(attempt, RETRY_DELAYS_MS.lastIndex)])
        failure = null
        attempt++
    }
    key(url, attempt) {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = contentScale,
            colorFilter = colorFilter,
            modifier = modifier,
            onSuccess = { onFailedChange(false) },
            onError = { state ->
                val missing = (state.result.throwable as? HttpException)?.response?.code == 404
                failure = ImageFailure(missing, reconnects)
                onFailedChange(true)
            },
        )
    }
}

/** Scryfall serves every card image in several sizes under the same path; "large" is 672×936. */
fun largeImageUrl(url: String): String = url.replace("/normal/", "/large/")

/** Scryfall keeps the back of a double-faced card (MDFC, transform…) at the front's address with "back" for "front". */
fun backImageUrl(url: String?): String? = url?.takeIf { "/front/" in it }?.replace("/front/", "/back/")

/**
 * Whether the card has a back face to show: its back picture exists. Split and adventure cards
 * (and single-faced ones) have none, so this stays false for them.
 */
@Composable
fun rememberHasBack(url: String?): Boolean {
    val context = LocalContext.current
    val back = backImageUrl(url)
    val has by produceState(false, back) {
        if (back == null) return@produceState
        value = runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(back).build()) is SuccessResult }.getOrDefault(false)
    }
    return has
}

/** "Flip" under an enlarged double-faced card. */
@Composable
fun FlipButton(back: Boolean, onFlip: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(onClick = onFlip, modifier = modifier) {
        Icon(Icons.Default.Autorenew, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (back) "Show the front" else "Flip: show the back")
    }
}

/** Full-screen card image. Pinch or double-tap to zoom, drag to pan, tap to close; double-faced cards can be flipped. */
@Composable
fun CardImageDialog(frontUrl: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val hasBack = rememberHasBack(frontUrl)
        var showBack by remember { mutableStateOf(false) }
        val url = if (showBack) backImageUrl(frontUrl) ?: frontUrl else frontUrl
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var imageSize by remember { mutableStateOf(IntSize.Zero) }
        fun clamp(o: Offset): Offset {
            val maxX = imageSize.width * (scale - 1) / 2
            val maxY = imageSize.height * (scale - 1) / 2
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.8f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDismiss() },
                        onDoubleTap = {
                            scale = if (scale > 1f) 1f else 2.5f
                            offset = Offset.Zero
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = clamp(offset + pan)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // The Flip button goes right under the picture, clear of the phone's navigation bar.
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .aspectRatio(63f / 88f)
                        .onSizeChanged { imageSize = it }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .clip(RoundedCornerShape(16.dp)),
                ) {
                    // The small image is usually cached already, so it shows at once while the sharper one loads.
                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    RetryingImage(largeImageUrl(url), Modifier.fillMaxSize(), contentDescription = "Card image")
                }
                if (hasBack) {
                    FlipButton(showBack, onFlip = {
                        showBack = !showBack
                        scale = 1f
                        offset = Offset.Zero
                    }, modifier = Modifier.padding(top = 12.dp))
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Default.Close, "Close", tint = Color.White)
            }
        }
    }
}

/** Symbols are drawn in their rarity's colour, like on the card. */
@Composable
fun rarityColor(rarity: String): Color = when (rarity) {
    "uncommon" -> Color(0xFF8AA0AC)
    "rare" -> Color(0xFFC9A03E)
    "mythic", "bonus" -> Color(0xFFE0572A)
    "special" -> Color(0xFF9B5CC4)
    else -> MaterialTheme.colorScheme.onSurface
}

/** The expansion symbol of [setCode]; takes no space until the symbol list has loaded. */
@Composable
fun SetSymbol(setCode: String, rarity: String, size: Dp = 16.dp) {
    // Wishlist cards added offline have no set yet.
    if (setCode.isBlank()) return
    val icons = LocalContext.current.container.setIcons
    val map by icons.icons.collectAsStateWithLifecycle()
    val url = map[setCode.lowercase()]
    LaunchedEffect(url == null, map.isEmpty()) { if (url == null) icons.onMissing() }
    if (url == null) return
    RetryingImage(url, Modifier.size(size), colorFilter = ColorFilter.tint(rarityColor(rarity)))
}

/** Expansion symbol followed by e.g. "MKM #123" and an optional [suffix]. */
@Composable
fun SetLine(card: CardRef, suffix: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SetSymbol(card.setCode, card.rarity)
        Text(card.setLabel + suffix, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Tag(text: String, color: Color = MaterialTheme.colorScheme.secondaryContainer, textColor: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = textColor,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** "SIGNED" and/or "ALTERED"; nothing for plain copies. Since 1.27. */
@Composable
fun MarksTags(signed: Boolean, altered: Boolean) {
    if (signed) Tag("SIGNED", MarkColor, Color.White)
    if (altered) Tag("ALTERED", MarkColor, Color.White)
}

/** "FOIL", "ETCHED FOIL", "SURGE FOIL"…; nothing for non-foil copies. */
@Composable
fun FinishTag(card: CardRef, finish: Finish) {
    if (finish.foil) Tag(card.finishName(finish).uppercase(), FoilColor, Color.White)
}

@Composable
fun <T> DropdownSelector(
    label: String,
    selected: T,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                Text(optionLabel(selected), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ArrowDropDown, null)
        }
        ScreenMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}

@Composable
fun PriceTypeSelector(selected: PriceType, onSelect: (PriceType) -> Unit, modifier: Modifier = Modifier) {
    DropdownSelector("Cardmarket price", selected, PriceType.entries.toList(), { it.label }, onSelect, modifier)
}

@Composable
fun QuantityStepper(value: Int, onChange: (Int) -> Unit, min: Int = 1) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { if (value > min) onChange(value - 1) }, enabled = value > min) {
            Icon(Icons.Default.Remove, "Less")
        }
        Text("$value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(48.dp), textAlign = TextAlign.Center)
        FilledTonalIconButton(onClick = { onChange(value + 1) }) { Icon(Icons.Default.Add, "More") }
    }
}

/** Summary of both trade sides with the fairness verdict. */
@Composable
fun BalanceCard(balance: Balance, modifier: Modifier = Modifier) {
    val (color, verdictText) = when (balance.verdict) {
        Verdict.EMPTY -> MaterialTheme.colorScheme.outline to "Add cards to both sides"
        Verdict.FAIR -> VerdictColors.fair to "Fair trade"
        Verdict.FAVORS_YOU -> VerdictColors.favorsYou to "In your favour"
        Verdict.FAVORS_THEM -> VerdictColors.favorsThem to "In their favour"
    }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("You give", style = MaterialTheme.typography.labelMedium)
                    Text(Fmt.money(balance.give), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("You get", style = MaterialTheme.typography.labelMedium)
                    Text(Fmt.money(balance.get), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(8.dp))
            // Bar showing the share of total value on each side.
            val total = balance.give + balance.get
            val giveFrac = if (total > 0) (balance.give / total).toFloat() else 0.5f
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                if (giveFrac > 0f) Box(Modifier.weight(giveFrac.coerceAtLeast(0.001f)).fillMaxSize().background(VerdictColors.favorsThem.copy(alpha = 0.75f)))
                if (giveFrac < 1f) Box(Modifier.weight((1f - giveFrac).coerceAtLeast(0.001f)).fillMaxSize().background(VerdictColors.favorsYou.copy(alpha = 0.75f)))
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(verdictText, color = color, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (balance.verdict != Verdict.EMPTY) {
                    Text(
                        "${Fmt.signedMoney(balance.diff)} (${"%+.0f".format(balance.pct)}%)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (balance.verdict == Verdict.FAVORS_YOU || balance.verdict == Verdict.FAVORS_THEM) {
                val who = if (balance.diff > 0) "You could add" else "They could add"
                Text(
                    "$who ${Fmt.money(abs(balance.diff))} to even it out",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Shows "[message]" with an Undo button for 10 seconds. Returns true if Undo was tapped.
 * Replaces any message already showing, so repeated removals don't queue up.
 */
suspend fun SnackbarHostState.showUndo(message: String): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Long) ==
        SnackbarResult.ActionPerformed
}

/** Price going up (green ▲), down (red ▼) or unchanged (▬), with the percentage; nothing without data. */
@Composable
fun TrendBadge(trend: PriceTrend?, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelMedium) {
    // Cardmarket's arrows only make sense next to Cardmarket's prices (since 1.29).
    if (com.mtgtrader.data.Pricing.source != com.mtgtrader.data.PriceSource.CARDMARKET) return
    if (trend == null) return
    val color = when {
        trend.flat -> MaterialTheme.colorScheme.onSurfaceVariant
        trend.up -> TrendColors.up
        else -> TrendColors.down
    }
    Text(trend.label(), color = color, style = style, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = modifier)
}

@Composable
fun PriceTable(prices: PriceSet?, highlight: PriceType, title: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        if (prices == null || PriceType.entries.all { prices.get(it) == null }) {
            Text("No price guide data for this printing.", style = MaterialTheme.typography.bodySmall)
            return
        }
        prices.trendChange?.let { t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Trend vs 30-day average", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TrendBadge(t, style = MaterialTheme.typography.bodyMedium)
            }
        }
        PriceType.entries.forEach { t ->
            val hl = t == highlight
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                Text(t.label, Modifier.weight(1f), fontWeight = if (hl) FontWeight.Bold else null, style = MaterialTheme.typography.bodyMedium)
                Text(Fmt.money(prices.get(t)), fontWeight = if (hl) FontWeight.Bold else null, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

data class EditValues(
    val quantity: Int,
    val finish: Finish,
    val condition: String,
    val language: String,
    val customPrice: Double?,
    /** Collection rows only: the binder, and how many copies move there when it's changed. */
    val binderId: Long = Binder.UNSORTED,
    val move: Int = 0,
    /** Collection rows only: your notes on the stack and what you paid per copy. Since 1.16. */
    val notes: String? = null,
    val purchasePrice: Double? = null,
    /**
     * Collection rows only: whether the copies are signed or altered, and how many keep the stack's
     * earlier marks when only some of them changed (they become two stacks). Since 1.27.
     */
    val signed: Boolean = false,
    val altered: Boolean = false,
    val keepMarks: Int = 0,
    /** [customPrice] and [purchasePrice] as typed, when typed in kroner or dollars (see [TypedPrice]). Since 1.60. */
    val customTyped: TypedPrice? = null,
    val purchaseTyped: TypedPrice? = null,
)

/** Shared editor for a trade item, collection row or scanned card. With [binders], the card can be moved between binders. */
@Composable
fun EditCardDialog(
    card: CardRef,
    initial: EditValues,
    prices: (foil: Boolean) -> PriceSet?,
    priceType: PriceType,
    allowCustomPrice: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (EditValues) -> Unit,
    onDelete: () -> Unit,
    onChangePrinting: () -> Unit,
    binders: List<Binder>? = null,
    showNotes: Boolean = false,
    /** Also shows the purchase price (and what it's worth now) without the notes field, for scanned cards. Since 1.103. */
    showPaid: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    var v by remember { mutableStateOf(initial) }
    val paid = rememberMoneyInput(initial.purchasePrice, typed = initial.purchaseTyped)
    val uriHandler = LocalUriHandler.current
    // Cards saved before version 1.2 may not list the finish they were saved with.
    val finishOptions = remember(card) { (card.finishes + initial.finish).distinct() }
    val agreed = rememberMoneyInput(initial.customPrice, typed = initial.customTyped)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CardThumb(card.imageUrl, width = 72, enlargeable = true)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(card.setName, style = MaterialTheme.typography.bodyMedium)
                        SetLine(card, " · ${card.rarity}")
                        TextButton(onClick = onChangePrinting, enabled = enabled) { Text("Change printing") }
                        TextButton(onClick = { runCatching { uriHandler.openUri(card.cardmarketUrl) } }) {
                            Text("Open on Cardmarket")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                        }
                    }
                }
                if (!enabled) {
                    Text(
                        "This trade is applied to your collection. Undo that first to edit it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quantity", Modifier.weight(1f))
                    if (enabled) QuantityStepper(v.quantity, { v = v.copy(quantity = it, move = minOf(v.move, it).coerceAtLeast(1)) }) else Text("${v.quantity}")
                }
                if (binders != null) {
                    DropdownSelector(
                        "Binder",
                        v.binderId,
                        listOf(Binder.UNSORTED) + binders.map { it.id },
                        { binderName(it, binders) },
                        { v = v.copy(binderId = it, move = v.quantity) },
                        Modifier.fillMaxWidth(),
                        enabled,
                    )
                    if (v.binderId != initial.binderId && v.quantity > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Copies to move", Modifier.weight(1f))
                            QuantityStepper(v.move.coerceIn(1, v.quantity), { v = v.copy(move = it.coerceAtMost(v.quantity)) })
                        }
                    }
                }
                if (finishOptions.size > 1) {
                    DropdownSelector("Finish", v.finish, finishOptions, card::finishName, { v = v.copy(finish = it) }, Modifier.fillMaxWidth(), enabled)
                } else if (v.finish.foil) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Finish", Modifier.weight(1f))
                        Text(card.finishName(v.finish), color = FoilColor, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (card.etchedPriceIsApprox(v.finish)) {
                    Text(
                        "Cardmarket has no separate price for etched copies of this printing, so the regular foil price is used." +
                            if (allowCustomPrice) " Enter an agreed price if it differs." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownSelector("Condition", v.condition, CONDITIONS.map { it.first }, { c -> CONDITIONS.first { it.first == c }.second }, { v = v.copy(condition = it) }, Modifier.weight(1f), enabled)
                    DropdownSelector("Language", v.language, LANGUAGES.map { it.first }, { l -> LANGUAGES.firstOrNull { it.first == l }?.second ?: l }, { v = v.copy(language = it) }, Modifier.weight(1f), enabled)
                }
                if (allowCustomPrice) {
                    MoneyField(
                        agreed, "Agreed price per copy (optional)", Modifier.fillMaxWidth(),
                        placeholder = "Uses Cardmarket price if empty", enabled = enabled,
                    ) { v = v.copy(customPrice = agreed.eur, customTyped = agreed.typedPrice) }
                }
                if (showNotes || showPaid) {
                    MoneyField(paid, "Purchase price per copy (optional)", Modifier.fillMaxWidth(), enabled = enabled) {
                        v = v.copy(purchasePrice = paid.eur, purchaseTyped = paid.typedPrice)
                    }
                    val paidEur = v.purchasePrice
                    val now = prices(v.finish.foil)?.get(priceType)
                    if (paidEur != null && paidEur > 0 && now != null) {
                        val diff = (now - paidEur) * v.quantity
                        Text(
                            "Paid ${Fmt.paid(paidEur * v.quantity, v.purchaseTyped?.times(v.quantity))} · now ${Fmt.money(now * v.quantity)} · " +
                                (if (diff >= 0) "+" else "−") + Fmt.money(kotlin.math.abs(diff)) + " (%+.0f%%)".format((now - paidEur) / paidEur * 100),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (diff >= 0) TrendColors.up else TrendColors.down,
                        )
                    }
                    if (showNotes) OutlinedTextField(
                        value = v.notes ?: "",
                        onValueChange = { v = v.copy(notes = it.ifBlank { null }) },
                        label = { Text("Notes (condition details, where it came from…)") },
                        enabled = enabled,
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                extra()
                HorizontalDivider()
                PriceTable(
                    prices(v.finish.foil),
                    priceType,
                    if (v.finish.foil) "Cardmarket prices (${card.finishName(v.finish).lowercase()})" else "Cardmarket prices",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(v) }, enabled = enabled) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete, enabled = enabled) { Text("Remove", color = if (enabled) MaterialTheme.colorScheme.error else Color.Unspecified) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** An ⓘ in a screen's top bar that opens what used to be a paragraph on the screen. Since 1.147. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.Info, "About this") }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { open = false }) { Text("OK") } },
    )
}
