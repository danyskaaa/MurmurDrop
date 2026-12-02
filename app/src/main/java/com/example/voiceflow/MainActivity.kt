package com.example.voiceflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.voiceflow.ui.settings.SettingsScreen
import com.example.voiceflow.ui.theme.MurmurDropTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MurmurDropTheme {
                SettingsScreen()
            }
        }
    }
}
