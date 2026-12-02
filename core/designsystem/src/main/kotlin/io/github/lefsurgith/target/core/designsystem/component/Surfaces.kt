package io.github.lefsurgith.target.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.NavyCard
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine

/** The app's card: navy, softly rounded, a thin line around. Same use as a Material card. */
@Composable
fun BrandCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(containerColor = NavyCard),
    border: BorderStroke? = BorderStroke(1.dp, NavyLine),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier, shape = RoundedCornerShape(24.dp), colors = colors, border = border, content = content)
}

/** Title of a section inside a screen, with an optional one-line explanation. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, hint: String? = null) {
    Column(modifier.padding(top = 12.dp)) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = InkMuted)
    }
}
