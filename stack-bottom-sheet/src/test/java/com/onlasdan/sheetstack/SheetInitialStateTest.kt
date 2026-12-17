package com.onlasdan.sheetstack

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure initial-state rules for the legacy (offset) sheet progress. */
class SheetInitialStateTest {

    @Test
    fun animatedOpenStartsClosed() {
        assertEquals(
            1f,
            initialLegacyFraction(
                visible = true,
                animateIn = true,
                inInspection = false,
                hasMorph = false,
            ),
            0f,
        )
    }

    @Test
    fun morphSheetStartsOpenAfterItsRectSettles() {
        assertEquals(
            0f,
            initialLegacyFraction(
                visible = true,
                animateIn = true,
                inInspection = false,
                hasMorph = true,
            ),
            0f,
        )
    }

    @Test
    fun settledInspectionAndHiddenStarts() {
        assertEquals(
            0f,
            initialLegacyFraction(
                visible = true,
                animateIn = false,
                inInspection = false,
                hasMorph = false,
            ),
            0f,
        )
        assertEquals(
            0f,
            initialLegacyFraction(
                visible = true,
                animateIn = true,
                inInspection = true,
                hasMorph = false,
            ),
            0f,
        )
        assertEquals(
            1f,
            initialLegacyFraction(
                visible = false,
                animateIn = true,
                inInspection = false,
                hasMorph = true,
            ),
            0f,
        )
    }
}
