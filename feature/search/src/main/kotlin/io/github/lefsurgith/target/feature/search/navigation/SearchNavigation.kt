package io.github.lefsurgith.target.feature.search.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.search.CampaignListEntry
import io.github.lefsurgith.target.feature.search.company.CompanyDetailEntry
import io.github.lefsurgith.target.feature.search.editor.CampaignEditorEntry
import io.github.lefsurgith.target.feature.search.results.CampaignResultsEntry
import kotlinx.serialization.Serializable

/** Campaign list (first tab). */
@Serializable
data object SearchRoute

/** Criteria editor of one campaign (spec 2.3). */
@Serializable
data class CampaignEditorRoute(val campaignId: Long)

/** Search progress and filtered companies of one campaign (spec 3.2 to 3.4). */
@Serializable
data class CampaignResultsRoute(val campaignId: Long)

/** Enriched sheet of one company found by a campaign. */
@Serializable
data class CompanyDetailRoute(val campaignId: Long, val siren: String)

fun NavController.navigateToCompanyDetail(campaignId: Long, siren: String) =
    navigate(CompanyDetailRoute(campaignId, siren))

fun NavController.navigateToCampaignResults(campaignId: Long) = navigate(CampaignResultsRoute(campaignId))

fun NavController.navigateToSearch(navOptions: NavOptions? = null) = navigate(SearchRoute, navOptions)

fun NavController.navigateToCampaignEditor(campaignId: Long) = navigate(CampaignEditorRoute(campaignId))

fun NavGraphBuilder.searchScreen(onOpenCampaign: (Long) -> Unit, onOpenResults: (Long) -> Unit) {
    composable<SearchRoute> {
        CampaignListEntry(onOpenCampaign = onOpenCampaign, onOpenResults = onOpenResults)
    }
}

fun NavGraphBuilder.campaignResultsScreen(onOpenCompany: (Long, String) -> Unit) {
    composable<CampaignResultsRoute> {
        CampaignResultsEntry(onOpenCompany = onOpenCompany)
    }
}

fun NavGraphBuilder.companyDetailScreen() {
    composable<CompanyDetailRoute> {
        CompanyDetailEntry()
    }
}

fun NavGraphBuilder.campaignEditorScreen(onClose: () -> Unit) {
    composable<CampaignEditorRoute> {
        CampaignEditorEntry(onClose = onClose)
    }
}
