package io.github.lefsurgith.target.feature.outbox.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.outbox.FormEntry
import io.github.lefsurgith.target.feature.outbox.OutboxEntry
import kotlinx.serialization.Serializable

/** Envoi tab (spec 4.2, 7): mailboxes, letters to validate, queue. */
@Serializable
data object OutboxRoute

/** The site's form for one letter (spec 7.4). */
@Serializable
data class FormRoute(val campaignId: Long, val siren: String, val tone: String)

fun NavController.navigateToOutbox(navOptions: NavOptions? = null) = navigate(OutboxRoute, navOptions)

fun NavController.navigateToForm(campaignId: Long, siren: String, tone: String) =
    navigate(FormRoute(campaignId, siren, tone))

fun NavGraphBuilder.outboxScreen(onOpenForm: (Long, String, String) -> Unit) {
    composable<OutboxRoute> { OutboxEntry(onOpenForm = onOpenForm) }
}

fun NavGraphBuilder.formScreen(onDone: () -> Unit) {
    composable<FormRoute> { FormEntry(onDone = onDone) }
}
