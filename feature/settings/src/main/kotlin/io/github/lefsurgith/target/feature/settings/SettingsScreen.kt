package io.github.lefsurgith.target.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme

@Composable
internal fun SettingsScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.Settings,
        title = stringResource(R.string.feature_settings_empty_title),
        message = stringResource(R.string.feature_settings_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    TargetTheme(dynamicColor = false) {
        SettingsScreen()
    }
}
