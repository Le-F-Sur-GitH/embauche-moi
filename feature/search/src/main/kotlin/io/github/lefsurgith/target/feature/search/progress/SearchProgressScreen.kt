package io.github.lefsurgith.target.feature.search.progress

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.PipelineProgress
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.HiringMachine
import io.github.lefsurgith.target.core.designsystem.theme.BlueSky
import io.github.lefsurgith.target.core.designsystem.theme.Coral
import io.github.lefsurgith.target.core.designsystem.theme.Ink
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.NavyRaised
import io.github.lefsurgith.target.core.designsystem.theme.Night
import kotlinx.coroutines.delay

/** The search seen as one step: the machine runs, funny lines rotate, the bar fills up. */
@Composable
internal fun SearchProgressEntry(
    onBack: () -> Unit,
    onOpenSort: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchProgressViewModel = hiltViewModel(),
) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    SearchProgressScreen(
        progress = progress,
        onBack = onBack,
        onOpenSort = onOpenSort,
        onRetry = viewModel::retry,
        onStop = {
            viewModel.stop()
            onBack()
        },
        modifier = modifier,
    )
}

@Composable
internal fun SearchProgressScreen(
    progress: PipelineProgress?,
    onBack: () -> Unit,
    onOpenSort: () -> Unit,
    onRetry: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val order = remember { Phrases.shuffled() }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_800)
            index++
        }
    }
    val done = progress?.done == true
    val error = progress?.error
    val phrase = when {
        done -> "C'est prêt, grand fou !"
        error != null -> "La machine a calé."
        else -> order[index % order.size]
    }
    val fraction by animateFloatAsState(progress?.fraction ?: 0f, tween(700), label = "fraction")
    val scored by animateIntAsState(progress?.scored ?: 0, tween(700), label = "scored")
    val found by animateIntAsState(progress?.found ?: 0, tween(700), label = "found")

    Box(
        modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF163584), Night), radius = 1300f)),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Ink)
                }
                Text(
                    "Recherche en cours",
                    color = InkMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.width(48.dp))
            }
            HiringMachine(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .aspectRatio(360f / 340f)
                    .clip(RoundedCornerShape(28.dp)),
            )
            AnimatedContent(
                targetState = phrase,
                transitionSpec = {
                    (fadeIn(tween(400)) + slideInVertically(tween(400)) { it / 3 }) togetherWith
                        (fadeOut(tween(250)) + slideOutVertically(tween(250)) { -it / 3 })
                },
                label = "phrase",
                modifier = Modifier
                    .padding(top = 20.dp)
                    .heightIn(min = 96.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp, lineHeight = 29.sp),
                    textAlign = TextAlign.Center,
                    color = Ink,
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = BlueSky,
                trackColor = NavyRaised,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text(
                    if (scored > 0) "$scored entreprises passées à la moulinette" else "$found entreprises trouvées",
                    color = InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Text("${(fraction * 100).toInt()} %", color = InkMuted, style = MaterialTheme.typography.bodySmall)
            }
            Column(
                Modifier.padding(top = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    done -> GradientButton(onClick = onOpenSort, modifier = Modifier.fillMaxWidth()) {
                        Text("${progress?.proposed ?: 0} entreprises t'attendent")
                    }

                    error != null -> {
                        Text(error, color = Coral, textAlign = TextAlign.Center)
                        GradientButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Relancer") }
                    }

                    else -> {
                        Text(
                            "Tu peux fermer l'appli : la machine tourne sans toi et on te prévient quand c'est prêt.",
                            color = InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = onStop) { Text("Arrêter la machine", color = InkMuted) }
                    }
                }
            }
        }
    }
}

/** The first line always invites a coffee; the others come in random order. */
private fun List<String>.shuffledKeepingFirst() = listOf(first()) + drop(1).shuffled()

private object Phrases {
    private val all = listOf(
        "Va te faire un café, la machine gère.",
        "Ne touche à rien, ça chauffe.",
        "Personne ne sait comment elle marche. Elle marche.",
        "Elle avale l'annuaire en entier.",
        "Le voyant rouge, c'est normal. Enfin, on pense.",
        "Elle lit leurs sites. Tous. Même les moches.",
        "Pression : beaucoup trop. Parfait.",
        "Elle trie les cabinets de recrutement. Poubelle.",
        "Ta future boîte est quelque part dans les tuyaux.",
        "Trois ingénieurs ont démissionné en la voyant.",
        "Elle vérifie que les boîtes existent encore.",
        "Ça fume, ça claque, ça avance.",
        "Elle mesure la distance. À vol d'oiseau et en bus.",
        "Étire-toi un peu, ça te fera du bien.",
        "Elle cherche à qui écrire. La bonne personne.",
        "Elle lit les mentions légales. Personne ne fait ça.",
        "Ne cherche pas à comprendre le schéma.",
        "Un engrenage de plus et elle décolle.",
        "Elle compare les effectifs comme des scores de foot.",
        "Va promener ton chien. Ou celui du voisin.",
        "Elle vient de trouver une pépite. Chut.",
        "Le canon à lettres est chargé.",
        "C'est le moment de ranger ta chambre.",
        "Elle a fait trois fois le tour du code postal.",
        "Un verre d'eau, ça ne te ferait pas de mal.",
        "La vapeur, c'est la motivation qui sort.",
        "Elle a débranché le frein. Exprès.",
        "Elle note chaque boîte sur 100. Sévère mais juste.",
        "Si tu entends un bruit bizarre, c'est elle qui réfléchit.",
        "Encore quelques tours de manivelle.",
        "Elle a rayé une boîte qui ne paie pas ses stagiaires.",
        "Elle est à fond. Vraiment à fond.",
        "Le compteur s'affole, c'est bon signe.",
        "Respire. Ton CV est entre de bonnes mains. Mécaniques.",
        "Elle mouline plus vite que ton ancien patron.",
        "Les tuyaux, c'est pour faire sérieux.",
        "Pendant ce temps, souris. Ça marche aussi en entretien.",
        "Elle fait le tri pour toi. Tu la remercieras plus tard.",
        "Elle envoie fort. Très fort.",
        "Tu peux aller vivre ta vie, elle te prévient à la fin.",
    )

    fun shuffled(): List<String> = all.shuffledKeepingFirst()
}
