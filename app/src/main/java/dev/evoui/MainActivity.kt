package dev.evoui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.evoui.ui.EvoApp
import dev.evoui.ui.EvoViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: EvoViewModel by viewModels {
        EvoViewModel.factory((application as EvoUiApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EvoApp(viewModel)
        }
    }
}