package io.github.lefsurgith.target.feature.outbox

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme

@Composable
internal fun OutboxScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.AutoMirrored.Filled.Send,
        title = stringResource(R.string.feature_outbox_empty_title),
        message = stringResource(R.string.feature_outbox_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun OutboxScreenPreview() {
    TargetTheme(dynamicColor = false) {
        OutboxScreen()
    }
}
