package io.github.lefsurgith.target.feature.outbox.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.outbox.OutboxEntry
import kotlinx.serialization.Serializable

/** Envoi tab (spec 4.2, 7): mailboxes, letters to validate, queue. */
@Serializable
data object OutboxRoute

fun NavController.navigateToOutbox(navOptions: NavOptions? = null) = navigate(OutboxRoute, navOptions)

fun NavGraphBuilder.outboxScreen() {
    composable<OutboxRoute> { OutboxEntry() }
}
