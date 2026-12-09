package com.maxrave.simpmusic.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Reusable theme surface for the app shell, cards and controls. Glass uses a translucent,
 * highlighted surface rather than placing a backdrop shader inside its own source: that would
 * create a render-feedback loop. Floating controls can additionally use the real liquidGlass
 * primitive when they are siblings of a recorded backdrop.
 */
@Composable
fun Modifier.poleSurface(shape: Shape, fallback: Color): Modifier {
    val scheme = MaterialTheme.colorScheme
    return when (LocalPoleAppearance.current) {
        PoleAppearance.GLASS -> {
            val dark = LocalIsDarkTheme.current
            val edge = if (dark) Color.White else Color.White
            val tint = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
            clip(shape)
                .background(Brush.linearGradient(listOf(
                    tint.copy(alpha = if (dark) .89f else .90f),
                    scheme.surfaceContainer.copy(alpha = if (dark) .78f else .82f),
                    scheme.primaryContainer.copy(alpha = if (dark) .62f else .67f),
                )))
                .border(1.dp, Brush.linearGradient(listOf(edge.copy(alpha = if (dark) .32f else .9f), edge.copy(alpha = .08f), scheme.primary.copy(alpha = .26f))), shape)
        }
        PoleAppearance.EXPRESSIVE -> clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(1.dp, scheme.outlineVariant.copy(alpha = .42f), shape)
        else -> clip(shape).background(fallback)
    }
}
