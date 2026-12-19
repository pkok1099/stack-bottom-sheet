package com.onlasdan.sheetstack

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Live interaction state passed to [SheetConfig.dragHandleWithState] so a
 * custom handle can react to dragging or height expansion.
 */
data class SheetDragHandleState(
    /** True while the user is actively dragging the handle or nested scroll. */
    val isDragging: Boolean,
    /** 0 at the lowest detent, 1 at the highest (0 for wrap-content). */
    val heightProgress: Float,
    /** True while a flexible sheet is expanded above its initial detent. */
    val isExpanded: Boolean,
)

/**
 * Styling and behaviour for [StackBottomSheet] and [SheetStackHost].
 *
 * The library is theme-agnostic: it reads no design-system tokens and
 * bundles no colours or fonts of its own. Every visual value comes from
 * this config, whose defaults are neutral (white surface, black scrim at
 * 40%, 24 dp top corners). A design system wraps the library by building
 * one config from its own tokens; see the module README.
 *
 * Motion is spring physics, not fixed durations. All springs share
 * [dampingRatio] (1.0 = critically damped, no bounce) and differ only in
 * stiffness, so closing stays softer and slower than opening:
 * a critically damped spring settles to ~1% at t ~= 6.64 / sqrt(k), so
 * open 550 settles in ~280 ms, close 250 in ~420 ms, and peek 400 sits
 * between them so a lower sheet lags the sheet opening above it a little,
 * yet is back in place before a closing sheet has left. Springs do not
 * follow the system animation scale.
 *
 * Conventions that are not configurable, by design: there is no close
 * button and no swipe-anywhere-to-dismiss on the sheet body (nested
 * scrolling is an explicit per-sheet opt-in, see [SheetOptions]). A
 * sheet closes only via the scrim, its handle, back press, or
 * programmatically through [SheetStackState].
 */
data class SheetConfig(
    /** Sheet surface colour, used when [containerBrush] is null. */
    val containerColor: Color = Color.White,
    /** Optional surface brush (e.g. a gradient); wins over [containerColor]. */
    val containerBrush: Brush? = null,
    /** Scrim colour including its alpha; the alpha is scaled by the
     *  sheet's own open progress, never by an independent timer. */
    val scrimColor: Color = Color.Black.copy(alpha = 0.40f),
    /** Sheet outline; the default rounds only the top corners. */
    val shape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    /** Drag-handle pill colour. */
    val handleColor: Color = Color.Black.copy(alpha = 0.30f),
    /** Outline colour; drawn only when [borderWidth] is above zero and
     *  this is not [Color.Transparent]. */
    val borderColor: Color = Color.Black.copy(alpha = 0.08f),
    /** Outline width around the sheet surface. */
    val borderWidth: Dp = 1.dp,
    /** Elevation of the sheet shadow. */
    val shadowElevation: Dp = 24.dp,
    /** Shadow tint. Ambient/spot colours derive from it at 18%/28% of
     *  its alpha, so a fully opaque tint gives a soft coloured shadow. */
    val shadowColor: Color = Color.Black,
    /** Horizontal padding between the sheet edge and its content. */
    val horizontalPadding: Dp = 16.dp,
    /** Padding below the content, above the navigation-bar inset. */
    val bottomPadding: Dp = 24.dp,
    /** Height of the handle touch target (the whole row is draggable). */
    val handleHeight: Dp = 32.dp,
    /** Width of the visible handle pill. */
    val handleWidth: Dp = 40.dp,
    /** Thickness of the visible handle pill. */
    val handleThickness: Dp = 4.dp,
    /** Optional custom handle visual rendered centered inside the
     *  [handleHeight] touch target. Null keeps the default pill
     *  ([handleWidth] x [handleThickness], [handleColor]). Drag, tap,
     *  and accessibility handling remain managed by the sheet. */
    val dragHandle: (@Composable () -> Unit)? = null,
    /** Optional state-aware custom handle visual receiving live
     *  [SheetDragHandleState]. Takes precedence over [dragHandle] when
     *  non-null. */
    val dragHandleWithState: (@Composable (SheetDragHandleState) -> Unit)? = null,
    /** Optional maximum sheet width for tablets, foldables, or landscape
     *  screens. [Dp.Unspecified] (default) spans the full host width; when
     *  set, the sheet is centered horizontally at the bottom. */
    val maxWidth: Dp = Dp.Unspecified,
    /** Opening and snap-back spring stiffness. */
    val openStiffness: Float = 550f,
    /** Closing spring stiffness; lower than [openStiffness] so closing
     *  is softer and slower than opening. */
    val closeStiffness: Float = 250f,
    /** Stack peek offset/inset and scrim-level spring stiffness. */
    val peekStiffness: Float = 400f,
    /** Damping ratio shared by every sheet spring; 1.0 = no bounce. */
    val dampingRatio: Float = 1f,
    /** Drag distance, as a fraction of sheet height, past which releasing
     *  the handle dismisses instead of snapping back. */
    val dismissThresholdFraction: Float = 0.25f,
    /** Drag distance past which releasing the handle dismisses,
     *  whichever of this and [dismissThresholdFraction] is reached first. */
    val dismissThreshold: Dp = 96.dp,
    /** Downward release velocity (dp per second) past which the handle
     *  fling dismisses even under the distance thresholds. */
    val flingVelocityThreshold: Dp = 700.dp,
    /** Minimum downward drag distance before a release fling may
     *  dismiss. Guards against a short, quick nudge — whose measured
     *  velocity easily exceeds [flingVelocityThreshold] — being read
     *  as a dismiss fling; under this distance the sheet snaps back
     *  regardless of velocity. */
    val minFlingDismissDistance: Dp = 32.dp,
    /** Release velocity (dp per second) past which an expandable sheet
     *  flings one detent in the fling direction instead of springing to
     *  the nearest detent; below the lowest detent it dismisses. */
    val detentFlingVelocityThreshold: Dp = 400.dp,
    /** How far each lower sheet in a stack is lifted per level above it,
     *  so its top edge peeks over the sheet covering it. */
    val peekOffsetPerLevel: Dp = 14.dp,
    /** Horizontal inset applied to each lower sheet per level above it. */
    val peekInsetPerLevel: Dp = 10.dp,
    /** Tap on the scrim dismisses the top sheet. */
    val closeOnScrimTap: Boolean = true,
    /** Tap on the handle dismisses the sheet. */
    val closeOnHandleTap: Boolean = true,
    /** Dragging the handle down past a threshold dismisses the sheet. */
    val closeOnHandleDrag: Boolean = true,
    /** Back press pops the top sheet in [SheetStackHost]. */
    val closeOnBackPress: Boolean = true,
    /** Move input focus to a sheet when it becomes the top of the stack. */
    val requestFocusOnOpen: Boolean = true,
    /** Apply [androidx.compose.foundation.layout.imePadding] so sheets rise
     *  above the software keyboard. */
    val applyImePadding: Boolean = true,
    /** Apply [androidx.compose.foundation.layout.navigationBarsPadding] below
     *  the sheet content. */
    val applyNavigationBarsPadding: Boolean = true,
    /** Accessibility label for the handle's dismiss action. */
    val handleContentDescription: String = "Dismiss sheet",
    /** Accessibility label for the scrim's dismiss action. */
    val scrimContentDescription: String = "Dismiss sheet",
    /** Accessibility pane title for the top sheet; null leaves it unset. */
    val paneTitle: String? = null,
    /** Corner radius of the origin element during a morph (container
     *  transform); the sheet's corners interpolate from this to
     *  [morphCornerRadius] on top and to square at the bottom. Only
     *  used when a sheet is pushed with a [SheetMorphOrigin]. */
    val morphOriginCornerRadius: Dp = 16.dp,
    /** Top corner radius the morph interpolates to; match the top
     *  radius of [shape] so settling into the sheet does not pop. */
    val morphCornerRadius: Dp = 24.dp,
) {
    init {
        require(openStiffness.isFinite() && openStiffness > 0f) {
            "openStiffness must be positive and finite"
        }
        require(closeStiffness.isFinite() && closeStiffness > 0f) {
            "closeStiffness must be positive and finite"
        }
        require(peekStiffness.isFinite() && peekStiffness > 0f) {
            "peekStiffness must be positive and finite"
        }
        require(dampingRatio.isFinite() && dampingRatio > 0f) {
            "dampingRatio must be positive and finite"
        }
        require(dismissThresholdFraction in 0f..1f) {
            "dismissThresholdFraction must be within 0..1"
        }
        require(dismissThreshold >= 0.dp && dismissThreshold.value.isFinite()) {
            "dismissThreshold must be non-negative and finite"
        }
        require(flingVelocityThreshold >= 0.dp && flingVelocityThreshold.value.isFinite()) {
            "flingVelocityThreshold must be non-negative and finite"
        }
        require(minFlingDismissDistance >= 0.dp && minFlingDismissDistance.value.isFinite()) {
            "minFlingDismissDistance must be non-negative and finite"
        }
        require(
            detentFlingVelocityThreshold >= 0.dp && detentFlingVelocityThreshold.value.isFinite(),
        ) {
            "detentFlingVelocityThreshold must be non-negative and finite"
        }
        require(borderWidth >= 0.dp && borderWidth.value.isFinite()) {
            "borderWidth must be non-negative and finite"
        }
        require(shadowElevation >= 0.dp && shadowElevation.value.isFinite()) {
            "shadowElevation must be non-negative and finite"
        }
        require(handleHeight >= 0.dp && handleHeight.value.isFinite()) {
            "handleHeight must be non-negative and finite"
        }
        require(handleWidth >= 0.dp && handleWidth.value.isFinite()) {
            "handleWidth must be non-negative and finite"
        }
        require(handleThickness >= 0.dp && handleThickness.value.isFinite()) {
            "handleThickness must be non-negative and finite"
        }
        require(horizontalPadding >= 0.dp && horizontalPadding.value.isFinite()) {
            "horizontalPadding must be non-negative and finite"
        }
        require(bottomPadding >= 0.dp && bottomPadding.value.isFinite()) {
            "bottomPadding must be non-negative and finite"
        }
        require(maxWidth == Dp.Unspecified || (maxWidth > 0.dp && maxWidth.value.isFinite())) {
            "maxWidth must be positive and finite, or Dp.Unspecified"
        }
        require(peekOffsetPerLevel >= 0.dp && peekOffsetPerLevel.value.isFinite()) {
            "peekOffsetPerLevel must be non-negative and finite"
        }
        require(peekInsetPerLevel >= 0.dp && peekInsetPerLevel.value.isFinite()) {
            "peekInsetPerLevel must be non-negative and finite"
        }
        require(morphOriginCornerRadius >= 0.dp && morphOriginCornerRadius.value.isFinite()) {
            "morphOriginCornerRadius must be non-negative and finite"
        }
        require(morphCornerRadius >= 0.dp && morphCornerRadius.value.isFinite()) {
            "morphCornerRadius must be non-negative and finite"
        }
    }
}
