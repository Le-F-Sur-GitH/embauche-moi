package io.github.lefsurgith.target.feature.outbox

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.mail.AppStatus
import io.github.lefsurgith.target.core.data.mail.LetterCard
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyHeader
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.SectionTitle
import io.github.lefsurgith.target.core.model.mail.MailProvider
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun OutboxEntry(
    onOpenForm: (Long, String, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OutboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val consume by rememberUpdatedState(viewModel::consumeMessage)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consume()
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val mailApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.manualOpened()
    }
    val manual = state.manual
    LaunchedEffect(manual?.mail, manual?.opened) {
        if (manual != null && !manual.opened) {
            runCatching { mailApp.launch(manualIntent(context, manual.mail)) }
                .onFailure { viewModel.manualOpened() }
        }
    }
    if (manual != null && manual.opened) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { Text("Mail envoyé ?") },
            text = {
                Text(
                    "As-tu envoyé ta candidature à ${manual.card.legalName} depuis Yahoo Mail ?" +
                        if (state.manualQueue.isNotEmpty()) " Encore ${state.manualQueue.size} après celle-ci." else "",
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.manualDone(sent = true) }) { Text("Oui, envoyé") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.manualDone(sent = false, stop = true) }) { Text("Arrêter") }
                    TextButton(onClick = { viewModel.manualDone(sent = false) }) { Text("Pas envoyé") }
                }
            },
        )
    }
    if (state.loading) {
        LoadingState("Chargement des envois", modifier)
        return
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Heading("Boîtes d'envoi") }
            if (state.accounts.isEmpty()) {
                item { Text("Ajoute une boîte mail pour pouvoir envoyer. On teste la connexion avant.") }
            }
            items(state.accounts, key = { "account-${it.id}" }) { account ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(account.email, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${account.provider.label} · ${account.dailyQuota} envois par jour au plus",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { viewModel.removeAccount(account.id) }) { Text("Retirer") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = viewModel::openAccount) { Text("Ajouter une boîte") }
                    if (state.accounts.isNotEmpty()) {
                        Text("  Pause", Modifier.weight(1f))
                        Switch(checked = state.paused, onCheckedChange = viewModel::setPaused)
                    }
                }
            }

            val (written, toWrite) = state.writing
            if (toWrite > written) {
                item {
                    BrandCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Lettres en rédaction : $written sur $toWrite",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { if (toWrite == 0) 0f else written.toFloat() / toWrite },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "Elles arrivent ici au fur et à mesure. Tu peux fermer l'appli.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item { Heading("À envoyer (${state.deck.size})") }
            if (state.deck.isEmpty()) {
                item {
                    BrandCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Aucune lettre prête", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Coche des entreprises dans le Tri : leurs lettres s'écrivent toutes seules et " +
                                    "arrivent ici.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                val sendable = state.deck.count { it.canSend }
                if (sendable > 1) {
                    item {
                        io.github.lefsurgith.target.core.designsystem.component.GradientButton(
                            onClick = viewModel::sendAll,
                            enabled = !state.busy && state.accounts.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Tout envoyer ($sendable)") }
                    }
                    item {
                        Text(
                            "Relues par une seconde IA. Envoi étalé aux heures de bureau, " +
                                "dans la limite de chaque boîte. Ou relis-les une par une ci-dessous.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    DeckCard(
                        card = state.deck.first(),
                        enabled = !state.busy,
                        onSend = { viewModel.send(state.deck.first()) },
                        onReject = { viewModel.reject(state.deck.first()) },
                        onEdit = { viewModel.openEdit(state.deck.first()) },
                        onFolder = { viewModel.folderOnly(state.deck.first()) },
                        onForm = { state.deck.first().let { onOpenForm(it.campaignId, it.siren, it.tone.name) } },
                        onSendViaApp = { viewModel.sendViaApp(state.deck.first()) },
                    )
                }
            }

            val viaApp = state.deck.count { it.canSend }
            if (viaApp > 0) {
                item {
                    OutlinedButton(
                        onClick = viewModel::sendAllViaApp,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Tout envoyer avec Yahoo Mail ($viaApp)") }
                }
                item {
                    Text(
                        "Chaque mail s'ouvre tout prêt dans l'appli Yahoo Mail, lettre et CV joints : " +
                            "tu appuies sur Envoyer, et le suivant arrive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val queued = state.items.filter { it.status == AppStatus.QUEUED }
            if (queued.isNotEmpty()) item { Heading("File d'envoi (${queued.size})") }
            items(queued, key = { "q-${it.id}" }) { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.legalName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Prévu ${item.scheduledAt?.let(
                                ::frenchTime,
                            ).orEmpty()} vers ${item.toEmail.orEmpty()}" +
                                (item.error?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { viewModel.cancel(item.id) }) { Text("Annuler") }
                }
            }
            val done = state.items.filter { it.status != AppStatus.QUEUED }
            if (done.isNotEmpty()) {
                item { Heading("Historique") }
                items(done, key = { "d-${it.id}" }) { item ->
                    Column {
                        Text(item.legalName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            statusLabel(item.status) +
                                (item.sentAt?.let { " le ${frenchTime(it)}" } ?: "") +
                                (item.error?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.status ==
                                AppStatus.FAILED
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        HorizontalDivider(Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    state.accountDialog?.let {
        AccountDialogView(
            it,
            onChange = viewModel::changeAccount,
            onSave = viewModel::testAndSaveAccount,
            onClose = viewModel::closeAccount,
        )
    }
    state.editDialog?.let {
        EditDialogView(
            it,
            onChange = viewModel::changeEdit,
            onSave = viewModel::saveEdit,
            onClose = viewModel::closeEdit,
        )
    }
}

/** One letter at a time, no "validate all". */
@Composable
private fun DeckCard(
    card: LetterCard,
    enabled: Boolean,
    onSend: () -> Unit,
    onReject: () -> Unit,
    onEdit: () -> Unit,
    onFolder: () -> Unit,
    onForm: () -> Unit,
    onSendViaApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CompanyHeader(
                card.siren,
                card.legalName,
                subtitle = card.campaignName,
                logoSize = 52.dp,
                titleStyle = MaterialTheme.typography.titleLarge,
            )
            val c = card.contact
            Text(
                if (c?.email !=
                    null
                ) {
                    "À : ${listOfNotNull(c.name, c.email).joinToString(" · ")} (niveau ${c.level.name})"
                } else {
                    "Aucune adresse utilisable"
                },
                color = if (c?.email != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            Text("Objet : ${card.subject}", style = MaterialTheme.typography.titleSmall)
            Text(card.salutation + "\n\n" + card.emailBody, style = MaterialTheme.typography.bodyMedium)
            Text("Pièces jointes : ${card.attachments.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
            if (card.formUrl != null) {
                TextButton(onClick = onForm, enabled = enabled) { Text("Postuler par le formulaire du site") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(onClick = onReject, enabled = enabled) { Text("Écarter") }
                TextButton(onClick = onEdit, enabled = enabled) { Text("Modifier") }
                if (card.canSend) {
                    Button(onClick = onSend, enabled = enabled) { Text("Envoyer") }
                    OutlinedButton(onClick = onSendViaApp, enabled = enabled) { Text("Avec Yahoo Mail") }
                } else {
                    Button(onClick = onFolder, enabled = enabled) { Text("Dossier seulement") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountDialogView(
    d: AccountDialog,
    onChange: ((AccountDialog) -> AccountDialog) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!d.testing) onClose() },
        title = { Text("Ajouter une boîte mail") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MailProvider.entries.filter { it.supported }.forEach { p ->
                        FilterChip(selected = d.provider == p, onClick = {
                            onChange { it.copy(provider = p) }
                        }, label = { Text(p.label) })
                    }
                }
                if (d.provider.needsAppPassword) {
                    Text(appPasswordHelp(d.provider), style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = d.email,
                    onValueChange = { v -> onChange { it.copy(email = v) } },
                    label = { Text("Adresse e-mail") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = d.displayName,
                    onValueChange = { v -> onChange { it.copy(displayName = v) } },
                    label = { Text("Nom affiché") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = d.password,
                    onValueChange = { v -> onChange { it.copy(password = v) } },
                    label = { Text(if (d.provider.needsAppPassword) "Mot de passe d'application" else "Mot de passe") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (d.provider == MailProvider.CUSTOM) {
                    OutlinedTextField(d.smtpHost, { v ->
                        onChange { it.copy(smtpHost = v) }
                    }, label = { Text("Serveur SMTP (SSL 465)") }, singleLine = true)
                    OutlinedTextField(d.imapHost, { v ->
                        onChange { it.copy(imapHost = v) }
                    }, label = { Text("Serveur IMAP (SSL 993)") }, singleLine = true)
                }
                OutlinedTextField(
                    value = d.quota.toString(),
                    onValueChange = { v ->
                        v.filter(Char::isDigit).take(2).toIntOrNull()?.let { q ->
                            onChange { it.copy(quota = q.coerceIn(1, 80)) }
                        }
                    },
                    label = { Text("Envois par jour au plus (80 maximum)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                d.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (d.testing) Text("Test de connexion SMTP et IMAP…")
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled =
                    !d.testing && d.email.isNotBlank() && d.password.isNotBlank(),
            ) {
                Text("Tester et ajouter")
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !d.testing) { Text("Annuler") } },
    )
}

@Composable
private fun EditDialogView(d: EditDialog, onChange: (String, String) -> Unit, onSave: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Modifier : ${d.card.legalName}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(d.body, {
                    onChange(it, d.emailBody)
                }, label = { Text("Lettre") }, minLines = 8, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(d.emailBody, {
                    onChange(d.body, it)
                }, label = { Text("Mail") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                d.problems.forEach {
                    Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text("Contrôler et enregistrer") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    SectionTitle(text, modifier)
}

private fun appPasswordHelp(provider: MailProvider) = when (provider) {
    MailProvider.YAHOO ->
        "Yahoo : ouvre login.yahoo.com/account/security/app-passwords dans un navigateur, " +
            "« Générer un mot de passe d'application », nomme-le Embauche-moi et colle ici les 16 lettres. " +
            "Ton mot de passe habituel ne marche pas. Si Yahoo refuse quand même, pas de souci : " +
            "« Tout envoyer avec Yahoo Mail » envoie depuis l'appli Yahoo, sans rien régler."

    MailProvider.GMAIL ->
        "Gmail : active la validation en deux étapes, puis myaccount.google.com > Sécurité > " +
            "Mots de passe des applications. Colle ici le code de 16 lettres."

    MailProvider.ICLOUD ->
        "iCloud : account.apple.com > Connexion et sécurité > Mots de passe pour app. " +
            "Colle ici le code généré."

    else -> ""
}

private fun statusLabel(status: String) = when (status) {
    AppStatus.SENT -> "Envoyée"
    AppStatus.FAILED -> "Échec"
    AppStatus.CANCELLED -> "Annulée"
    AppStatus.REJECTED -> "Écartée"
    AppStatus.FOLDER_ONLY -> "Dossier seulement"
    else -> status
}

private val FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM à HH:mm", Locale.FRENCH)

private fun frenchTime(epochMillis: Long): String =
    FORMAT.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.of("Europe/Paris")))

private const val YAHOO_MAIL = "com.yahoo.mobile.client.android.mail"

/** The mail filled in, letter and CV attached, opened in Yahoo Mail (or any mail app if it is missing). */
private fun manualIntent(
    context: android.content.Context,
    mail: io.github.lefsurgith.target.core.data.mail.ManualMail,
): android.content.Intent {
    val uris = ArrayList(
        mail.files.map {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", it)
        },
    )
    val send = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
        type = "application/pdf"
        putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(mail.to))
        putExtra(android.content.Intent.EXTRA_SUBJECT, mail.subject)
        putExtra(android.content.Intent.EXTRA_TEXT, mail.body)
        putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val yahoo = runCatching { context.packageManager.getPackageInfo(YAHOO_MAIL, 0) }.isSuccess
    return if (yahoo) {
        send.setPackage(YAHOO_MAIL)
    } else {
        android.content.Intent.createChooser(send, "Envoyer avec")
    }
}
