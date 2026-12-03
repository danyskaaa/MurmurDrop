package com.example.voiceflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.voiceflow.ui.drop.DropTheme
import com.example.voiceflow.ui.drop.LiquidSwap
import com.example.voiceflow.ui.onboarding.OnboardingScreen
import com.example.voiceflow.ui.settings.SettingsScreen
import com.example.voiceflow.ui.settings.SettingsViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DropTheme {
                MurmurDropRoot()
            }
        }
    }
}

/** Settings, or the guide on first launch and when replayed from settings. */
@Composable
private fun MurmurDropRoot(viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var replay by rememberSaveable { mutableStateOf(false) }
    LiquidSwap(state.needsOnboarding || replay) { guide ->
        if (guide) {
            OnboardingScreen(
                viewModel = viewModel,
                replay = replay,
                onDone = {
                    replay = false
                    viewModel.completeOnboarding()
                },
            )
        } else {
            SettingsScreen(onOpenGuide = { replay = true }, viewModel = viewModel)
        }
    }
}
