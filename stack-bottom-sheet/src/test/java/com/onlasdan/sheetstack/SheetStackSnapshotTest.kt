package com.onlasdan.sheetstack

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

// Neutral-theme baselines: default SheetConfig, no design system involved.
// Record with :stack-bottom-sheet:recordPaparazziDebug, then LOOK at the
// PNGs before accepting them as baselines.
class SheetStackSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Composable
    private fun BaseContent() {
        Box(Modifier.fillMaxSize().background(Color(0xFFE8E8EA))) {
            Column(Modifier.padding(16.dp).padding(top = 48.dp)) {
                BasicText(
                    "Base content",
                    style =
                        TextStyle(
                            color = Color(0xFF1C1C1E),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "Covered by the sheet stack.",
                    style = TextStyle(color = Color(0xFF6B6B70), fontSize = 14.sp),
                )
            }
        }
    }

    @Composable
    private fun SheetBody(
        title: String,
        rows: Int,
    ) {
        BasicText(
            title,
            style =
                TextStyle(
                    color = Color(0xFF1C1C1E),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                ),
        )
        Spacer(Modifier.height(16.dp))
        repeat(rows) { index ->
            if (index > 0) Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF2F2F4)),
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    @Test
    fun singleSheetNeutral() =
        paparazzi.snapshot {
            val state =
                SheetStackState().apply {
                    push(animateIn = false) { SheetBody("Sheet one", rows = 3) }
                }
            SheetStackHost(state = state) { BaseContent() }
        }

    @Composable
    private fun ExpandableBody(height: SheetHeightState) {
        // Poster block + title follow the live height state, the way
        // the showcase expandable demo interpolates its layout.
        Box(
            Modifier
                .fillMaxWidth()
                .height(height.lerp(90.dp, 260.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFF2A9BD)),
        )
        Spacer(Modifier.height(16.dp))
        BasicText(
            "Expandable ${(height.progress * 100).toInt()}%",
            style =
                TextStyle(
                    color = Color(0xFF1C1C1E),
                    fontSize = height.lerp(16f, 28f).sp,
                    fontWeight = FontWeight.Bold,
                ),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Height ${height.currentHeight.value.toInt()} dp of " +
                "${height.availableHeight.value.toInt()} dp. " +
                "Drag the handle; content follows the sheet height.",
            style = TextStyle(color = Color(0xFF6B6B70), fontSize = 14.sp),
        )
    }

    @Test
    fun expandableCollapsedNeutral() =
        paparazzi.snapshot {
            val state =
                SheetStackState().apply {
                    push(
                        animateIn = false,
                        options = SheetOptions.segmented(0.38f, 0.92f),
                    ) { height -> ExpandableBody(height) }
                }
            SheetStackHost(state = state) { BaseContent() }
        }

    @Test
    fun expandableExpandedNeutral() =
        paparazzi.snapshot {
            val state =
                SheetStackState().apply {
                    push(
                        animateIn = false,
                        options =
                            SheetOptions.segmented(
                                0.38f,
                                0.92f,
                                initialDetentIndex = 1,
                            ),
                    ) { height -> ExpandableBody(height) }
                }
            SheetStackHost(state = state) { BaseContent() }
        }

    @Test
    fun flexibleNonModalNeutral() =
        paparazzi.snapshot {
            // Non-modal: no scrim, base content undimmed behind the sheet.
            val state =
                SheetStackState().apply {
                    push(
                        animateIn = false,
                        options =
                            SheetOptions.segmented(
                                0.3f,
                                0.6f,
                                0.92f,
                                modal = false,
                                nestedScroll = true,
                            ),
                    ) { SheetBody("Non-modal flexible", rows = 2) }
                }
            SheetStackHost(state = state) { BaseContent() }
        }

    @Test
    fun morphMidwayNeutral() =
        paparazzi.snapshot {
            // Container transform frozen mid-morph: bounds/shape between
            // the origin pill (top) and the sheet rect (bottom).
            Box(Modifier.fillMaxSize()) {
                BaseContent()
                StackBottomSheetImpl(
                    visible = true,
                    onDismiss = {},
                    animateIn = false,
                    morphOrigin =
                        SheetMorphOrigin(
                            Rect(left = 48f, top = 420f, right = 1032f, bottom = 570f),
                        ),
                    morphProgressOverride = 0.55f,
                ) { SheetBody("Morphing sheet", rows = 2) }
            }
        }

    @Test
    fun threeStackedSheetsNeutral() =
        paparazzi.snapshot {
            val state =
                SheetStackState().apply {
                    push(animateIn = false) { SheetBody("Sheet one", rows = 4) }
                    push(animateIn = false) { SheetBody("Sheet two", rows = 3) }
                    push(animateIn = false) { SheetBody("Sheet three", rows = 2) }
                }
            SheetStackHost(state = state) { BaseContent() }
        }
}
