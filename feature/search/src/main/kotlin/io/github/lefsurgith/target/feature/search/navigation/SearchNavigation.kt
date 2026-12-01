package io.github.lefsurgith.target.feature.search.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.search.CampaignListEntry
import io.github.lefsurgith.target.feature.search.editor.CampaignEditorEntry
import kotlinx.serialization.Serializable

/** Campaign list (first tab). */
@Serializable
data object SearchRoute

/** Criteria editor of one campaign (spec 2.3). */
@Serializable
data class CampaignEditorRoute(val campaignId: Long)

fun NavController.navigateToSearch(navOptions: NavOptions? = null) = navigate(SearchRoute, navOptions)

fun NavController.navigateToCampaignEditor(campaignId: Long) = navigate(CampaignEditorRoute(campaignId))

fun NavGraphBuilder.searchScreen(onOpenCampaign: (Long) -> Unit) {
    composable<SearchRoute> {
        CampaignListEntry(onOpenCampaign = onOpenCampaign)
    }
}

fun NavGraphBuilder.campaignEditorScreen(onClose: () -> Unit) {
    composable<CampaignEditorRoute> {
        CampaignEditorEntry(onClose = onClose)
    }
}
