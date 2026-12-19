package io.zalux.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import io.zalux.android.notify.NotificationHelper
import io.zalux.android.ui.screens.ZaluxRootScreen
import io.zalux.android.ui.theme.ZaluxTheme
import io.zalux.android.ui.theme.rememberDisplayProfile
import io.zalux.android.viewmodel.ZaluxViewModel

class MainActivity : ComponentActivity() {
    private val vm: ZaluxViewModel by lazy { ViewModelProvider(this)[ZaluxViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationIntent(intent)
        setContent {
            val state by vm.state.collectAsState()
            val dp = rememberDisplayProfile(
                watchPref = state.settings.watchModePref,
                roundPref = state.settings.roundInsetPref,
            )

            ZaluxTheme(
                themePref = state.settings.themePref,
                isWatch = dp.isWatch,
                accentColorIndex = state.settings.accentColorIndex,
            ) {
                ZaluxRootScreen(
                    state = state,
                    vm = vm,
                    dp = dp,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onAppForegroundChanged(true)
    }

    override fun onStop() {
        super.onStop()
        vm.onAppForegroundChanged(false)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            io.zalux.android.bridge.PhotoCache.evictMemory()
            io.zalux.android.bridge.ZaloBridge.nativeShrinkMemory()
        } else if (level >= TRIM_MEMORY_UI_HIDDEN) {
            io.zalux.android.bridge.PhotoCache.trimToHalf()
            io.zalux.android.bridge.ZaloBridge.nativeShrinkMemory()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val tid = intent?.getStringExtra(NotificationHelper.EXTRA_THREAD_ID)?.trim()
        if (!tid.isNullOrEmpty()) {
            vm.openThread(tid)
        }
    }
}
