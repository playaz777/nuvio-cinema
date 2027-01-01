package com.nuvio.tv.ui.cinema

import android.content.Context
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.core.tracking.LibraryMembershipLookup
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.domain.model.isPlaceholder
import com.nuvio.tv.ui.components.LocalLibraryMembershipLookup
import com.nuvio.tv.ui.components.CwNewSeasonBadgeColor
import com.nuvio.tv.ui.components.CwPremiereBadgeColor
import com.nuvio.tv.ui.components.continueWatchingImageModel
import com.nuvio.tv.ui.components.continueWatchingShouldBlur
import com.nuvio.tv.ui.components.continueWatchingUsesEpisodeThumbnails
import com.nuvio.tv.ui.screens.home.CardEnrichedArt
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.HeroCarouselRow
import com.nuvio.tv.ui.screens.home.ModernCarouselItem
import com.nuvio.tv.ui.screens.home.ModernPayload
import com.nuvio.tv.ui.screens.home.cardImageFallbackUrl
import com.nuvio.tv.ui.screens.home.catalogCardMetrics
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.LongPressKeyTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** Card geometry and appearance settings; a change rebuilds the cards. */
internal data class CinemaRowsStyle(
    val landscapePosters: Boolean,
    val alwaysShowLandscapeLogo: Boolean,
    val showLabels: Boolean,
    val cornerRadius: Dp,
    val portraitWidth: Dp,
    val portraitHeight: Dp,
    val landscapeWidth: Dp,
    val landscapeHeight: Dp,
    val continueWatchingWidth: Dp,
    val continueWatchingHeight: Dp,
    val continueWatchingStyle: ContinueWatchingCardStyle,
    val blurUnwatchedEpisodes: Boolean,
    val episodeThumbnails: Boolean
)

/** What the rows report back to Home. Everything here runs on the main thread. */
internal interface CinemaRowsHost {
    /** Focus has rested on a card; hero, enrichment and persistence may react. */
    fun onFocusSettled(row: HeroCarouselRow, index: Int)
    /** Cheap bookkeeping for every single step. */
    fun onFocusStep(row: HeroCarouselRow, index: Int)
    fun onClick(row: HeroCarouselRow, item: ModernCarouselItem)
    fun onLongPress(row: HeroCarouselRow, item: ModernCarouselItem)
    fun onLoadMore(row: HeroCarouselRow)
    fun onRequestCatalog(catalogKey: String)
    fun onInteraction()
    fun enrichedArt(itemId: String): CardEnrichedArt
}

private const val SETTLE_MS = 110L
private const val HORIZONTAL_REPEAT_MS = 75L
private const val VERTICAL_REPEAT_MS = 120L
private const val LOAD_MORE_DISTANCE = 8

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun CinemaHomeRows(
    rows: List<HeroCarouselRow>,
    style: CinemaRowsStyle,
    host: CinemaRowsHost,
    initialRowKey: () -> String?,
    focusedIndexFor: (String) -> Int,
    pendingRowKey: State<String?>,
    pendingIndex: State<Int?>,
    pendingNonce: State<Int>,
    onPendingConsumed: () -> Unit,
    expandedFocusKey: State<String?>,
    isWatched: (MetaPreview) -> Boolean,
    contentFocusRequester: FocusRequester,
    viewportHeight: Dp,
    scrollToTopTrigger: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val membership = LocalLibraryMembershipLookup.current.value
    val cardColor = NuvioTheme.colors.BackgroundCard.toArgb()
    val accent = NuvioTheme.colors.TextPrimary.toArgb()
    val latestHost = rememberUpdatedState(host)

    val controller = remember(view, style.cornerRadius, style.showLabels, density, cardColor, accent) {
        CinemaRowsController(context, view, scope, density, style, cardColor, accent) { latestHost.value }
    }
    DisposableEffect(controller) { onDispose { controller.release() } }

    val mapper = remember(style, density) { CardMapper(context, density, style) }
    val watchedLookup = rememberUpdatedState(isWatched)
    // The first set is mapped in place so a return to Home paints on its first frame.
    val firstRows = remember(controller, mapper) {
        mapper.map(rows, watchedLookup.value, membership).also {
            controller.submit(rows, it, focusedIndexFor, initialRowKey())
        }
    }
    LaunchedEffect(controller, mapper, rows, isWatched, membership) {
        val mapped = withContext(Dispatchers.Default) { mapper.map(rows, isWatched, membership) }
        if (mapped !== firstRows) controller.submit(rows, mapped, focusedIndexFor, initialRowKey())
    }

    LaunchedEffect(controller) { controller.runFrames() }
    LaunchedEffect(controller) {
        controller.navigation.collectLatest {
            delay(SETTLE_MS)
            controller.settle()
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow { Triple(pendingNonce.value, pendingRowKey.value, pendingIndex.value) }.collect { (_, key, index) ->
            if (key == null) return@collect
            controller.focus(key, index ?: 0)
            runCatching { contentFocusRequester.requestFocus() }
            onPendingConsumed()
        }
    }
    // Only a new request counts: coming back to Home must restore the position, not reset it.
    val seenTrigger = remember { intArrayOf(scrollToTopTrigger) }
    LaunchedEffect(controller, scrollToTopTrigger) {
        if (seenTrigger[0] != scrollToTopTrigger) {
            seenTrigger[0] = scrollToTopTrigger
            controller.scrollToTop()
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow { expandedFocusKey.value }.collect(controller::onExpandedKey)
    }

    Spacer(
        modifier
            .fillMaxWidth()
            .height(viewportHeight)
            .onSizeChanged { controller.renderer.setWidth(it.width.toFloat()) }
            .focusRequester(contentFocusRequester)
            .onFocusChanged { controller.onFocusChanged(it.isFocused) }
            .onKeyEvent { controller.onKey(it.nativeKeyEvent) }
            .semantics {
                contentDescription = controller.description.value
                liveRegion = LiveRegionMode.Polite
            }
            .focusable()
            // Own layer: a frame re-records this node only, never the hero around it.
            .graphicsLayer { }
            .drawBehind {
                controller.frame.longValue
                drawIntoCanvas { controller.renderer.draw(it.nativeCanvas) }
            }
    )
    SideEffect { controller.wake() }
}

@RequiresApi(Build.VERSION_CODES.Q)
private class CinemaRowsController(
    context: Context,
    view: View,
    scope: kotlinx.coroutines.CoroutineScope,
    density: Density,
    style: CinemaRowsStyle,
    cardColor: Int,
    accent: Int,
    private val host: () -> CinemaRowsHost
) {
    val frame = mutableLongStateOf(0L)
    val navigation = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val description = mutableStateOf("")
    private val wakeups = Channel<Unit>(Channel.CONFLATED)
    private val loader = CinemaArtLoader(context.applicationContext, scope) { onArt() }
    val renderer: CinemaRowsRenderer = CinemaRowsRenderer(
        context = context,
        density = density.density,
        cornerRadius = with(density) { style.cornerRadius.toPx() },
        showLabels = style.showLabels,
        cardColor = cardColor,
        accentColor = accent,
        loader = { loader },
        expandedArt = ::expandedArt,
        wake = ::wake
    )
    private val queue = FrameQueueRecovery()
    private val probe =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) FrameLatchProbe(view, queue::onLatched) else null
    private var source: List<HeroCarouselRow> = emptyList()
    private val requestedTotals = HashMap<String, Int>()
    private val requestedCatalogs = HashSet<String>()
    private val longPress = LongPressKeyTracker()
    private var longPressHandled = false
    private var lastMoveAt = 0L
    private var expandedKey: String? = null
    private val expandedHeight = with(density) { style.portraitHeight.roundToPx() }
    private val landscapeHeight = with(density) { style.landscapeHeight.roundToPx() }
    private val landscape = style.landscapePosters

    fun wake() { wakeups.trySend(Unit) }

    private fun onArt() = renderer.onArtLoaded()

    suspend fun runFrames() {
        while (true) {
            wakeups.receive()
            var moving = true
            queue.onMotionStart()
            while (moving) withFrameNanos { now ->
                if (probe != null && queue.shouldHold()) {
                    renderer.hold(now)
                    return@withFrameNanos
                }
                moving = renderer.step(now)
                frame.longValue = now
                val token = if (probe != null && moving) queue.probe() else -1
                if (token >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) probe?.attach(token, now)
            }
        }
    }

    fun submit(rows: List<HeroCarouselRow>, mapped: List<CinemaRow>, focusedIndexFor: (String) -> Int, preferred: String?) {
        val before = focusIdentity(current())
        source = rows
        renderer.setRows(mapped, focusedIndexFor, preferred)
        // Focus may have settled on a placeholder. Home ignores those, so it has to hear about the real card.
        if (renderer.hasFocus && focusIdentity(current()) != before) navigation.tryEmit(Unit)
        requestedCatalogs.clear()
        requestData()
        updateDescription()
    }

    fun focus(rowKey: String, index: Int) {
        renderer.focus(rowKey, index)
        afterMove()
    }

    fun scrollToTop() {
        source.firstOrNull()?.let { focus(it.key, 0) }
    }

    fun onFocusChanged(focused: Boolean) {
        renderer.hasFocus = focused
        if (focused) {
            current()?.let { (row, index) -> host().onFocusStep(row, index) }
            navigation.tryEmit(Unit)
        } else {
            renderer.collapse()
        }
    }

    fun settle() {
        if (!renderer.hasFocus) return
        val (row, index) = current() ?: return
        host().onFocusSettled(row, index)
        updateDescription()
        if (expandedKey != null) onExpandedKey(expandedKey)
    }

    fun onExpandedKey(key: String?) {
        expandedKey = key
        val item = current()?.let { (row, index) -> row.items.list.getOrNull(index) }
        if (key != null && item?.focusKey() == key && renderer.hasFocus) renderer.expandFocused() else renderer.collapse()
    }

    fun onKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A
        ) return onSelect(event)
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (code == KeyEvent.KEYCODE_MENU) {
            withItem { row, item -> host().onLongPress(row, item) }
            return true
        }
        val dx = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        val dy = when (code) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        if (dx == 0 && dy == 0) return false
        host().onInteraction()
        if (event.repeatCount > 0) {
            val interval = if (dy != 0) VERTICAL_REPEAT_MS else HORIZONTAL_REPEAT_MS
            // A held key stops at the edges; leaving the rows takes a deliberate press.
            if (event.eventTime - lastMoveAt < interval) return true
            if (renderer.move(dx, dy)) { lastMoveAt = event.eventTime; afterMove() }
            return true
        }
        if (!renderer.move(dx, dy)) return dx > 0 || dy > 0
        lastMoveAt = event.eventTime
        afterMove()
        return true
    }

    private fun onSelect(event: KeyEvent): Boolean {
        val held = longPress.handle(event, { true }) {
            longPressHandled = true
            withItem { row, item -> host().onLongPress(row, item) }
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (!held && !longPressHandled) withItem { row, item ->
                host().onFocusSettled(row, renderer.focusedIndex)
                host().onClick(row, item)
            }
            longPressHandled = false
        }
        return true
    }

    private fun afterMove() {
        current()?.let { (row, index) -> host().onFocusStep(row, index) }
        requestData()
        navigation.tryEmit(Unit)
    }

    private fun requestData() {
        val active = renderer.activeRow
        source.getOrNull(active)?.let { row ->
            val size = row.items.list.size
            if (row.supportsSkip && row.hasMore && !row.isLoading && size > 0 &&
                renderer.focusedIndex >= size - LOAD_MORE_DISTANCE && requestedTotals[row.key] != size
            ) {
                requestedTotals[row.key] = size
                host().onLoadMore(row)
            }
        }
        for (i in (active - 1).coerceAtLeast(0)..active + 3) {
            val row = source.getOrNull(i) ?: continue
            if (!row.isLoading || !row.items.list.firstOrNull()?.imageUrl.isPlaceholder()) continue
            val key = catalogRowLegacyKey(row.addonId ?: continue, row.apiType ?: continue, row.catalogId ?: continue)
            if (requestedCatalogs.add(key)) host().onRequestCatalog(key)
        }
    }

    private fun current(): Pair<HeroCarouselRow, Int>? {
        val row = source.getOrNull(renderer.activeRow) ?: return null
        return row to renderer.focusedIndex
    }

    private inline fun withItem(block: (HeroCarouselRow, ModernCarouselItem) -> Unit) {
        val (row, index) = current() ?: return
        block(row, row.items.list.getOrNull(index) ?: return)
    }

    private fun updateDescription() {
        val (row, index) = current() ?: return
        description.value = cardDescription(row, index)
    }

    private fun expandedArt(rowKey: String, index: Int): ExpandedArt? {
        if (landscape) return null
        val item = source.firstOrNull { it.key == rowKey }?.items?.list?.getOrNull(index) ?: return null
        val payload = item.payload as? ModernPayload.Catalog ?: return null
        val enriched = host().enrichedArt(payload.itemId)
        val backdrop = item.metaPreview?.landscapePoster
            ?: enriched.backdropUrl ?: item.heroPreview.backdrop ?: return null
        val logo = (enriched.logo ?: item.heroPreview.logo)?.takeIf { it.isNotBlank() && !it.isPlaceholder() }
        if (backdrop.isBlank() || backdrop.isPlaceholder()) return null
        val width = expandedHeight * 16 / 9
        return ExpandedArt(
            backdrop = ArtKey(backdrop, width, expandedHeight),
            logo = logo?.let { ArtKey(it, width * 55 / 100, expandedHeight * 30 / 100, fit = true) }
        )
    }

    fun release() = renderer.release()
}

/** What a screen reader says: the card, its details, its row and its place in it. */
internal fun cardDescription(row: HeroCarouselRow, index: Int): String {
    val items = row.items.list
    val item = items.getOrNull(index)?.takeIf { it.title.isNotBlank() } ?: return row.title
    return listOfNotNull(
        item.title,
        item.subtitle?.takeIf { it.isNotBlank() && it != item.title },
        row.title.takeIf { it.isNotBlank() },
        "${index + 1}/${items.size}"
    ).joinToString(", ")
}

/** Which card has focus. Changes when other content takes its place, not when its details are filled in. */
internal fun focusIdentity(focus: Pair<HeroCarouselRow, Int>?): List<String?>? {
    val (row, index) = focus ?: return null
    val item = row.items.list.getOrNull(index)
    return listOf(row.key, item?.key, item?.focusKey())
}

private fun ModernCarouselItem.focusKey(): String? = when (val p = payload) {
    is ModernPayload.Catalog -> p.focusKey
    is ModernPayload.CollectionFolder -> p.focusKey
    is ModernPayload.ContinueWatching -> null
}

/** Turns Home's models into cards, reusing every card whose source has not changed. */
private class CardMapper(
    private val context: Context,
    private val density: Density,
    private val style: CinemaRowsStyle
) {
    private class Entry(val item: ModernCarouselItem, val watched: Boolean, val saved: Boolean, val card: CinemaCard)
    private class RowEntry(val row: HeroCarouselRow, val mapped: CinemaRow, val entries: Map<String, Entry>)

    private var cache: Map<String, RowEntry> = emptyMap()

    @Synchronized
    fun map(
        rows: List<HeroCarouselRow>,
        isWatched: (MetaPreview) -> Boolean,
        membership: LibraryMembershipLookup
    ): List<CinemaRow> {
        val next = LinkedHashMap<String, RowEntry>(rows.size)
        for (row in rows) {
            val previous = cache[row.key]
            var changed = previous == null || previous.row.title != row.title ||
                previous.row.items.list.size != row.items.list.size
            val entries = LinkedHashMap<String, Entry>(row.items.list.size)
            // One card per source item, in order, even if an add-on repeats an id within a row.
            val cards = row.items.list.map { item ->
                val watched = item.metaPreview?.let(isWatched) ?: false
                val saved = item.metaPreview?.let { membership.contains(it.id, it.apiType) } ?: false
                val old = previous?.entries?.get(item.key)
                val entry = if (old != null && old.item == item && old.watched == watched && old.saved == saved) old
                else Entry(item, watched, saved, card(item, watched, saved)).also { changed = true }
                entries[item.key] = entry
                entry.card
            }
            if (!changed && previous!!.entries.keys.toList() != entries.keys.toList()) changed = true
            val mapped = if (changed) CinemaRow(row.key, row.title, cards) else previous!!.mapped
            next[row.key] = RowEntry(row, mapped, entries)
        }
        cache = next
        // Positions in the renderer must match positions in the source list.
        return rows.map { next.getValue(it.key).mapped }
    }

    private fun Dp.px(): Int = with(density) { roundToPx() }.coerceAtLeast(1)

    private fun card(item: ModernCarouselItem, watched: Boolean, saved: Boolean): CinemaCard =
        when (val payload = item.payload) {
            is ModernPayload.ContinueWatching -> continueWatching(item, payload.item)
            else -> poster(item, watched, saved)
        }

    private fun poster(item: ModernCarouselItem, watched: Boolean, saved: Boolean): CinemaCard {
        val metrics = item.catalogCardMetrics(
            useLandscapePosters = style.landscapePosters,
            portraitCardWidth = style.portraitWidth,
            portraitCardHeight = style.portraitHeight,
            landscapeCardWidth = style.landscapeWidth,
            landscapeCardHeight = style.landscapeHeight
        )
        val w = metrics.width.px()
        val h = metrics.height.px()
        val folder = item.payload as? ModernPayload.CollectionFolder
        val hero = item.heroPreview
        val customLandscape = item.metaPreview?.landscapePoster?.takeIf { it.isNotBlank() && !style.alwaysShowLandscapeLogo }
        val asLandscape = style.landscapePosters && folder == null
        val url = when {
            asLandscape -> customLandscape ?: hero.frozenBackdropUrl ?: hero.backdrop ?: hero.poster
            folder != null && !folder.coverEmoji.isNullOrBlank() -> item.imageUrl
            else -> item.imageUrl ?: hero.poster ?: hero.backdrop
        }?.takeIf { it.isNotBlank() && !it.isPlaceholder() }
        val placeholder = item.imageUrl.isPlaceholder()
        val showIdentity = asLandscape && customLandscape == null && !placeholder
        val logo = (hero.frozenLogoUrl ?: hero.logo)?.takeIf { showIdentity && it.isNotBlank() && !it.isPlaceholder() }
        return CinemaCard(
            key = item.key,
            title = item.title,
            width = w.toFloat(),
            height = h.toFloat(),
            art = url?.let { ArtKey(it, w, h, fallbackUrl = item.cardImageFallbackUrl(asLandscape && customLandscape != null)) },
            logo = logo?.let { ArtKey(it, w * 62 / 100, h * 30 / 100, fit = true) },
            isPlaceholder = placeholder,
            emoji = folder?.coverEmoji?.takeIf { url == null && it.isNotBlank() },
            watched = watched,
            inLibrary = saved,
            overlayText = showIdentity && logo == null || url == null && folder?.coverEmoji.isNullOrBlank() && !placeholder
        )
    }

    private fun continueWatching(item: ModernCarouselItem, source: ContinueWatchingItem): CinemaCard {
        val w = style.continueWatchingWidth.px()
        val h = style.continueWatchingHeight.px()
        val posterArt = style.continueWatchingStyle == ContinueWatchingCardStyle.POSTER
        val thumbnails = continueWatchingUsesEpisodeThumbnails(style.continueWatchingStyle, style.episodeThumbnails)
        val url = continueWatchingImageModel(source, thumbnails, posterArt)
        val next = (source as? ContinueWatchingItem.NextUp)?.info
        val progress = (source as? ContinueWatchingItem.InProgress)?.progress?.progressPercentage
        return CinemaCard(
            key = item.key,
            title = item.title,
            width = w.toFloat(),
            height = h.toFloat(),
            art = url?.let {
                ArtKey(
                    url = it, width = w, height = h,
                    blur = continueWatchingShouldBlur(source, style.blurUnwatchedEpisodes, thumbnails, posterArt),
                    fallbackUrl = when (source) {
                        is ContinueWatchingItem.InProgress -> source.originalPoster
                        is ContinueWatchingItem.NextUp -> source.originalPoster
                    }
                )
            },
            logo = null,
            isPlaceholder = false,
            badge = item.heroPreview.secondaryHighlightText,
            badgeColor = when {
                next?.isPremiere == true -> CwPremiereBadgeColor.toArgb()
                next?.isNewSeasonRelease == true -> CwNewSeasonBadgeColor.toArgb()
                next?.isReleaseAlert == true -> 0xFF1D4ED8.toInt()
                else -> 0xB3000000.toInt()
            },
            caption = item.heroPreview.contentTypeText,
            progress = progress ?: -1f,
            overlayText = true
        )
    }
}
