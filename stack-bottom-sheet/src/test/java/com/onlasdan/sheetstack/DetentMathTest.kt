package com.onlasdan.sheetstack

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure detent arithmetic: resolution, progress/segment location,
 * release snapping (nearest, fling, dismiss), back-press rule, and
 * morph interpolation. Heights are dp-sized floats; velocities are
 * height dp/second, positive while growing.
 */
class DetentMathTest {
    // Segmented 0.3 / 0.6 / 0.92 of an 800 dp available height.
    private val resolved = listOf(240f, 480f, 736f)
    private val dismissDistance = 60f // min(25% of 240, 96)
    private val fling = 400f
    private val dismissFling = 700f

    private val minFlingDistance = 32f

    private fun snap(
        height: Float,
        velocity: Float = 0f,
    ): DetentSnap =
        DetentMath.snap(
            height,
            velocity,
            resolved,
            dismissDistance,
            fling,
            dismissFling,
            dismissFlingMinDistance = minFlingDistance,
        )

    // ---------------------------------------------------------- resolve

    @Test
    fun resolveFractionFixedAndWrap() {
        val detents =
            listOf(
                SheetDetent.Fraction(0.3f),
                SheetDetent.Fixed(500.dp),
                SheetDetent.WrapContent,
                SheetDetent.Fraction(0.92f),
            )
        val resolved =
            DetentMath.resolve(
                detents,
                availableHeight = 800f,
                wrapContentHeight = 320f,
            )
        listOf(240f, 500f, 320f, 736f).forEachIndexed { index, expected ->
            assertEquals(expected, resolved[index], 0.01f)
        }
    }

    @Test
    fun resolveCoercesToAvailableHeight() {
        val detents =
            listOf(
                SheetDetent.Fixed(1200.dp),
                SheetDetent.WrapContent,
                SheetDetent.Fraction(1f),
            )
        assertEquals(
            listOf(800f, 800f, 800f),
            DetentMath.resolve(detents, availableHeight = 800f, wrapContentHeight = 950f),
        )
    }

    @Test
    fun resolveFixedScalesToPixels() {
        assertEquals(
            listOf(1000f),
            DetentMath.resolve(
                listOf(SheetDetent.Fixed(500.dp)),
                availableHeight = 1600f,
                wrapContentHeight = 0f,
                fixedScale = 2f,
            ),
        )
    }

    @Test
    fun detentValidation() {
        assertThrows(IllegalArgumentException::class.java) { SheetDetent.Fraction(0f) }
        assertThrows(IllegalArgumentException::class.java) { SheetDetent.Fraction(1.2f) }
        assertThrows(IllegalArgumentException::class.java) { SheetDetent.Fixed(0.dp) }
        assertThrows(IllegalArgumentException::class.java) {
            SheetOptions(detents = emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            SheetOptions(
                detents = listOf(SheetDetent.Fraction(0.5f)),
                initialDetentIndex = 1,
            )
        }
    }

    @Test
    fun optionsFlexibility() {
        assertTrue(!SheetOptions().isFlexible)
        assertTrue(SheetOptions.segmented(0.3f, 0.6f, 0.92f).isFlexible)
        assertTrue(
            SheetOptions(detents = listOf(SheetDetent.Fraction(0.5f))).isFlexible,
        )
        assertTrue(
            SheetOptions(
                detents = listOf(SheetDetent.WrapContent, SheetDetent.Fraction(0.9f)),
            ).isFlexible,
        )
    }

    // ------------------------------------------------- progress/segment

    @Test
    fun progressBetweenLowestAndHighest() {
        assertEquals(0f, DetentMath.progress(240f, resolved), 0.001f)
        assertEquals(1f, DetentMath.progress(736f, resolved), 0.001f)
        assertEquals(0.5f, DetentMath.progress(488f, resolved), 0.001f)
        // Below/above the range clamps; a single detent has no progress.
        assertEquals(0f, DetentMath.progress(100f, resolved), 0.001f)
        assertEquals(1f, DetentMath.progress(900f, resolved), 0.001f)
        assertEquals(0f, DetentMath.progress(300f, listOf(300f)), 0.001f)
    }

    @Test
    fun segmentLocatesBetweenAdjacentDetents() {
        assertEquals(0 to 0f, DetentMath.segment(240f, resolved))
        assertEquals(0 to 0.5f, DetentMath.segment(360f, resolved))
        assertEquals(1 to 0.5f, DetentMath.segment(608f, resolved))
        assertEquals(1 to 1f, DetentMath.segment(736f, resolved))
        assertEquals(0 to 0f, DetentMath.segment(120f, resolved))
        assertEquals(0 to 0f, DetentMath.segment(300f, listOf(300f)))
    }

    @Test
    fun nearestIndexTiesGoLower() {
        assertEquals(0, DetentMath.nearestIndex(360f, resolved)) // tie 240/480
        assertEquals(1, DetentMath.nearestIndex(361f, resolved))
        assertEquals(2, DetentMath.nearestIndex(700f, resolved))
    }

    // ------------------------------------------------------------- snap

    @Test
    fun snapToNearestDetentWithoutFling() {
        assertEquals(DetentSnap.ToDetent(0), snap(300f))
        assertEquals(DetentSnap.ToDetent(1), snap(430f))
        assertEquals(DetentSnap.ToDetent(2), snap(700f))
        // Slow release below the lowest detent returns to it.
        assertEquals(DetentSnap.ToDetent(0), snap(200f))
    }

    @Test
    fun flingMovesOneDetentInFlingDirection() {
        // Just above the lowest detent, nearest is 0, fling up lands on 1.
        assertEquals(DetentSnap.ToDetent(1), snap(260f, velocity = 600f))
        // Just below the highest, fling down lands on 1, not nearest 2.
        assertEquals(DetentSnap.ToDetent(1), snap(700f, velocity = -600f))
        // Fling up from the middle skips to the highest.
        assertEquals(DetentSnap.ToDetent(2), snap(500f, velocity = 600f))
        // Fling at the extremes stays there.
        assertEquals(DetentSnap.ToDetent(2), snap(736f, velocity = 600f))
    }

    @Test
    fun dismissBelowLowestPastThreshold() {
        // 240 - 60 = 180: at the threshold it still returns, past it goes.
        assertEquals(DetentSnap.ToDetent(0), snap(180f))
        assertEquals(DetentSnap.Dismiss, snap(179f))
        assertEquals(DetentSnap.Dismiss, snap(40f))
    }

    @Test
    fun dismissFlingOnlyFromLowestDetent() {
        // Fast downward fling dragged well below the lowest detent
        // dismisses...
        assertEquals(DetentSnap.Dismiss, snap(200f, velocity = -800f))
        // ...but a slight, quick nudge at (or just below) the lowest
        // detent snaps back, however fast it was released. This is
        // the device bug: a small drag measured over the fling
        // threshold and dismissed the sheet.
        assertEquals(DetentSnap.ToDetent(0), snap(240f, velocity = -800f))
        assertEquals(DetentSnap.ToDetent(0), snap(232f, velocity = -1500f))
        assertEquals(DetentSnap.ToDetent(0), snap(209f, velocity = -800f))
        assertEquals(DetentSnap.ToDetent(0), snap(208f, velocity = -800f))
        // ...but the same fling from the middle only collapses a detent.
        assertEquals(DetentSnap.ToDetent(0), snap(480f, velocity = -800f))
        // A detent-speed fling (over 400, under the 700 dismiss fling)
        // at the lowest detent stays.
        assertEquals(DetentSnap.ToDetent(0), snap(240f, velocity = -500f))
    }

    // ------------------------------------------- legacy drag dismiss

    @Test
    fun legacySlightDragSnapsBackHoweverFast() {
        fun dismiss(
            drag: Float,
            velocity: Float,
        ) = shouldDismissLegacyDrag(
            dragDistance = drag,
            sheetHeight = 400f,
            velocity = velocity,
            thresholdFraction = 0.25f,
            thresholdDistance = 96f,
            flingVelocity = 700f,
            minFlingDistance = 32f,
        )
        // Slight drags snap back even at extreme release velocity.
        assertFalse(dismiss(drag = 8f, velocity = 2000f))
        assertFalse(dismiss(drag = 32f, velocity = 2000f))
        // A real fling past the minimum distance dismisses.
        assertTrue(dismiss(drag = 40f, velocity = 800f))
        // Slow drag under the distance threshold (min(100, 96)) stays.
        assertFalse(dismiss(drag = 90f, velocity = 100f))
        // Past the distance threshold dismisses at any velocity.
        assertTrue(dismiss(drag = 97f, velocity = 0f))
    }

    // -------------------------------------------------------- back press

    @Test
    fun backPressRule() {
        assertEquals(
            SheetBackAction.CollapseToInitial,
            sheetBackAction(modal = true, expandedAboveInitial = true, true),
        )
        assertEquals(
            SheetBackAction.Pop,
            sheetBackAction(modal = true, expandedAboveInitial = false, true),
        )
        // Non-modal never consumes back press, expanded or not.
        assertEquals(
            SheetBackAction.Ignore,
            sheetBackAction(modal = false, expandedAboveInitial = true, true),
        )
        assertEquals(
            SheetBackAction.Ignore,
            sheetBackAction(modal = false, expandedAboveInitial = false, true),
        )
        assertEquals(
            SheetBackAction.Ignore,
            sheetBackAction(modal = true, expandedAboveInitial = true, false),
        )
    }

    // ------------------------------------------------------------- morph

    @Test
    fun morphRectInterpolatesEdges() {
        val origin = Rect(left = 16f, top = 100f, right = 376f, bottom = 156f)
        val target = Rect(left = 0f, top = 400f, right = 392f, bottom = 800f)
        assertEquals(origin, morphRect(origin, target, 0f))
        assertEquals(target, morphRect(origin, target, 1f))
        assertEquals(
            Rect(left = 8f, top = 250f, right = 384f, bottom = 478f),
            morphRect(origin, target, 0.5f),
        )
        // Progress clamps outside 0..1 (spring overshoot safety).
        assertEquals(origin, morphRect(origin, target, -0.5f))
        assertEquals(target, morphRect(origin, target, 1.5f))
    }

    @Test
    fun morphContentAlphaFadesInEarly() {
        assertEquals(0f, morphContentAlpha(0f), 0.001f)
        assertEquals(0.5f, morphContentAlpha(0.3f), 0.001f)
        assertEquals(1f, morphContentAlpha(0.6f), 0.001f)
        assertEquals(1f, morphContentAlpha(1f), 0.001f)
    }

    @Test
    fun heightStateLerp() {
        val state =
            SheetHeightState(
                currentHeight = 488.dp,
                availableHeight = 800.dp,
                fraction = 0.61f,
                progress = 0.5f,
                lowerDetentIndex = 1,
                segmentProgress = 0f,
                nearestDetentIndex = 1,
                detentHeights = listOf(240.dp, 480.dp, 736.dp),
                isExpandedAboveInitial = true,
            )
        assertEquals(20f, state.lerp(12f, 28f), 0.001f)
        assertEquals(200.dp, state.lerp(100.dp, 300.dp))
    }

    @Test
    fun predictiveBackMathClampsAndInterpolates() {
        assertEquals(1f, predictiveBackScale(0f), 0.001f)
        assertEquals(0.94f, predictiveBackScale(1f), 0.001f)
        assertEquals(1f, predictiveBackScale(-0.5f), 0.001f)
        assertEquals(0.94f, predictiveBackScale(1.5f), 0.001f)

        assertEquals(0f, predictiveBackTranslationDp(0f), 0.001f)
        assertEquals(28f, predictiveBackTranslationDp(1f), 0.001f)

        assertEquals(1f, predictiveBackScrimFactor(0f), 0.001f)
        assertEquals(0.65f, predictiveBackScrimFactor(1f), 0.001f)
    }

    @Test
    fun optionsConveniencePresets() {
        val fixed = SheetOptions.fixed(420.dp, modal = false)
        assertTrue(fixed.isFlexible)
        assertFalse(fixed.modal)
        assertEquals(listOf(SheetDetent.Fixed(420.dp)), fixed.detents)

        val full = SheetOptions.fullScreen(nestedScroll = true)
        assertTrue(full.isFlexible)
        assertTrue(full.nestedScroll)
        assertEquals(listOf(SheetDetent.Fraction(1f)), full.detents)

        val half = SheetOptions.halfAndFull(initialExpanded = true)
        assertEquals(listOf(SheetDetent.Fraction(0.5f), SheetDetent.Fraction(0.92f)), half.detents)
        assertEquals(1, half.initialDetentIndex)
    }

    @Test
    fun hideImeBeforeDragRule() {
        assertFalse(
            shouldHideImeBeforeDrag(
                hideImeOnDragDown = false,
                imeVisible = true,
                alreadyHidThisDrag = false,
                downwardDragPx = 40f,
                thresholdPx = 16f,
            ),
        )
        assertFalse(
            shouldHideImeBeforeDrag(
                hideImeOnDragDown = true,
                imeVisible = false,
                alreadyHidThisDrag = false,
                downwardDragPx = 40f,
                thresholdPx = 16f,
            ),
        )
        assertFalse(
            shouldHideImeBeforeDrag(
                hideImeOnDragDown = true,
                imeVisible = true,
                alreadyHidThisDrag = true,
                downwardDragPx = 40f,
                thresholdPx = 16f,
            ),
        )
        assertFalse(
            shouldHideImeBeforeDrag(
                hideImeOnDragDown = true,
                imeVisible = true,
                alreadyHidThisDrag = false,
                downwardDragPx = 16f,
                thresholdPx = 16f,
            ),
        )
        assertTrue(
            shouldHideImeBeforeDrag(
                hideImeOnDragDown = true,
                imeVisible = true,
                alreadyHidThisDrag = false,
                downwardDragPx = 24f,
                thresholdPx = 16f,
            ),
        )
    }

    @Test
    fun nonFiniteProgressAndBoundsAreSanitized() {
        assertEquals(1f, predictiveBackScale(Float.NaN), 0.001f)
        assertEquals(0f, predictiveBackTranslationDp(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(1f, predictiveBackScrimFactor(Float.NaN), 0.001f)
        assertEquals(0f, morphContentAlpha(Float.NaN), 0.001f)

        val target = Rect(left = 0f, top = 400f, right = 392f, bottom = 800f)
        val badOrigin = Rect(left = Float.NaN, top = 0f, right = 10f, bottom = 10f)
        assertEquals(target, morphRect(badOrigin, target, 0.5f))

        assertEquals(listOf(0f), DetentMath.resolve(listOf(SheetDetent.Fraction(0.5f)), Float.NaN, 0f))
        assertEquals(0f, DetentMath.progress(Float.NaN, listOf(100f, 200f)), 0.001f)
        assertEquals(0 to 0f, DetentMath.segment(Float.NaN, emptyList()))
        assertFalse(
            shouldDismissLegacyDrag(
                dragDistance = 100f,
                sheetHeight = 0f,
                velocity = Float.POSITIVE_INFINITY,
                thresholdFraction = 0.25f,
                thresholdDistance = 96f,
                flingVelocity = 700f,
                minFlingDistance = 32f,
            ),
        )
    }

    @Test
    fun dragAnywhereToDismissDefaultsOff() {
        assertFalse(SheetOptions().dragAnywhereToDismiss)
        assertFalse(SheetOptions.WrapContent.dragAnywhereToDismiss)
        assertTrue(SheetOptions(dragAnywhereToDismiss = true).dragAnywhereToDismiss)
    }

    @Test
    fun applyFlexibleDownDragUsesRubberBandBelowLowestDetent() {
        // Above lowest detent: 1:1 tracking.
        assertEquals(360f, applyFlexibleDownDrag(currentHeight = 400f, deltaDown = 40f, lowestHeight = 300f), 0.001f)
        // Crossing lowest detent: 100px 1:1 to 300, then 100px * 0.35 resistance = 265.
        assertEquals(265f, applyFlexibleDownDrag(currentHeight = 400f, deltaDown = 200f, lowestHeight = 300f), 0.001f)
        // Already below lowest detent: full rubber-band factor.
        assertEquals(265f, applyFlexibleDownDrag(currentHeight = 300f, deltaDown = 100f, lowestHeight = 300f), 0.001f)
        // Clamped at 0 and sanitizes non-finite inputs.
        assertEquals(0f, applyFlexibleDownDrag(currentHeight = 20f, deltaDown = 500f, lowestHeight = 300f), 0.001f)
        assertEquals(
            300f,
            applyFlexibleDownDrag(
                currentHeight = 300f,
                deltaDown = Float.NaN,
                lowestHeight = 300f,
            ),
            0.001f,
        )
        assertEquals(0f, applyFlexibleDownDrag(currentHeight = Float.NaN, deltaDown = 50f, lowestHeight = 300f), 0.001f)
    }

    @Test
    fun applyLegacyDownDragAppliesRubberBandAndClamps() {
        assertEquals(35f, applyLegacyDownDrag(currentDragPx = 0f, deltaDown = 100f, maxHeight = 400f), 0.001f)
        assertEquals(0f, applyLegacyDownDrag(currentDragPx = 10f, deltaDown = -100f, maxHeight = 400f), 0.001f)
        assertEquals(400f, applyLegacyDownDrag(currentDragPx = 390f, deltaDown = 500f, maxHeight = 400f), 0.001f)
        assertEquals(35f, applyLegacyDownDrag(currentDragPx = 35f, deltaDown = Float.NaN, maxHeight = 400f), 0.001f)
    }
}
