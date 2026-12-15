package com.masdien.musemulti.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.AppDestination
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.AppUpdateState
import com.masdien.musemulti.android.ui.screens.AccountsScreen
import com.masdien.musemulti.android.ui.screens.DiscussionScreen
import com.masdien.musemulti.android.ui.screens.MuseWorkspaceScreen
import com.masdien.musemulti.android.ui.screens.SettingsScreen

@Composable
fun MuseApp(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp
        val hideBottomBar = state.destination == AppDestination.MUSE && state.accounts.isNotEmpty()
        val hasUpdate = state.updateState is AppUpdateState.Available ||
            state.updateState is AppUpdateState.ReadyToInstall

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !hideBottomBar) {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        MuseBottomBar(
                            current = state.destination,
                            unreadDiscussion = state.discussionUnreadCount,
                            accountCount = state.accounts.size,
                            hasUpdate = hasUpdate,
                            onSelect = vm::setDestination,
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    MuseNavRail(
                        current = state.destination,
                        unreadDiscussion = state.discussionUnreadCount,
                        accountCount = state.accounts.size,
                        hasUpdate = hasUpdate,
                        onSelect = vm::setDestination,
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.destination) {
                        AppDestination.DISCUSSION -> DiscussionScreen(vm = vm, state = state)
                        AppDestination.ACCOUNTS -> AccountsScreen(vm = vm, state = state)
                        AppDestination.MUSE -> MuseWorkspaceScreen(
                            vm = vm,
                            accounts = state.accounts,
                            activeSlotId = state.activeSlotId,
                            activeCategoryId = state.activeCategoryId,
                            config = state.config,
                            runtimeStatuses = state.runtimeStatuses,
                            multiProfileSupported = state.multiProfileSupported,
                            discussionUnreadCount = state.discussionUnreadCount,
                            updateState = state.updateState,
                            webViewCacheGeneration = state.webViewCacheGeneration,
                        )
                        AppDestination.SETTINGS -> SettingsScreen(vm = vm, state = state)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MuseBottomBar(
    current: AppDestination,
    unreadDiscussion: Int,
    accountCount: Int,
    hasUpdate: Boolean = false,
    onSelect: (AppDestination) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        NavigationBarItem(
            selected = current == AppDestination.ACCOUNTS,
            onClick = { onSelect(AppDestination.ACCOUNTS) },
            icon = {
                BadgedBox(
                    badge = {
                        if (accountCount > 0) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(accountCount.toString())
                            }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Group, contentDescription = "Daftar Akun")
                }
            },
            label = { Text("Akun") },
        )
        NavigationBarItem(
            selected = current == AppDestination.MUSE,
            onClick = { onSelect(AppDestination.MUSE) },
            icon = { Icon(Icons.Rounded.Public, contentDescription = "Workspace Muse") },
            label = { Text("Muse") },
        )
        NavigationBarItem(
            selected = current == AppDestination.DISCUSSION,
            onClick = { onSelect(AppDestination.DISCUSSION) },
            icon = {
                BadgedBox(
                    badge = {
                        if (unreadDiscussion > 0) {
                            Badge {
                                Text(if (unreadDiscussion > 99) "99+" else unreadDiscussion.toString())
                            }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Forum, contentDescription = "Ruang Diskusi")
                }
            },
            label = { Text("Diskusi") },
        )
        NavigationBarItem(
            selected = current == AppDestination.SETTINGS,
            onClick = { onSelect(AppDestination.SETTINGS) },
            icon = {
                BadgedBox(badge = { if (hasUpdate) Badge() }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan")
                }
            },
            label = { Text("Setelan") },
        )
    }
}

@Composable
private fun MuseNavRail(
    current: AppDestination,
    unreadDiscussion: Int,
    accountCount: Int,
    hasUpdate: Boolean = false,
    onSelect: (AppDestination) -> Unit,
) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        NavigationRailItem(
            selected = current == AppDestination.ACCOUNTS,
            onClick = { onSelect(AppDestination.ACCOUNTS) },
            icon = {
                BadgedBox(
                    badge = {
                        if (accountCount > 0) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(accountCount.toString())
                            }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Group, contentDescription = "Daftar Akun")
                }
            },
            label = { Text("Akun") },
        )
        NavigationRailItem(
            selected = current == AppDestination.MUSE,
            onClick = { onSelect(AppDestination.MUSE) },
            icon = { Icon(Icons.Rounded.Public, contentDescription = "Workspace Muse") },
            label = { Text("Muse") },
        )
        NavigationRailItem(
            selected = current == AppDestination.DISCUSSION,
            onClick = { onSelect(AppDestination.DISCUSSION) },
            icon = {
                BadgedBox(
                    badge = {
                        if (unreadDiscussion > 0) {
                            Badge {
                                Text(if (unreadDiscussion > 99) "99+" else unreadDiscussion.toString())
                            }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Forum, contentDescription = "Ruang Diskusi")
                }
            },
            label = { Text("Diskusi") },
        )
        NavigationRailItem(
            selected = current == AppDestination.SETTINGS,
            onClick = { onSelect(AppDestination.SETTINGS) },
            icon = {
                BadgedBox(badge = { if (hasUpdate) Badge() }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan")
                }
            },
            label = { Text("Setelan") },
        )
    }
}
