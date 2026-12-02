package io.github.lefsurgith.target.core.designsystem.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine
import io.github.lefsurgith.target.core.designsystem.theme.NavyRaised
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme

/**
 * Shared empty / loading / error states. Every screen must handle all three.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    CenteredColumn(modifier) {
        Halo(icon, MaterialTheme.colorScheme.primary)
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            GradientButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun LoadingState(label: String, modifier: Modifier = Modifier) {
    CenteredColumn(
        modifier.semantics {
            contentDescription = label
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        CircularProgressIndicator()
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ErrorState(message: String, retryLabel: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    CenteredColumn(modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
        Halo(Icons.Filled.Warning, MaterialTheme.colorScheme.error)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        GradientButton(onClick = onRetry) { Text(retryLabel) }
    }
}

/** The icon of an empty or error state, floating in a soft glow of [tint]. */
@Composable
private fun Halo(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    val float = rememberInfiniteTransition(label = "halo")
    val dy by float.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1_800), RepeatMode.Reverse),
        label = "float",
    )
    Box(
        modifier
            .size(120.dp)
            .graphicsLayer { translationY = dy * density }
            .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.28f), Color.Transparent)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(72.dp).background(NavyRaised, CircleShape).border(1.dp, NavyLine, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(36.dp), tint = tint)
        }
    }
}

@Composable
private fun CenteredColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyStatePreview() {
    TargetTheme(dynamicColor = false) {
        EmptyState(
            icon = Icons.Filled.Warning,
            title = "Aucune campagne",
            message = "Créez une campagne pour lancer une recherche.",
            actionLabel = "Créer",
            onAction = {},
        )
    }
}
