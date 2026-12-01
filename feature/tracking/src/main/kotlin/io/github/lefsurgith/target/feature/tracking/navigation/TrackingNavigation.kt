package io.github.lefsurgith.target.feature.tracking.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.tracking.InterviewEntry
import io.github.lefsurgith.target.feature.tracking.TrackingEntry
import kotlinx.serialization.Serializable

/** Suivi tab (spec 7.5, 7.10). */
@Serializable
data object TrackingRoute

/** Interview mode: briefing, pitch and strengths, full screen. */
@Serializable
data class InterviewRoute(val siren: String)

fun NavController.navigateToTracking(navOptions: NavOptions? = null) = navigate(TrackingRoute, navOptions)

fun NavController.navigateToInterview(siren: String) = navigate(InterviewRoute(siren))

fun NavGraphBuilder.trackingScreen(onOpenInterview: (String) -> Unit) {
    composable<TrackingRoute> { TrackingEntry(onOpenInterview = onOpenInterview) }
}

fun NavGraphBuilder.interviewScreen() {
    composable<InterviewRoute> { InterviewEntry() }
}
