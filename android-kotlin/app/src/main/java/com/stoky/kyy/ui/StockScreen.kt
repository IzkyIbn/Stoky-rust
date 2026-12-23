package com.stoky.kyy.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            FilterChip(selected == value, { onSelect(value) }, { Text(label, maxLines = 1) }, shape = MaterialTheme.shapes.small)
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
fun StockScreen(vm: StokViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var sortBy by remember { mutableStateOf("name_asc") }
    var showArchived by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var inspecting by remember { mutableStateOf<Item?>(null) }
    val statuses = remember(vm.data) { vm.data.items.associate { it.id to vm.status(it) } }
    val shown = remember(vm.data.items, query, category, status, sortBy, showArchived, statuses) {
        val filtered = vm.data.items.filter {
            (showArchived || it.active) &&
                (!showArchived || !it.active) &&
                it.matches(query) &&
                (category == null || it.category == category) &&
                (status == null || statuses[it.id]?.name == status)
        }
        when (sortBy) {
            "name_desc" -> filtered.sortedByDescending { it.name.lowercase() }
            "qty_asc" -> filtered.sortedBy { it.qty }
            "qty_desc" -> filtered.sortedByDescending { it.qty }
            "price_desc" -> filtered.sortedByDescending { it.sellPrice }
            else -> filtered.sortedBy { it.name.lowercase() }
        }
    }
    val totalInScope = vm.data.items.count { if (showArchived) !it.active else it.active }
    val archivedCount = vm.data.items.count { !it.active }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it },
                    Modifier.fillMaxWidth().testTag("stock-search"),
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    label = { Text("Cari nama, SKU, barcode, merek") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
                Chips(listOf<Pair<String, String?>>("Semua" to null) + vm.data.categories.map { it to it }, category) { category = it }
                Chips(listOf<Pair<String, String?>>("Semua status" to null) + StockStatus.entries.map { it.label to it.name }, status) { status = it }
                Chips(listOf(
                    "Nama A-Z" to "name_asc",
                    "Nama Z-A" to "name_desc",
                    "Stok terendah" to "qty_asc",
                    "Stok tertinggi" to "qty_desc",
                    "Harga tertinggi" to "price_desc",
                ), sortBy) { if (it != null) sortBy = it }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${shown.size} dari $totalInScope barang", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (archivedCount > 0 || showArchived) {
                            FilterChip(showArchived, { showArchived = !showArchived }, { Text("Arsip ($archivedCount)") },
                                shape = MaterialTheme.shapes.small)
                        }
                    }
                    if (!showArchived) {
                        Button(
                            onClick = {
                                editing = Item(id = "", sku = "", name = "",
                                    category = vm.data.categories.firstOrNull() ?: "Lainnya",
                                    qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong())
                            },
                            modifier = Modifier.testTag("tambah"),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tambah")
                        }
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (showArchived) "Arsip kosong" else "Tidak ada barang yang cocok",
                    message = if (query.isNotBlank() || category != null || status != null)
                        "Ubah kata kunci atau filter untuk melihat barang lain."
                    else "Tambahkan produk pertama atau impor CSV/XLSX dari menu Atur.",
                    icon = Icons.AutoMirrored.Filled.List,
                    actionLabel = if (!showArchived && query.isBlank() && category == null && status == null) "Tambah barang" else null,
                    onAction = {
                        editing = Item(id = "", sku = "", name = "",
                            category = vm.data.categories.firstOrNull() ?: "Lainnya",
                            qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong())
                    },
                )
            }
        }
        items(shown, key = { it.id }) { item ->
            val st = statuses[item.id] ?: StockStatus.OK
            StokyCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${item.sku} · ${item.category}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    StockTonePill(st)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${item.qty} pcs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Modal ${rp(item.buyPrice)} · Jual ${rp(item.sellPrice)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val meta = listOf(item.phoneBrand, item.partBrand, item.quality, item.location, item.barcode)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = StokyTheme.colors.cardBorder)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (item.active) {
                        FilledTonalButton({ vm.addToCart(item.id, 1) }, enabled = !busy, shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) { Text("+ Kasir") }
                        Row {
                            TextButton({ editing = item }, enabled = !busy) { Text("Edit") }
                            TextButton({ inspecting = item }) { Text("Riwayat") }
                            TextButton({ deleting = item }, enabled = !busy) { Text("Arsip") }
                        }
                    } else {
                        TextButton({ inspecting = item }) { Text("Riwayat") }
                        FilledTonalButton({ vm.restoreItem(item.id) }, enabled = !busy, shape = MaterialTheme.shapes.small) { Text("Pulihkan") }
                    }
                }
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
