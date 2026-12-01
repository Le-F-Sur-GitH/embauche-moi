package io.github.lefsurgith.target.feature.swipe.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.swipe.SwipeHomeEntry
import io.github.lefsurgith.target.feature.swipe.deck.SwipeDeckEntry
import kotlinx.serialization.Serializable

/** Swipe tab: campaigns with companies to sort. */
@Serializable
data object SwipeRoute

/** Card deck of one campaign (spec 4.1). */
@Serializable
data class SwipeDeckRoute(val campaignId: Long)

fun NavController.navigateToSwipe(navOptions: NavOptions? = null) = navigate(SwipeRoute, navOptions)

fun NavController.navigateToSwipeDeck(campaignId: Long) = navigate(SwipeDeckRoute(campaignId))

fun NavGraphBuilder.swipeScreen(onOpenDeck: (Long) -> Unit) {
    composable<SwipeRoute> { SwipeHomeEntry(onOpenDeck = onOpenDeck) }
}

fun NavGraphBuilder.swipeDeckScreen(onOpenDetails: (Long, String) -> Unit) {
    composable<SwipeDeckRoute> { SwipeDeckEntry(onOpenDetails = onOpenDetails) }
}
