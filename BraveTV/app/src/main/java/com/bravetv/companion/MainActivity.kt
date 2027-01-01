package com.bravetv.companion

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.bravetv.companion.ui.BraveTvScreen
import com.bravetv.companion.ui.BraveTvViewModel
import com.bravetv.companion.ui.TvPalette
import com.bravetv.companion.ui.TvTab

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_UPDATER = "extra_open_updater"
    }

    private val viewModel: BraveTvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntentExtras(intent)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = TvPalette.BraveOrange,
                    background = TvPalette.Background,
                    surface = TvPalette.Surface
                )
            ) {
                BraveTvScreen(
                    viewModel = viewModel,
                    onLaunchIntent = { targetIntent ->
                        runCatching { startActivity(targetIntent) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemState()
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATER, false) == true) {
            viewModel.selectTab(TvTab.HOME)
            viewModel.checkForUpdates()
        }
    }
}
