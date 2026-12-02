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

/** Home: the search, the one big button, the counters (first tab). */
@Serializable
data object HomeRoute

/** The machine at work: one search from the first company found to the last one scored. */
@Serializable
data class SearchProgressRoute(val campaignId: Long)

/** First launch in three screens: AI key, CV and profile, job and area. */
@Serializable
data object OnboardingRoute

/** List of every search (opened from the home screen). */
@Serializable
data object SearchRoute

/** Criteria editor of one campaign. */
@Serializable
data class CampaignEditorRoute(val campaignId: Long)

/** Search progress and filtered companies of one campaign. */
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

fun NavController.navigateToSearchProgress(campaignId: Long) = navigate(SearchProgressRoute(campaignId)) {
    launchSingleTop = true
}

fun NavGraphBuilder.homeScreen(
    onOpenOnboarding: () -> Unit,
    onOpenProgress: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenSort: () -> Unit,
    onOpenApplications: () -> Unit,
    onOpenSearches: () -> Unit,
    onOpenSetup: (io.github.lefsurgith.target.feature.search.SetupTarget) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    composable<HomeRoute> {
        io.github.lefsurgith.target.feature.search.home.HomeEntry(
            onOpenOnboarding = onOpenOnboarding,
            onOpenProgress = onOpenProgress,
            onOpenEditor = onOpenEditor,
            onOpenSort = onOpenSort,
            onOpenApplications = onOpenApplications,
            onOpenSearches = onOpenSearches,
            onOpenSetup = onOpenSetup,
            onOpenProfile = onOpenProfile,
            onOpenSettings = onOpenSettings,
        )
    }
}

fun NavGraphBuilder.onboardingScreen(onDone: () -> Unit) {
    composable<OnboardingRoute> {
        io.github.lefsurgith.target.feature.search.onboarding.OnboardingEntry(onDone = onDone)
    }
}

fun NavGraphBuilder.searchProgressScreen(onBack: () -> Unit, onOpenSort: () -> Unit) {
    composable<SearchProgressRoute> {
        io.github.lefsurgith.target.feature.search.progress.SearchProgressEntry(
            onBack = onBack,
            onOpenSort = onOpenSort,
        )
    }
}

fun NavGraphBuilder.searchScreen(
    onOpenCampaign: (Long) -> Unit,
    onOpenResults: (Long) -> Unit,
    onOpenSetup: (io.github.lefsurgith.target.feature.search.SetupTarget) -> Unit = {},
) {
    composable<SearchRoute> {
        CampaignListEntry(onOpenCampaign = onOpenCampaign, onOpenResults = onOpenResults, onOpenSetup = onOpenSetup)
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
