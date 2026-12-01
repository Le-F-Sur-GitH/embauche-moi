package io.github.lefsurgith.target.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.core.designsystem.theme.Blue
import io.github.lefsurgith.target.core.designsystem.theme.InkSoft
import io.github.lefsurgith.target.core.designsystem.theme.NavyCard
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine

/** Title of the Candidatures tab and its three views, the highlight sliding to the chosen one. */
@Composable
internal fun ApplicationsHeader(
    current: ApplicationSection,
    onSelect: (ApplicationSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Text(
            stringResource(R.string.nav_applications),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        BoxWithConstraints(
            Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(50))
                .background(NavyCard)
                .border(1.dp, NavyLine, RoundedCornerShape(50))
                .padding(4.dp),
        ) {
            val sections = ApplicationSection.entries
            val slot = maxWidth / sections.size
            val x by animateDpAsState(
                slot * current.ordinal,
                spring(dampingRatio = 0.8f, stiffness = 500f),
                label = "pill",
            )
            Box(
                Modifier
                    .offset(x = x)
                    .width(slot)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(Blue),
            )
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                sections.forEach { section ->
                    val on = section == current
                    Box(
                        Modifier
                            .width(slot)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .semantics { selected = on }
                            .clickable(role = Role.Tab) { onSelect(section) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(section.labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) Color.White else InkSoft,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
