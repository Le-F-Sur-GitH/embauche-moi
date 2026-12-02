package io.github.lefsurgith.target.feature.tracking

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.report.ExportFormat
import io.github.lefsurgith.target.core.data.tracking.CallBack
import io.github.lefsurgith.target.core.data.tracking.ReplyView
import io.github.lefsurgith.target.core.data.tracking.TrackedApplication
import io.github.lefsurgith.target.core.data.tracking.TrackingPrefs
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyHeader
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.SectionTitle
import io.github.lefsurgith.target.core.designsystem.component.plural
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import io.github.lefsurgith.target.core.model.report.Dashboard
import io.github.lefsurgith.target.core.model.report.Rate
import io.github.lefsurgith.target.core.model.report.Reports
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Actions of the Suivi tab. */
internal interface TrackingActions {
    fun refresh()

    fun setHandled(replyId: Long)

    fun markReply(applicationId: Long, classification: ReplyClass)

    fun setFollowUp(enabled: Boolean, days: Int)

    fun setPollMinutes(minutes: Int)

    fun setCallScreening(enabled: Boolean)

    fun openInterview(siren: String)

    fun export(format: ExportFormat)
}

@Composable
internal fun TrackingEntry(
    onOpenInterview: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrackingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val consume by rememberUpdatedState(viewModel::consumeMessage)
    val open by rememberUpdatedState(onOpenInterview)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consume()
        }
    }
    val csv =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)) { uri ->
            uri?.let { viewModel.export(it, ExportFormat.CSV) }
        }
    val xlsx =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.XLSX.mimeType)) { uri ->
            uri?.let { viewModel.export(it, ExportFormat.XLSX) }
        }
    val actions = remember(viewModel) {
        object : TrackingActions {
            override fun export(format: ExportFormat) = when (format) {
                ExportFormat.CSV -> csv.launch("suivi-candidatures.csv")
                ExportFormat.XLSX -> xlsx.launch("suivi-candidatures.xlsx")
            }
            override fun refresh() = viewModel.refresh()
            override fun markReply(applicationId: Long, classification: ReplyClass) {
                viewModel.markReply(applicationId, classification)
            }
            override fun setHandled(replyId: Long) {
                viewModel.setHandled(replyId)
            }
            override fun setFollowUp(enabled: Boolean, days: Int) {
                viewModel.setFollowUp(enabled, days)
            }
            override fun setPollMinutes(minutes: Int) {
                viewModel.setPollMinutes(minutes)
            }
            override fun setCallScreening(enabled: Boolean) {
                viewModel.setCallScreening(enabled)
            }
            override fun openInterview(siren: String) = open(siren)
        }
    }
    Box(modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingState("Chargement du suivi")

            state.items.isEmpty() -> EmptyState(
                icon = Icons.Filled.DateRange,
                title = "Rien d'envoyé pour l'instant",
                message = "Tes candidatures envoyées, les réponses et les relances arriveront ici.",
            )

            else -> TrackingList(state, actions)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun TrackingList(state: TrackingUiState, actions: TrackingActions, modifier: Modifier = Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(summaryLine(state.items), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = actions::refresh) { Text("Relever") }
            }
        }
        state.dashboard?.let { d -> item { DashboardCard(d, actions) } }
        if (state.callBacks.isNotEmpty()) {
            item { Heading("À rappeler") }
            items(state.callBacks, key = { "cb-${it.replyId}" }) { CallBackRow(it, actions) }
        }
        item { Heading("Candidatures") }
        items(state.items, key = { it.id }) { ApplicationCard(it, actions) }
        item {
            var open by rememberSaveable { mutableStateOf(false) }
            Column {
                TextButton(onClick = { open = !open }) {
                    Text(if (open) "Masquer les réglages du suivi" else "Réglages du suivi : relances, relève, appels")
                }
                if (open) SettingsCard(state.prefs, actions)
            }
        }
    }
}

/** Sent, replies, rates, interviews, per campaign; L10: per tone and sector with a suggestion. */
@Composable
private fun DashboardCard(d: Dashboard, actions: TrackingActions, modifier: Modifier = Modifier) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Tableau de bord", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BigNumber("${d.total.sent}", "envoyées", Modifier.weight(1f))
                BigNumber(percent(d.total.answerRate), "de réponses", Modifier.weight(1f))
                BigNumber(
                    "${d.total.interviews}",
                    plural(d.total.interviews, "entretien").substringAfter(' '),
                    Modifier.weight(1f),
                )
            }
            if (d.byCampaign.size > 1) {
                Text("Par campagne", style = MaterialTheme.typography.titleSmall)
                d.byCampaign.forEach { RateLine(it) }
            }
            if (d.byTone.isNotEmpty()) {
                Text("Par ton de lettre", style = MaterialTheme.typography.titleSmall)
                d.byTone.forEach { RateLine(it) }
                Text(
                    d.suggestedTone?.let { "Ton le plus efficace jusqu'ici : $it." }
                        ?: "Pas encore assez d'envois (${Reports.MIN_SENT_PER_TONE} par ton) pour comparer les tons.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (d.bySector.size > 1) {
                Text("Par secteur", style = MaterialTheme.typography.titleSmall)
                d.bySector.take(6).forEach { RateLine(it) }
            }
            Row {
                TextButton(onClick = { actions.export(ExportFormat.XLSX) }) { Text("Exporter en XLSX") }
                TextButton(onClick = { actions.export(ExportFormat.CSV) }) { Text("Exporter en CSV") }
            }
        }
    }
}

/** One headline figure of the dashboard: big and blue, its meaning underneath. */
@Composable
private fun BigNumber(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RateLine(rate: Rate, modifier: Modifier = Modifier) {
    Text(
        "${rate.label} : ${plural(rate.sent, "envoyée")}, ${plural(rate.answered, "réponse")} " +
            "(${percent(rate.answerRate)}), ${plural(rate.interviews, "entretien")}",
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier,
    )
}

private fun percent(value: Double) = "${(value * 100).toInt()} %"

@Composable
private fun CallBackRow(cb: CallBack, actions: TrackingActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            CompanyHeader(cb.siren, cb.legalName)
            Text("Réponse positive du ${day(cb.since)}, sans suite depuis.", style = MaterialTheme.typography.bodySmall)
            Row {
                cb.phone?.let { phone ->
                    TextButton(onClick = {
                        context.launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                    }) { Text("Appeler $phone") }
                }
                TextButton(onClick = { actions.openInterview(cb.siren) }) { Text("Briefing") }
                TextButton(onClick = { actions.setHandled(cb.replyId) }) { Text("Fait") }
            }
        }
    }
}

@Composable
private fun ApplicationCard(item: TrackedApplication, actions: TrackingActions, modifier: Modifier = Modifier) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CompanyHeader(item.siren, item.legalName, subtitle = statusLine(item))
            item.replies.forEach { ReplyBlock(item, it, actions) }
            if (item.replies.isEmpty() && item.sentAt != null) {
                Text(
                    "Une réponse dans ta boîte ? Note-la :",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { actions.markReply(item.id, ReplyClass.INTERVIEW) }) { Text("Entretien") }
                    TextButton(onClick = { actions.markReply(item.id, ReplyClass.POSITIVE) }) { Text("Positive") }
                    TextButton(onClick = { actions.markReply(item.id, ReplyClass.NEGATIVE) }) { Text("Refus") }
                }
            }
            if (item.replies.any {
                    it.classification == ReplyClass.INTERVIEW || it.classification == ReplyClass.POSITIVE
                }
            ) {
                TextButton(onClick = { actions.openInterview(item.siren) }) { Text("Mode entretien") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyBlock(
    item: TrackedApplication,
    reply: ReplyView,
    actions: TrackingActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showDraft by rememberSaveable(reply.id) { mutableStateOf(false) }
    val important = reply.classification == ReplyClass.INTERVIEW || reply.classification == ReplyClass.POSITIVE
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "${reply.classification.label} · ${day(reply.receivedAt)}",
            style = MaterialTheme.typography.labelLarge,
            color = if (important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(reply.summary, style = MaterialTheme.typography.bodyMedium)
        reply.interviewAt?.let { at ->
            Text(
                "Entretien : ${dateTime(at)}" +
                    listOfNotNull(reply.interviewPlace, reply.interviewLink).joinToString(prefix = " · ").takeIf {
                        reply.interviewPlace !=
                            null ||
                            reply.interviewLink != null
                    }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            reply.interviewAt?.let { at ->
                OutlinedButton(onClick = {
                    context.launch(
                        calendarIntent(
                            item.legalName,
                            at,
                            reply.interviewPlace ?: reply.interviewLink,
                        ),
                    )
                }) {
                    Text("Ajouter à l'agenda")
                }
            }
            if (reply.draftReply.isNotBlank()) {
                TextButton(onClick = {
                    showDraft = !showDraft
                }) { Text(if (showDraft) "Masquer le brouillon" else "Brouillon de réponse") }
            }
        }
        if (showDraft) {
            Text(reply.draftReply, style = MaterialTheme.typography.bodySmall)
            // Never sent by the app: it opens the user's mail app, where they review and send it themselves.
            TextButton(onClick = {
                context.launch(mailIntent(reply.from, "RE: ${item.legalName}", reply.draftReply))
            }) {
                Text("Ouvrir dans ma messagerie")
            }
        }
    }
}

@Composable
private fun SettingsCard(prefs: TrackingPrefs, actions: TrackingActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        actions.setCallScreening(context.holdsScreeningRole())
    }
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Réglages du suivi", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Relance automatique à J+${prefs.followUpWorkdays} ouvrés", Modifier.weight(1f))
                Switch(checked = prefs.followUpEnabled, onCheckedChange = {
                    actions.setFollowUp(it, prefs.followUpWorkdays)
                })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 10, 15).forEach { d ->
                    FilterChip(
                        selected = d == prefs.followUpWorkdays,
                        onClick = { actions.setFollowUp(prefs.followUpEnabled, d) },
                        label = { Text("J+$d") },
                    )
                }
            }
            Text("Relève des réponses toutes les ${prefs.pollMinutes} minutes")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m ->
                    FilterChip(
                        selected = m == prefs.pollMinutes,
                        onClick = { actions.setPollMinutes(m) },
                        label = { Text("$m min") },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reconnaître les appels des entreprises")
                    Text(
                        "Notification si le numéro publié par une entreprise contactée t'appelle. L'appel n'est jamais bloqué, rien n'est conservé.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = prefs.callScreening,
                    onCheckedChange = { on ->
                        if (!on) {
                            actions.setCallScreening(false)
                        } else if (context.holdsScreeningRole()) {
                            actions.setCallScreening(true)
                        } else {
                            context.getSystemService(
                                RoleManager::class.java,
                            )?.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)?.let(roleRequest::launch)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    SectionTitle(text, modifier)
}

private fun Context.holdsScreeningRole(): Boolean =
    getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

private fun Context.launch(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No app for this action: nothing happens.
    }
}

private fun calendarIntent(company: String, at: Long, where: String?) =
    Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 3_600_000)
        .putExtra(CalendarContract.Events.TITLE, "Entretien $company")
        .putExtra(CalendarContract.Events.EVENT_LOCATION, where.orEmpty())

private fun mailIntent(to: String, subject: String, body: String) = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
    .putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
    .putExtra(Intent.EXTRA_SUBJECT, subject)
    .putExtra(Intent.EXTRA_TEXT, body)

private fun summaryLine(items: List<TrackedApplication>): String {
    val sent = items.count { it.sentAt != null }
    val answered = items.count { a ->
        a.replies.any {
            it.classification != ReplyClass.AUTO_REPLY &&
                it.classification != ReplyClass.BOUNCE
        }
    }
    val interviews = items.count { a -> a.replies.any { it.classification == ReplyClass.INTERVIEW } }
    return "${plural(sent, "envoyée")} · ${plural(answered, "réponse")} · ${plural(interviews, "entretien")}"
}

private fun statusLine(item: TrackedApplication): String = buildString {
    val sentAt = item.sentAt
    when {
        sentAt != null -> append("Envoyée le ${day(sentAt)} à ${item.toEmail.orEmpty()}")
        item.status == "FOLDER_ONLY" -> append("Dossier seulement")
        item.status == "FAILED" -> append("Échec d'envoi")
        else -> append(item.status)
    }
    item.followedUpAt?.let { append(" · relancée le ${day(it)}") }
}

private val PARIS = ZoneId.of("Europe/Paris")
private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)
private val DATE_TIME = DateTimeFormatter.ofPattern("EEEE d MMMM à HH:mm", Locale.FRENCH)

private fun day(epochMillis: Long) = DAY.format(Instant.ofEpochMilli(epochMillis).atZone(PARIS))

private fun dateTime(epochMillis: Long) = DATE_TIME.format(Instant.ofEpochMilli(epochMillis).atZone(PARIS))
