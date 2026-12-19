package com.onlasdan.sheetstack

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A single bottom sheet. For stacking, prefer [SheetStackHost] with a
 * [SheetStackState]; this composable is the building block it renders,
 * exposed for callers that drive visibility themselves.
 *
 * Conventions (see [SheetConfig]): closes ONLY via tap outside (scrim) or
 * the handle (drag down past the threshold or fling, or tap the handle),
 * subject to the config's close flags; there is no close button and no
 * swipe-anywhere-to-dismiss on the sheet body. The handle drag follows
 * the finger 1:1; on release the finger's velocity is inherited by the
 * spring, whether snapping back under the threshold or dismissing past
 * it. Closing rides a softer spring than opening. Scrim alpha follows
 * the sheet's own offset progress, never an independent timer. The sheet
 * rises above the keyboard via imePadding.
 *
 * [options] selects the per-sheet behaviour. The default single
 * wrap-content detent is the classic sheet above. Several detents (or
 * one fraction/fixed detent) make the sheet expandable/flexible: the
 * handle moves the height continuously, release springs critically
 * damped with inherited velocity to the nearest detent (one detent in
 * the fling direction on a fast fling), and dragging below the lowest
 * detent past the dismiss threshold/fling dismisses. Content receives
 * the live [SheetHeightState] every frame so its layout can follow the
 * height. `options.modal = false` renders no scrim and leaves the
 * content behind interactive; `options.nestedScroll = true` lets
 * scrollable content cooperate with the height (expand before
 * scrolling up, collapse when dragging down at the content top).
 *
 * [morphOrigin] opts into a container transform: the sheet's bounds and
 * corner shape spring from the tapped element's rect to the sheet rect
 * (content crossfades/scales in), and dismissing reverses back into
 * the element. Null keeps the plain slide-up entrance.
 *
 * [onDismiss] must flip [visible] to false (or pop the stack entry);
 * the close spring then plays from the current position and velocity.
 * [onDismissed] fires once that spring has settled and the sheet has
 * left composition. A sheet composed already-[visible] starts open, so
 * static snapshots and restored state render the open sheet without an
 * entrance frame; pass [animateIn] to slide it in on first composition
 * instead (suppressed in inspection mode). Toggling [visible] always
 * animates, inheriting the current velocity if a spring is mid-flight.
 *
 * [interactive] = false makes scrim and handle inert and removes the
 * sheet from the semantics tree (lower stack sheets, dismissing sheets).
 * [peekOffset]/[horizontalInset] lift and inset the surface so a lower
 * sheet peeks above the one covering it; both spring to their targets.
 * [scrimAlpha] scales the scrim so only the top sheet of a stack dims
 * the background; [showScrim] = false renders no scrim at all (non-modal
 * sheets, or a modal sheet under a non-modal one). [requestFocus] moves
 * input focus to the sheet surface while it is visible and interactive.
 * [detentRequestSeq]/[detentRequestIndex] are how the host forwards
 * [SheetEntry.animateToDetent]; standalone callers can bump the sequence
 * themselves. [onHeightStateChanged] publishes the live height state.
 */
@Composable
fun StackBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    config: SheetConfig = SheetConfig(),
    interactive: Boolean = true,
    animateIn: Boolean = false,
    scrimAlpha: Float = 1f,
    peekOffset: Dp = 0.dp,
    horizontalInset: Dp = 0.dp,
    requestFocus: Boolean = false,
    onDismissed: (() -> Unit)? = null,
    options: SheetOptions = SheetOptions(),
    morphOrigin: SheetMorphOrigin? = null,
    showScrim: Boolean = options.modal,
    detentRequestSeq: Int = 0,
    detentRequestIndex: Int = options.initialDetentIndex,
    onHeightStateChanged: ((SheetHeightState) -> Unit)? = null,
    canDismiss: () -> Boolean = { true },
    onDetentChanged: ((index: Int) -> Unit)? = null,
    onDragStart: (() -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    predictiveBackProgress: Float = 0f,
    content: @Composable ColumnScope.(SheetHeightState) -> Unit,
) {
    StackBottomSheetImpl(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        config = config,
        interactive = interactive,
        animateIn = animateIn,
        scrimAlpha = scrimAlpha,
        peekOffset = peekOffset,
        horizontalInset = horizontalInset,
        requestFocus = requestFocus,
        onDismissed = onDismissed,
        options = options,
        morphOrigin = morphOrigin,
        showScrim = showScrim,
        detentRequestSeq = detentRequestSeq,
        detentRequestIndex = detentRequestIndex,
        onHeightStateChanged = onHeightStateChanged,
        canDismiss = canDismiss,
        onDetentChanged = onDetentChanged,
        onDragStart = onDragStart,
        onDragEnd = onDragEnd,
        predictiveBackProgress = predictiveBackProgress,
        morphProgressOverride = null,
        content = content,
    )
}

private const val TRANSFORM_PIVOT_CENTER_X = 0.5f

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun StackBottomSheetImpl(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    config: SheetConfig = SheetConfig(),
    interactive: Boolean = true,
    animateIn: Boolean = false,
    scrimAlpha: Float = 1f,
    peekOffset: Dp = 0.dp,
    horizontalInset: Dp = 0.dp,
    requestFocus: Boolean = false,
    onDismissed: (() -> Unit)? = null,
    options: SheetOptions = SheetOptions(),
    morphOrigin: SheetMorphOrigin? = null,
    showScrim: Boolean = options.modal,
    detentRequestSeq: Int = 0,
    detentRequestIndex: Int = options.initialDetentIndex,
    onHeightStateChanged: ((SheetHeightState) -> Unit)? = null,
    canDismiss: () -> Boolean = { true },
    onDetentChanged: ((index: Int) -> Unit)? = null,
    onDragStart: (() -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    predictiveBackProgress: Float = 0f,
    // Static morph frame for snapshots; null animates normally.
    morphProgressOverride: Float? = null,
    content: @Composable ColumnScope.(SheetHeightState) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    val currentCanDismiss by rememberUpdatedState(canDismiss)
    val currentOnDetentChanged by rememberUpdatedState(onDetentChanged)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentConfig by rememberUpdatedState(config)
    val currentOptions by rememberUpdatedState(options)
    val currentMorphOrigin by rememberUpdatedState(morphOrigin)
    val inspection = LocalInspectionMode.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val flexible = options.isFlexible
    val hasWrapDetent = options.detents.any { it is SheetDetent.WrapContent }

    // Legacy wrap-content sheet: fraction 0 = fully open, 1 = closed
    // (offset by sheet height). A morph sheet is positioned by its morph
    // rect while growing, so its legacy fraction already sits at open.
    val fraction =
        remember {
            Animatable(
                initialLegacyFraction(
                    visible = visible,
                    animateIn = animateIn,
                    inInspection = inspection,
                    hasMorph = morphOrigin != null,
                ),
            )
        }
    // Flexible sheet: height in px, mirrored synchronously in
    // currentHeightPx so drag/nested-scroll math never waits on the
    // animation coroutine.
    val heightAnim = remember { Animatable(0f) }
    var currentHeightPx by remember { mutableFloatStateOf(0f) }
    var heightInitialized by remember { mutableStateOf(false) }
    var settledDetentIndex by remember { mutableIntStateOf(options.initialDetentIndex) }
    var heightJob by remember { mutableStateOf<Job?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var nestedDragging by remember { mutableStateOf(false) }
    var prevFlexible by remember { mutableStateOf(flexible) }
    var prevImeVisible by remember { mutableStateOf(false) }
    var imeHiddenThisDrag by remember { mutableStateOf(false) }
    // Morph: 0 = origin element rect, 1 = sheet rect.
    val morph =
        remember {
            Animatable(
                morphProgressOverride
                    ?: run {
                        val shouldStartCollapsed = morphOrigin != null && visible && animateIn
                        if (shouldStartCollapsed && !inspection) 0f else 1f
                    },
            )
        }
    var rendered by remember { mutableStateOf(visible) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var contentNaturalPx by remember { mutableIntStateOf(0) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    // Finger velocity handed from a drag release to the close spring, so
    // dismissing keeps the fling instead of restarting from rest when
    // the parent flips `visible`. Fraction/second for the legacy sheet,
    // height px/second for a flexible sheet.
    var releaseVelocity by remember { mutableStateOf<Float?>(null) }
    var releaseHeightVelocity by remember { mutableStateOf<Float?>(null) }
    val focusRequester = remember { FocusRequester() }

    val openSpring: SpringSpec<Float> =
        spring(
            dampingRatio = config.dampingRatio,
            stiffness = config.openStiffness,
        )
    val closeSpring: SpringSpec<Float> =
        spring(
            dampingRatio = config.dampingRatio,
            stiffness = config.closeStiffness,
        )
    val peekSpring: SpringSpec<Dp> =
        spring(
            dampingRatio = config.dampingRatio,
            stiffness = config.peekStiffness,
        )
    val scrimSpring: SpringSpec<Float> =
        spring(
            dampingRatio = config.dampingRatio,
            stiffness = config.peekStiffness,
        )

    // Peek/inset and the scrim level spring to their targets. On first
    // composition they start at the target, keeping snapshots settled.
    val peek by animateDpAsState(peekOffset, peekSpring, label = "sheetPeek")
    val inset by animateDpAsState(horizontalInset, peekSpring, label = "sheetInset")
    val scrimLevel by animateFloatAsState(scrimAlpha, scrimSpring, label = "sheetScrimLevel")

    BoxWithConstraints(modifier.fillMaxSize()) {
        val hostWidthPx = constraints.maxWidth
        val hostHeightPx = constraints.maxHeight
        val rawImePx = WindowInsets.ime.getBottom(density)
        val imePx = if (config.applyImePadding) rawImePx else 0
        val currentRawImePx by rememberUpdatedState(rawImePx)
        val navBarPx =
            if (config.applyNavigationBarsPadding) {
                WindowInsets.navigationBars.getBottom(density)
            } else {
                0
            }
        // Detent fractions resolve against the height above the keyboard,
        // so a 0.92 detent leaves its gap even with the IME open.
        val availablePx = (hostHeightPx - imePx).coerceAtLeast(0)
        val chromePx =
            with(density) {
                (config.handleHeight + config.bottomPadding).roundToPx()
            } + navBarPx
        val wrapHeightPx = (contentNaturalPx + chromePx).toFloat()
        val resolvedPx: List<Float> =
            if (flexible) {
                DetentMath.resolve(
                    options.detents,
                    availablePx.toFloat(),
                    wrapHeightPx,
                    fixedScale = density.density,
                )
            } else {
                listOf(sheetHeightPx.toFloat())
            }
        val safeInitialIndex = options.initialDetentIndex.coerceIn(resolvedPx.indices)
        val initialHeightPx = resolvedPx[safeInitialIndex]
        val lowestPx = resolvedPx.min()
        val highestPx = resolvedPx.max()

        // First layout of a flexible sheet: settle at the initial detent
        // (snapshot/restored/morph), or at zero to spring up (animateIn).
        // Computed purely during composition so a settled sheet never
        // flashes at height 0, then committed inside SideEffect.
        val needsInitialSeed = flexible && !heightInitialized && availablePx > 0
        val seededHeightPx =
            if (needsInitialSeed) {
                val showImmediately = !animateIn || inspection || morphOrigin != null
                if (visible && showImmediately) {
                    initialHeightPx
                } else {
                    0f
                }
            } else {
                currentHeightPx
            }

        val morphProgress = morph.value.coerceIn(0f, 1f)
        val morphActive = morphOrigin != null && morphProgress < 0.999f
        val legacyProgress = fraction.value.coerceIn(0f, 1f)

        val displayHeightPx = if (needsInitialSeed) seededHeightPx else currentHeightPx
        val heightState =
            if (flexible) {
                val (lowerIndex, segmentProgress) =
                    DetentMath.segment(displayHeightPx, resolvedPx)
                SheetHeightState(
                    currentHeight = with(density) { displayHeightPx.toDp() },
                    availableHeight = with(density) { availablePx.toDp() },
                    fraction =
                        if (availablePx > 0) {
                            (displayHeightPx / availablePx).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                    progress = DetentMath.progress(displayHeightPx, resolvedPx),
                    lowerDetentIndex = lowerIndex,
                    segmentProgress = segmentProgress,
                    nearestDetentIndex = DetentMath.nearestIndex(displayHeightPx, resolvedPx),
                    detentHeights = resolvedPx.map { with(density) { it.toDp() } },
                    isExpandedAboveInitial = displayHeightPx > initialHeightPx + density.density,
                )
            } else {
                SheetHeightState(
                    currentHeight = with(density) { sheetHeightPx.toDp() },
                    availableHeight = with(density) { availablePx.toDp() },
                    fraction =
                        if (availablePx > 0) {
                            (sheetHeightPx.toFloat() / availablePx).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                    progress = 0f,
                    lowerDetentIndex = 0,
                    segmentProgress = 0f,
                    nearestDetentIndex = 0,
                    detentHeights = listOf(with(density) { sheetHeightPx.toDp() }),
                    isExpandedAboveInitial = false,
                )
            }
        SideEffect {
            if (needsInitialSeed) {
                currentHeightPx = seededHeightPx
                heightInitialized = true
            }
            val readyToReport = !flexible || heightInitialized || needsInitialSeed
            if (rendered && readyToReport) {
                onHeightStateChanged?.invoke(heightState)
            }
        }

        // Springs the flexible height to [targetPx], inheriting
        // [velocityPx] (height px/second) capped so a critically damped
        // spring cannot overshoot past the target: |v| <= omega * |dx|.
        fun animateHeight(
            targetPx: Float,
            velocityPx: Float,
            stiffness: Float,
        ): Job {
            heightJob?.cancel()
            val omega = sqrt(stiffness)
            val capped =
                if (targetPx >= currentHeightPx) {
                    velocityPx.coerceAtMost(omega * (targetPx - currentHeightPx))
                } else {
                    velocityPx.coerceAtLeast(-omega * (currentHeightPx - targetPx))
                }
            val job =
                scope.launch {
                    heightAnim.snapTo(currentHeightPx)
                    heightAnim.animateTo(
                        targetPx,
                        spring(dampingRatio = config.dampingRatio, stiffness = stiffness),
                        initialVelocity = capped,
                    ) { currentHeightPx = value }
                }
            heightJob = job
            return job
        }

        // Release of a height drag/fling: dismiss below the lowest
        // detent, else spring to the detent DetentMath picks.
        fun releaseHeightDrag(
            heightVelocityPx: Float,
            allowDismiss: Boolean = true,
        ) {
            val dismissDistance =
                minOf(
                    lowestPx * config.dismissThresholdFraction,
                    with(density) { config.dismissThreshold.toPx() },
                )
            when (
                val snap =
                    DetentMath.snap(
                        height = currentHeightPx,
                        heightVelocity = heightVelocityPx,
                        resolved = resolvedPx,
                        dismissDistance = dismissDistance,
                        flingVelocity =
                            with(density) {
                                config.detentFlingVelocityThreshold.toPx()
                            },
                        dismissFlingVelocity =
                            with(density) {
                                config.flingVelocityThreshold.toPx()
                            },
                        dismissFlingMinDistance =
                            with(density) {
                                config.minFlingDismissDistance.toPx()
                            },
                    )
            ) {
                is DetentSnap.ToDetent -> {
                    settledDetentIndex = snap.index
                    animateHeight(
                        resolvedPx[snap.index],
                        heightVelocityPx,
                        config.openStiffness,
                    )
                }
                DetentSnap.Dismiss -> {
                    if (allowDismiss && currentCanDismiss()) {
                        releaseHeightVelocity = heightVelocityPx
                        if (currentMorphOrigin == null) {
                            animateHeight(0f, heightVelocityPx, currentConfig.closeStiffness)
                        }
                        currentOnDismiss()
                    } else {
                        val lowestIndex = resolvedPx.indexOf(lowestPx)
                        settledDetentIndex = lowestIndex
                        animateHeight(lowestPx, heightVelocityPx, config.openStiffness)
                    }
                }
            }
        }

        LaunchedEffect(visible) {
            if (visible) {
                val firstShow = !rendered
                rendered = true
                if (morphOrigin != null && morphProgressOverride == null) {
                    // Grow out of the origin element; the height itself
                    // is already at its detent/wrap size.
                    if (firstShow) morph.snapTo(0f)
                    if (!flexible) fraction.snapTo(0f)
                    val needsSnapToInitial =
                        flexible && heightInitialized && abs(currentHeightPx - initialHeightPx) > 1f
                    if (needsSnapToInitial && heightJob?.isActive != true) {
                        animateHeight(initialHeightPx, 0f, config.openStiffness)
                    }
                    morph.animateTo(
                        1f,
                        openSpring,
                        initialVelocity = if (morph.isRunning) morph.velocity else 0f,
                    )
                } else if (flexible) {
                    if (heightInitialized &&
                        abs(currentHeightPx - initialHeightPx) > 1f
                    ) {
                        animateHeight(
                            initialHeightPx,
                            releaseHeightVelocity ?: heightAnim.velocity,
                            config.openStiffness,
                        ).join()
                        releaseHeightVelocity = null
                    }
                } else {
                    // Inherit the current velocity so reversing a close
                    // mid-flight stays physical instead of snapping.
                    fraction.animateTo(
                        0f,
                        openSpring,
                        initialVelocity =
                            if (fraction.isRunning) {
                                fraction.velocity
                            } else {
                                releaseVelocity ?: fraction.velocity
                            },
                    )
                    releaseVelocity = null
                }
            } else if (rendered) {
                if (morphOrigin != null && morphProgressOverride == null) {
                    // Reverse the container transform back into the
                    // origin element, softer close spring.
                    heightJob?.cancel()
                    morph.animateTo(
                        0f,
                        closeSpring,
                        initialVelocity = if (morph.isRunning) morph.velocity else 0f,
                    )
                } else if (flexible) {
                    animateHeight(
                        0f,
                        if (heightAnim.isRunning) {
                            heightAnim.velocity
                        } else {
                            releaseHeightVelocity ?: heightAnim.velocity
                        },
                        config.closeStiffness,
                    ).join()
                    releaseHeightVelocity = null
                } else {
                    fraction.animateTo(
                        1f,
                        closeSpring,
                        initialVelocity =
                            if (fraction.isRunning) {
                                fraction.velocity
                            } else {
                                releaseVelocity ?: fraction.velocity
                            },
                    )
                    releaseVelocity = null
                }
                if (!visible) {
                    rendered = false
                    currentOnDismissed?.invoke()
                }
            }
        }
        // Programmatic detent changes (SheetEntry.animateToDetent,
        // back-press collapse).
        LaunchedEffect(detentRequestSeq) {
            val canApplyDetentRequest = flexible && visible && heightInitialized
            if (detentRequestSeq > 0 && canApplyDetentRequest) {
                val safeIndex = detentRequestIndex.coerceIn(resolvedPx.indices)
                settledDetentIndex = safeIndex
                animateHeight(
                    resolvedPx[safeIndex],
                    heightAnim.velocity,
                    config.openStiffness,
                )
            }
        }
        // Available height / wrap measurement changed (rotation, IME,
        // content growth): a settled sheet follows its detent.
        // Dynamic SheetOptions transitions (e.g. wrap-content -> flexible
        // or detent list resized while open).
        LaunchedEffect(options) {
            if (flexible && !prevFlexible && sheetHeightPx > 0) {
                currentHeightPx = sheetHeightPx.toFloat()
                heightInitialized = true
            } else if (!flexible && prevFlexible) {
                heightJob?.cancel()
                heightInitialized = false
                currentHeightPx = 0f
                nestedDragging = false
            }
            prevFlexible = flexible
            if (settledDetentIndex !in options.detents.indices) {
                settledDetentIndex = safeInitialIndex
            }
        }
        // Auto-expand to the highest detent when the IME opens.
        val imeVisible = rawImePx > 0
        LaunchedEffect(imeVisible, flexible, options.autoExpandOnIme) {
            val imeJustOpened = imeVisible && !prevImeVisible
            val canAutoExpand = options.autoExpandOnIme && flexible && visible
            if (canAutoExpand && heightInitialized && imeJustOpened) {
                val highestIndex = resolvedPx.indices.maxByOrNull { resolvedPx[it] } ?: 0
                if (settledDetentIndex != highestIndex) {
                    settledDetentIndex = highestIndex
                    animateHeight(resolvedPx[highestIndex], 0f, config.openStiffness)
                }
            }
            prevImeVisible = imeVisible
        }
        LaunchedEffect(resolvedPx, morphActive) {
            val isDragging = dragging || (options.nestedScroll && nestedDragging)
            val canReconcile = flexible && visible && heightInitialized
            val idle = !isDragging && heightJob?.isActive != true
            if (canReconcile && idle && !morphActive) {
                val safeSettled = settledDetentIndex.coerceIn(resolvedPx.indices)
                val target = resolvedPx[safeSettled]
                if (abs(currentHeightPx - target) > 1f) {
                    animateHeight(target, 0f, config.openStiffness)
                }
            }
        }
        var lastReportedDetent by remember { mutableIntStateOf(options.initialDetentIndex) }
        LaunchedEffect(settledDetentIndex, flexible) {
            if (flexible && settledDetentIndex != lastReportedDetent) {
                lastReportedDetent = settledDetentIndex
                currentOnDetentChanged?.invoke(settledDetentIndex)
            }
        }
        LaunchedEffect(requestFocus, visible, interactive) {
            val shouldFocus = requestFocus && visible && interactive
            if (shouldFocus && !inspection) {
                // The surface may not be laid out yet on the first frame.
                runCatching { focusRequester.requestFocus() }
            }
        }
        if (!rendered) return@BoxWithConstraints

        // Scrim openness: legacy offset progress; flexible height up to
        // the lowest detent (full once settled anywhere); morph growth.
        val backProgress = sanitizeUnitProgress(predictiveBackProgress)
        val collapsingOnBack =
            flexible &&
                displayHeightPx > initialHeightPx + density.density &&
                backProgress > 0f
        val visualHeightPx =
            if (collapsingOnBack) {
                displayHeightPx + (initialHeightPx - displayHeightPx) * backProgress
            } else {
                displayHeightPx
            }
        val openProgress =
            when {
                morphOrigin != null -> morphProgress
                flexible ->
                    if (lowestPx > 0f) {
                        (displayHeightPx / lowestPx).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                else -> 1f - legacyProgress
            }

        // Scrim: tap outside closes. Alpha tracks the sheet position.
        // Non-modal sheets (and modal sheets under a non-modal one)
        // render no scrim at all, so touches reach the content behind.
        if (showScrim) {
            val scrimInteractionSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        config.scrimColor.copy(
                            alpha =
                                config.scrimColor.alpha * scrimLevel * openProgress *
                                    predictiveBackScrimFactor(backProgress),
                        ),
                    ).then(
                        if (interactive) {
                            Modifier.clickable(
                                scrimInteractionSource,
                                indication = null,
                                role = if (config.closeOnScrimTap) Role.Button else null,
                                onClickLabel =
                                    if (config.closeOnScrimTap) {
                                        config.scrimContentDescription
                                    } else {
                                        null
                                    },
                            ) { if (config.closeOnScrimTap && currentCanDismiss()) currentOnDismiss() }
                        } else {
                            // A modal sheet that is already dismissing still
                            // shows its scrim while the close spring runs; keep
                            // that scrim blocking touches to the content behind
                            // even though tapping it can no longer dismiss.
                            Modifier.pointerInput(Unit) {
                                detectTapGestures(onTap = {})
                            }
                        },
                    ),
            )
        }

        // Nested scrolling (opt-in, flexible sheets only): scrolling up
        // expands the sheet before the content scrolls; dragging down
        // with the content at its top collapses/dismisses it. Without
        // the opt-in the body never moves the sheet.
        fun releaseLegacyDrag(velocityPx: Float) {
            val height = sheetHeightPx.coerceAtLeast(1)
            val safeVelocityPx = if (velocityPx.isFinite()) velocityPx else 0f
            val velocity = safeVelocityPx / height
            val shouldDismiss =
                shouldDismissLegacyDrag(
                    dragDistance = dragPx,
                    sheetHeight = height.toFloat(),
                    velocity = safeVelocityPx,
                    thresholdFraction = config.dismissThresholdFraction,
                    thresholdDistance = with(density) { config.dismissThreshold.toPx() },
                    flingVelocity = with(density) { config.flingVelocityThreshold.toPx() },
                    minFlingDistance = with(density) { config.minFlingDismissDistance.toPx() },
                )
            if (shouldDismiss && currentCanDismiss()) {
                releaseVelocity = velocity
                if (currentMorphOrigin == null) {
                    scope.launch {
                        fraction.animateTo(1f, closeSpring, initialVelocity = velocity)
                    }
                }
                currentOnDismiss()
            } else {
                scope.launch {
                    fraction.animateTo(
                        0f,
                        openSpring,
                        initialVelocity =
                            velocity.coerceAtLeast(-sqrt(config.openStiffness) * fraction.value),
                    )
                }
            }
            dragPx = 0f
        }

        val nestedConnection =
            remember(
                options.nestedScroll,
                options.dragAnywhereToDismiss,
                flexible,
                interactive,
                morphActive,
                resolvedPx,
                config,
                lowestPx,
                density,
            ) {
                val activeForFlexible = flexible && (options.nestedScroll || options.dragAnywhereToDismiss)
                val activeForLegacy = !flexible && options.dragAnywhereToDismiss
                val nestedEnabled = interactive && (activeForFlexible || activeForLegacy)
                if (!nestedEnabled || morphActive) {
                    null
                } else {
                    object : NestedScrollConnection {
                        override fun onPreScroll(
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset =
                            when {
                                available.y >= 0f -> Offset.Zero
                                !flexible -> {
                                    if (dragPx <= 0f) {
                                        Offset.Zero
                                    } else {
                                        if (!nestedDragging) {
                                            nestedDragging = true
                                            currentOnDragStart?.invoke()
                                        }
                                        val height = sheetHeightPx.coerceAtLeast(1).toFloat()
                                        val next = applyLegacyDownDrag(dragPx, available.y, height)
                                        val used = dragPx - next
                                        dragPx = next
                                        scope.launch {
                                            fraction.snapTo((dragPx / height).coerceIn(0f, 1f))
                                        }
                                        Offset(0f, -used)
                                    }
                                }
                                highestPx - currentHeightPx <= 0f -> Offset.Zero
                                else -> {
                                    if (!nestedDragging) {
                                        nestedDragging = true
                                        currentOnDragStart?.invoke()
                                    }
                                    heightJob?.cancel()
                                    val consumed = minOf(highestPx - currentHeightPx, -available.y)
                                    currentHeightPx += consumed
                                    Offset(0f, -consumed)
                                }
                            }

                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset =
                            when {
                                available.y <= 0f -> Offset.Zero
                                !flexible -> {
                                    val height = sheetHeightPx.coerceAtLeast(1).toFloat()
                                    val next = applyLegacyDownDrag(dragPx, available.y, height)
                                    if (next == dragPx) {
                                        Offset.Zero
                                    } else {
                                        if (!nestedDragging) {
                                            nestedDragging = true
                                            currentOnDragStart?.invoke()
                                        }
                                        dragPx = next
                                        scope.launch {
                                            fraction.snapTo((dragPx / height).coerceIn(0f, 1f))
                                        }
                                        Offset(0f, available.y)
                                    }
                                }
                                currentHeightPx <= 0f -> Offset.Zero
                                options.dragAnywhereToDismiss -> {
                                    val nextHeight =
                                        applyFlexibleDownDrag(currentHeightPx, available.y, lowestPx)
                                    if (nextHeight == currentHeightPx) {
                                        Offset.Zero
                                    } else {
                                        if (!nestedDragging) {
                                            nestedDragging = true
                                            currentOnDragStart?.invoke()
                                        }
                                        heightJob?.cancel()
                                        currentHeightPx = nextHeight
                                        Offset(0f, available.y)
                                    }
                                }
                                else -> {
                                    val dismissDistance =
                                        minOf(
                                            lowestPx * config.dismissThresholdFraction,
                                            with(density) { config.dismissThreshold.toPx() },
                                        )
                                    val floor = (lowestPx - dismissDistance).coerceAtLeast(0f)
                                    val taken =
                                        minOf(
                                            (currentHeightPx - floor).coerceAtLeast(0f),
                                            available.y,
                                        )
                                    if (taken <= 0f) {
                                        Offset.Zero
                                    } else {
                                        if (!nestedDragging) {
                                            nestedDragging = true
                                            currentOnDragStart?.invoke()
                                        }
                                        heightJob?.cancel()
                                        currentHeightPx -= taken
                                        Offset(0f, taken)
                                    }
                                }
                            }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (nestedDragging) {
                                nestedDragging = false
                                currentOnDragEnd?.invoke()
                            }
                            if (!flexible) {
                                return if (dragPx > 0f) {
                                    releaseLegacyDrag(available.y)
                                    available
                                } else {
                                    Velocity.Zero
                                }
                            }
                            val nearest = resolvedPx.minOf { abs(it - currentHeightPx) }
                            return if (nearest > 2f) {
                                releaseHeightDrag(-available.y)
                                available
                            } else {
                                Velocity.Zero
                            }
                        }

                        override suspend fun onPostFling(
                            consumed: Velocity,
                            available: Velocity,
                        ): Velocity {
                            if (nestedDragging) {
                                nestedDragging = false
                                currentOnDragEnd?.invoke()
                            }
                            if (!flexible) {
                                return if (available.y > 0f && dragPx > 0f) {
                                    releaseLegacyDrag(available.y)
                                    available
                                } else {
                                    Velocity.Zero
                                }
                            }
                            val useful =
                                (available.y > 0f && currentHeightPx > 0f) ||
                                    (available.y < 0f && currentHeightPx < highestPx - 2f)
                            return if (useful && available.y != 0f) {
                                releaseHeightDrag(-available.y)
                                available
                            } else {
                                Velocity.Zero
                            }
                        }
                    }
                }
            }

        val sheetHeightForRect =
            if (flexible) {
                visualHeightPx
            } else {
                sheetHeightPx.toFloat()
            }
        val insetPx = with(density) { inset.toPx() }
        val peekPx = with(density) { peek.toPx() }
        val maxTargetWidthPx =
            if (config.maxWidth != Dp.Unspecified) {
                minOf(hostWidthPx - insetPx * 2f, with(density) { config.maxWidth.toPx() })
                    .coerceAtLeast(0f)
            } else {
                (hostWidthPx - insetPx * 2f).coerceAtLeast(0f)
            }
        val targetLeft = (hostWidthPx - maxTargetWidthPx) / 2f
        val targetRect =
            Rect(
                left = targetLeft,
                top = hostHeightPx - imePx - peekPx - sheetHeightForRect,
                right = targetLeft + maxTargetWidthPx,
                bottom = hostHeightPx - imePx - peekPx,
            )
        val morphRect =
            if (morphActive) {
                morphRect(morphOrigin.rect, targetRect, morphProgress)
            } else {
                targetRect
            }
        val shape =
            if (morphActive) {
                val topRadius =
                    config.morphOriginCornerRadius +
                        (config.morphCornerRadius - config.morphOriginCornerRadius) * morphProgress
                val bottomRadius = config.morphOriginCornerRadius * (1f - morphProgress)
                RoundedCornerShape(
                    topStart = topRadius,
                    topEnd = topRadius,
                    bottomStart = bottomRadius,
                    bottomEnd = bottomRadius,
                )
            } else {
                config.shape
            }
        val handleInteractive = interactive && !morphActive

        Column(
            Modifier
                .then(
                    if (morphActive) {
                        Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    morphRect.left.roundToInt(),
                                    morphRect.top.roundToInt(),
                                )
                            }.width(with(density) { morphRect.width.coerceAtLeast(0f).toDp() })
                            .height(with(density) { morphRect.height.coerceAtLeast(0f).toDp() })
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .then(
                                if (config.maxWidth != Dp.Unspecified) {
                                    Modifier.widthIn(max = config.maxWidth)
                                } else {
                                    Modifier
                                },
                            ).fillMaxWidth()
                            .padding(horizontal = inset)
                            .offset { IntOffset(0, (-peek).roundToPx()) }
                            .then(if (config.applyImePadding) Modifier.imePadding() else Modifier)
                            .then(
                                if (flexible) {
                                    Modifier.height(
                                        with(density) {
                                            visualHeightPx.coerceAtLeast(0f).toDp()
                                        },
                                    )
                                } else {
                                    Modifier.offset {
                                        IntOffset(
                                            0,
                                            (legacyProgress * sheetHeightPx).roundToInt(),
                                        )
                                    }
                                },
                            )
                    },
                ).graphicsLayer {
                    if (backProgress > 0f && !collapsingOnBack) {
                        val scale = predictiveBackScale(backProgress)
                        scaleX = scale
                        scaleY = scale
                        translationY =
                            with(density) {
                                predictiveBackTranslationDp(backProgress).dp.toPx()
                            }
                        transformOrigin = TransformOrigin(TRANSFORM_PIVOT_CENTER_X, 1f)
                    }
                }.onSizeChanged { size ->
                    if (!flexible && !morphActive) sheetHeightPx = size.height
                }.shadow(
                    config.shadowElevation,
                    shape,
                    ambientColor =
                        config.shadowColor.copy(
                            alpha = config.shadowColor.alpha * 0.18f,
                        ),
                    spotColor =
                        config.shadowColor.copy(
                            alpha = config.shadowColor.alpha * 0.28f,
                        ),
                ).clip(shape)
                .then(
                    if (config.containerBrush != null) {
                        Modifier.background(config.containerBrush)
                    } else {
                        Modifier.background(config.containerColor)
                    },
                ).then(
                    if (config.borderWidth > 0.dp &&
                        config.borderColor != Color.Transparent
                    ) {
                        Modifier.border(config.borderWidth, config.borderColor, shape)
                    } else {
                        Modifier
                    },
                ).then(
                    if (interactive) {
                        Modifier.semantics {
                            isTraversalGroup = true
                            config.paneTitle?.let { paneTitle = it }
                        }
                    } else {
                        // Covered or dismissing: keep the sheet and its
                        // content out of the accessibility tree.
                        Modifier.clearAndSetSemantics {}
                    },
                ).focusRequester(focusRequester)
                .focusable(enabled = interactive)
                // Consume taps on the sheet surface itself. Without
                // this, a tap on non-clickable content falls through
                // to the full-size scrim underneath and dismisses
                // the sheet; clickable children still win because
                // they consume the tap first.
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {})
                }.then(
                    if (nestedConnection != null) {
                        Modifier.nestedScroll(nestedConnection)
                    } else {
                        Modifier
                    },
                ).then(
                    if (config.applyNavigationBarsPadding) {
                        Modifier.navigationBarsPadding()
                    } else {
                        Modifier
                    },
                ).padding(horizontal = config.horizontalPadding)
                .padding(bottom = config.bottomPadding),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (flexible || morphActive) {
                            Modifier.fillMaxHeight()
                        } else {
                            Modifier
                        },
                    ).graphicsLayer {
                        if (morphActive) {
                            alpha = morphContentAlpha(morphProgress)
                            val scale = 0.94f + 0.06f * morphProgress
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(TRANSFORM_PIVOT_CENTER_X, 0f)
                        }
                    }.then(
                        if (options.dragAnywhereToDismiss && interactive && !morphActive) {
                            Modifier.pointerInput(flexible, options.dragAnywhereToDismiss, density) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down =
                                        awaitFirstDown(
                                            requireUnconsumed = true,
                                            pass = PointerEventPass.Final,
                                        )
                                    val velocityTracker = VelocityTracker()
                                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                                    var started = false
                                    var active = true
                                    var prevY = down.position.y
                                    while (active) {
                                        val event = awaitPointerEvent(PointerEventPass.Final)
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        val childConsumed = !started && event.changes.any { it.isConsumed }
                                        if (change == null || !change.pressed || childConsumed) {
                                            active = false
                                        } else {
                                            val totalDx = change.position.x - down.position.x
                                            val totalDy = change.position.y - down.position.y
                                            val verticalSlop =
                                                abs(totalDy) > touchSlop &&
                                                    abs(totalDy) > abs(totalDx)
                                            if (!started && verticalSlop && totalDy > 0f) {
                                                started = true
                                                dragging = true
                                                heightJob?.cancel()
                                                currentOnDragStart?.invoke()
                                            }
                                            if (started) {
                                                val stepY = change.position.y - prevY
                                                change.consume()
                                                if (flexible) {
                                                    val proposed = currentHeightPx - stepY
                                                    currentHeightPx =
                                                        if (stepY > 0f) {
                                                            applyFlexibleDownDrag(
                                                                currentHeightPx,
                                                                stepY,
                                                                lowestPx,
                                                            )
                                                        } else if (proposed > highestPx) {
                                                            highestPx +
                                                                (proposed - highestPx) *
                                                                SHEET_RUBBER_BAND_FACTOR
                                                        } else {
                                                            proposed.coerceAtLeast(0f)
                                                        }
                                                    velocityTracker.addPosition(
                                                        change.uptimeMillis,
                                                        Offset(0f, currentHeightPx),
                                                    )
                                                } else {
                                                    val height =
                                                        sheetHeightPx.coerceAtLeast(1).toFloat()
                                                    dragPx =
                                                        applyLegacyDownDrag(dragPx, stepY, height)
                                                    scope.launch {
                                                        fraction.snapTo(
                                                            (dragPx / height).coerceIn(0f, 1f),
                                                        )
                                                    }
                                                    velocityTracker.addPosition(
                                                        change.uptimeMillis,
                                                        Offset(0f, dragPx),
                                                    )
                                                }
                                            }
                                            prevY = change.position.y
                                        }
                                    }
                                    if (started) {
                                        dragging = false
                                        currentOnDragEnd?.invoke()
                                        val rawV = velocityTracker.calculateVelocity().y
                                        val safeV = if (rawV.isFinite()) rawV else 0f
                                        if (flexible) {
                                            releaseHeightDrag(safeV)
                                        } else {
                                            releaseLegacyDrag(safeV)
                                        }
                                    }
                                }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // Handle: the only drag/tap target that closes the sheet.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(config.handleHeight)
                        .then(
                            if (handleInteractive && config.closeOnHandleTap) {
                                Modifier
                                    .semantics {
                                        role = Role.Button
                                        onClick(config.handleContentDescription) {
                                            if (currentCanDismiss()) {
                                                currentOnDismiss()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                    }
                                    // Strict tap: only a near-motionless
                                    // press dismisses. A clickable
                                    // would also fire for a slight
                                    // drag under the touch slop, so
                                    // nudging the handle dismissed
                                    // the sheet instead of snapping
                                    // back; movement past a few dp
                                    // is a drag, never a tap.
                                    .pointerInput(Unit) {
                                        val tapSlopPx = 4.dp.toPx()
                                        awaitPointerEventScope {
                                            while (true) {
                                                val downEvent = awaitPointerEvent()
                                                val pressed =
                                                    downEvent.changes
                                                        .filter { it.pressed }
                                                if (pressed.size != 1 || pressed[0].isConsumed) {
                                                    continue
                                                }
                                                val down = pressed[0]
                                                var maxMove = 0f
                                                var released = false
                                                var cancelled = false
                                                while (!released) {
                                                    val event = awaitPointerEvent()
                                                    if (event.changes.size > 1 ||
                                                        event.type == PointerEventType.Exit
                                                    ) {
                                                        cancelled = true
                                                    } else if (event.type !=
                                                        PointerEventType.Release &&
                                                        event.changes.any { !it.pressed }
                                                    ) {
                                                        cancelled = true
                                                    }
                                                    for (change in event.changes) {
                                                        if (change.isConsumed) {
                                                            cancelled = true
                                                        }
                                                        val move =
                                                            (
                                                                change.position -
                                                                    down.position
                                                            ).getDistance()
                                                        if (move > maxMove) {
                                                            maxMove = move
                                                        }
                                                        if (change.id == down.id &&
                                                            !change.pressed
                                                        ) {
                                                            released = true
                                                        }
                                                    }
                                                }
                                                if (!cancelled &&
                                                    maxMove <= tapSlopPx &&
                                                    currentCanDismiss()
                                                ) {
                                                    currentOnDismiss()
                                                }
                                            }
                                        }
                                    }
                            } else {
                                Modifier
                            },
                        ).pointerInput(
                            handleInteractive,
                            config.closeOnHandleDrag,
                            flexible,
                            resolvedPx,
                            sheetHeightPx,
                        ) {
                            if (!handleInteractive || !config.closeOnHandleDrag) {
                                return@pointerInput
                            }
                            // Tracks the drag itself (the sheet follows
                            // the finger 1:1, so offset velocity is
                            // finger velocity); local pointer positions
                            // would read ~constant because the handle
                            // moves with the drag.
                            val velocityTracker = VelocityTracker()
                            var dragStartHeightPx = 0f
                            var cumulativeDragPx = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragging = true
                                    imeHiddenThisDrag = false
                                    dragPx = 0f
                                    cumulativeDragPx = 0f
                                    dragStartHeightPx = currentHeightPx
                                    velocityTracker.resetTracking()
                                    if (flexible) heightJob?.cancel()
                                    currentOnDragStart?.invoke()
                                },
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    if (shouldHideImeBeforeDrag(
                                            hideImeOnDragDown = currentOptions.hideImeOnDragDown,
                                            imeVisible = currentRawImePx > 0,
                                            alreadyHidThisDrag = imeHiddenThisDrag,
                                            downwardDragPx = cumulativeDragPx + amount,
                                            thresholdPx = 16.dp.toPx(),
                                        )
                                    ) {
                                        imeHiddenThisDrag = true
                                        keyboardController?.hide()
                                        focusManager.clearFocus(force = false)
                                    }
                                    if (flexible) {
                                        cumulativeDragPx += amount
                                        val proposed =
                                            dragStartHeightPx - cumulativeDragPx
                                        // Rubber-band above the highest
                                        // detent; hard stop at zero.
                                        currentHeightPx =
                                            if (proposed > highestPx) {
                                                highestPx + (proposed - highestPx) * SHEET_RUBBER_BAND_FACTOR
                                            } else {
                                                proposed.coerceAtLeast(0f)
                                            }
                                        velocityTracker.addPosition(
                                            change.uptimeMillis,
                                            Offset(0f, currentHeightPx),
                                        )
                                    } else {
                                        cumulativeDragPx += amount
                                        dragPx = (dragPx + amount).coerceAtLeast(0f)
                                        velocityTracker.addPosition(
                                            change.uptimeMillis,
                                            Offset(0f, dragPx),
                                        )
                                        val height = sheetHeightPx.coerceAtLeast(1)
                                        scope.launch {
                                            fraction.snapTo(
                                                (dragPx / height).coerceIn(0f, 1f),
                                            )
                                        }
                                    }
                                },
                                onDragEnd = {
                                    dragging = false
                                    currentOnDragEnd?.invoke()
                                    if (imeHiddenThisDrag) {
                                        imeHiddenThisDrag = false
                                        if (flexible) {
                                            val safeSettled =
                                                settledDetentIndex
                                                    .coerceIn(resolvedPx.indices)
                                            animateHeight(
                                                resolvedPx[safeSettled],
                                                0f,
                                                config.openStiffness,
                                            )
                                        } else {
                                            scope.launch { fraction.animateTo(0f, openSpring) }
                                        }
                                        dragPx = 0f
                                    } else if (flexible) {
                                        // Tracker followed the height, so
                                        // its velocity is height velocity.
                                        val rawV = velocityTracker.calculateVelocity().y
                                        releaseHeightDrag(if (rawV.isFinite()) rawV else 0f)
                                    } else {
                                        releaseLegacyDrag(velocityTracker.calculateVelocity().y)
                                    }
                                },
                                onDragCancel = {
                                    dragging = false
                                    imeHiddenThisDrag = false
                                    currentOnDragEnd?.invoke()
                                    if (flexible) {
                                        val rawV = velocityTracker.calculateVelocity().y
                                        releaseHeightDrag(
                                            if (rawV.isFinite()) rawV else 0f,
                                            allowDismiss = false,
                                        )
                                    } else {
                                        dragPx = 0f
                                        val height = sheetHeightPx.coerceAtLeast(1)
                                        val rawV = velocityTracker.calculateVelocity().y
                                        val safeV = if (rawV.isFinite()) rawV else 0f
                                        val velocity = safeV / height
                                        scope.launch {
                                            fraction.animateTo(
                                                0f,
                                                openSpring,
                                                initialVelocity =
                                                    velocity.coerceAtLeast(
                                                        -sqrt(config.openStiffness) *
                                                            fraction.value,
                                                    ),
                                            )
                                        }
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (config.dragHandleWithState != null) {
                        config.dragHandleWithState.invoke(
                            SheetDragHandleState(
                                isDragging = dragging || (options.nestedScroll && nestedDragging),
                                heightProgress = heightState.progress,
                                isExpanded = heightState.isExpandedAboveInitial,
                            ),
                        )
                    } else if (config.dragHandle != null) {
                        config.dragHandle.invoke()
                    } else {
                        Box(
                            Modifier
                                .width(config.handleWidth)
                                .height(config.handleThickness)
                                .clip(RoundedCornerShape(999.dp))
                                .background(config.handleColor),
                        )
                    }
                }
                if (flexible) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    if (hasWrapDetent) {
                                        // Natural height for the wrap
                                        // detent, clipped by the sheet.
                                        Modifier.wrapContentHeight(
                                            Alignment.Top,
                                            unbounded = true,
                                        )
                                    } else {
                                        Modifier.fillMaxHeight()
                                    },
                                ).onSizeChanged { contentNaturalPx = it.height },
                        ) {
                            content(heightState)
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (morphActive) {
                                    // Measure natural height while the
                                    // morph rect constrains the surface,
                                    // so the target rect is the real
                                    // wrap-content sheet rect.
                                    Modifier.wrapContentHeight(
                                        Alignment.Top,
                                        unbounded = true,
                                    )
                                } else {
                                    Modifier
                                },
                            ).onSizeChanged { size ->
                                contentNaturalPx = size.height
                                if (morphActive) {
                                    sheetHeightPx = size.height + chromePx
                                }
                            },
                    ) {
                        content(heightState)
                    }
                }
            }
        }
    }
}

/**
 * Starting legacy (offset-based) progress for a sheet. A visible sheet
 * that is not animating in starts open; a settling morph sheet also starts
 * open because its bounds come from the morph rect, not the offset.
 */
internal fun initialLegacyFraction(
    visible: Boolean,
    animateIn: Boolean,
    inInspection: Boolean,
    hasMorph: Boolean,
): Float {
    val startsShown = !animateIn || inInspection || hasMorph
    return if (visible && startsShown) 0f else 1f
}
