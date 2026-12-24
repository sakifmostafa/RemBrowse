package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.ui.theme.RemMotion

/** The side of a page a gesture's arrow comes in from. */
internal enum class GestureEdge(val alignment: Alignment) {
    LEFT(Alignment.CenterStart), RIGHT(Alignment.CenterEnd), TOP(Alignment.TopCenter)
}

private val ArrowCircle = 44.dp
private val ArrowInset = 16.dp

/**
 * The round arrow a gesture shows over a page. It slides in from the pane's [edge] as the
 * fingers move ([progress], followed while [active]) and fills with the accent colour once
 * letting go does something ([armed]). When the fingers lift it slides back out, or, if the
 * gesture did it ([done]), fades where it is. With animations turned off in Android's settings it
 * doesn't slide: it fades in and out in place. Only a picture: it takes no input, and screen
 * readers skip it. Laid out left to right in every language, because a gesture's direction is
 * physical. [turns] rotates the [icon] with the finger, up to that many degrees.
 */
@Composable
internal fun GestureIndicator(
    edge: GestureEdge,
    icon: ImageVector,
    active: Boolean,
    progress: () -> Float,
    armed: Boolean,
    done: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    turns: Float = 0f
) {
    val stillMotion = rememberReduceMotion()
    val shown by animateFloatAsState(
        targetValue = if (active) progress().coerceIn(0f, 1f) else 0f,
        // Follows the fingers while they are down; leaves on its own, quickly, once they lift
        animationSpec = if (active) snap() else if (done) RemMotion.fastEffects() else RemMotion.defaultEffects(),
        label = "gesture arrow"
    )
    if (!active && shown == 0f) return

    val colors = MaterialTheme.colorScheme
    val pop by animateFloatAsState(
        targetValue = if (armed && !stillMotion) 1.1f else 1f,
        animationSpec = RemMotion.fastSpatial(),
        label = "gesture arrow armed"
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .clearAndSetSemantics { },
            contentAlignment = edge.alignment
        ) {
            Box(
                modifier = Modifier
                    .testTag(testTag)
                    .graphicsLayer {
                        val hidden = -ArrowCircle.toPx()
                        val rest = ArrowInset.toPx()
                        // Where it sits: off the edge at 0, at rest at 1. After a gesture that did
                        // something it stays put while it fades.
                        val place = when {
                            stillMotion -> 1f
                            !active && done -> 1f
                            else -> shown
                        }
                        val inwards = hidden + (rest - hidden) * place
                        when (edge) {
                            GestureEdge.LEFT -> translationX = inwards
                            GestureEdge.RIGHT -> translationX = -inwards
                            GestureEdge.TOP -> translationY = inwards
                        }
                        alpha = when {
                            stillMotion -> if (active) 0.25f + 0.75f * shown else shown
                            active -> 1f
                            else -> shown
                        }
                        scaleX = pop
                        scaleY = pop
                    }
                    .size(ArrowCircle)
                    .shadow(6.dp, CircleShape)
                    .background(if (armed) colors.primary else colors.surfaceContainerHigh, CircleShape)
                    .border(1.dp, if (armed) Color.Transparent else colors.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (armed) colors.onPrimary else colors.onSurface,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { if (!stillMotion) rotationZ = turns * if (!active && done) 1f else shown }
                )
            }
        }
    }
}
