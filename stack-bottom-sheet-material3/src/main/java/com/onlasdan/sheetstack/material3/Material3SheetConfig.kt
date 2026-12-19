package com.onlasdan.sheetstack.material3

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.onlasdan.sheetstack.SheetConfig
import com.onlasdan.sheetstack.SheetStackHost
import com.onlasdan.sheetstack.SheetStackState

/**
 * Builds a [SheetConfig] from the current [MaterialTheme]: surface
 * container colour, scrim, outline, and the extra-large shape's top corners,
 * so stacked sheets look native next to Material3 components without the
 * core library depending on Material3.
 *
 * Spring stiffness, thresholds, and close conventions keep the core
 * defaults; override any of them through [customize].
 */
@Composable
fun rememberMaterial3SheetConfig(customize: SheetConfig.() -> SheetConfig = { this }): SheetConfig {
    val colors = MaterialTheme.colorScheme
    val shapes = MaterialTheme.shapes
    val base =
        remember(colors, shapes) {
            SheetConfig(
                containerColor = colors.surfaceContainerLow,
                scrimColor = colors.scrim.copy(alpha = 0.40f),
                shape =
                    RoundedCornerShape(
                        topStart = shapes.extraLarge.topStart,
                        topEnd = shapes.extraLarge.topEnd,
                        bottomStart = CornerSize(0),
                        bottomEnd = CornerSize(0),
                    ),
                handleColor = colors.onSurfaceVariant.copy(alpha = 0.40f),
                borderColor = colors.outlineVariant,
                shadowColor = androidx.compose.ui.graphics.Color.Black,
            )
        }
    return base.customize()
}

/**
 * [SheetStackHost] with [rememberMaterial3SheetConfig] applied. Use this
 * in Material3 apps; use the core host with your own [SheetConfig] when
 * the design system is not Material3.
 */
@Composable
fun Material3SheetStackHost(
    state: SheetStackState,
    modifier: Modifier = Modifier,
    config: SheetConfig = rememberMaterial3SheetConfig(),
    content: @Composable () -> Unit,
) {
    SheetStackHost(state = state, modifier = modifier, config = config, content = content)
}
