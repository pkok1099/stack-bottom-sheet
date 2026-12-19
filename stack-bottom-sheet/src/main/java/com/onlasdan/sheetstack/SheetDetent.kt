package com.onlasdan.sheetstack

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * One resting height ("detent") of a sheet.
 *
 * A sheet with a single [WrapContent] detent is the classic wrap-content
 * sheet: it sizes to its content and the handle drag only dismisses.
 * Giving a sheet two or more detents — or a single fixed/fraction
 * detent — makes it expandable/flexible: the handle (and optionally
 * nested scrolling) moves the sheet height continuously between
 * detents, and releasing springs to the nearest detent, or dismisses
 * when dragged below the lowest detent past the dismiss threshold.
 *
 * Detents should be listed smallest first; [SheetOptions.initialDetentIndex]
 * and [SheetHeightState.nearestDetentIndex] refer to positions in that
 * list. Resolution coerces every detent into the available height, so a
 * fixed detent taller than the screen simply becomes full height.
 */
sealed interface SheetDetent {
    /** Height as a fraction (0, 1] of the available height (host height
     *  minus the keyboard inset). E.g. `Fraction(0.92f)` leaves a small
     *  gap at the top. */
    data class Fraction(
        val fraction: Float,
    ) : SheetDetent {
        init {
            require(fraction > 0f && fraction <= 1f) {
                "SheetDetent.Fraction must be within (0, 1], was $fraction"
            }
        }
    }

    /** Height fixed in dp, coerced to the available height. */
    data class Fixed(
        val height: Dp,
    ) : SheetDetent {
        init {
            require(height > 0.dp && height.value.isFinite()) {
                "SheetDetent.Fixed height must be positive and finite"
            }
        }
    }

    /**
     * Height of the sheet's natural (unconstrained) content. As the only
     * detent this is the classic wrap-content sheet. Mixed with other
     * detents it resolves to the measured natural content height; such
     * content must not rely on `weight`/`fillMaxHeight` for its natural
     * measurement (use fraction/fixed detents for scrollable content).
     */
    data object WrapContent : SheetDetent
}

/**
 * Per-sheet behaviour, passed to [SheetStackState.push] or
 * [StackBottomSheet]. Styling and spring values stay in [SheetConfig],
 * which is shared by the whole stack; this is what varies per sheet.
 */
data class SheetOptions(
    /** Resting heights, smallest first. Default: classic wrap-content. */
    val detents: List<SheetDetent> = listOf(SheetDetent.WrapContent),
    /** Index into [detents] the sheet opens at. Back press collapses
     *  back to this detent before popping (modal sheets). */
    val initialDetentIndex: Int = 0,
    /**
     * Modal sheets dim and block the content behind them (scrim), steal
     * focus, leave covered content out of the accessibility tree, and
     * consume back press. A non-modal sheet (`modal = false`) is a
     * persistent sheet: no scrim, the content behind it stays
     * interactive and in the accessibility tree, focus is not stolen,
     * and back press is NOT consumed by the sheet (it belongs to the
     * underlying UI). Dismiss it via its handle or programmatically.
     */
    val modal: Boolean = true,
    /**
     * Opt-in nested scrolling for expandable/flexible sheets: scrollable
     * content cooperates with the sheet — scrolling up expands the sheet
     * to its highest detent before the content scrolls, and dragging
     * down while the content is at its top collapses/dismisses the
     * sheet. Off by default, preserving the convention that the sheet
     * body never drags the sheet; a no-op for a single wrap-content
     * detent.
     */
    val nestedScroll: Boolean = false,
    /** Automatically expands a flexible sheet to its highest detent when
     *  the software keyboard (IME) opens so text inputs are not cramped. */
    val autoExpandOnIme: Boolean = false,
    /** When the software keyboard (IME) is visible and the user drags the
     *  handle downward, hides the keyboard first instead of immediately
     *  collapsing or dismissing the sheet. */
    val hideImeOnDragDown: Boolean = false,
    /**
     * Opt-in full-surface drag-to-dismiss (Instagram-comments style):
     * enables continuous nested-scroll handoff for both wrap-content and
     * multi-detent sheets, applies rubber-band resistance when dragging
     * below the lowest detent, and adds a non-consuming fallback drag on
     * unconsumed body surface areas (never stealing from multiline
     * TextField selection or scrollable lists). Release uses the exact
     * same dismiss path and `confirmDismiss` veto as the handle.
     */
    val dragAnywhereToDismiss: Boolean = false,
) {
    init {
        require(detents.isNotEmpty()) { "SheetOptions.detents must not be empty" }
        require(initialDetentIndex in detents.indices) {
            "initialDetentIndex $initialDetentIndex out of range for ${detents.size} detents"
        }
    }

    /** True when the sheet height is driven by detents rather than by
     *  wrapping its content: more than one detent, or a single
     *  fraction/fixed detent. */
    val isFlexible: Boolean
        get() = detents.size > 1 || detents.single() !is SheetDetent.WrapContent

    companion object {
        /** Classic wrap-content modal sheet (the default). */
        val WrapContent: SheetOptions = SheetOptions()

        /** Segmented flexible sheet, e.g. `segmented(0.3f, 0.6f, 0.92f)`. */
        fun segmented(
            vararg fractions: Float,
            initialDetentIndex: Int = 0,
            modal: Boolean = true,
            nestedScroll: Boolean = false,
        ): SheetOptions =
            SheetOptions(
                detents = fractions.map { SheetDetent.Fraction(it) },
                initialDetentIndex = initialDetentIndex,
                modal = modal,
                nestedScroll = nestedScroll,
            )

        /** Single fixed-height sheet coerced to the available height. */
        fun fixed(
            height: Dp,
            modal: Boolean = true,
            nestedScroll: Boolean = false,
        ): SheetOptions =
            SheetOptions(
                detents = listOf(SheetDetent.Fixed(height)),
                initialDetentIndex = 0,
                modal = modal,
                nestedScroll = nestedScroll,
            )

        /** Full-height sheet (100% of available height above the keyboard). */
        fun fullScreen(
            modal: Boolean = true,
            nestedScroll: Boolean = false,
        ): SheetOptions =
            SheetOptions(
                detents = listOf(SheetDetent.Fraction(1f)),
                initialDetentIndex = 0,
                modal = modal,
                nestedScroll = nestedScroll,
            )

        private const val HALF_DETENT_FRACTION = 0.5f
        private const val FULL_DETENT_FRACTION = 0.92f

        /** Common two-detent sheet at 50% and 92% of available height. */
        fun halfAndFull(
            initialExpanded: Boolean = false,
            modal: Boolean = true,
            nestedScroll: Boolean = false,
        ): SheetOptions =
            SheetOptions(
                detents =
                    listOf(
                        SheetDetent.Fraction(HALF_DETENT_FRACTION),
                        SheetDetent.Fraction(FULL_DETENT_FRACTION),
                    ),
                initialDetentIndex = if (initialExpanded) 1 else 0,
                modal = modal,
                nestedScroll = nestedScroll,
            )
    }
}

/**
 * Live sheet height, handed to sheet content on every frame of a drag or
 * spring so the layout can interpolate with the height (poster scales,
 * title grows, text reveals) instead of jumping between detents.
 *
 * [progress] runs 0 at the lowest detent to 1 at the highest (0 when
 * there is a single detent). [segmentProgress] and [lowerDetentIndex]
 * locate the height between adjacent detents for segmented layouts.
 */
data class SheetHeightState(
    /** Current sheet height, including handle and bottom padding. */
    val currentHeight: Dp,
    /** Height the detent fractions resolve against (host minus IME). */
    val availableHeight: Dp,
    /** [currentHeight] as a fraction of [availableHeight], 0..1. */
    val fraction: Float,
    /** 0 at the lowest detent, 1 at the highest; 0 for a single detent. */
    val progress: Float,
    /** Index of the detent at or below the current height. */
    val lowerDetentIndex: Int,
    /** 0..1 between [lowerDetentIndex] and the next detent up. */
    val segmentProgress: Float,
    /** Index of the detent nearest the current height. */
    val nearestDetentIndex: Int,
    /** Resolved detent heights, in [SheetOptions.detents] order. */
    val detentHeights: List<Dp>,
    /** True while the height is above the initial detent (back press
     *  collapses to the initial detent instead of popping). */
    val isExpandedAboveInitial: Boolean,
) {
    /** Interpolates [start]..[end] by [progress]; for sizes/alphas. */
    fun lerp(
        start: Float,
        end: Float,
    ): Float = start + (end - start) * progress

    /** Interpolates [start]..[end] by [progress]; for dp sizes. */
    fun lerp(
        start: Dp,
        end: Dp,
    ): Dp = start + (end - start) * progress
}

/** Outcome of releasing a height drag/fling. */
internal sealed interface DetentSnap {
    /** Spring to the detent at [index] in the detents list. */
    data class ToDetent(
        val index: Int,
    ) : DetentSnap

    /** Dragged/flung below the lowest detent: dismiss the sheet. */
    data object Dismiss : DetentSnap
}

/**
 * Pure detent arithmetic, kept free of Compose so it is unit-testable.
 * All heights/velocities are plain floats in one consistent unit
 * (dp in tests, px at runtime); height velocity is positive when the
 * sheet is growing (finger moving up).
 */
internal object DetentMath {
    /** Resolves [detents] against [availableHeight]; [wrapContentHeight]
     *  is the measured natural content height for [SheetDetent.WrapContent].
     *  Every result is coerced into 0..[availableHeight]. Order is the
     *  caller's order. [fixedScale] converts fixed dp detents into the
     *  caller's unit (density when working in px, 1 in dp). */
    fun resolve(
        detents: List<SheetDetent>,
        availableHeight: Float,
        wrapContentHeight: Float,
        fixedScale: Float = 1f,
    ): List<Float> {
        val safeAvailable =
            if (availableHeight.isFinite()) {
                availableHeight.coerceAtLeast(0f)
            } else {
                0f
            }
        val safeWrap = if (wrapContentHeight.isFinite()) wrapContentHeight else 0f
        val safeScale = if (fixedScale.isFinite()) fixedScale.coerceAtLeast(0f) else 1f
        return detents.map { detent ->
            val raw =
                when (detent) {
                    is SheetDetent.Fraction -> detent.fraction * safeAvailable
                    is SheetDetent.Fixed -> detent.height.value * safeScale
                    SheetDetent.WrapContent -> safeWrap
                }
            if (raw.isFinite()) raw.coerceIn(0f, safeAvailable) else 0f
        }
    }

    /** 0 at the lowest resolved detent, 1 at the highest; 0 when all
     *  detents resolve to the same height. */
    fun progress(
        height: Float,
        resolved: List<Float>,
    ): Float {
        if (resolved.isEmpty() || !height.isFinite()) return 0f
        val low = resolved.min()
        val high = resolved.max()
        return if (low.isFinite() && high.isFinite() && high > low) {
            ((height - low) / (high - low)).coerceIn(0f, 1f)
        } else {
            0f
        }
    }

    /** Index of the resolved detent nearest [height]; ties go to the
     *  lower detent. */
    fun nearestIndex(
        height: Float,
        resolved: List<Float>,
    ): Int =
        resolved.indices.minWithOrNull(
            compareBy<Int>({ abs(resolved[it] - height) }, { resolved[it] }),
        ) ?: 0

    /** (lower detent index, 0..1 progress to the next detent up) for
     *  [height]. Below the lowest detent this is (lowest, 0); at/above
     *  the highest it is (highest, 1) when there are several detents. */
    fun segment(
        height: Float,
        resolved: List<Float>,
    ): Pair<Int, Float> {
        if (resolved.isEmpty()) return 0 to 0f
        val sorted = resolved.indices.sortedBy { resolved[it] }
        val result =
            when {
                !height.isFinite() || sorted.size == 1 || height <= resolved[sorted.first()] ->
                    sorted.first() to 0f
                height >= resolved[sorted.last()] ->
                    sorted[sorted.lastIndex - 1] to 1f
                else -> findSegment(height, resolved, sorted)
            }
        return result
    }

    private fun findSegment(
        height: Float,
        resolved: List<Float>,
        sorted: List<Int>,
    ): Pair<Int, Float> {
        val upperIdx = (1..sorted.lastIndex).firstOrNull { height <= resolved[sorted[it]] } ?: sorted.lastIndex
        val lower = sorted[upperIdx - 1]
        val upper = sorted[upperIdx]
        val span = resolved[upper] - resolved[lower]
        val p = if (span <= 0f) 1f else (height - resolved[lower]) / span
        return lower to p.coerceIn(0f, 1f)
    }

    /**
     * Where a released drag/fling lands.
     *
     * Dismissal only happens from below the lowest detent: dragged
     * further than [dismissDistance] under it, or dragged at least
     * [dismissFlingMinDistance] under it and released with a downward
     * height velocity beyond [dismissFlingVelocity]. The minimum
     * distance keeps a short, quick nudge at the lowest detent —
     * whose measured velocity easily exceeds the fling threshold —
     * from dismissing; it springs back instead. A fast
     * fling between detents moves one detent in the fling direction
     * from the current position; anything else springs to the nearest
     * detent. [dismissDistance] is precomputed by the caller from the
     * config thresholds (fraction of the lowest detent vs fixed dp,
     * whichever is reached first).
     */
    fun snap(
        height: Float,
        heightVelocity: Float,
        resolved: List<Float>,
        dismissDistance: Float,
        flingVelocity: Float,
        dismissFlingVelocity: Float = flingVelocity,
        dismissFlingMinDistance: Float = 0f,
    ): DetentSnap {
        if (resolved.isEmpty()) return DetentSnap.ToDetent(0)
        val safeHeight = if (height.isFinite()) height else 0f
        val safeVelocity = if (heightVelocity.isFinite()) heightVelocity else 0f
        val lowest = resolved.min()
        val dismissedByDistance = safeHeight < lowest - dismissDistance
        val dismissedByFling =
            safeHeight < lowest - dismissFlingMinDistance && safeVelocity < -dismissFlingVelocity
        return when {
            dismissedByDistance || dismissedByFling -> DetentSnap.Dismiss
            abs(safeVelocity) > flingVelocity -> DetentSnap.ToDetent(flingTarget(safeHeight, safeVelocity, resolved))
            else -> DetentSnap.ToDetent(nearestIndex(safeHeight, resolved))
        }
    }

    private fun flingTarget(
        height: Float,
        velocity: Float,
        resolved: List<Float>,
    ): Int {
        val sorted = resolved.indices.sortedBy { resolved[it] }
        return if (velocity > 0f) {
            sorted.firstOrNull { resolved[it] > height + EPSILON } ?: sorted.last()
        } else {
            sorted.lastOrNull { resolved[it] < height - EPSILON } ?: sorted.first()
        }
    }

    private const val EPSILON = 1f
}

/**
 * Pure dismiss decision for releasing a handle drag on a classic
 * wrap-content sheet. All values in one consistent unit (px at
 * runtime, dp in tests); [dragDistance] and [velocity] are positive
 * downward.
 *
 * Dismisses when the drag passed the distance threshold — the
 * fraction of sheet height or the fixed distance, whichever is
 * reached first — or when it travelled at least
 * [minFlingDistance] and was released faster than [flingVelocity].
 * A shorter drag always snaps back, however fast it was released:
 * a quick nudge of a few dp measures well over typical fling
 * thresholds and must not dismiss.
 */
internal fun shouldDismissLegacyDrag(
    dragDistance: Float,
    sheetHeight: Float,
    velocity: Float,
    thresholdFraction: Float,
    thresholdDistance: Float,
    flingVelocity: Float,
    minFlingDistance: Float,
): Boolean {
    val validBounds = sheetHeight.isFinite() && sheetHeight > 0f && dragDistance.isFinite()
    if (!validBounds) return false
    val safeVelocity = if (velocity.isFinite()) velocity else 0f
    val distanceThreshold = minOf(sheetHeight * thresholdFraction, thresholdDistance)
    return dragDistance > distanceThreshold || (dragDistance > minFlingDistance && safeVelocity > flingVelocity)
}

/** What back press does to the top sheet; see [SheetOptions.modal]. */
internal enum class SheetBackAction { CollapseToInitial, Pop, Ignore }

/**
 * Back-press rule: only a modal top sheet consumes back press. Expanded
 * above its initial detent it first collapses back to that detent; at
 * (or below) the initial detent it pops. A non-modal top sheet never
 * consumes back press — it belongs to the underlying UI.
 */
internal fun sheetBackAction(
    modal: Boolean,
    expandedAboveInitial: Boolean,
    closeOnBackPress: Boolean,
): SheetBackAction =
    when {
        !closeOnBackPress || !modal -> SheetBackAction.Ignore
        expandedAboveInitial -> SheetBackAction.CollapseToInitial
        else -> SheetBackAction.Pop
    }

/** Sanitizes a 0..1 progress float, mapping NaN/Infinity to 0. */
internal fun sanitizeUnitProgress(progress: Float): Float = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

private const val PREDICTIVE_BACK_SCALE_REDUCTION = 0.06f
private const val PREDICTIVE_BACK_TRANSLATION_DP = 28f
private const val PREDICTIVE_BACK_SCRIM_REDUCTION = 0.35f

/** Scale factor applied to a modal sheet during a predictive-back swipe. */
internal fun predictiveBackScale(progress: Float): Float {
    val p = sanitizeUnitProgress(progress)
    return 1f - PREDICTIVE_BACK_SCALE_REDUCTION * p
}

/** Vertical translation (dp, positive downward) during a predictive-back swipe. */
internal fun predictiveBackTranslationDp(progress: Float): Float {
    val p = sanitizeUnitProgress(progress)
    return PREDICTIVE_BACK_TRANSLATION_DP * p
}

/** Scrim alpha multiplier during a predictive-back swipe. */
internal fun predictiveBackScrimFactor(progress: Float): Float {
    val p = sanitizeUnitProgress(progress)
    return 1f - PREDICTIVE_BACK_SCRIM_REDUCTION * p
}

/** Pure decision for whether a downward handle drag should dismiss the
 *  software keyboard first before moving/dismissing the sheet. */
internal fun shouldHideImeBeforeDrag(
    hideImeOnDragDown: Boolean,
    imeVisible: Boolean,
    alreadyHidThisDrag: Boolean,
    downwardDragPx: Float,
    thresholdPx: Float,
): Boolean =
    hideImeOnDragDown &&
        imeVisible &&
        !alreadyHidThisDrag &&
        downwardDragPx > thresholdPx

/** Shared rubber-band factor when pulling past a detent boundary. */
internal const val SHEET_RUBBER_BAND_FACTOR = 0.35f

/**
 * Applies a downward scroll delta [deltaDown] to [currentHeight].
 * Tracks 1:1 above [lowestHeight] and applies [rubberBandFactor]
 * resistance below [lowestHeight], never dropping below 0.
 */
internal fun applyFlexibleDownDrag(
    currentHeight: Float,
    deltaDown: Float,
    lowestHeight: Float,
    rubberBandFactor: Float = SHEET_RUBBER_BAND_FACTOR,
): Float {
    val valid = currentHeight.isFinite() && deltaDown.isFinite() && deltaDown > 0f
    if (!valid) return if (currentHeight.isFinite()) currentHeight.coerceAtLeast(0f) else 0f
    val safeLowest = if (lowestHeight.isFinite()) lowestHeight.coerceAtLeast(0f) else 0f
    return if (currentHeight > safeLowest) {
        val aboveRoom = currentHeight - safeLowest
        if (deltaDown <= aboveRoom) {
            currentHeight - deltaDown
        } else {
            val remainder = deltaDown - aboveRoom
            (safeLowest - remainder * rubberBandFactor).coerceAtLeast(0f)
        }
    } else {
        (currentHeight - deltaDown * rubberBandFactor).coerceAtLeast(0f)
    }
}

/**
 * Applies a downward drag delta [deltaDown] to a wrap-content sheet's
 * [currentDragPx] using [rubberBandFactor] resistance, clamped to
 * `0..maxHeight`.
 */
internal fun applyLegacyDownDrag(
    currentDragPx: Float,
    deltaDown: Float,
    maxHeight: Float,
    rubberBandFactor: Float = SHEET_RUBBER_BAND_FACTOR,
): Float {
    val safeDrag = if (currentDragPx.isFinite()) currentDragPx.coerceAtLeast(0f) else 0f
    val safeMax = if (maxHeight.isFinite()) maxHeight.coerceAtLeast(0f) else 0f
    if (!deltaDown.isFinite() || deltaDown == 0f) return safeDrag.coerceIn(0f, safeMax)
    val proposed = safeDrag + deltaDown * rubberBandFactor
    return proposed.coerceIn(0f, safeMax)
}
