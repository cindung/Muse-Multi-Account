package com.masdien.musemulti.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.AccountRuntimeStatus
import com.masdien.musemulti.android.data.CategoryItem
import com.masdien.musemulti.android.data.MuseConstants

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    var editingAccount by remember { mutableStateOf<AccountItem?>(null) }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var showCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var deletingAccount by remember { mutableStateOf<AccountItem?>(null) }

    val selectedCat = state.selectedCategoryId
    val filteredAccounts = remember(state.accounts, state.config.categories, selectedCat) {
        if (selectedCat == null) {
            state.accounts
        } else {
            val cat = state.config.categories.firstOrNull { it.id == selectedCat }
            val ids = cat?.accountIds?.toSet() ?: emptySet()
            state.accounts.filter { it.slotId in ids }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = {
                    Text(
                        text = "Akun Muse (${state.accounts.size}/${MuseConstants.SLOTS.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                actions = {
                    IconButton(onClick = { showCategoryDialog = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Buat kategori baru")
                    }
                },
            )
        },
        floatingActionButton = {
            if (state.accounts.size < MuseConstants.SLOTS.size) {
                FloatingActionButton(
                    onClick = {
                        editingAccount = null
                        showAccountSheet = true
                    },
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Tambah akun Muse")
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Compact typographic metrics strip (no hero-card boilerplate)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                MetricReadout(label = "Total Akun", value = state.accounts.size.toString())
                MetricReadout(label = "Kategori", value = state.config.categories.size.toString())
                MetricReadout(
                    label = "Slot Kosong",
                    value = (MuseConstants.SLOTS.size - state.accounts.size).toString(),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Category Filter Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCat == null,
                    onClick = { vm.selectCategoryFilter(null) },
                    label = { Text("Semua (${state.accounts.size})") },
                )
                for (cat in state.config.categories) {
                    FilterChip(
                        selected = selectedCat == cat.id,
                        onClick = { vm.selectCategoryFilter(if (selectedCat == cat.id) null else cat.id) },
                        label = { Text("${cat.name} (${cat.accountIds.size})") },
                    )
                }
            }

            if (filteredAccounts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (state.accounts.isEmpty()) {
                            "Belum ada akun Muse. Ketuk + untuk menambah akun pertama dengan sesi terisolasi."
                        } else {
                            "Belum ada akun di kategori ini."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filteredAccounts, key = { it.slotId }) { acc ->
                        val expanded = state.config.sidebar.expandedDetailsByAccountId[acc.slotId] ?: false
                        val runtime = state.runtimeStatuses[acc.slotId] ?: AccountRuntimeStatus.Unloaded
                        AccountListRow(
                            account = acc,
                            categories = state.config.categories,
                            isActive = state.activeSlotId == acc.slotId,
                            expanded = expanded,
                            runtimeStatus = runtime,
                            onOpen = { vm.openAccountInMuse(acc.slotId) },
                            onToggleExpand = { vm.toggleAccountExpanded(acc.slotId) },
                            onEdit = {
                                editingAccount = acc
                                showAccountSheet = true
                            },
                            onDelete = { deletingAccount = acc },
                            onToggleCategory = { catId, member ->
                                vm.toggleAccountInCategory(acc.slotId, catId, member)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showAccountSheet) {
        ModalBottomSheet(onDismissRequest = { showAccountSheet = false }) {
            AccountFormSheet(
                initial = editingAccount,
                onCancel = { showAccountSheet = false },
                onSubmit = { name, email, note, colorIdx ->
                    val target = editingAccount
                    if (target == null) {
                        vm.addAccount(name, email, note, colorIdx)
                    } else {
                        vm.updateAccount(target.slotId, name, email, note, colorIdx)
                    }
                    showAccountSheet = false
                },
            )
        }
    }

    if (showCategoryDialog) {
        var catName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("Buat Kategori") },
            text = {
                OutlinedTextField(
                    value = catName,
                    onValueChange = { catName = it },
                    label = { Text("Nama kategori") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.createCategory(catName)
                        showCategoryDialog = false
                    },
                    enabled = catName.isNotBlank(),
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryDialog = false }) {
                    Text("Batal")
                }
            },
        )
    }

    deletingAccount?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingAccount = null },
            title = { Text("Hapus akun \"${target.name}\"?") },
            text = {
                Text(
                    "Menghapus akun ini akan menghapus profil sesi & cookies login khusus slot ${target.slotId}. Akun Muse lainnya tetap aman.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteAccount(target.slotId)
                        deletingAccount = null
                    },
                ) {
                    Text("Hapus Akun")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAccount = null }) {
                    Text("Batal")
                }
            },
        )
    }
}

@Composable
internal fun MetricReadout(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AccountListRow(
    account: AccountItem,
    categories: List<CategoryItem>,
    isActive: Boolean,
    expanded: Boolean,
    runtimeStatus: AccountRuntimeStatus,
    onOpen: () -> Unit,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleCategory: (String, Boolean) -> Unit,
) {
    val slotNum = account.slotId.removePrefix("acc-").toIntOrNull()?.minus(1)?.coerceAtLeast(0) ?: 0
    val colorIdx = if (account.colorIndex in MuseConstants.AVATAR_COLORS.indices) {
        account.colorIndex
    } else {
        slotNum % MuseConstants.AVATAR_COLORS.size
    }
    val avatarColor = Color(MuseConstants.AVATAR_COLORS[colorIdx])

    val statusText = when (runtimeStatus) {
        AccountRuntimeStatus.Online -> "Online"
        AccountRuntimeStatus.Loading -> "Memuat…"
        AccountRuntimeStatus.LoginRequired -> "Perlu Login"
        is AccountRuntimeStatus.Error -> "Error"
        AccountRuntimeStatus.Unloaded -> "Siap"
    }

    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpen),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(avatarColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = account.name.take(2).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(account.note.ifBlank { null }, statusText).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Sembunyikan detail" else "Tampilkan detail",
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (account.email.isNotBlank()) {
                        Text(
                            text = "Email: ${account.email}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Slot Sesi: ${account.slotId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (categories.isNotEmpty()) {
                        Text("Keanggotaan Kategori:", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (cat in categories) {
                                val inCat = account.slotId in cat.accountIds
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleCategory(cat.id, !inCat) }
                                        .padding(end = 6.dp),
                                ) {
                                    Checkbox(
                                        checked = inCat,
                                        onCheckedChange = { checked -> onToggleCategory(cat.id, checked) },
                                    )
                                    Text(cat.name, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onEdit,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit")
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Hapus", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountFormSheet(
    initial: AccountItem?,
    onCancel: () -> Unit,
    onSubmit: (String, String, String, Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var email by rememberSaveable { mutableStateOf(initial?.email.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(initial?.note.orEmpty()) }
    var colorIdx by rememberSaveable { mutableIntStateOf(initial?.colorIndex ?: 0) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (initial == null) "Tambah Akun Muse" else "Edit Akun Muse",
            style = MaterialTheme.typography.titleMedium,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 30) name = it },
            label = { Text("Nama profil / AI (mis. Aksara)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= 100) note = it },
            label = { Text("Role / Catatan (mis. Brief)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = email,
            onValueChange = { if (it.length <= 80) email = it },
            label = { Text("Email (opsional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Warna:", style = MaterialTheme.typography.labelLarge)
            MuseConstants.AVATAR_COLORS.forEachIndexed { idx, hex ->
                val selected = colorIdx == idx
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { colorIdx = idx },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "Dipilih",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Batal")
            }
            Button(
                onClick = { onSubmit(name, email, note, colorIdx) },
                enabled = name.isNotBlank(),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Simpan")
            }
        }
    }
}
