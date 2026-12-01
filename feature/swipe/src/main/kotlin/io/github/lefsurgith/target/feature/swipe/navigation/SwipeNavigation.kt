package io.github.lefsurgith.target.feature.swipe.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.swipe.deck.SwipeDeckEntry
import kotlinx.serialization.Serializable

/** Swipe tab: campaigns with companies to sort. */
@Serializable
data object SwipeRoute

/** Card deck of one campaign. */
@Serializable
data class SwipeDeckRoute(val campaignId: Long)

fun NavController.navigateToSwipe(navOptions: NavOptions? = null) = navigate(SwipeRoute, navOptions)

fun NavController.navigateToSwipeDeck(campaignId: Long) = navigate(SwipeDeckRoute(campaignId))

fun NavGraphBuilder.swipeScreen(
    onOpenDeck: (Long) -> Unit,
    onOpenDetails: (Long, String) -> Unit,
    onOpenApplications: () -> Unit,
    onOpenHome: () -> Unit,
) {
    composable<SwipeRoute> {
        io.github.lefsurgith.target.feature.swipe.sort.SortEntry(
            onOpenDeck = onOpenDeck,
            onOpenDetails = onOpenDetails,
            onOpenApplications = onOpenApplications,
            onOpenHome = onOpenHome,
        )
    }
}

fun NavGraphBuilder.swipeDeckScreen(onOpenDetails: (Long, String) -> Unit) {
    composable<SwipeDeckRoute> { SwipeDeckEntry(onOpenDetails = onOpenDetails) }
}
