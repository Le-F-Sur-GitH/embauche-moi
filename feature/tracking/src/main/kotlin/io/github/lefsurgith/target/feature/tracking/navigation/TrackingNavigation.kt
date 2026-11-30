package io.github.lefsurgith.target.feature.tracking.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.tracking.TrackingScreen
import kotlinx.serialization.Serializable

/** Typed navigation route of the tracking feature. */
@Serializable
data object TrackingRoute

fun NavController.navigateToTracking(navOptions: NavOptions? = null) = navigate(TrackingRoute, navOptions)

fun NavGraphBuilder.trackingScreen() {
    composable<TrackingRoute> {
        TrackingScreen()
    }
}
