package io.github.lefsurgith.target.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.feature.letters.navigation.LettersRoute
import io.github.lefsurgith.target.feature.outbox.navigation.FormRoute
import io.github.lefsurgith.target.feature.outbox.navigation.OutboxRoute
import io.github.lefsurgith.target.feature.search.navigation.CampaignEditorRoute
import io.github.lefsurgith.target.feature.search.navigation.CampaignResultsRoute
import io.github.lefsurgith.target.feature.search.navigation.CompanyDetailRoute
import io.github.lefsurgith.target.feature.search.navigation.HomeRoute
import io.github.lefsurgith.target.feature.search.navigation.SearchProgressRoute
import io.github.lefsurgith.target.feature.search.navigation.SearchRoute
import io.github.lefsurgith.target.feature.swipe.navigation.SwipeDeckRoute
import io.github.lefsurgith.target.feature.swipe.navigation.SwipeRoute
import io.github.lefsurgith.target.feature.tracking.navigation.InterviewRoute
import io.github.lefsurgith.target.feature.tracking.navigation.TrackingRoute
import kotlin.reflect.KClass

/** Bottom bar destinations: home (search), sort, applications (letters, sending, replies). */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    /** Screens opened from this tab: the tab stays highlighted on them. */
    val children: List<KClass<*>> = emptyList(),
) {
    HOME(
        HomeRoute,
        HomeRoute::class,
        Icons.Filled.Home,
        R.string.nav_home,
        listOf(
            SearchRoute::class,
            SearchProgressRoute::class,
            CampaignEditorRoute::class,
            CampaignResultsRoute::class,
            CompanyDetailRoute::class,
        ),
    ),
    SWIPE(SwipeRoute, SwipeRoute::class, Icons.Filled.ThumbUp, R.string.nav_swipe, listOf(SwipeDeckRoute::class)),
    APPLICATIONS(
        OutboxRoute,
        OutboxRoute::class,
        Icons.AutoMirrored.Filled.Send,
        R.string.nav_applications,
        listOf(LettersRoute::class, FormRoute::class, TrackingRoute::class, InterviewRoute::class),
    ),
}

/** The three views of the Candidatures tab, switched from the top of the screen. */
enum class ApplicationSection(val route: Any, val routeClass: KClass<*>, @StringRes val labelRes: Int) {
    TO_SEND(OutboxRoute, OutboxRoute::class, R.string.section_to_send),
    LETTERS(LettersRoute, LettersRoute::class, R.string.section_letters),
    TRACKING(TrackingRoute, TrackingRoute::class, R.string.section_tracking),
}
