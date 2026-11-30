package io.github.lefsurgith.target.feature.outbox.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.outbox.OutboxScreen
import kotlinx.serialization.Serializable

/** Typed navigation route of the outbox feature. */
@Serializable
data object OutboxRoute

fun NavController.navigateToOutbox(navOptions: NavOptions? = null) = navigate(OutboxRoute, navOptions)

fun NavGraphBuilder.outboxScreen() {
    composable<OutboxRoute> {
        OutboxScreen()
    }
}
