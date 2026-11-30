package io.github.lefsurgith.target.feature.tracking

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme

@Composable
internal fun TrackingScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.DateRange,
        title = stringResource(R.string.feature_tracking_empty_title),
        message = stringResource(R.string.feature_tracking_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun TrackingScreenPreview() {
    TargetTheme(dynamicColor = false) {
        TrackingScreen()
    }
}
