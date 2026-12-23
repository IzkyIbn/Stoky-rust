package com.stoky.kyy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.Item
import java.text.NumberFormat
import java.util.Locale

fun rp(n: Long): String = "Rp " + NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(n)

@Composable
private fun Chips(options: List<Pair<String, String?>>, selected: String?, onSelect: (String?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) ->
            FilterChip(
                selected == value, { onSelect(value) }, { Text(label, maxLines = 1) },
                shape = RoundedCornerShape(999.dp),
            )
        }
    }
}

@Composable
private fun StockTonePill(status: StockStatus) {
    val tone = when (status) {
        StockStatus.OUT -> PillTone.DANGER
        StockStatus.LOW -> PillTone.WARNING
        StockStatus.WATCH -> PillTone.INFO
        StockStatus.OK -> PillTone.SUCCESS
    }
    StatusPill(status.label, tone)
}

@Composable
fun StockScreen(
    vm: StokViewModel,
    initialStatusFilter: String? = null,
    onFilterConsumed: () -> Unit = {},
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var brandFilter by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var sortBy by remember { mutableStateOf("name_asc") }
    var showArchived by remember { mutableStateOf(false) }
    var listMode by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var inspecting by remember { mutableStateOf<Item?>(null) }

    LaunchedEffect(initialStatusFilter) {
        if (initialStatusFilter != null) {
            status = initialStatusFilter
            listMode = true
            selectedFolder = null
            onFilterConsumed()
        }
    }

    val statuses = remember(vm.data) { vm.data.items.associate { it.id to vm.status(it) } }
    val scopeItems = remember(vm.data.items, showArchived) {
        vm.data.items.filter { if (showArchived) !it.active else it.active }
    }
    val archivedCount = vm.data.items.count { !it.active }

    val brandOptions = remember(scopeItems, selectedFolder) {
        val base = if (selectedFolder == null) scopeItems else scopeItems.filter { it.category == selectedFolder }
        base.map { it.phoneBrand.ifBlank { it.brand }.trim() }
            .filter { it.isNotBlank() }.distinctBy { it.lowercase() }.sorted()
    }

    val shown = remember(scopeItems, query, selectedFolder, brandFilter, status, sortBy, statuses) {
        val filtered = scopeItems.filter {
            it.matches(query) &&
                (selectedFolder == null || it.category == selectedFolder) &&
                (brandFilter == null || it.phoneBrand.equals(brandFilter, true) || it.brand.equals(brandFilter, true)) &&
                when (status) {
                    null -> true
                    "CRITICAL" -> statuses[it.id] != StockStatus.OK
                    else -> statuses[it.id]?.name == status
                }
        }
        when (sortBy) {
            "name_desc" -> filtered.sortedByDescending { it.name.lowercase() }
            "qty_asc" -> filtered.sortedBy { it.qty }
            "qty_desc" -> filtered.sortedByDescending { it.qty }
            "price_desc" -> filtered.sortedByDescending { it.sellPrice }
            else -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    val countAll = scopeItems.size
    val countOut = scopeItems.count { statuses[it.id] == StockStatus.OUT }
    val countLow = scopeItems.count { statuses[it.id] == StockStatus.LOW }
    val countWatch = scopeItems.count { statuses[it.id] == StockStatus.WATCH }
    val countCritical = countOut + countLow + countWatch
    val folders = remember(scopeItems, vm.data.categories) {
        val cats = (vm.data.categories + scopeItems.map { it.category }).distinct().sorted()
        cats.map { cat ->
            val catItems = scopeItems.filter { it.category == cat }
            Triple(cat, catItems.size, catItems.sumOf { it.qty })
        }
    }
    val showFolderLanding = !listMode && selectedFolder == null && query.isBlank() && status == null && !showArchived
    val c = StokyTheme.colors

    @Composable
    fun ProductRow(item: Item) {
        val st = statuses[item.id] ?: StockStatus.OK
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(13.dp))
                        .background(
                            if (st == StockStatus.OUT) c.dangerContainer
                            else c.softAccentBg,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.category.take(2).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (st == StockStatus.OUT) c.danger else MaterialTheme.colorScheme.primary,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        rp(item.sellPrice) + " · Stok ${item.qty} pcs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StockTonePill(st)
                        if (item.location.isNotBlank()) {
                            Text("Rak ${item.location}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (item.active) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(c.btnGradStart, c.btnGradEnd)))
                            .clickable(enabled = !busy) { vm.addToCart(item.id, 1) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Add, "Tambah ke kasir", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            HorizontalDivider(color = c.cardBorder)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${item.sku} · Modal ${rp(item.buyPrice)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    if (item.active) {
                        TextButton({ editing = item }, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Edit") }
                        TextButton({ inspecting = item }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Riwayat") }
                        TextButton({ deleting = item }, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Arsip") }
                    } else {
                        TextButton({ inspecting = item }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Riwayat") }
                        TextButton({ vm.restoreItem(item.id) }, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Pulihkan") }
                    }
                }
            }
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (selectedFolder != null) {
                        IconButton({ selectedFolder = null; brandFilter = null }, Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Semua folder")
                        }
                    }
                    Column {
                        EyebrowText(if (selectedFolder != null) "KATEGORI" else "INVENTARIS")
                        Text(selectedFolder ?: "Inventaris", style = MaterialTheme.typography.headlineSmall)
                    }
                }
                if (!showArchived) {
                    GradientPillButton(
                        "+ Tambah",
                        {
                            editing = Item(id = "", sku = "", name = "",
                                category = selectedFolder ?: vm.data.categories.firstOrNull() ?: "Lainnya",
                                qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong())
                        },
                        Modifier.testTag("tambah"),
                    )
                }
            }
        }

        // Kolom pencarian bersih seperti mockup
        item {
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().testTag("stock-search"),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                label = { Text("Cari komponen, SKU, barcode, merek...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
        }

        // Baris kontrol tampilan Folder / Semua / Arsip
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = showFolderLanding,
                    onClick = { listMode = false; selectedFolder = null; brandFilter = null; status = null; showArchived = false },
                    label = { Text("Folder") },
                    shape = RoundedCornerShape(999.dp),
                )
                FilterChip(
                    selected = listMode && status == null && !showArchived,
                    onClick = { listMode = true; selectedFolder = null; status = null; showArchived = false },
                    label = { Text("Semua ($countAll)") },
                    shape = RoundedCornerShape(999.dp),
                )
                FilterChip(
                    selected = status == "CRITICAL",
                    onClick = { status = if (status == "CRITICAL") null else "CRITICAL"; listMode = true },
                    label = { Text("Kritis ($countCritical)") },
                    shape = RoundedCornerShape(999.dp),
                )
                if (archivedCount > 0 || showArchived) {
                    FilterChip(
                        selected = showArchived,
                        onClick = { showArchived = !showArchived; listMode = true; selectedFolder = null },
                        label = { Text("Arsip ($archivedCount)") },
                        shape = RoundedCornerShape(999.dp),
                    )
                }
            }
        }

        if (showFolderLanding) {
            if (folders.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Belum ada kategori",
                        message = "Tambahkan barang pertama untuk mengisi folder inventaris.",
                        icon = Icons.AutoMirrored.Filled.List,
                        actionLabel = "Tambah barang",
                        onAction = {
                            editing = Item(id = "", sku = "", name = "",
                                category = vm.data.categories.firstOrNull() ?: "Lainnya",
                                qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong())
                        },
                    )
                }
            } else {
                items(folders, key = { "folder-${it.first}" }) { (cat, skuCount, totalQty) ->
                    StokyCard(
                        Modifier.fillMaxWidth(),
                        onClick = { selectedFolder = cat; brandFilter = null },
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            FolderIconBadge(cat)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(cat, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("$skuCount item · $totalQty pcs", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Buka $cat", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            // Chip merek dinamis (seperti "Semua | Samsung | iPhone" di Screen 6!)
            if (brandOptions.isNotEmpty()) {
                item {
                    Chips(
                        listOf<Pair<String, String?>>("Semua" to null) + brandOptions.map { it to it },
                        brandFilter,
                    ) { brandFilter = it }
                }
            }
            if (listMode) {
                item {
                    Chips(
                        listOf(
                            "Semua ($countAll)" to null,
                            "Kritis ($countCritical)" to "CRITICAL",
                            "Menipis ($countLow)" to StockStatus.LOW.name,
                            "Belum aman ($countWatch)" to StockStatus.WATCH.name,
                            "Habis ($countOut)" to StockStatus.OUT.name,
                        ),
                        status,
                    ) { status = it }
                }
            }
            item {
                Chips(
                    listOf(
                        "Nama A-Z" to "name_asc",
                        "Stok terendah" to "qty_asc",
                        "Stok tertinggi" to "qty_desc",
                        "Harga tertinggi" to "price_desc",
                    ),
                    sortBy,
                ) { if (it != null) sortBy = it }
            }

            if (shown.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = if (showArchived) "Arsip kosong" else "Tidak ada barang yang cocok",
                        message = if (query.isNotBlank() || brandFilter != null || status != null)
                            "Ubah kata kunci atau filter untuk melihat komponen lain."
                        else "Tambahkan produk pertama di kategori ini.",
                        icon = Icons.AutoMirrored.Filled.List,
                        actionLabel = if (!showArchived && query.isBlank() && status == null) "Tambah barang" else null,
                        onAction = {
                            editing = Item(id = "", sku = "", name = "",
                                category = selectedFolder ?: vm.data.categories.firstOrNull() ?: "Lainnya",
                                qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong())
                        },
                    )
                }
            } else {
                items(shown, key = { it.id }) { item -> ProductRow(item) }
            }
        }
    }

    editing?.let { item ->
        ItemDialog(item, vm.data.categories, vm.data.suppliers.filter { it.active }.map { it.id to it.name }, busy,
            { editing = null }) { draft, done ->
            val syncError = vm.saveItem(draft) { err ->
                if (err == null) editing = null else done(err)
            }
            if (syncError != null) done(syncError)
        }
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Arsipkan Barang?") },
            text = { Text("${item.name}. Stok saat ini: ${item.qty} pcs. Barang hanya dapat diarsipkan saat stok 0.") },
            confirmButton = { TextButton({ vm.delete(item.id); deleting = null }, enabled = !busy) { Text("Arsipkan") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Batal") } },
        )
    }
    inspecting?.let { item ->
        val movements = vm.data.movements.filter { it.productId == item.id }.take(20)
        val prices = vm.data.prices.filter { it.productId == item.id }.take(10)
        AlertDialog(
            onDismissRequest = { inspecting = null },
            title = { Text("Riwayat · ${item.name}") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Perubahan stok (${movements.size})", style = MaterialTheme.typography.titleSmall)
                    if (movements.isEmpty()) Text("Belum ada riwayat stok.", style = MaterialTheme.typography.bodySmall)
                    movements.forEach { m ->
                        Text("${m.type} · ${m.before} → ${m.after} (${if (m.delta >= 0) "+${m.delta}" else m.delta}) · ${m.timestamp.take(10)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Riwayat harga (${prices.size})", style = MaterialTheme.typography.titleSmall)
                    if (prices.isEmpty()) Text("Belum ada perubahan harga.", style = MaterialTheme.typography.bodySmall)
                    prices.forEach { p ->
                        Text("Modal ${rp(p.oldCost)} → ${rp(p.newCost)} · Jual ${rp(p.oldSell)} → ${rp(p.newSell)} (${p.timestamp.take(10)})",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton({ inspecting = null }) { Text("Tutup") } },
        )
    }
}

@Composable
private fun ItemDialog(
    item: Item,
    categories: List<String>,
    suppliers: List<Pair<String, String>>,
    busy: Boolean,
    onClose: () -> Unit,
    onSave: (Item, (String) -> Unit) -> Unit,
) {
    var name by remember { mutableStateOf(item.name) }
    var sku by remember { mutableStateOf(item.sku) }
    var category by remember { mutableStateOf(item.category.ifBlank { categories.firstOrNull() ?: "Lainnya" }) }
    var phone by remember { mutableStateOf(item.phoneBrand.ifEmpty { item.brand }) }
    var part by remember { mutableStateOf(item.partBrand) }
    var qty by remember { mutableStateOf(item.qty.toString()) }
    var min by remember { mutableStateOf(item.minQty.toString()) }
    var safe by remember { mutableStateOf(item.safeQty.toString()) }
    var buy by remember { mutableStateOf(item.buyPrice.toString()) }
    var sell by remember { mutableStateOf(item.sellPrice.toString()) }
    var notes by remember { mutableStateOf(item.notes) }
    var quality by remember { mutableStateOf(item.quality) }
    var barcode by remember { mutableStateOf(item.barcode) }
    var location by remember { mutableStateOf(item.location) }
    var supplier by remember { mutableStateOf(item.supplierId) }
    var compatibility by remember { mutableStateOf(item.compatibility) }
    var error by remember { mutableStateOf("") }

    @Composable
    fun field(label: String, value: String, number: Boolean = false, tag: String = label, set: (String) -> Unit) =
        OutlinedTextField(
            value, set, Modifier.fillMaxWidth().testTag(tag), label = { Text(label) },
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        )

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (item.id.isEmpty()) "Tambah Barang" else "Edit Barang") },
        text = {
            Column {
                if (error.isNotEmpty()) Text(error, Modifier.testTag("galat"), color = MaterialTheme.colorScheme.error)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    field("Nama", name) { name = it }
                    field("SKU (kosong = otomatis)", sku) { sku = it }
                    Chips(categories.map { it to it }, category) { category = it ?: category }
                    field("Merek HP", phone) { phone = it }
                    field("Merek Part", part) { part = it }
                    field("Kualitas", quality) { quality = it }
                    field("Barcode", barcode) { barcode = it }
                    field("Lokasi", location) { location = it }
                    Pick("supplier", supplier, listOf("" to "Belum dipilih") + suppliers) { supplier = it }
                    Text("Kompatibilitas perangkat", style = MaterialTheme.typography.titleSmall)
                    compatibility.forEachIndexed { index, c ->
                        fun update(value: com.stoky.kyy.data.Compatibility) {
                            compatibility = compatibility.toMutableList().also { it[index] = value }
                        }
                        field("Merek perangkat ${index + 1}", c.brand) { update(c.copy(brand = it)) }
                        field("Model ${index + 1}", c.model) { update(c.copy(model = it)) }
                        field("Kode model ${index + 1}", c.code) { update(c.copy(code = it)) }
                        field("Varian ${index + 1}", c.variant) { update(c.copy(variant = it)) }
                        TextButton({ compatibility = compatibility.filterIndexed { i, _ -> i != index } }) { Text("Hapus kompatibilitas") }
                    }
                    TextButton({ compatibility = compatibility + com.stoky.kyy.data.Compatibility() }) { Text("Tambah model") }
                    if (item.id.isEmpty()) field("Stok", qty, true) { qty = it }
                    else Text("Stok: $qty pcs. Perubahan melalui kasir atau opname.", style = MaterialTheme.typography.bodySmall)
                    field("Batas menipis", min, true) { min = it }
                    field("Batas aman", safe, true) { safe = it }
                    field("Harga modal", buy, true) { buy = it }
                    field("Harga jual", sell, true) { sell = it }
                    field("Catatan", notes) { notes = it }
                }
            }
        },
        confirmButton = {
            TextButton({
                val n = listOf(qty, min, safe, buy, sell).map { it.trim().toLongOrNull()?.takeIf { v -> v >= 0 } }
                if (n.any { it == null }) error = "Angka harus bilangan bulat 0 atau lebih."
                else {
                    error = ""
                    onSave(item.copy(name = name, sku = sku, category = category, phoneBrand = phone.trim(), partBrand = part.trim(),
                        qty = n[0]!!, minQty = n[1]!!, safeQty = n[2]!!, buyPrice = n[3]!!, sellPrice = n[4]!!, notes = notes.trim(),
                        quality = quality.trim(), barcode = barcode.trim(), location = location.trim(), compatibility = compatibility,
                        supplierId = supplier)) { err -> error = err }
                }
            }, Modifier.testTag("simpan"), enabled = !busy) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}
