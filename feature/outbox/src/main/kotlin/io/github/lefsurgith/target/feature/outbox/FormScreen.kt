package io.github.lefsurgith.target.feature.outbox

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.LoadingState

/**
 * Spec 7.4: the site's form in a WebView, pre-filled. The app never submits it: the user checks the
 * fields, sends it with the site's own button, then says so here.
 */
@Composable
internal fun FormEntry(onDone: () -> Unit, modifier: Modifier = Modifier, viewModel: FormViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(state.done) { if (state.done) done() }
    val ctx = state.context
    if (state.loading) {
        LoadingState("Ouverture du formulaire", modifier)
        return
    }
    if (ctx == null || state.script == null) {
        Text("Aucun formulaire connu pour cette entreprise.", modifier.padding(16.dp))
        return
    }
    var host by remember { mutableStateOf(Uri.parse(ctx.url).host.orEmpty()) }
    var filled by remember { mutableStateOf<Int?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val fill = { web?.evaluateJavascript(state.script!!) { filled = it.toIntOrNull() } }
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(ctx.legalName, style = MaterialTheme.typography.titleMedium)
            Text("Page : $host", style = MaterialTheme.typography.bodySmall)
            Text(
                filled?.let {
                    "$it champ(s) remplis. Vérifiez, joignez le CV si demandé, puis envoyez avec le bouton du site."
                }
                    ?: "Les champs reconnus seront remplis. Rien n'est envoyé sans vous.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { fill() }) { Text("Remplir") }
                Button(onClick = viewModel::markSubmitted, modifier = Modifier.padding(start = 8.dp)) {
                    Text("J'ai envoyé le formulaire")
                }
            }
        }
        FormWebView(
            url = ctx.url,
            autoFillHost = ctx.validatedSite?.let { Uri.parse(it).host },
            cv = state.cv?.let(Uri::fromFile),
            onReady = { web = it },
            onPage = { page ->
                host = Uri.parse(page).host.orEmpty()
                fill()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun FormWebView(
    url: String,
    autoFillHost: String?,
    cv: Uri?,
    onReady: (WebView) -> Unit,
    onPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val page by rememberUpdatedState(onPage)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, loaded: String) {
                        // Automatic filling only on the validated site; elsewhere the user taps "Remplir".
                        val h = Uri.parse(loaded).host.orEmpty()
                        if (autoFillHost != null &&
                            (h == autoFillHost || h.endsWith(".$autoFillHost") || autoFillHost.endsWith(".$h"))
                        ) {
                            page(loaded)
                        }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        view: WebView,
                        callback: ValueCallback<Array<Uri>>,
                        params: FileChooserParams,
                    ): Boolean {
                        // Offer the CV only; anything else is left to the user.
                        callback.onReceiveValue(cv?.let { arrayOf(it) })
                        return true
                    }
                }
                loadUrl(url)
                onReady(this)
            }
        },
    )
}
