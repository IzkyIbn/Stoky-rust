package com.stoky.kyy.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.Item
import java.text.NumberFormat
import java.util.Locale

fun rp(n: Long): String = "Rp " + NumberFormat.getIntegerInstance(Locale("id", "ID")).format(n)

@Composable
private fun Chips(options: List<Pair<String, String?>>, selected: String?, onSelect: (String?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) -> FilterChip(selected == value, { onSelect(value) }, { Text(label) }) }
    }
}

@Composable
fun StockScreen(vm: StokViewModel) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var opname by remember { mutableStateOf(false) }
    val categories = remember(vm.data.items) {
        (listOf("LCD", "Baterai", "Fleksibel", "Papan Cas", "Tombol Luar", "Aksesoris", "Lainnya") +
            vm.data.items.map { it.category.trim() }.filter { it.isNotBlank() })
            .distinctBy { it.lowercase() }
            .sorted()
    }
    val statuses = remember(vm.data) { vm.data.items.associate { it.id to vm.status(it) } }
    val shown = vm.data.items.filter {
        it.matches(query) && (category == null || it.category.equals(category, ignoreCase = true)) && (status == null || statuses[it.id]?.name == status)
    }
    // Pencarian dan filter ikut tergulir agar daftar mendapat seluruh layar.
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari nama, SKU, merek") }, singleLine = true)
        Chips(listOf<Pair<String, String?>>("Semua" to null) + categories.map { it to it }, category) { category = it }
        Chips(listOf<Pair<String, String?>>("Semua status" to null) + StockStatus.entries.map { it.label to it.name }, status) { status = it }
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("${shown.size} dari ${vm.data.items.size} barang", Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton({ opname = true }, enabled = vm.data.items.isNotEmpty()) { Text("Stock Opname") }
                Button({ editing = Item(id = "", sku = "", name = "", category = "Lainnya", qty = 1, minQty = vm.data.low.toLong(), safeQty = vm.data.safe.toLong()) }, Modifier.testTag("tambah")) { Text("Tambah") }
            }
        }
        }
      }
            items(shown, key = { it.id }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        Text("${item.sku} · ${item.category} · ${item.qty} pcs · ${statuses[item.id]?.label}")
                        Text("Modal ${rp(item.buyPrice)} · Jual ${rp(item.sellPrice)}")
                        Row {
                            TextButton({ vm.addToCart(item.id, 1) }) { Text("+ Kasir") }
                            TextButton({ editing = item }) { Text("Edit") }
                            TextButton({ deleting = item }) { Text("Hapus") }
                        }
                    }
                }
            }
    }
    editing?.let { item -> ItemDialog(item, { editing = null }) { draft -> vm.saveItem(draft).also { if (it == null) editing = null } } }
    if (opname) StockOpnameDialog(vm, { opname = false })
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Hapus Barang?") }, text = { Text(item.name) },
            confirmButton = { TextButton({ vm.delete(item.id); deleting = null }) { Text("Hapus") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Batal") } },
        )
    }
}

@Composable
private fun StockOpnameDialog(vm: StokViewModel, onClose: () -> Unit) {
    val items = vm.data.items
    var counts by remember(items) { mutableStateOf(items.associate { it.id to it.qty.toString() }) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Stock Opname") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Masukkan jumlah fisik yang benar. Semua perubahan disimpan sekaligus dan masuk ke ledger.")
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Catatan / lokasi hitung") })
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(items, key = { it.id }) { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name)
                                Text("${item.sku} · sistem ${item.qty} pcs", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(
                                value = counts[item.id].orEmpty(),
                                onValueChange = { counts = counts + (item.id to it) },
                                modifier = Modifier.width(112.dp),
                                label = { Text("Fisik") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                val parsed = items.associate { item ->
                    item.id to counts[item.id].orEmpty().trim().toLongOrNull()?.takeIf { it >= 0 }
                }
                if (parsed.values.any { it == null }) {
                    error = "Semua jumlah harus bilangan bulat 0 atau lebih."
                } else {
                    val result = vm.applyStockOpname(parsed.mapValues { it.value!! }, note)
                    if (result?.contains("disimpan") == true || result?.startsWith("Tidak ada selisih") == true) {
                        vm.message = result
                        onClose()
                    } else error = result ?: "Stock opname gagal."
                }
            }) { Text("Simpan hasil hitung") }
        },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}

@Composable
private fun ItemDialog(item: Item, onClose: () -> Unit, onSave: (Item) -> String?) {
    var name by remember { mutableStateOf(item.name) }
    var sku by remember { mutableStateOf(item.sku) }
    var category by remember { mutableStateOf(item.category) }
    var phone by remember { mutableStateOf(item.phoneBrand.ifEmpty { item.brand }) }
    var part by remember { mutableStateOf(item.partBrand) }
    var qty by remember { mutableStateOf(item.qty.toString()) }
    var min by remember { mutableStateOf(item.minQty.toString()) }
    var safe by remember { mutableStateOf(item.safeQty.toString()) }
    var buy by remember { mutableStateOf(item.buyPrice.toString()) }
    var sell by remember { mutableStateOf(item.sellPrice.toString()) }
    var notes by remember { mutableStateOf(item.notes) }
    var error by remember { mutableStateOf("") }

    @Composable
    fun field(label: String, value: String, number: Boolean = false, tag: String = label, set: (String) -> Unit) =
        OutlinedTextField(
            value, set, Modifier.fillMaxWidth().testTag(tag), label = { Text(label) },
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        )

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (item.id.isEmpty()) "Tambah Barang" else "Edit Barang") },
        text = {
            Column {
            // Di luar area gulir agar pesan selalu terlihat.
            if (error.isNotEmpty()) Text(error, Modifier.testTag("galat"), color = MaterialTheme.colorScheme.error)
            Column(Modifier.verticalScroll(rememberScrollState())) {
                field("Nama", name) { name = it }
                field("SKU (kosong = otomatis)", sku) { sku = it }
                field("Kategori (bisa buat baru)", category) { category = it }
                field("Merek HP", phone) { phone = it }
                field("Merek Part", part) { part = it }
                field("Stok", qty, true) { qty = it }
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
                // Angka tidak valid ditolak, bukan diam-diam dijadikan 0.
                val n = listOf(qty, min, safe, buy, sell).map { it.trim().toLongOrNull()?.takeIf { v -> v >= 0 } }
                if (n.any { it == null }) error = "Angka harus bilangan bulat 0 atau lebih."
                else {
                    error = onSave(item.copy(name = name, sku = sku, category = category, phoneBrand = phone.trim(), partBrand = part.trim(),
                        qty = n[0]!!, minQty = n[1]!!, safeQty = n[2]!!, buyPrice = n[3]!!, sellPrice = n[4]!!, notes = notes.trim())).orEmpty()
                }
            }, Modifier.testTag("simpan")) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}
