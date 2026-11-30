package io.github.lefsurgith.target.feature.swipe.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.swipe.SwipeScreen
import kotlinx.serialization.Serializable

/** Typed navigation route of the swipe feature. */
@Serializable
data object SwipeRoute

fun NavController.navigateToSwipe(navOptions: NavOptions? = null) = navigate(SwipeRoute, navOptions)

fun NavGraphBuilder.swipeScreen() {
    composable<SwipeRoute> {
        SwipeScreen()
    }
}
