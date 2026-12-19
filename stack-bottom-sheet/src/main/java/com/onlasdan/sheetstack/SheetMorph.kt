package com.onlasdan.sheetstack

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Origin element for a container-transform ("morph") sheet: the sheet
 * grows out of the tapped element's bounds and, on dismiss, shrinks
 * back into it. Opt-in per sheet via
 * [SheetStackState.push]'s `morphOrigin` or [StackBottomSheet]'s
 * `morphOrigin` parameter; null (the default) keeps the plain
 * slide-up sheet and every existing convention unchanged.
 *
 * [rect] is in root coordinates, as captured by
 * [captureSheetMorphOrigin]. [SheetStackHost] converts it into host
 * coordinates, so the host does not have to sit at the root origin;
 * a standalone [StackBottomSheet] expects the rect in its own
 * container's coordinates (place it at the root, as documented).
 *
 * The rect is a snapshot: if the origin element moves (scroll, layout
 * change) while the sheet is open, dismiss reverses into the captured
 * rect. Keep it fresh by writing the new capture into
 * [SheetEntry.morphOrigin] from the element's layout callback, as the
 * showcase address-bar demo does.
 */
data class SheetMorphOrigin(
    /** Bounds of the tapped element, in root coordinates. */
    val rect: Rect,
)

/**
 * Captures this element's root bounds as a [SheetMorphOrigin] on every
 * layout, e.g. for an address-bar pill that morphs into a sheet:
 *
 * ```kotlin
 * var origin by remember { mutableStateOf<SheetMorphOrigin?>(null) }
 * Box(Modifier.captureSheetMorphOrigin { origin = it }
 *     .clickable { sheets.push(morphOrigin = origin) { /* ... */ } })
 * ```
 */
fun Modifier.captureSheetMorphOrigin(onCaptured: (SheetMorphOrigin) -> Unit): Modifier =
    onGloballyPositioned { coordinates ->
        onCaptured(SheetMorphOrigin(coordinates.boundsInRoot()))
    }

/** Interpolated morph bounds: [origin] at progress 0, [target] at 1.
 *  Pure, for unit tests. */
internal fun morphRect(
    origin: Rect,
    target: Rect,
    progress: Float,
): Rect {
    val p = sanitizeUnitProgress(progress)

    fun lerp(
        a: Float,
        b: Float,
    ): Float = a + (b - a) * p
    val allFinite =
        origin.left.isFinite() &&
            origin.top.isFinite() &&
            origin.right.isFinite() &&
            origin.bottom.isFinite()
    if (!allFinite) return target
    return Rect(
        left = lerp(origin.left, target.left),
        top = lerp(origin.top, target.top),
        right = lerp(origin.right, target.right),
        bottom = lerp(origin.bottom, target.bottom),
    )
}

/** Sheet content alpha during a morph: fades in over the first 60% of
 *  the growth so the origin element appears to become the sheet rather
 *  than being covered by fully-formed content at pill size. */
private const val MORPH_CONTENT_FADE_FRACTION = 0.6f

internal fun morphContentAlpha(progress: Float): Float {
    val p = sanitizeUnitProgress(progress)
    return (p / MORPH_CONTENT_FADE_FRACTION).coerceIn(0f, 1f)
}
