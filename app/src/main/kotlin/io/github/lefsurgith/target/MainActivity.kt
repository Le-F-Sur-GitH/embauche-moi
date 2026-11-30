package io.github.lefsurgith.target

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.ui.TargetApp

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TargetTheme {
                TargetApp()
            }
        }
    }
}
