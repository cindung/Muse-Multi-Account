package com.masdien.musemulti.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.masdien.musemulti.android.ui.MuseApp
import com.masdien.musemulti.android.ui.theme.MuseMultiAccountTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MuseViewModel = viewModel()
            val state by vm.uiState.collectAsState()
            DisposableEffect(this, vm) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> vm.setAppForeground(true)
                        Lifecycle.Event.ON_STOP -> vm.setAppForeground(false)
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            MuseMultiAccountTheme(
                themeMode = state.config.theme,
                forceDarkSystemBars = state.destination == AppDestination.MUSE && state.accounts.isNotEmpty(),
            ) {
                MuseApp(vm = vm, state = state)
            }
        }
    }
}
