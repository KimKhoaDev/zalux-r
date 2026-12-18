package io.zalux.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import io.zalux.android.ui.glass.AmbientGlassContainer
import io.zalux.android.ui.screens.ZaluxRootScreen
import io.zalux.android.ui.theme.ZaluxTheme
import io.zalux.android.ui.theme.rememberDisplayProfile
import io.zalux.android.viewmodel.ZaluxViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: ZaluxViewModel = viewModel()
            val state by vm.state.collectAsState()
            val dp = rememberDisplayProfile(
                watchPref = state.settings.watchModePref,
                roundPref = state.settings.roundInsetPref,
            )

            ZaluxTheme(
                themePref = state.settings.themePref,
                isWatch = dp.isWatch,
            ) {
                AmbientGlassContainer(glassEnabled = state.settings.liquidGlassEnabled) { backdrop ->
                    ZaluxRootScreen(
                        state = state,
                        vm = vm,
                        dp = dp,
                        backdrop = backdrop,
                    )
                }
            }
        }
    }
}
