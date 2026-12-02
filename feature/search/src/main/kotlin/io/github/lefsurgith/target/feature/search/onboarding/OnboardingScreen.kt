package io.github.lefsurgith.target.feature.search.onboarding

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.BrandMark
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.theme.Blue
import io.github.lefsurgith.target.core.designsystem.theme.BlueLight
import io.github.lefsurgith.target.core.designsystem.theme.Coral
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.Mint
import io.github.lefsurgith.target.core.designsystem.theme.Navy
import io.github.lefsurgith.target.core.designsystem.theme.NavyCard
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine
import io.github.lefsurgith.target.core.designsystem.theme.NavyRaised
import io.github.lefsurgith.target.core.model.campaign.ContractType

@Suppress("ktlint:compose:vm-forwarding-check")
@Composable
internal fun OnboardingEntry(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(state.input.finished) { if (state.input.finished) done() }
    OnboardingScreen(state, viewModel, onSkip = onDone, modifier = modifier)
}

@Suppress("ktlint:compose:vm-forwarding-check")
@Composable
private fun OnboardingScreen(
    state: OnboardingUiState,
    vm: OnboardingViewModel,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val i = state.input
    Box(modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF16306E), Navy), radius = 1400f))) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(32.dp)
                Spacer(Modifier.width(12.dp))
                Steps(i.step, Modifier.weight(1f))
                TextButton(onClick = onSkip) { Text("Plus tard", color = InkMuted) }
            }
            AnimatedContent(
                targetState = i.step,
                transitionSpec = {
                    (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut())
                },
                label = "step",
                modifier = Modifier.padding(top = 24.dp),
            ) { step ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (step) {
                        0 -> KeyStep(state, vm)
                        1 -> CvStep(state, vm)
                        else -> SearchStep(state, vm)
                    }
                    i.busy?.let { Busy(it) }
                    i.error?.let { Text(it, color = Coral, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun Steps(step: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (index <= step) Blue else NavyRaised),
            )
        }
    }
}

@Composable
private fun Title(kicker: String, title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(kicker, style = MaterialTheme.typography.labelMedium, color = BlueLight)
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Text(text, color = InkMuted)
    }
}

@Suppress("ktlint:compose:vm-forwarding-check")
@Composable
private fun KeyStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val context = LocalContext.current
        Title(
            "ÉTAPE 1 SUR 3",
            "Branche l'IA",
            "Embauche-moi écrit avec Gemini de Google. La clé est gratuite et se crée en une minute ; " +
                "les bons modèles sont choisis pour toi.",
        )
        if (state.aiReady) {
            Done("L'IA est branchée.")
            GradientButton(onClick = { vm.goTo(1) }, modifier = Modifier.fillMaxWidth()) { Text("Continuer") }
            return
        }
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }) { Text("1. Créer ma clé sur Google AI Studio", color = BlueLight) }
        OutlinedTextField(
            value = state.input.key,
            onValueChange = vm::setKey,
            label = { Text("2. Colle ta clé ici") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        GradientButton(
            onClick = vm::saveKey,
            enabled = state.input.key.isNotBlank() && state.input.busy == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Brancher") }
    }
}

@Suppress("ktlint:compose:vm-forwarding-check")
@Composable
private fun CvStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(vm::importCv)
        }
        val p = state.input.profile
        Title(
            "ÉTAPE 2 SUR 3",
            "Toi, en bref",
            "Ton CV sert de base à toutes les lettres. Rien n'est inventé : seules tes vraies expériences sont citées.",
        )
        if (state.cvReady) {
            Done("CV lu et enregistré. Tu pourras le relire dans ton profil.")
        } else {
            GradientButton(
                onClick = { picker.launch(arrayOf("application/pdf")) },
                enabled = state.input.busy == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Importer mon CV (PDF)") }
        }
        Field("Prénom", p.firstName) { v -> vm.editProfile { it.copy(firstName = v) } }
        Field("Nom", p.lastName) { v -> vm.editProfile { it.copy(lastName = v) } }
        Field("Téléphone", p.phone, KeyboardType.Phone) { v -> vm.editProfile { it.copy(phone = v) } }
        Field("E-mail", p.displayEmail, KeyboardType.Email) { v -> vm.editProfile { it.copy(displayEmail = v) } }
        Field("Ville", p.city) { v -> vm.editProfile { it.copy(city = v) } }
        GradientButton(
            onClick = vm::saveProfileAndContinue,
            enabled = state.cvReady && state.profileReady && state.input.busy == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Continuer") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("ktlint:compose:vm-forwarding-check")
@Composable
private fun SearchStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val i = state.input
        Title(
            "ÉTAPE 3 SUR 3",
            "Ce que tu cherches",
            "Le métier et la zone suffisent : l'appli devine où ton poste existe.",
        )
        OutlinedTextField(
            value = i.jobQuery,
            onValueChange = vm::setJobQuery,
            label = { Text("Métier visé") },
            placeholder = { Text("Ex. administrateur réseau") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        i.jobSuggestions.forEach { job -> Suggestion(job.label) { vm.pickJob(job) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ContractType.ALTERNANCE, ContractType.STAGE, ContractType.CDI, ContractType.CDD).forEach { c ->
                FilterChip(selected = i.contract == c, onClick = { vm.setContract(c) }, label = { Text(c.label) })
            }
        }
        OutlinedTextField(
            value = i.cityQuery,
            onValueChange = vm::setCityQuery,
            label = { Text("Autour de quelle ville ?") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        i.citySuggestions.forEach { city ->
            Suggestion("${city.name} (${city.postalCodes.firstOrNull().orEmpty()})") { vm.pickCity(city) }
        }
        Text("Jusqu'à ${i.radiusKm} km", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = i.radiusKm.toFloat(),
            onValueChange = { vm.setRadius(it.toInt()) },
            valueRange = 5f..50f,
            steps = 8,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Disponible dès maintenant", Modifier.weight(1f))
            Switch(checked = i.immediate, onCheckedChange = vm::setImmediate)
        }
        GradientButton(
            onClick = vm::finish,
            enabled = state.searchReady && i.busy == null,
            breathing = state.searchReady,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("C'est prêt") }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NavyCard)
            .border(1.dp, NavyLine, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun Done(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Mint)
        Text(text)
    }
}

@Composable
private fun Busy(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text, color = InkMuted)
    }
}
