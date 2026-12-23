package com.stoky.kyy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.InventoryRules
import com.stoky.kyy.data.SaleRecord

@Composable
fun CartScreen(vm: StokViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val cart by vm.cartState.collectAsStateWithLifecycle()
    val out by vm.mode.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("Kasir") }
    var search by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var itemDiscounts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var txDiscount by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("Tunai") }
    var cashReceived by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var voidTarget by remember { mutableStateOf<SaleRecord?>(null) }
    var voidReason by remember { mutableStateOf("") }

    val activeItems = remember(vm.data.items) { vm.data.items.filter { it.active } }
    val lines = remember(activeItems, cart) { activeItems.filter { it.id in cart } }
    val searchResults = remember(activeItems, search) {
        if (search.isBlank()) emptyList()
        else activeItems.filter { it.matches(search) }.take(8)
    }
    val parsedItemDiscounts = lines.associate { it.id to (itemDiscounts[it.id]?.toLongOrNull() ?: 0L) }
    val subtotal = lines.sumOf { (if (out) it.sellPrice else it.buyPrice) * (cart[it.id] ?: 0L) }
    val totalItemDisc = if (out) parsedItemDiscounts.values.sum() else 0L
    val txDiscVal = if (out) txDiscount.toLongOrNull() ?: 0L else 0L
    val taxVal = if (out) tax.toLongOrNull() ?: 0L else 0L
    val total = (subtotal - totalItemDisc - txDiscVal + taxVal).coerceAtLeast(0L)
    val insufficientStock = out && lines.any { (cart[it.id] ?: 0L) > it.qty }
    val badDiscounts = out && (
        lines.any { (parsedItemDiscounts[it.id] ?: 0L) < 0L || (parsedItemDiscounts[it.id] ?: 0L) > it.sellPrice * (cart[it.id] ?: 0L) } ||
            txDiscVal < 0L || taxVal < 0L || totalItemDisc + txDiscVal > subtotal ||
            (txDiscount.isNotBlank() && txDiscount.toLongOrNull() == null) ||
            (tax.isNotBlank() && tax.toLongOrNull() == null)
    )
    val cashVal = if (cashReceived.isBlank()) total else cashReceived.toLongOrNull() ?: -1L
    val insufficientCash = out && paymentMethod == "Tunai" && cashVal < total
    val change = if (out && paymentMethod == "Tunai" && cashVal >= total) cashVal - total else 0L
    val c = StokyTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (tab == "Kasir") "Kasir (POS)" else "Riwayat Penjualan", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(tab == "Kasir", { tab = "Kasir" }, { Text("Kasir") }, shape = RoundedCornerShape(999.dp))
                FilterChip(tab == "Riwayat", { tab = "Riwayat" }, { Text("Riwayat (${vm.data.sales.size})") }, shape = RoundedCornerShape(999.dp))
            }
        }
        if (tab == "Riwayat") {
            if (vm.data.sales.isEmpty()) {
                EmptyStateCard("Belum ada penjualan", "Transaksi yang selesai akan tercatat beserta struk dan opsi batal.", Icons.Default.ShoppingCart)
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(vm.data.sales, key = { it.id }) { sale ->
                        val customerName = vm.data.parties.find { it.id == sale.customerId }?.name
                        val saleMovements = vm.data.movements.filter { it.type == "SALE" && it.reference == sale.id }
                        StokyCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${sale.date.take(16).replace('T', ' ')} · ${sale.paymentMethod}",
                                    style = MaterialTheme.typography.titleSmall)
                                StatusPill(sale.status, if (sale.status == "Dibatalkan") PillTone.DANGER else PillTone.SUCCESS)
                            }
                            Text(rp(sale.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (customerName != null) Text("Pelanggan: $customerName", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (sale.itemDiscount + sale.txDiscount > 0 || sale.tax > 0)
                                Text("Subtotal ${rp(sale.subtotal)} · Diskon ${rp(sale.itemDiscount + sale.txDiscount)} · Pajak ${rp(sale.tax)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (sale.paymentMethod == "Tunai")
                                Text("Dibayar ${rp(sale.cashReceived)} · Kembali ${rp(sale.changeAmount)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider(color = c.cardBorder)
                            saleMovements.forEach { m ->
                                Text("• ${m.productName} × ${-m.delta} pcs", style = MaterialTheme.typography.bodySmall)
                            }
                            if (sale.note.isNotBlank()) Text("Catatan: ${sale.note}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (sale.status == "Dibatalkan" && sale.voidReason.isNotBlank())
                                Text("Alasan batal: ${sale.voidReason}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            if (sale.status == "Selesai") {
                                TextButton({ voidTarget = sale; voidReason = "" }, enabled = !busy) { Text("Batalkan transaksi") }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                item {
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = c.cardSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, c.cardBorder),
                    ) {
                        Row(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { vm.setMode(true) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (out) c.softAccentBg else Color.Transparent,
                                contentColor = if (out) Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSurfaceVariant,
                            ) {
                                Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    Text("Keluar / Jual", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            Surface(
                                onClick = { vm.setMode(false) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (!out) c.successContainer else Color.Transparent,
                                contentColor = if (!out) c.success else MaterialTheme.colorScheme.onSurfaceVariant,
                            ) {
                                Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    Text("Masuk / Restock", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        search, { search = it }, Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        label = { Text("Cari komponen, SKU, atau barcode") },
                        singleLine = true, shape = RoundedCornerShape(16.dp),
                    )
                    if (searchResults.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                            searchResults.forEachIndexed { idx, item ->
                                if (idx > 0) HorizontalDivider(color = c.cardBorder)
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.bodyMedium)
                                        Text("${item.sku} · stok ${item.qty} · ${rp(if (out) item.sellPrice else item.buyPrice)}",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    SoftPillButton("+ Tambah", { vm.addToCart(item.id, 1); search = "" })
                                }
                            }
                        }
                    }
                }
                if (out) item {
                    Pick("pelanggan (opsional)", customer, listOf("" to "Tanpa pelanggan") +
                        vm.data.parties.filter { it.kind == "Pelanggan" && it.status == "Aktif" }.map { it.id to it.name }) { customer = it }
                }
                if (lines.isEmpty()) item {
                    EmptyStateCard("Keranjang kosong", "Cari komponen di atas atau ketuk tombol + di tab Inventaris.",
                        Icons.Default.ShoppingCart)
                }
                items(lines, key = { it.id }) { item ->
                    val qty = cart[item.id] ?: 0L
                    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(c.softAccentBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(item.category.take(2).uppercase(), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rp(if (out) item.sellPrice else item.buyPrice),
                                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (out && qty > item.qty) {
                                    Text("Stok hanya ${item.qty} pcs", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(1.dp, c.cardBorder),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    IconButton({ vm.addToCart(item.id, -1) }, Modifier.size(32.dp)) { Text("−", fontWeight = FontWeight.Bold) }
                                    Text("$qty", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                                    IconButton({ vm.addToCart(item.id, 1) }, Modifier.size(32.dp)) { Text("+", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        if (out) {
                            OutlinedTextField(
                                itemDiscounts[item.id].orEmpty(),
                                { itemDiscounts = itemDiscounts + (item.id to it) },
                                Modifier.fillMaxWidth(), label = { Text("Diskon item (Rp, opsional)") },
                                singleLine = true, shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                }
                if (out && lines.isNotEmpty()) item {
                    StokyCard(Modifier.fillMaxWidth()) {
                        Text("Pembayaran & penyesuaian", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(txDiscount, { txDiscount = it }, Modifier.weight(1f),
                                label = { Text("Diskon total") }, singleLine = true, shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            OutlinedTextField(tax, { tax = it }, Modifier.weight(1f),
                                label = { Text("Pajak") }, singleLine = true, shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            InventoryRules.paymentMethods.forEach { method ->
                                FilterChip(paymentMethod == method, { paymentMethod = method }, { Text(method) }, shape = RoundedCornerShape(999.dp))
                            }
                        }
                        if (paymentMethod == "Tunai") {
                            OutlinedTextField(cashReceived, { cashReceived = it }, Modifier.fillMaxWidth(),
                                label = { Text("Uang diterima (kosong = pas ${rp(total)})") }, singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            if (insufficientCash) Text("Uang diterima kurang dari total.", color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                            else if (cashReceived.isNotBlank()) Text("Kembalian: ${rp(change)}",
                                style = MaterialTheme.typography.titleSmall, color = c.success)
                        }
                        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(),
                            label = { Text("Catatan transaksi (opsional)") }, singleLine = true, shape = MaterialTheme.shapes.small)
                        if (badDiscounts) Text("Diskon atau pajak tidak valid.", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Breakdown Subtotal / Diskon / Pajak / Total seperti Screen 7
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                LedgerRow("Subtotal", rp(subtotal))
                if (out && totalItemDisc + txDiscVal > 0L) LedgerRow("Diskon", "− ${rp(totalItemDisc + txDiscVal)}", c.success)
                if (out && taxVal > 0L) LedgerRow("Pajak", rp(taxVal))
                HorizontalDivider(color = c.cardBorder)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Total (${lines.sumOf { cart[it.id] ?: 0L }} pcs)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(rp(total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
                        color = if (c.isDark) Color(0xFF38BDF8) else MaterialTheme.colorScheme.primary)
                }
                GradientPillButton(
                    if (out) "Bayar Sekarang" else "Selesaikan Restock",
                    { confirm = true },
                    Modifier.fillMaxWidth(),
                    enabled = !busy && lines.isNotEmpty() && !insufficientStock && !badDiscounts && !insufficientCash,
                )
            }
        }
    }

    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Konfirmasi transaksi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${lines.size} jenis barang · Total ${rp(total)}")
                if (out) {
                    Text("Metode: $paymentMethod")
                    if (paymentMethod == "Tunai") Text("Uang diterima ${rp(cashVal)} · Kembalian ${rp(change)}")
                }
                Text("Stok akan diperbarui secara atomik.")
            }
        },
        confirmButton = {
            TextButton({
                confirm = false
                if (out) {
                    vm.checkoutSale(parsedItemDiscounts, txDiscVal, taxVal, paymentMethod, cashVal, customer, note) { err ->
                        if (err == null) {
                            itemDiscounts = emptyMap(); txDiscount = ""; tax = ""; cashReceived = ""; note = ""; customer = ""
                        }
                    }
                } else {
                    vm.checkout("")
                }
            }, enabled = !busy) { Text("Konfirmasi") }
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Batal") } })

    voidTarget?.let { sale ->
        AlertDialog(onDismissRequest = { voidTarget = null }, title = { Text("Batalkan penjualan?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nilai ${rp(sale.total)}. Semua barang pada transaksi ini akan dikembalikan ke stok.")
                    Entry("Alasan pembatalan", voidReason) { voidReason = it }
                }
            },
            confirmButton = {
                TextButton({ vm.voidSale(sale.id, voidReason); voidTarget = null; voidReason = "" },
                    enabled = !busy && voidReason.isNotBlank()) { Text("Batalkan transaksi") }
            },
            dismissButton = { TextButton({ voidTarget = null }) { Text("Tutup") } })
    }
}

@Composable
private fun LedgerRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}
