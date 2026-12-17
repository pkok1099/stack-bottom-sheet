package com.onlasdan.sheetstack

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Renders [content] with the sheets in [state] stacked over it.
 *
 * Only the top sheet dims the background (a single scrim), and only
 * when it is modal; each lower sheet peeks above the one covering it,
 * lifted by [SheetConfig.peekOffsetPerLevel] and inset by
 * [SheetConfig.peekInsetPerLevel] per level, spring-animated. Sheets
 * rise above the keyboard.
 *
 * Interactivity: a modal top sheet is the only interactive sheet and
 * the base content leaves the accessibility tree while it is open. A
 * non-modal top sheet ([SheetOptions.modal] = false) renders no scrim:
 * the base content and every sheet down to the topmost modal sheet
 * stay interactive and in the accessibility tree, and focus is not
 * stolen. Stack order is push order either way; peek/inset apply per
 * level regardless of modality.
 *
 * Back press (unless disabled in [config]): only a modal top sheet
 * consumes it. Expanded above its initial detent, back first collapses
 * it to that detent; at or below the initial detent, back pops it. A
 * non-modal top sheet never consumes back press — it belongs to the
 * underlying UI, which must therefore keep its own back handling
 * enabled while a non-modal sheet is open (see
 * [SheetStackState.isTopModal]). Scrim tap always dismisses the modal
 * top sheet entirely, expanded or not.
 *
 * Place the host at the root of the screen (or activity) so sheets cover
 * everything they should, including bottom navigation. Anything that
 * must stay above sheets belongs outside the host. Morph origins are
 * captured in root coordinates and converted to host coordinates here,
 * so the host need not sit exactly at the root origin.
 *
 * Dismissed sheets stay composed until their close spring settles, then
 * the host removes them from [state]; [SheetStackState.depth] already
 * excludes them while they animate out.
 */
@Composable
fun SheetStackHost(
    state: SheetStackState,
    modifier: Modifier = Modifier,
    config: SheetConfig = SheetConfig(),
    content: @Composable () -> Unit,
) {
    val top = state.topEntry
    BackHandler(
        enabled = config.closeOnBackPress && top != null && top.options.modal,
    ) {
        val entry = state.topEntry ?: return@BackHandler
        when (
            sheetBackAction(
                modal = entry.options.modal,
                expandedAboveInitial =
                entry.heightState?.isExpandedAboveInitial == true,
                closeOnBackPress = config.closeOnBackPress,
            )
        ) {
            SheetBackAction.CollapseToInitial ->
                entry.animateToDetent(entry.options.initialDetentIndex)
            SheetBackAction.Pop -> state.pop()
            SheetBackAction.Ignore -> Unit
        }
    }
    var hostOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { hostOriginInRoot = it.positionInRoot() },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (state.isTopModal) {
                        // Modal top sheet: covered content leaves the
                        // a11y tree. A non-modal top sheet leaves it in.
                        Modifier.clearAndSetSemantics {}
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
        val entries = state.entries
        // Index of the topmost modal sheet; sheets at/above it are
        // interactive when the top sheet is non-modal.
        val topModalIndex = entries.indexOfLast {
            !it.isDismissing && it.options.modal
        }
        entries.forEachIndexed { index, entry ->
            // Levels above this sheet that are still logically open.
            // A dismissing sheet peeks nowhere and dims nothing extra:
            // the sheet under it is already becoming the top.
            val depthFromTop = if (entry.isDismissing) {
                0
            } else {
                entries.drop(index + 1).count { !it.isDismissing }
            }
            val isTop = !entry.isDismissing && depthFromTop == 0
            // Modal top: only it is interactive. Non-modal top: it and
            // everything down to the topmost modal sheet are.
            val interactive = !entry.isDismissing &&
                (isTop || (top?.options?.modal == false && index >= topModalIndex))
            val morphOrigin = entry.morphOrigin?.let { origin ->
                SheetMorphOrigin(origin.rect.translate(-hostOriginInRoot))
            }
            key(entry.id) {
                StackBottomSheet(
                    visible = !entry.isDismissing,
                    onDismiss = { state.dismiss(entry) },
                    config = config,
                    interactive = interactive,
                    animateIn = entry.animateIn,
                    scrimAlpha = if (isTop && entry.options.modal) 1f else 0f,
                    peekOffset = config.peekOffsetPerLevel * depthFromTop,
                    horizontalInset = config.peekInsetPerLevel * depthFromTop,
                    requestFocus = isTop && entry.options.modal &&
                        config.requestFocusOnOpen,
                    onDismissed = { state.remove(entry) },
                    options = entry.options,
                    morphOrigin = morphOrigin,
                    showScrim = isTop && entry.options.modal,
                    detentRequestSeq = entry.detentRequestSeq,
                    detentRequestIndex = entry.detentRequestIndex,
                    onHeightStateChanged = { entry.heightState = it },
                    content = entry.content,
                )
            }
        }
    }
}
