package com.onlasdan.sheetstack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.startCoroutine

/** Stack bookkeeping only; rendering and motion are covered by snapshots
 *  and on-device checks, not here. */
class SheetStackStateTest {
    @Test
    fun emptyStack() {
        val state = SheetStackState()
        assertTrue(state.isEmpty)
        assertEquals(0, state.depth)
        assertNull(state.topEntry)
        assertTrue(state.entries.isEmpty())
        assertFalse(state.pop())
    }

    @Test
    fun pushIncreasesDepthAndTopIsLastPushed() {
        val state = SheetStackState()
        val first = state.push {}
        val second = state.push {}
        assertFalse(state.isEmpty)
        assertEquals(2, state.depth)
        assertSame(second, state.topEntry)
        assertEquals(listOf(first, second), state.entries)
    }

    @Test
    fun entryIdsAreStableAndUnique() {
        val state = SheetStackState()
        val ids = (1..5).map { state.push {}.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids.sorted(), ids)
        state.pop()
        val later = state.push {}
        assertTrue(later.id !in ids)
    }

    @Test
    fun popMarksTopDismissingButKeepsItUntilHostRemovesIt() {
        val state = SheetStackState()
        val first = state.push {}
        val second = state.push {}
        assertTrue(state.pop())
        // Logically gone at once, physically present for the close spring.
        assertEquals(1, state.depth)
        assertSame(first, state.topEntry)
        assertTrue(second.isDismissing)
        assertEquals(listOf(first, second), state.entries)
        state.remove(second)
        assertEquals(listOf(first), state.entries)
        assertEquals(1, state.depth)
    }

    @Test
    fun popSkipsAlreadyDismissingEntries() {
        val state = SheetStackState()
        val first = state.push {}
        state.push {}
        assertTrue(state.pop())
        assertTrue(state.pop())
        assertTrue(first.isDismissing)
        assertTrue(state.isEmpty)
        assertFalse(state.pop())
    }

    @Test
    fun dismissMiddleEntryLeavesSheetsAboveOpen() {
        val state = SheetStackState()
        val first = state.push {}
        val second = state.push {}
        val third = state.push {}
        assertTrue(state.dismiss(second))
        assertEquals(2, state.depth)
        assertSame(third, state.topEntry)
        assertFalse(first.isDismissing)
        assertFalse(third.isDismissing)
        // Dismissing twice, or an entry from another stack, is a no-op.
        assertFalse(state.dismiss(second))
        assertFalse(state.dismiss(SheetStackState().push {}))
    }

    @Test
    fun dismissAllEmptiesLogicalStack() {
        val state = SheetStackState()
        repeat(3) { state.push {} }
        state.dismissAll()
        assertTrue(state.isEmpty)
        assertEquals(0, state.depth)
        assertNull(state.topEntry)
        assertTrue(state.entries.all { it.isDismissing })
        // Pushing again works while the old sheets animate out.
        val fresh = state.push {}
        assertEquals(1, state.depth)
        assertSame(fresh, state.topEntry)
    }

    @Test
    fun animateInDefaultsOnAndCanBeDisabled() {
        val state = SheetStackState()
        assertTrue(state.push {}.animateIn)
        assertFalse(state.push(animateIn = false) {}.animateIn)
    }

    @Test
    fun configDefaultsAreTheSheetConventions() {
        val config = SheetConfig()
        assertEquals(550f, config.openStiffness, 0f)
        assertEquals(250f, config.closeStiffness, 0f)
        assertEquals(400f, config.peekStiffness, 0f)
        assertEquals(1f, config.dampingRatio, 0f)
        assertTrue(config.closeStiffness < config.openStiffness)
        assertEquals(0.25f, config.dismissThresholdFraction, 0f)
        assertTrue(config.closeOnScrimTap)
        assertTrue(config.closeOnHandleTap)
        assertTrue(config.closeOnHandleDrag)
        assertTrue(config.closeOnBackPress)
    }

    @Test
    fun scrimOwnerStaysModalWhileDismissing() {
        val state = SheetStackState()
        val modal = state.push {}
        assertSame(modal, sheetScrimOwner(state.entries))
        assertTrue(state.dismiss(modal))
        // The close spring is still on screen; modality and the scrim
        // remain owned by the dismissing modal until it leaves.
        assertSame(modal, sheetScrimOwner(state.entries))
    }

    @Test
    fun scrimOwnerForNonModalTopAndDismissingNonModal() {
        val state = SheetStackState()
        val modal = state.push {}
        val nonModal = state.push(options = SheetOptions(modal = false)) {}
        // A non-modal top leaves the background interactive; no scrim.
        assertNull(sheetScrimOwner(state.entries))
        // Once the non-modal top is leaving, the modal beneath becomes
        // the logical top and owns the scrim again.
        assertTrue(state.dismiss(nonModal))
        assertSame(modal, sheetScrimOwner(state.entries))
    }

    @Test
    fun unrenderedDismissedEntryIsRemovedButOpenEntryStays() {
        val state = SheetStackState()
        val open = state.push {}
        val dismissed = state.push {}
        assertTrue(state.dismiss(dismissed))
        state.removeUnrenderedDismissingEntries()
        assertEquals(listOf(open), state.entries)
    }

    @Test
    fun renderedDismissingEntryWithoutHeightStateStays() {
        val state = SheetStackState()
        val rendered = state.push {}.apply { hasRendered = true }
        assertTrue(state.dismiss(rendered))
        state.removeUnrenderedDismissingEntries()
        assertEquals(listOf(rendered), state.entries)
    }

    @Test(expected = UnsupportedOperationException::class)
    fun entriesListIsUnmodifiable() {
        val state = SheetStackState()
        state.push {}
        @Suppress("UNCHECKED_CAST")
        (state.entries as MutableList<SheetEntry>).clear()
    }

    @Test
    fun dragHandleDefaultsToNull() {
        assertNull(SheetConfig().dragHandle)
        assertNull(SheetConfig().dragHandleWithState)
    }

    @Test
    fun maxWidthValidation() {
        SheetConfig(maxWidth = androidx.compose.ui.unit.Dp.Unspecified)
        SheetConfig(
            maxWidth =
                androidx.compose.ui.unit
                    .Dp(560f),
        )
        var threw = false
        try {
            SheetConfig(
                maxWidth =
                    androidx.compose.ui.unit
                        .Dp(0f),
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun confirmDismissBlocksUntilForced() {
        val state = SheetStackState()
        var allow = false
        val guarded = state.push(confirmDismiss = { allow }) {}
        assertFalse(state.pop())
        assertFalse(state.dismiss(guarded))
        assertEquals(1, state.depth)
        assertTrue(state.forceDismiss(guarded))
        assertTrue(guarded.isDismissing)
        assertEquals(0, state.depth)

        val second = state.push(confirmDismiss = { allow }) {}
        allow = true
        assertTrue(state.dismiss(second))
        assertTrue(second.isDismissing)
    }

    @Test
    fun popToAndPopToRootDismissAboveEntries() {
        val state = SheetStackState()
        val first = state.push {}
        val second = state.push {}
        val third = state.push {}
        assertEquals(1, state.popTo(second))
        assertTrue(third.isDismissing)
        assertFalse(second.isDismissing)
        assertSame(second, state.topEntry)

        assertEquals(1, state.popToRoot())
        assertTrue(second.isDismissing)
        assertSame(first, state.topEntry)
        assertEquals(0, state.popTo(SheetStackState().push {}))
    }

    @Test
    fun replaceTopSwapsActiveTopSheet() {
        val state = SheetStackState()
        val first = state.push {}
        val second = state.replaceTop {}
        assertTrue(first.isDismissing)
        assertFalse(second.isDismissing)
        assertEquals(1, state.depth)
        assertSame(second, state.topEntry)
    }

    @Test
    fun popUntilStopsAtMatchingEntry() {
        val state = SheetStackState()
        val first = state.push {}
        val middle = state.push(options = SheetOptions.fullScreen()) {}
        val top = state.push {}
        assertEquals(0, state.popUntil { false })
        assertEquals(1, state.popUntil { it.options == SheetOptions.fullScreen() })
        assertTrue(top.isDismissing)
        assertFalse(middle.isDismissing)
        assertFalse(first.isDismissing)
        assertSame(middle, state.topEntry)
    }

    @Test
    fun configRejectsNegativeDimensions() {
        val neg =
            androidx.compose.ui.unit
                .Dp(-1f)
        val cases =
            listOf<() -> Unit>(
                { SheetConfig(dismissThreshold = neg) },
                { SheetConfig(flingVelocityThreshold = neg) },
                { SheetConfig(minFlingDismissDistance = neg) },
                { SheetConfig(detentFlingVelocityThreshold = neg) },
                { SheetConfig(borderWidth = neg) },
                { SheetConfig(shadowElevation = neg) },
                { SheetConfig(handleHeight = neg) },
                { SheetConfig(handleWidth = neg) },
                { SheetConfig(handleThickness = neg) },
                { SheetConfig(horizontalPadding = neg) },
                { SheetConfig(bottomPadding = neg) },
            )
        cases.forEach { block ->
            var threw = false
            try {
                block()
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue(threw)
        }
    }

    @Test
    fun pushIfAbsentDeduplicatesOpenKeyAndAllowsRepushAfterDismiss() {
        val state = SheetStackState()
        val first = state.pushIfAbsent(key = "filters") {}
        val duplicate = state.pushIfAbsent(key = "filters") {}
        assertSame(first, duplicate)
        assertEquals(1, state.depth)
        assertTrue(state.dismiss(first))
        val reopened = state.pushIfAbsent(key = "filters") {}
        assertTrue(reopened !== first)
        assertEquals(1, state.depth)
    }

    @Test
    fun popToKeyUnwindsStackToMatchingKey() {
        val state = SheetStackState()
        val root = state.push(key = "root") {}
        val step = state.push(key = "step") {}
        val leaf = state.push(key = "leaf") {}
        assertEquals(0, state.popToKey("missing"))
        assertEquals(2, state.popToKey("root"))
        assertTrue(leaf.isDismissing)
        assertTrue(step.isDismissing)
        assertFalse(root.isDismissing)
        assertSame(root, state.topEntry)
    }

    @Test
    fun insetFlagsDefaultToTrue() {
        val config = SheetConfig()
        assertTrue(config.applyImePadding)
        assertTrue(config.applyNavigationBarsPadding)
    }

    @Test
    fun updateOptionsMutatesLiveOptionsAndClampsRequestIndex() {
        val state = SheetStackState()
        val entry = state.push(options = SheetOptions.WrapContent) {}
        assertFalse(entry.options.isFlexible)

        val expanded = SheetOptions.segmented(0.3f, 0.6f, 0.92f)
        entry.updateOptions(expanded)
        assertEquals(expanded, entry.options)
        assertTrue(entry.options.isFlexible)

        entry.animateToDetent(2)
        val compact = SheetOptions.segmented(0.4f, 0.8f, initialDetentIndex = 1)
        entry.updateOptions(compact)
        assertEquals(1, entry.detentRequestIndex)
    }

    @Test
    fun pushForResultReturnsNullOnPop() {
        val state = SheetStackState()
        var outcome: String? = "PENDING"
        val block: suspend () -> Unit = {
            outcome = state.pushForResult<String> { _, _ -> }
        }
        val cont =
            object : kotlin.coroutines.Continuation<Unit> {
                override val context = kotlin.coroutines.EmptyCoroutineContext

                override fun resumeWith(result: Result<Unit>) {
                    result.getOrThrow()
                }
            }
        block.startCoroutine(cont)
        assertEquals(1, state.depth)
        assertTrue(state.pop())
        assertNull(outcome)
    }

    @Test
    fun configAndDetentRejectNonFiniteValues() {
        val cases =
            listOf<() -> Unit>(
                { SheetConfig(openStiffness = Float.POSITIVE_INFINITY) },
                { SheetConfig(dampingRatio = Float.POSITIVE_INFINITY) },
                { SheetConfig(dismissThreshold = androidx.compose.ui.unit.Dp.Infinity) },
                { SheetConfig(morphOriginCornerRadius = androidx.compose.ui.unit.Dp.Infinity) },
                {
                    SheetConfig(
                        morphCornerRadius =
                            androidx.compose.ui.unit
                                .Dp(-2f),
                    )
                },
                { SheetDetent.Fixed(androidx.compose.ui.unit.Dp.Infinity) },
            )
        cases.forEach { block ->
            var threw = false
            try {
                block()
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue(threw)
        }
    }

    @Test
    fun replaceTopRespectsConfirmDismissVeto() {
        val state = SheetStackState()
        val first = state.push(confirmDismiss = { false }) {}
        val result = state.replaceTop {}
        assertSame(first, result)
        assertEquals(1, state.depth)
        assertFalse(first.isDismissing)
    }

    @Test
    fun updateOptionsIgnoredWhenDismissing() {
        val state = SheetStackState()
        val entry = state.push(options = SheetOptions.WrapContent) {}
        assertTrue(state.dismiss(entry))
        entry.updateOptions(SheetOptions.fullScreen())
        assertEquals(SheetOptions.WrapContent, entry.options)
    }

    @Test
    fun dismissGuardsAgainstReentrantMutation() {
        val state = SheetStackState()
        lateinit var entry: SheetEntry
        entry =
            state.push(
                confirmDismiss = {
                    state.forceDismiss(entry)
                    true
                },
            ) {}
        assertFalse(state.dismiss(entry))
        assertTrue(entry.isDismissing)
        assertEquals(0, state.depth)
    }
}
