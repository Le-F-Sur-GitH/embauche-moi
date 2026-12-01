package io.github.lefsurgith.target.feature.profile.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.profile.ProfileEntry
import io.github.lefsurgith.target.feature.profile.review.CvReviewEntry
import kotlinx.serialization.Serializable

/** Typed navigation route of the profile feature. */
@Serializable
data object ProfileRoute

/** Review and validation of the AI extraction of one CV (spec 2.2). */
@Serializable
data class CvReviewRoute(val cvId: Long)

fun NavController.navigateToProfile(navOptions: NavOptions? = null) = navigate(ProfileRoute, navOptions)

fun NavController.navigateToCvReview(cvId: Long) = navigate(CvReviewRoute(cvId))

fun NavGraphBuilder.profileScreen(onOpenCvReview: (Long) -> Unit) {
    composable<ProfileRoute> {
        ProfileEntry(onOpenCvReview = onOpenCvReview)
    }
}

fun NavGraphBuilder.cvReviewScreen(onBack: () -> Unit) {
    composable<CvReviewRoute> {
        CvReviewEntry(onBack = onBack)
    }
}
