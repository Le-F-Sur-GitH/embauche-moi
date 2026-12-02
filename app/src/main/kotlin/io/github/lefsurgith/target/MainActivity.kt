package io.github.lefsurgith.target

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import io.github.lefsurgith.target.core.data.tracking.TrackingNotifier
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.ui.OpenRequest
import io.github.lefsurgith.target.ui.TargetApp

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val openRequest = mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest.value = intent.openRequest()
        setContent {
            TargetTheme {
                TargetApp(openRequest = openRequest.value, onOpenHandle = { openRequest.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest.value = intent.openRequest()
    }

    /** Notifications open the Suivi tab, or the interview mode of a company. */
    private fun Intent.openRequest(): OpenRequest? = when (val target = getStringExtra(TrackingNotifier.EXTRA_OPEN)) {
        TrackingNotifier.OPEN_TRACKING -> OpenRequest(siren = getStringExtra(TrackingNotifier.EXTRA_SIREN))
        null -> null
        else -> OpenRequest(siren = null, target = target)
    }
}
