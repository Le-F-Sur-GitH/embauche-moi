package io.github.lefsurgith.target.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lefsurgith.target.core.designsystem.theme.BlueDeep
import io.github.lefsurgith.target.core.designsystem.theme.BlueSky
import io.github.lefsurgith.target.core.designsystem.theme.Bricolage
import io.github.lefsurgith.target.core.designsystem.theme.Ink
import io.github.lefsurgith.target.core.designsystem.theme.OnSun
import io.github.lefsurgith.target.core.designsystem.theme.Sun

/** Gradient of the app icon and of the main actions. */
val BrandGradient = Brush.linearGradient(listOf(BlueDeep, BlueSky))
val ActionGradient = Brush.linearGradient(listOf(Color(0xFF2557E8), Color(0xFF2F6BFF), Color(0xFF3A86FF)))

/** The symbol: an M whose last leg is an up-right arrow, white on the blue tile. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier, tile: Boolean = true) {
    Canvas(modifier.size(size).semantics { contentDescription = "Embauche-moi" }) {
        val s = this.size.width / 64f
        if (tile) drawRoundRect(BrandGradient, cornerRadius = CornerRadius(15f * s))
        val path = Path().apply {
            moveTo(17f * s, 45f * s)
            lineTo(17f * s, 21f * s)
            lineTo(32f * s, 36f * s)
            lineTo(47f * s, 21f * s)
            moveTo(36f * s, 21f * s)
            lineTo(47f * s, 21f * s)
            lineTo(47f * s, 32f * s)
        }
        drawPath(
            path,
            if (tile) Color.White else BlueDeep,
            style = Stroke(6.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** "embauche-moi" wordmark, "-moi" in sky blue. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, fontSize: TextUnit = 22.sp) {
    Text(
        buildAnnotatedString {
            append("embauche")
            withStyle(SpanStyle(color = BlueSky)) { append("-moi") }
        },
        modifier = modifier,
        color = Ink,
        fontFamily = Bricolage,
        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
        fontSize = fontSize,
        letterSpacing = (-0.04 * fontSize.value).sp,
    )
}

/** Sun yellow tag, slightly tilted, as in "Grand fou." */
@Composable
fun SunTag(text: String, modifier: Modifier = Modifier, tilt: Float = -4f, fontSize: TextUnit = 13.sp) {
    Text(
        text,
        modifier = modifier
            .rotate(tilt)
            .clip(RoundedCornerShape(10.dp))
            .background(Sun)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = OnSun,
        fontFamily = Bricolage,
        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
        fontSize = fontSize,
    )
}

/**
 * Main action: electric blue gradient pill that shrinks a little when pressed and, with [breathing],
 * glows softly to invite the tap.
 */
@Composable
fun GradientButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    breathing: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val glow = if (breathing) {
        val t = rememberInfiniteTransition(label = "breathe")
        val v by t.animateFloat(
            0.35f,
            0.7f,
            infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "glow",
        )
        v
    } else {
        0.35f
    }
    Box(
        modifier
            .scale(if (pressed) 0.97f else 1f)
            .drawBehind {
                drawRoundRect(
                    Color(0xFF2F6BFF).copy(alpha = if (enabled) glow * 0.6f else 0f),
                    topLeft = Offset(8.dp.toPx(), 10.dp.toPx()),
                    size = this.size.copy(width = this.size.width - 16.dp.toPx()),
                    cornerRadius = CornerRadius(this.size.height / 2),
                )
            }
            .clip(RoundedCornerShape(50))
            .background(
                if (enabled) ActionGradient else Brush.linearGradient(listOf(Color(0xFF223060), Color(0xFF223060))),
            )
            .graphicsLayer { alpha = if (enabled) 1f else 0.6f }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onClick()
                },
            )
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides Color.White,
                androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleLarge.copy(
                    fontSize = 17.sp,
                    color = Color.White,
                ),
            ) { content() }
        }
    }
}
