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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapVert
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.masdien.musemulti.android.data.ConfigStore
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.ui.theme.SemanticSuccess
import com.masdien.musemulti.android.ui.theme.SemanticWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    var editingSlotId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingAccount = remember(editingSlotId, state.accounts) {
        editingSlotId?.let { id -> state.accounts.firstOrNull { it.slotId == id } }
    }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var formSessionId by rememberSaveable { mutableIntStateOf(0) }
    var showCategoryManager by rememberSaveable { mutableStateOf(false) }
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    var uncategorizedCollapsed by rememberSaveable { mutableStateOf(false) }
    var deletingAccount by remember { mutableStateOf<AccountItem?>(null) }

    val selectedCat = state.selectedCategoryId
    val orderedCategories = remember(state.config.categories) {
        ConfigStore.orderedCategoriesFlat(state.config.categories)
    }
    val flatCategories = remember(orderedCategories) {
        orderedCategories.map { it.first }
    }
    val accountsByCategoryId = remember(state.accounts, state.config, orderedCategories) {
        orderedCategories.associate { (cat, _) ->
            cat.id to ConfigStore.orderedAccounts(state.accounts, state.config, cat.id)
        }
    }
    val filteredAccounts = remember(state.accounts, state.config, selectedCat) {
        ConfigStore.orderedAccounts(state.accounts, state.config, selectedCat)
    }
    val uncategorizedAccounts = remember(state.accounts, state.config) {
        val catIds = state.config.categories.flatMap { it.accountIds }.toSet()
        ConfigStore.orderedAccounts(state.accounts, state.config, null).filterNot { it.slotId in catIds }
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
                    val canReorder = if (selectedCat == null && orderedCategories.isNotEmpty()) {
                        state.accounts.size > 1
                    } else {
                        filteredAccounts.size > 1
                    }
                    if (canReorder) {
                        IconButton(onClick = { reorderMode = !reorderMode }) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = if (reorderMode) "Selesai mengurutkan" else "Urutkan posisi akun",
                                tint = if (reorderMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    IconButton(onClick = { showCategoryManager = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Pengaturan kategori")
                    }
                },
            )
        },
        floatingActionButton = {
            if (!reorderMode) {
                FloatingActionButton(
                    onClick = {
                        if (state.accounts.size >= MuseConstants.SLOTS.size) {
                            vm.showMessage(
                                "Maksimal ${MuseConstants.SLOTS.size} akun Muse sudah terpakai. Hapus salah satu akun dulu untuk menambah baru.",
                            )
                        } else {
                            editingSlotId = null
                            formSessionId++
                            showAccountSheet = true
                        }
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
                for ((cat, depth) in orderedCategories) {
                    val prefix = if (depth > 0) "└ " else ""
                    FilterChip(
                        selected = selectedCat == cat.id,
                        onClick = { vm.selectCategoryFilter(if (selectedCat == cat.id) null else cat.id) },
                        label = { Text("$prefix${cat.name} (${cat.accountIds.size})") },
                    )
                }
            }

            if (reorderMode && (filteredAccounts.size > 1 || (selectedCat == null && state.accounts.size > 1))) {
                val scopeLabel = if (selectedCat == null) {
                    if (orderedCategories.isNotEmpty()) "per Kategori" else "Semua"
                } else {
                    state.config.categories.firstOrNull { it.id == selectedCat }?.name ?: "Kategori"
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Urutkan ($scopeLabel): ketuk ▲ / ▼",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        TextButton(onClick = { reorderMode = false }) {
                            Text("Selesai")
                        }
                    }
                }
            }

            val useGroupedLayout = selectedCat == null && orderedCategories.isNotEmpty() && state.accounts.isNotEmpty()
            if (!useGroupedLayout && filteredAccounts.isEmpty()) {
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
                            "Belum ada akun di kategori ini. Ketuk ikon folder di kanan atas untuk memilih anggota kategori."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (useGroupedLayout) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    for ((cat, depth) in orderedCategories) {
                        val catAccounts = accountsByCategoryId[cat.id].orEmpty()
                        item(key = "cat_hdr_${cat.id}") {
                            CategoryGroupHeader(
                                name = cat.name,
                                count = catAccounts.size,
                                collapsed = cat.collapsed,
                                indentDp = depth * 14,
                                onToggle = { vm.toggleCategoryCollapsed(cat.id) },
                            )
                        }
                        if (!cat.collapsed) {
                            if (catAccounts.isEmpty()) {
                                item(key = "cat_empty_${cat.id}") {
                                    Text(
                                        text = "Belum ada akun di kategori ini",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = (depth * 14 + 28).dp, bottom = 4.dp),
                                    )
                                }
                            } else {
                                itemsIndexed(catAccounts, key = { _, acc -> "cat_${cat.id}_${acc.slotId}" }) { index, acc ->
                                    val expanded = state.config.sidebar.expandedDetailsByAccountId[acc.slotId] ?: false
                                    val runtime = state.runtimeStatuses[acc.slotId] ?: AccountRuntimeStatus.Unloaded
                                    val isActiveInCat = state.activeSlotId == acc.slotId &&
                                        (state.activeCategoryId == cat.id || state.activeCategoryId == null)
                                    AccountListRow(
                                        account = acc,
                                        categories = flatCategories,
                                        isActive = isActiveInCat,
                                        expanded = expanded,
                                        runtimeStatus = runtime,
                                        modifier = Modifier.padding(start = (depth * 14 + 8).dp),
                                        onOpen = { vm.openAccountInMuse(acc.slotId, cat.id) },
                                        onToggleExpand = { vm.toggleAccountExpanded(acc.slotId) },
                                        onEdit = {
                                            editingSlotId = acc.slotId
                                            formSessionId++
                                            showAccountSheet = true
                                        },
                                        onDelete = { deletingAccount = acc },
                                        onToggleCategory = { catId, member ->
                                            vm.toggleAccountInCategory(acc.slotId, catId, member)
                                        },
                                        reorderMode = reorderMode,
                                        canMoveUp = index > 0,
                                        canMoveDown = index < catAccounts.lastIndex,
                                        onMoveUp = { vm.moveAccountOrder(acc.slotId, -1, cat.id) },
                                        onMoveDown = { vm.moveAccountOrder(acc.slotId, 1, cat.id) },
                                    )
                                }
                            }
                        }
                    }

                    if (uncategorizedAccounts.isNotEmpty()) {
                        item(key = "uncat_hdr") {
                            CategoryGroupHeader(
                                name = "Tanpa Kategori",
                                count = uncategorizedAccounts.size,
                                collapsed = uncategorizedCollapsed,
                                indentDp = 0,
                                onToggle = { uncategorizedCollapsed = !uncategorizedCollapsed },
                            )
                        }
                        if (!uncategorizedCollapsed) {
                            itemsIndexed(uncategorizedAccounts, key = { _, acc -> "uncat_${acc.slotId}" }) { index, acc ->
                                val expanded = state.config.sidebar.expandedDetailsByAccountId[acc.slotId] ?: false
                                val runtime = state.runtimeStatuses[acc.slotId] ?: AccountRuntimeStatus.Unloaded
                                val isActiveUncat = state.activeSlotId == acc.slotId && state.activeCategoryId == null
                                AccountListRow(
                                    account = acc,
                                    categories = flatCategories,
                                    isActive = isActiveUncat,
                                    expanded = expanded,
                                    runtimeStatus = runtime,
                                    modifier = Modifier.padding(start = 8.dp),
                                    onOpen = { vm.openAccountInMuse(acc.slotId, null) },
                                    onToggleExpand = { vm.toggleAccountExpanded(acc.slotId) },
                                    onEdit = {
                                        editingSlotId = acc.slotId
                                        formSessionId++
                                        showAccountSheet = true
                                    },
                                    onDelete = { deletingAccount = acc },
                                    onToggleCategory = { catId, member ->
                                        vm.toggleAccountInCategory(acc.slotId, catId, member)
                                    },
                                    reorderMode = reorderMode,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < uncategorizedAccounts.lastIndex,
                                    onMoveUp = { vm.moveAccountOrder(acc.slotId, -1, null) },
                                    onMoveDown = { vm.moveAccountOrder(acc.slotId, 1, null) },
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(filteredAccounts, key = { _, acc -> acc.slotId }) { index, acc ->
                        val expanded = state.config.sidebar.expandedDetailsByAccountId[acc.slotId] ?: false
                        val runtime = state.runtimeStatuses[acc.slotId] ?: AccountRuntimeStatus.Unloaded
                        val isActiveLocal = state.activeSlotId == acc.slotId &&
                            (selectedCat == null || state.activeCategoryId == selectedCat || state.activeCategoryId == null)
                        AccountListRow(
                            account = acc,
                            categories = flatCategories,
                            isActive = isActiveLocal,
                            expanded = expanded,
                            runtimeStatus = runtime,
                            onOpen = { vm.openAccountInMuse(acc.slotId, selectedCat) },
                            onToggleExpand = { vm.toggleAccountExpanded(acc.slotId) },
                            onEdit = {
                                editingSlotId = acc.slotId
                                formSessionId++
                                showAccountSheet = true
                            },
                            onDelete = { deletingAccount = acc },
                            onToggleCategory = { catId, member ->
                                vm.toggleAccountInCategory(acc.slotId, catId, member)
                            },
                            reorderMode = reorderMode,
                            canMoveUp = index > 0,
                            canMoveDown = index < filteredAccounts.lastIndex,
                            onMoveUp = { vm.moveAccountOrder(acc.slotId, -1, selectedCat) },
                            onMoveDown = { vm.moveAccountOrder(acc.slotId, 1, selectedCat) },
                        )
                    }
                }
            }
        }
    }

    if (showAccountSheet) {
        val accountSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val initialCats = remember(editingAccount, selectedCat, state.config.categories) {
            if (editingAccount == null) {
                listOfNotNull(selectedCat)
            } else {
                state.config.categories.filter { editingAccount.slotId in it.accountIds }.map { it.id }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            sheetState = accountSheetState,
        ) {
            AccountFormSheet(
                formSessionKey = "${editingAccount?.slotId ?: "new"}_$formSessionId",
                initial = editingAccount,
                categories = orderedCategories.map { it.first },
                initialCategoryIds = initialCats,
                onCancel = { showAccountSheet = false },
                onSubmit = { name, email, note, colorIdx, pickedCatIds ->
                    val target = editingAccount
                    if (target == null) {
                        vm.addAccount(name, email, note, colorIdx, pickedCatIds)
                    } else {
                        vm.updateAccount(target.slotId, name, email, note, colorIdx)
                        val pickedSet = pickedCatIds.toSet()
                        for (cat in state.config.categories) {
                            val shouldBeMember = cat.id in pickedSet
                            val currentlyMember = target.slotId in cat.accountIds
                            if (shouldBeMember != currentlyMember) {
                                vm.toggleAccountInCategory(target.slotId, cat.id, shouldBeMember)
                            }
                        }
                    }
                    showAccountSheet = false
                },
            )
        }
    }

    if (showCategoryManager) {
        val categorySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCategoryManager = false },
            sheetState = categorySheetState,
        ) {
            CategoryManagerSheet(
                categoriesFlat = orderedCategories,
                allCategories = state.config.categories,
                accounts = ConfigStore.orderedAccounts(state.accounts, state.config, null),
                onCreateCategory = { name, parentId -> vm.createCategory(name, parentId) },
                onRenameCategory = { catId, name, parentId -> vm.renameCategory(catId, name, parentId) },
                onMoveCategory = { catId, delta -> vm.moveCategoryOrder(catId, delta) },
                onSetMembers = { catId, members -> vm.setCategoryMembers(catId, members) },
                onDeleteCategory = { catId -> vm.deleteCategory(catId) },
            )
        }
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
private fun CategoryManagerSheet(
    categoriesFlat: List<Pair<CategoryItem, Int>>,
    allCategories: List<CategoryItem>,
    accounts: List<AccountItem>,
    onCreateCategory: (name: String, parentId: String?) -> Unit,
    onRenameCategory: (categoryId: String, newName: String, parentId: String?) -> Unit,
    onMoveCategory: (categoryId: String, delta: Int) -> Unit,
    onSetMembers: (categoryId: String, slotIds: List<String>) -> Unit,
    onDeleteCategory: (categoryId: String) -> Unit,
) {
    var editingCat by remember { mutableStateOf<CategoryItem?>(null) }
    var showCatForm by remember { mutableStateOf(false) }
    var memberPickerCat by remember { mutableStateOf<CategoryItem?>(null) }
    var deletingCat by remember { mutableStateOf<CategoryItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Pengaturan Kategori", style = MaterialTheme.typography.titleMedium)
            Button(
                onClick = {
                    editingCat = null
                    showCatForm = true
                },
                modifier = Modifier.defaultMinSize(minHeight = 40.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Tambah")
            }
        }

        if (categoriesFlat.isEmpty()) {
            Text(
                text = "Belum ada kategori. Ketuk Tambah untuk mengelompokkan akun Muse Anda.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(categoriesFlat, key = { _, pair -> pair.first.id }) { _, (cat, depth) ->
                    val siblings = allCategories
                        .filter { it.parentId == cat.parentId }
                        .sortedWith(compareBy<CategoryItem> { it.order }.thenBy { it.name })
                    val sibIdx = siblings.indexOfFirst { it.id == cat.id }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (depth * 14).dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${cat.accountIds.size} akun",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onMoveCategory(cat.id, -1) },
                                enabled = sibIdx > 0,
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Naikkan posisi kategori")
                            }
                            IconButton(
                                onClick = { onMoveCategory(cat.id, 1) },
                                enabled = sibIdx in 0 until siblings.lastIndex,
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Turunkan posisi kategori")
                            }
                            IconButton(onClick = { memberPickerCat = cat }) {
                                Icon(Icons.Rounded.Group, contentDescription = "Pilih anggota kategori")
                            }
                            IconButton(onClick = {
                                editingCat = cat
                                showCatForm = true
                            }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Ubah kategori")
                            }
                            IconButton(onClick = { deletingCat = cat }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Hapus kategori",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(8.dp))
    }

    if (showCatForm) {
        val current = editingCat
        var name by remember(current) { mutableStateOf(current?.name.orEmpty()) }
        var parentId by remember(current) { mutableStateOf(current?.parentId) }
        val eligibleParents = remember(allCategories, current) {
            if (current == null) {
                allCategories
            } else {
                // Exclude self and descendants to prevent cycles
                val descendants = mutableSetOf(current.id)
                var changed = true
                while (changed) {
                    changed = false
                    for (c in allCategories) {
                        if (c.parentId in descendants && descendants.add(c.id)) {
                            changed = true
                        }
                    }
                }
                allCategories.filterNot { it.id in descendants }
            }
        }

        AlertDialog(
            onDismissRequest = { showCatForm = false },
            title = { Text(if (current == null) "Buat Kategori" else "Edit Kategori") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 40) name = it },
                        label = { Text("Nama kategori") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (eligibleParents.isNotEmpty()) {
                        Text("Kategori induk (opsional):", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = parentId == null,
                                onClick = { parentId = null },
                                label = { Text("Utama (Root)") },
                            )
                            for (p in eligibleParents) {
                                FilterChip(
                                    selected = parentId == p.id,
                                    onClick = { parentId = if (parentId == p.id) null else p.id },
                                    label = { Text(p.name) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (current == null) {
                            onCreateCategory(name, parentId)
                        } else {
                            onRenameCategory(current.id, name, parentId)
                        }
                        showCatForm = false
                    },
                    enabled = name.isNotBlank(),
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCatForm = false }) {
                    Text("Batal")
                }
            },
        )
    }

    memberPickerCat?.let { targetCat ->
        var checkedIds by remember(targetCat.id) { mutableStateOf(targetCat.accountIds.toSet()) }
        AlertDialog(
            onDismissRequest = { memberPickerCat = null },
            title = { Text("Anggota \"${targetCat.name}\"") },
            text = {
                if (accounts.isEmpty()) {
                    Text("Belum ada akun Muse.")
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        for (acc in accounts) {
                            val checked = acc.slotId in checkedIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        checkedIds = if (checked) checkedIds - acc.slotId else checkedIds + acc.slotId
                                    }
                                    .padding(vertical = 4.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        checkedIds = if (isChecked) checkedIds + acc.slotId else checkedIds - acc.slotId
                                    },
                                )
                                Column {
                                    Text(acc.name, style = MaterialTheme.typography.bodyMedium)
                                    if (acc.note.isNotBlank()) {
                                        Text(
                                            text = acc.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val orderedSelection = accounts.map { it.slotId }.filter { it in checkedIds }
                        onSetMembers(targetCat.id, orderedSelection)
                        memberPickerCat = null
                    },
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberPickerCat = null }) {
                    Text("Batal")
                }
            },
        )
    }

    deletingCat?.let { targetCat ->
        AlertDialog(
            onDismissRequest = { deletingCat = null },
            title = { Text("Hapus kategori \"${targetCat.name}\"?") },
            text = {
                Text("Akun Muse dan sesi login di dalamnya tetap aman dan tidak akan dihapus.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCategory(targetCat.id)
                        deletingCat = null
                    },
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCat = null }) {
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
private fun CategoryGroupHeader(
    name: String,
    count: Int,
    collapsed: Boolean,
    indentDp: Int,
    onToggle: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp.dp, top = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (collapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                contentDescription = if (collapsed) "Buka kategori $name" else "Tutup kategori $name",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun AccountListRow(
    account: AccountItem,
    categories: List<CategoryItem>,
    isActive: Boolean,
    expanded: Boolean,
    runtimeStatus: AccountRuntimeStatus,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleCategory: (String, Boolean) -> Unit,
    reorderMode: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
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
    val statusDotColor = when (runtimeStatus) {
        AccountRuntimeStatus.Online -> SemanticSuccess
        AccountRuntimeStatus.Loading, AccountRuntimeStatus.LoginRequired -> SemanticWarning
        is AccountRuntimeStatus.Error -> MaterialTheme.colorScheme.error
        AccountRuntimeStatus.Unloaded -> SemanticSuccess.copy(alpha = 0.55f)
    }

    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !reorderMode, onClick = onOpen),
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
                if (reorderMode) {
                    IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Geser ${account.name} ke atas",
                        )
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Geser ${account.name} ke bawah",
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor),
                    )
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Sembunyikan detail" else "Tampilkan detail",
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && !reorderMode) {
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
    formSessionKey: String,
    initial: AccountItem?,
    categories: List<CategoryItem>,
    initialCategoryIds: List<String>,
    onCancel: () -> Unit,
    onSubmit: (String, String, String, Int, List<String>) -> Unit,
) {
    val defaultColorIdx = if (initial != null && initial.colorIndex in MuseConstants.AVATAR_COLORS.indices) {
        initial.colorIndex
    } else if (initial != null) {
        (initial.slotId.removePrefix("acc-").toIntOrNull()?.minus(1)?.coerceAtLeast(0) ?: 0) %
            MuseConstants.AVATAR_COLORS.size
    } else {
        0
    }
    var name by rememberSaveable(formSessionKey) { mutableStateOf(initial?.name.orEmpty()) }
    var email by rememberSaveable(formSessionKey) { mutableStateOf(initial?.email.orEmpty()) }
    var note by rememberSaveable(formSessionKey) { mutableStateOf(initial?.note.orEmpty()) }
    var colorIdx by rememberSaveable(formSessionKey) { mutableIntStateOf(defaultColorIdx) }
    var selectedCatIds by remember(formSessionKey, initialCategoryIds) {
        mutableStateOf(initialCategoryIds.toSet())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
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
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Warna:", style = MaterialTheme.typography.labelLarge)
            MuseConstants.AVATAR_COLORS.forEachIndexed { idx, hex ->
                val selected = colorIdx == idx
                Box(
                    modifier = Modifier
                        .size(44.dp)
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

        if (categories.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Kategori (opsional):", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (cat in categories) {
                        val isMember = cat.id in selectedCatIds
                        FilterChip(
                            selected = isMember,
                            onClick = {
                                selectedCatIds = if (isMember) {
                                    selectedCatIds - cat.id
                                } else {
                                    selectedCatIds + cat.id
                                }
                            },
                            label = { Text(cat.name) },
                        )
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
                onClick = {
                    val orderedPicked = categories.map { it.id }.filter { it in selectedCatIds }
                    onSubmit(name, email, note, colorIdx, orderedPicked)
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Simpan")
            }
        }
    }
}
