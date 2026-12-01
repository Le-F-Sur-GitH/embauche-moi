package io.github.lefsurgith.target.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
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

/** Bottom bar destinations, in the order of the application pipeline (search -> sort -> write -> send -> track). */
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
    LETTERS(LettersRoute, LettersRoute::class, Icons.Filled.Edit, R.string.nav_letters),
    OUTBOX(
        OutboxRoute,
        OutboxRoute::class,
        Icons.AutoMirrored.Filled.Send,
        R.string.nav_outbox,
        listOf(FormRoute::class),
    ),
    TRACKING(
        TrackingRoute,
        TrackingRoute::class,
        Icons.Filled.DateRange,
        R.string.nav_tracking,
        listOf(InterviewRoute::class),
    ),
}
