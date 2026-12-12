package com.masdien.musemulti.android

import android.app.KeyguardManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.masdien.musemulti.android.data.DiscussionNotifyWorker
import com.masdien.musemulti.android.ui.MuseApp
import com.masdien.musemulti.android.ui.theme.MuseMultiAccountTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)
        setContent {
            val vm: MuseViewModel = viewModel()
            val state by vm.uiState.collectAsState()
            val lockEnabled = state.config.appLockEnabled
            var isUnlocked by rememberSaveable { mutableStateOf(false) }
            var backgroundedAtMs by rememberSaveable { mutableLongStateOf(0L) }
            var authError by remember { mutableStateOf("") }

            fun triggerDeviceAuth() {
                if (!canAuthenticateDevice(this)) {
                    isUnlocked = true
                    authError = ""
                    vm.showMessage("Kunci layar HP belum aktif; kunci aplikasi otomatis dilewati.")
                    return
                }
                authError = ""
                val executor = ContextCompat.getMainExecutor(this)
                val prompt = BiometricPrompt(
                    this,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            isUnlocked = true
                            authError = ""
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ||
                                errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT
                            ) {
                                isUnlocked = true
                                authError = ""
                            } else {
                                authError = errString.toString()
                            }
                        }
                    },
                )
                prompt.authenticate(buildPromptInfo())
            }

            DisposableEffect(this, vm, lockEnabled, state.discussionConnecting) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            vm.setAppForeground(true)
                            if (lockEnabled && backgroundedAtMs > 0L && !state.discussionConnecting) {
                                val elapsed = System.currentTimeMillis() - backgroundedAtMs
                                if (elapsed > 5_000L) {
                                    isUnlocked = false
                                }
                            }
                            backgroundedAtMs = 0L
                        }
                        Lifecycle.Event.ON_STOP -> {
                            vm.setAppForeground(false)
                            if (lockEnabled && !isChangingConfigurations) {
                                backgroundedAtMs = System.currentTimeMillis()
                            }
                        }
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
                val needsLock = lockEnabled && !isUnlocked
                if (needsLock) {
                    LaunchedEffect(lockEnabled, isUnlocked) {
                        triggerDeviceAuth()
                    }
                    AppLockOverlay(
                        errorText = authError,
                        onUnlockClick = { triggerDeviceAuth() },
                    )
                } else {
                    MuseApp(vm = vm, state = state)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (isDestroyed || isFinishing) return
        val vm = ViewModelProvider(this)[MuseViewModel::class.java]
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> vm.trimInactiveWebViews(keepCount = 1)
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> vm.trimInactiveWebViews(keepCount = 2)
        }
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        if (intent?.getStringExtra(DiscussionNotifyWorker.EXTRA_OPEN_DESTINATION) == "discussion") {
            val vm = ViewModelProvider(this)[MuseViewModel::class.java]
            vm.setDestination(AppDestination.DISCUSSION)
        }
    }

    private fun buildPromptInfo(): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka Muse Multi-Account")
            .setSubtitle("Verifikasi sidik jari atau kunci layar HP Anda")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        return builder.build()
    }

    companion object {
        fun canAuthenticateDevice(activity: FragmentActivity): Boolean {
            val bm = BiometricManager.from(activity)
            val bioOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                ) == BiometricManager.BIOMETRIC_SUCCESS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                ) == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                false
            }
            val km = activity.getSystemService(KeyguardManager::class.java)
            return bioOk || (km?.isDeviceSecure == true)
        }
    }
}

@Composable
private fun AppLockOverlay(
    errorText: String,
    onUnlockClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Muse Terkunci",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "Gunakan sidik jari atau kunci layar HP untuk mengakses akun Muse dan Ruang Diskusi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (errorText.isNotEmpty()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(onClick = onUnlockClick) {
                    Text("Buka Kunci")
                }
            }
        }
    }
}
