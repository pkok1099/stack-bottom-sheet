package com.onlasdan.sheetstack

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.CancellationException

/**
 * Renders [content] with the sheets in [state] stacked over it.
 *
 * Only the top sheet dims the background (a single scrim), and only
 * when it is modal; each lower sheet peeks above the one covering it,
 * lifted by [SheetConfig.peekOffsetPerLevel] and inset by
 * [SheetConfig.peekInsetPerLevel] per level, spring-animated. Sheets
 * rise above the keyboard.
 */
@Composable
fun SheetStackHost(
    state: SheetStackState,
    modifier: Modifier = Modifier,
    config: SheetConfig = SheetConfig(),
    content: @Composable () -> Unit,
) {
    val entries = state.entries
    val top = state.topEntry
    val visualTop = entries.lastOrNull()
    val dismissingModalTop = visualTop?.isDismissing == true && visualTop.options.modal
    val scrimOwner = sheetScrimOwner(entries)
    val topModalIndex = entries.indexOfLast { !it.isDismissing && it.options.modal }

    val unrenderedDismissingCount = entries.count { it.isDismissing && !it.hasRendered }
    LaunchedEffect(unrenderedDismissingCount) {
        if (unrenderedDismissingCount > 0) {
            state.removeUnrenderedDismissingEntries()
        }
    }

    var hostOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { hostOriginInRoot = it.positionInRoot() },
    ) {
        val baseSemanticsMod = if (scrimOwner != null) Modifier.clearAndSetSemantics {} else Modifier
        Box(Modifier.fillMaxSize().then(baseSemanticsMod)) {
            content()
        }
        entries.forEachIndexed { index, entry ->
            SheetStackEntryItem(
                state = state,
                entry = entry,
                index = index,
                entries = entries,
                top = top,
                topModalIndex = topModalIndex,
                dismissingModalTop = dismissingModalTop,
                scrimOwner = scrimOwner,
                hostOriginInRoot = hostOriginInRoot,
                config = config,
            )
        }
    }

    SheetStackBackHandler(
        state = state,
        config = config,
        top = top,
        dismissingModalTop = dismissingModalTop,
    )
}

@Composable
private fun SheetStackEntryItem(
    state: SheetStackState,
    entry: SheetEntry,
    index: Int,
    entries: List<SheetEntry>,
    top: SheetEntry?,
    topModalIndex: Int,
    dismissingModalTop: Boolean,
    scrimOwner: SheetEntry?,
    hostOriginInRoot: Offset,
    config: SheetConfig,
) {
    val depthFromTop =
        if (entry.isDismissing) {
            0
        } else {
            entries.drop(index + 1).count { !it.isDismissing }
        }
    val isTop = !entry.isDismissing && depthFromTop == 0
    val interactive =
        !entry.isDismissing &&
            !dismissingModalTop &&
            (isTop || (top?.options?.modal == false && index >= topModalIndex))
    val isScrimOwner = entry === scrimOwner
    val morphOrigin =
        entry.morphOrigin?.let { origin ->
            SheetMorphOrigin(origin.rect.translate(-hostOriginInRoot))
        }
    key(entry.id) {
        SideEffect { entry.hasRendered = true }
        StackBottomSheet(
            visible = !entry.isDismissing,
            onDismiss = { state.dismiss(entry) },
            config = config,
            interactive = interactive,
            animateIn = entry.animateIn,
            scrimAlpha = if (isScrimOwner) 1f else 0f,
            peekOffset = config.peekOffsetPerLevel * depthFromTop,
            horizontalInset = config.peekInsetPerLevel * depthFromTop,
            requestFocus = isTop && entry.options.modal && config.requestFocusOnOpen && !dismissingModalTop,
            onDismissed = { state.remove(entry) },
            options = entry.options,
            morphOrigin = morphOrigin,
            showScrim = isScrimOwner,
            detentRequestSeq = entry.detentRequestSeq,
            detentRequestIndex = entry.detentRequestIndex,
            onHeightStateChanged = { entry.heightState = it },
            canDismiss = { entry.confirmDismiss?.invoke() != false },
            onDetentChanged = entry.onDetentChanged,
            onDragStart = entry.onDragStart,
            onDragEnd = entry.onDragEnd,
            predictiveBackProgress = if (isTop && entry.options.modal) entry.predictiveBackProgress else 0f,
            content = entry.content,
        )
    }
}

@Composable
private fun SheetStackBackHandler(
    state: SheetStackState,
    config: SheetConfig,
    top: SheetEntry?,
    dismissingModalTop: Boolean,
) {
    val enabled = config.closeOnBackPress && (top?.options?.modal == true || dismissingModalTop)
    PredictiveBackHandler(enabled = enabled) { progress ->
        val entry = state.topEntry
        if (entry == null || !entry.options.modal || dismissingModalTop) {
            progress.collect { }
            return@PredictiveBackHandler
        }
        try {
            progress.collect { backEvent ->
                entry.predictiveBackProgress = sanitizeUnitProgress(backEvent.progress)
            }
            if (entry.isDismissing || state.topEntry !== entry) {
                return@PredictiveBackHandler
            }
            when (
                sheetBackAction(
                    modal = entry.options.modal,
                    expandedAboveInitial = entry.heightState?.isExpandedAboveInitial == true,
                    closeOnBackPress = config.closeOnBackPress,
                )
            ) {
                SheetBackAction.CollapseToInitial -> entry.animateToDetent(entry.options.initialDetentIndex)
                SheetBackAction.Pop -> state.dismiss(entry)
                SheetBackAction.Ignore -> Unit
            }
        } catch (_: CancellationException) {
            // Back gesture cancelled; reset visual feedback below.
        } finally {
            entry.predictiveBackProgress = 0f
        }
    }
}

/**
 * The sheet that owns the visible scrim, if any. A dismissing modal on
 * top keeps blocking/dimming until it leaves composition; when a
 * non-modal sheet is on top, only a modal sheet directly beneath a
 * dismissing non-modal one can own the scrim.
 */
internal fun sheetScrimOwner(entries: List<SheetEntry>): SheetEntry? {
    val visualTop = entries.lastOrNull()
    val logicalTop = entries.lastOrNull { !it.isDismissing }
    return when {
        visualTop?.options?.modal == true -> visualTop
        logicalTop?.options?.modal == true -> logicalTop
        else -> null
    }
}

/**
 * Drops entries that were dismissed before they ever rendered; they have
 * no close spring to play and would otherwise stay in the stack forever.
 */
internal fun SheetStackState.removeUnrenderedDismissingEntries() {
    entries
        .filter { it.isDismissing && !it.hasRendered }
        .forEach(::remove)
}
