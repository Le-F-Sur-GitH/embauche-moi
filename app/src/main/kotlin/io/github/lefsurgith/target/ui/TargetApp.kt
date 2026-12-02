package io.github.lefsurgith.target.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.feature.letters.navigation.lettersScreen
import io.github.lefsurgith.target.feature.outbox.navigation.formScreen
import io.github.lefsurgith.target.feature.outbox.navigation.navigateToForm
import io.github.lefsurgith.target.feature.outbox.navigation.outboxScreen
import io.github.lefsurgith.target.feature.profile.navigation.CvReviewRoute
import io.github.lefsurgith.target.feature.profile.navigation.ProfileRoute
import io.github.lefsurgith.target.feature.profile.navigation.cvReviewScreen
import io.github.lefsurgith.target.feature.profile.navigation.navigateToCvReview
import io.github.lefsurgith.target.feature.profile.navigation.navigateToProfile
import io.github.lefsurgith.target.feature.profile.navigation.profileScreen
import io.github.lefsurgith.target.feature.search.navigation.CampaignEditorRoute
import io.github.lefsurgith.target.feature.search.navigation.CampaignResultsRoute
import io.github.lefsurgith.target.feature.search.navigation.CompanyDetailRoute
import io.github.lefsurgith.target.feature.search.navigation.HomeRoute
import io.github.lefsurgith.target.feature.search.navigation.OnboardingRoute
import io.github.lefsurgith.target.feature.search.navigation.SearchProgressRoute
import io.github.lefsurgith.target.feature.search.navigation.SearchRoute
import io.github.lefsurgith.target.feature.search.navigation.campaignEditorScreen
import io.github.lefsurgith.target.feature.search.navigation.campaignResultsScreen
import io.github.lefsurgith.target.feature.search.navigation.companyDetailScreen
import io.github.lefsurgith.target.feature.search.navigation.homeScreen
import io.github.lefsurgith.target.feature.search.navigation.navigateToCampaignEditor
import io.github.lefsurgith.target.feature.search.navigation.navigateToCampaignResults
import io.github.lefsurgith.target.feature.search.navigation.navigateToCompanyDetail
import io.github.lefsurgith.target.feature.search.navigation.navigateToSearchProgress
import io.github.lefsurgith.target.feature.search.navigation.onboardingScreen
import io.github.lefsurgith.target.feature.search.navigation.searchProgressScreen
import io.github.lefsurgith.target.feature.search.navigation.searchScreen
import io.github.lefsurgith.target.feature.settings.navigation.SettingsRoute
import io.github.lefsurgith.target.feature.settings.navigation.navigateToSettings
import io.github.lefsurgith.target.feature.settings.navigation.settingsScreen
import io.github.lefsurgith.target.feature.swipe.navigation.SwipeDeckRoute
import io.github.lefsurgith.target.feature.swipe.navigation.navigateToSwipeDeck
import io.github.lefsurgith.target.feature.swipe.navigation.swipeDeckScreen
import io.github.lefsurgith.target.feature.swipe.navigation.swipeScreen
import io.github.lefsurgith.target.feature.tracking.navigation.interviewScreen
import io.github.lefsurgith.target.feature.tracking.navigation.navigateToInterview
import io.github.lefsurgith.target.feature.tracking.navigation.trackingScreen

/** Where a notification asks the app to open: the Suivi tab, or a company's interview mode. */
data class OpenRequest(val siren: String?, val target: String = "tracking")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TargetApp(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    navGraph: NavGraphBuilder.(NavHostController) -> Unit = { targetNavGraph(it) },
    openRequest: OpenRequest? = null,
    onOpenHandle: () -> Unit = {},
) {
    val handled by androidx.compose.runtime.rememberUpdatedState(onOpenHandle)
    androidx.compose.runtime.LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        when (request.target) {
            "sort" -> navController.navigateToTopLevel(TopLevelDestination.SWIPE)

            "applications" -> navController.navigateToSection(ApplicationSection.TO_SEND)

            "home" -> navController.navigateToTopLevel(TopLevelDestination.HOME)

            else -> {
                navController.navigateToSection(ApplicationSection.TRACKING)
                request.siren?.let(navController::navigateToInterview)
            }
        }
        handled()
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTopLevel = TopLevelDestination.entries.firstOrNull { currentDestination.isOn(it.routeClass) }
    // Tab to highlight: the top-level screen itself, or the tab a sub-screen belongs to.
    val selectedTab = currentTopLevel
        ?: TopLevelDestination.entries.firstOrNull { tab -> tab.children.any { currentDestination.isOn(it) } }

    // Home and the running machine draw their own header.
    val onboarding = currentDestination.isOn(OnboardingRoute::class)
    val ownHeader = onboarding ||
        currentDestination.isOn(HomeRoute::class) ||
        currentDestination.isOn(SearchProgressRoute::class) ||
        currentDestination.isOn(io.github.lefsurgith.target.feature.swipe.navigation.SwipeRoute::class)
    Scaffold(
        modifier = modifier,
        topBar = {
            val section = ApplicationSection.entries.firstOrNull { currentDestination.isOn(it.routeClass) }
            if (section != null) {
                ApplicationsHeader(section, onSelect = navController::navigateToSection)
            } else if (!ownHeader) {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(currentDestination.titleRes(currentTopLevel)),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    navigationIcon = {
                        if (currentTopLevel == null && navController.previousBackStackEntry != null) {
                            IconButton(onClick = navController::navigateUp) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { navController.navigateToProfile(singleTopOptions) }) {
                            Icon(Icons.Filled.Person, contentDescription = stringResource(R.string.action_open_profile))
                        }
                        IconButton(onClick = { navController.navigateToSettings(singleTopOptions) }) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.action_open_settings),
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (!onboarding) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = destination == selectedTab,
                            onClick = { navController.navigateToTopLevel(destination) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(stringResource(destination.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.padding(padding),
        ) {
            navGraph(this, navController)
        }
    }
}

/** Every destination of the app. Separate from the shell so the shell can be tested alone. */
fun NavGraphBuilder.targetNavGraph(navController: NavHostController) {
    homeScreen(
        onOpenOnboarding = { navController.navigate(OnboardingRoute) { launchSingleTop = true } },
        onOpenProgress = navController::navigateToSearchProgress,
        onOpenEditor = navController::navigateToCampaignEditor,
        onOpenSort = { navController.navigateToTopLevel(TopLevelDestination.SWIPE) },
        onOpenApplications = { navController.navigateToSection(ApplicationSection.TO_SEND) },
        onOpenSearches = { navController.navigate(SearchRoute) },
        onOpenSetup = { target -> navController.openSetup(target) },
        onOpenProfile = { navController.navigateToProfile(singleTopOptions) },
        onOpenSettings = { navController.navigateToSettings(singleTopOptions) },
    )
    onboardingScreen(onDone = { navController.popBackStack(HomeRoute, inclusive = false) })
    searchProgressScreen(
        onBack = navController::navigateUp,
        onOpenSort = { navController.navigateToTopLevel(TopLevelDestination.SWIPE) },
    )
    searchScreen(
        onOpenCampaign = navController::navigateToCampaignEditor,
        onOpenResults = navController::navigateToCampaignResults,
        onOpenSetup = { target -> navController.openSetup(target) },
    )
    campaignResultsScreen(onOpenCompany = navController::navigateToCompanyDetail)
    companyDetailScreen()
    campaignEditorScreen(onClose = navController::navigateUp)
    swipeScreen(
        onOpenDeck = navController::navigateToSwipeDeck,
        onOpenDetails = navController::navigateToCompanyDetail,
        onOpenApplications = { navController.navigateToSection(ApplicationSection.LETTERS) },
        onOpenHome = { navController.navigateToTopLevel(TopLevelDestination.HOME) },
    )
    swipeDeckScreen(onOpenDetails = navController::navigateToCompanyDetail)
    lettersScreen()
    outboxScreen(onOpenForm = navController::navigateToForm)
    formScreen(onDone = navController::navigateUp)
    trackingScreen(onOpenInterview = navController::navigateToInterview)
    interviewScreen()
    profileScreen(onOpenCvReview = navController::navigateToCvReview)
    cvReviewScreen(onBack = navController::navigateUp)
    settingsScreen()
}

private val singleTopOptions = navOptions { launchSingleTop = true }

private fun NavHostController.openSetup(target: io.github.lefsurgith.target.feature.search.SetupTarget) =
    when (target) {
        io.github.lefsurgith.target.feature.search.SetupTarget.PROFILE -> navigateToProfile(singleTopOptions)
        io.github.lefsurgith.target.feature.search.SetupTarget.SETTINGS -> navigateToSettings(singleTopOptions)
        io.github.lefsurgith.target.feature.search.SetupTarget.OUTBOX -> navigateToSection(ApplicationSection.TO_SEND)
    }

private fun NavDestination?.isOn(routeClass: kotlin.reflect.KClass<*>): Boolean =
    this?.hierarchy?.any { it.hasRoute(routeClass) } == true

private fun NavDestination?.titleRes(topLevel: TopLevelDestination?): Int = when {
    topLevel != null -> topLevel.labelRes
    isOn(ProfileRoute::class) -> R.string.title_profile
    isOn(SettingsRoute::class) -> R.string.title_settings
    isOn(CvReviewRoute::class) -> R.string.title_cv_review
    isOn(CampaignEditorRoute::class) -> R.string.title_campaign
    isOn(CampaignResultsRoute::class) -> R.string.title_results
    isOn(SearchRoute::class) -> R.string.title_searches
    isOn(CompanyDetailRoute::class) -> R.string.title_company
    isOn(SwipeDeckRoute::class) -> R.string.nav_swipe
    else -> R.string.app_name
}

/** Switches between the views of the Candidatures tab, keeping each one's state. */
private fun NavHostController.navigateToSection(section: ApplicationSection) {
    navigate(section.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        // Never restore: the saved Applications stack may end on another section, which would win.
        restoreState = false
    }
}

/** Standard bottom-bar behaviour: one copy per tab, state saved and restored when switching. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
