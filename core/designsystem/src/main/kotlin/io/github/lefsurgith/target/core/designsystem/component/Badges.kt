package io.github.lefsurgith.target.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme

/** Score out of 100 as a ring that fills up; green from 85, the brand color from 70. */
@Composable
fun ScoreRing(score: Int, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val color = when {
        score >= 85 -> TargetTheme.extra.keep
        score >= 70 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val progress by animateFloatAsState(score.coerceIn(0, 100) / 100f, tween(700), label = "score")
    Box(
        modifier.size(size).semantics {
            contentDescription = "Note $score sur 100"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = Stroke(width = size.toPx() * 0.1f, cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = androidx.compose.ui.geometry.Size(
                this.size.width - stroke.width,
                this.size.height - stroke.width,
            )
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = stroke)
            drawArc(color, -90f, 360f * progress, false, topLeft, arcSize, style = stroke)
        }
        Text(
            "$score",
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.32f).sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A small rounded label with an optional icon: city, size, sector, status. */
@Composable
fun InfoChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(modifier, shape = CircleShape, color = container, contentColor = content) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Colored status pill (Prête, Envoyée, Entretien...). */
@Composable
fun StatusPill(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = container, contentColor = content) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

/** French plural for counts shown to the user: "1 réponse", "2 réponses", "0 réponse". */
fun plural(count: Int, singular: String, plural: String = singular + "s"): String =
    "$count ${if (count <= 1) singular else plural}"
