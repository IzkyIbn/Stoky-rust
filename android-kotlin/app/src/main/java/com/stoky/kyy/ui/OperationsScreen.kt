package com.stoky.kyy.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.*

@Composable
fun Entry(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

@Composable
fun Pick(label: String, selected: String, options: List<Pair<String, String>>, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
        Text(options.firstOrNull { it.first == selected }?.second ?: "Pilih $label")
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Pilih $label") },
        text = { Column {
            Entry("Cari", query) { query = it }
            LazyColumn(Modifier.heightIn(max = 300.dp)) {
                items(options.filter { it.second.contains(query, true) }, key = { it.first }) { (id, title) ->
                    TextButton({ change(id); open = false; query = "" }, Modifier.fillMaxWidth()) { Text(title) }
                }
            }
        } }, confirmButton = { TextButton({ open = false }) { Text("Tutup") } })
}

@Composable
private fun Form(title: String, close: () -> Unit, submit: () -> Unit, enabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) },
        confirmButton = { TextButton(submit, enabled = enabled) { Text("Konfirmasi") } },
        dismissButton = { TextButton(close) { Text("Batal") } })
}

@Composable
fun OperationsScreen(vm: StokViewModel, openHistory: () -> Unit, openScanner: () -> Unit, openReports: () -> Unit,
                     openDirectory: () -> Unit, openExpenses: () -> Unit, openPhoneScanner: () -> Unit = {}) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val data = vm.data
    val products = data.items.filter { it.active }.map { it.id to "${it.sku} · ${it.name} (${it.qty})" }
    val suppliers = data.suppliers.filter { it.active }.map { it.id to it.name }
    var section by remember { mutableStateOf("Semua") }
    var dialog by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    fun close() { dialog = ""; target = "" }
    fun show(name: String) = section == "Semua" || section == name

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                EyebrowText("OPERASIONAL TOKO")
                Text("Operasional", style = MaterialTheme.typography.headlineSmall)
                Text("Pembelian, kargo, servis, retur, kategori, dan opname memakai jurnal stok.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickToolTile("Pindai nota", Icons.Default.Search, openScanner, Modifier.weight(1f), emphasized = true)
                    QuickToolTile("Scan HP", Icons.Default.Phone, openPhoneScanner, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickToolTile("Laporan", Icons.Default.DateRange, openReports, Modifier.weight(1f))
                    QuickToolTile("Kontak", Icons.Default.Person, openDirectory, Modifier.weight(1f))
                }
                QuickToolTile("Biaya operasional", Icons.Default.ShoppingCart, openExpenses, Modifier.fillMaxWidth())
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Semua", "Supplier", "Kargo", "Pembelian", "Servis", "Retur", "Opname", "Kategori").forEach { s ->
                    FilterChip(section == s, { section = s }, { Text(s) })
                }
            }
        }
        item {
            SectionTitle("Tindakan cepat")
            Spacer(Modifier.height(6.dp))
            val actions = listOf(
                "supplier" to "+ Supplier", "cargo" to "+ Kargo",
                "purchase" to "+ Pembelian", "job" to "+ Servis",
                "return" to "+ Retur", "count" to "+ Opname",
                "category" to "+ Kategori", "renameCategory" to "Ubah kategori",
                "deleteCategory" to "Hapus kategori",
            )
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                actions.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (key, label) ->
                            FilledTonalButton(
                                { target = ""; dialog = key },
                                Modifier.weight(1f),
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) { Text(label, maxLines = 1) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                TextButton(openHistory) { Text("Lihat semua riwayat") }
            }
        }

        if (show("Supplier")) {
            item { Text("Supplier (${data.suppliers.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.suppliers.isEmpty()) item { Text("Belum ada supplier.") }
            items(data.suppliers, key = { "sup-${it.id}" }) { sup ->
                val purchases = data.purchases.filter { it.supplierId == sup.id }
                val totalBuy = purchases.sumOf { it.total }
                val debt = purchases.sumOf { InventoryRules.remainingDebt(it) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${sup.name}${if (!sup.active) " (Arsip)" else ""}", style = MaterialTheme.typography.titleMedium)
                        val info = listOf(sup.contact, sup.phone, sup.email).filter { it.isNotBlank() }.joinToString(" · ")
                        if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodySmall)
                        if (sup.address.isNotBlank()) Text(sup.address, style = MaterialTheme.typography.bodySmall)
                        Text("${purchases.size} invoice · Total ${rp(totalBuy)} · Utang ${rp(debt)}", style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton({ target = sup.id; dialog = "editSupplier" }, enabled = !busy) { Text("Edit") }
                            TextButton({
                                vm.supplier(sup.name, sup.contact, sup.phone, sup.email, sup.address, sup.notes, !sup.active, sup.id)
                            }, enabled = !busy) { Text(if (sup.active) "Arsipkan" else "Aktifkan") }
                        }
                    }
                }
            }
        }

        if (show("Kargo")) {
            item { Text("Kargo (${data.cargos.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.cargos.isEmpty()) item { Text("Belum ada kargo.") }
            items(data.cargos, key = { "cargo-${it.id}" }) { cargo ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(cargo.name, style = MaterialTheme.typography.titleMedium)
                        Text("${cargo.status} · ${data.cargoLines.filter { it.cargoId == cargo.id }.sumOf { it.received }}/${data.cargoLines.filter { it.cargoId == cargo.id }.sumOf { it.planned }} pcs")
                        if (cargo.courier.isNotBlank() || cargo.reference.isNotBlank())
                            Text(listOf(cargo.courier, cargo.reference.takeIf { it.isNotBlank() }?.let { "Resi $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "))
                        if (cargo.sentAt.isNotBlank() || cargo.eta.isNotBlank())
                            Text(listOf(cargo.sentAt.takeIf { it.isNotBlank() }?.let { "Dikirim $it" }, cargo.eta.takeIf { it.isNotBlank() }?.let { "ETA $it" }).filterNotNull().joinToString(" · "))
                        if (cargo.receivedAt.isNotBlank()) Text("Diterima ${cargo.receivedAt.take(10)}")
                        Text("Biaya ${rp(cargo.cost)}")
                        if (cargo.notes.isNotBlank()) Text(cargo.notes, style = MaterialTheme.typography.bodySmall)
                        TextButton({ target = cargo.id; dialog = "cargoStatus" }, enabled = !busy) { Text("Ubah status") }
                    }
                }
            }
        }

        if (show("Pembelian")) {
            item { Text("Pembelian (${data.purchases.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.purchases.isEmpty()) item { Text("Belum ada pembelian.") }
            items(data.purchases, key = { "pur-${it.id}" }) { p ->
                val debt = InventoryRules.remainingDebt(p)
                val lineCount = data.purchaseLines.count { it.purchaseId == p.id }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${p.invoice} · ${data.suppliers.find { it.id == p.supplierId }?.name.orEmpty()}", style = MaterialTheme.typography.titleMedium)
                        Text("${p.date.take(10)} · $lineCount item · ${rp(p.total)}", style = MaterialTheme.typography.bodyMedium)
                        Text("Status: ${p.status} · Bayar: ${p.payment} (Dibayar ${rp(p.paidAmount)} · Sisa ${rp(debt)})",
                            style = MaterialTheme.typography.bodySmall)
                        if (p.notes.isNotBlank()) Text(p.notes, style = MaterialTheme.typography.bodySmall)
                        if (debt > 0 && p.status != "Dibatalkan") {
                            TextButton({ target = p.id; dialog = "payPurchase" }, enabled = !busy) { Text("Catat pembayaran") }
                        }
                    }
                }
            }
        }

        if (show("Servis")) {
            item { Text("Pekerjaan servis (${data.jobs.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.jobs.isEmpty()) item { Text("Belum ada pekerjaan servis.") }
            items(data.jobs, key = { "job-${it.id}" }) { job ->
                val usedParts = data.movements.filter { it.type == "SERVICE" && it.reference == job.id }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${job.customer} · ${job.brand} ${job.model}", style = MaterialTheme.typography.titleMedium)
                        Text("${job.status} · Jasa ${rp(job.fee)} · ${job.paymentStatus}", style = MaterialTheme.typography.bodyMedium)
                        if (job.technician.isNotBlank()) Text("Teknisi: ${job.technician}", style = MaterialTheme.typography.bodySmall)
                        if (job.estimatedCost > 0 || job.warrantyDays > 0)
                            Text("Estimasi ${rp(job.estimatedCost)} · Garansi ${job.warrantyDays} hari", style = MaterialTheme.typography.bodySmall)
                        if (job.deviceCondition.isNotBlank()) Text("Kondisi: ${job.deviceCondition}", style = MaterialTheme.typography.bodySmall)
                        if (job.complaint.isNotBlank()) Text("Keluhan: ${job.complaint}", style = MaterialTheme.typography.bodySmall)
                        usedParts.forEach { m ->
                            Text("• Part: ${m.productName} × ${-m.delta} pcs", style = MaterialTheme.typography.bodySmall)
                        }
                        Row {
                            TextButton({ target = job.id; dialog = "use" }, enabled = !busy) { Text("Pakai part") }
                            TextButton({ target = job.id; dialog = "editJob" }, enabled = !busy) { Text("Edit") }
                            TextButton({ target = job.id; dialog = "jobStatus" }, enabled = !busy) { Text("Status") }
                        }
                    }
                }
            }
        }

        if (show("Retur")) {
            val inspected = data.movements.filter { it.type == "RETURN_INSPECTION" }.map { it.reference }.toSet()
            item { Text("Retur (${data.returns.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.returns.isEmpty()) item { Text("Belum ada catatan retur.") }
            items(data.returns, key = { "ret-${it.id}" }) { r ->
                val needsInspection = r.condition == "Karantina" && r.id !in inspected &&
                    data.movements.any { it.id == r.movementId && it.type in listOf("SALE", "SERVICE") }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${data.items.find { it.id == r.productId }?.name ?: r.productId} · ${r.qty} pcs", style = MaterialTheme.typography.titleSmall)
                            Text("${r.condition} · ${r.reason} · ${r.timestamp.take(10)}", style = MaterialTheme.typography.bodySmall)
                            if (r.id in inspected) Text("Sudah diperiksa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (needsInspection) TextButton({ target = r.id; dialog = "inspectReturn" }, enabled = !busy) { Text("Periksa") }
                    }
                }
            }
        }

        if (show("Opname")) {
            item { Text("Sesi opname (${data.counts.size})", style = MaterialTheme.typography.titleLarge) }
            if (data.counts.isEmpty()) item { Text("Belum ada sesi opname.") }
            items(data.counts, key = { "cnt-${it.id}" }) { count ->
                val lines = data.countLines.filter { it.sessionId == count.id }
                val counted = lines.count { it.actual != null }
                val diffTotal = lines.filter { it.actual != null }.sumOf { (it.actual ?: 0L) - it.expected }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${count.scope} · ${count.status}", style = MaterialTheme.typography.titleSmall)
                            Text("${count.createdAt.take(10)} · $counted/${lines.size} barang · Selisih $diffTotal pcs",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (count.status != "Selesai") TextButton({ target = count.id; dialog = "countLines" }, enabled = !busy) { Text("Hitung") }
                    }
                }
            }
        }

        if (show("Kategori")) {
            item { Text("Kategori (${data.categories.size})", style = MaterialTheme.typography.titleLarge) }
            items(data.categories, key = { "cat-$it" }) { cat ->
                val used = data.items.count { it.category == cat }
                Text("$cat · $used barang", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (dialog.isNotEmpty()) key(dialog, target) {
        val existingSup = data.suppliers.find { it.id == target }
        val existingJob = data.jobs.find { it.id == target }
        val existingCargo = data.cargos.find { it.id == target }
        val existingPurchase = data.purchases.find { it.id == target }
        var a by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.name.orEmpty() else if (dialog == "editJob") existingJob?.customer.orEmpty() else "") }
        var b by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.contact.orEmpty() else if (dialog == "editJob") existingJob?.phone.orEmpty() else "") }
        var c by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.phone.orEmpty() else if (dialog == "editJob") existingJob?.model.orEmpty() else "") }
        var d by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.email.orEmpty() else if (dialog == "editJob") existingJob?.brand.orEmpty() else "") }
        var e by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.address.orEmpty() else if (dialog == "editJob") existingJob?.complaint.orEmpty() else "") }
        var f by remember { mutableStateOf(if (dialog == "editJob") existingJob?.technician.orEmpty() else "") }
        var g by remember { mutableStateOf(if (dialog == "editJob") existingJob?.fee?.toString().orEmpty() else "") }
        var h by remember { mutableStateOf(if (dialog == "editJob") existingJob?.estimatedCost?.toString().orEmpty() else "") }
        var warranty by remember { mutableStateOf(if (dialog == "editJob") existingJob?.warrantyDays?.toString().orEmpty() else "") }
        var courier by remember { mutableStateOf("") }; var eta by remember { mutableStateOf("") }
        var date by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf(if (dialog == "editSupplier") existingSup?.notes.orEmpty() else if (dialog == "editJob") existingJob?.notes.orEmpty() else "") }
        var cost by remember { mutableStateOf("") }
        var condition by remember { mutableStateOf(if (dialog == "editJob") existingJob?.deviceCondition.orEmpty() else "") }
        var payment by remember { mutableStateOf(if (dialog == "editJob") existingJob?.paymentStatus ?: "Belum dibayar" else "Belum dibayar") }
        var paidInput by remember { mutableStateOf(if (dialog == "payPurchase") existingPurchase?.let { InventoryRules.remainingDebt(it).toString() }.orEmpty() else "") }
        var selected by remember {
            mutableStateOf(when (dialog) {
                "cargoStatus" -> existingCargo?.status.orEmpty()
                "jobStatus" -> existingJob?.status.orEmpty()
                else -> ""
            })
        }
        var second by remember { mutableStateOf("") }
        var lines by remember { mutableStateOf<Map<String, Pair<Long, Long>>>(emptyMap()) }
        var counts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var countNotes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var selectedProducts by remember { mutableStateOf<Set<String>>(emptySet()) }
        fun number(value: String) = value.toLongOrNull()?.takeIf { it >= 0 }
        fun invalid() = vm.notify("Lengkapi pilihan dan jumlah yang valid.")

        when (dialog) {
            "supplier", "editSupplier" -> Form(if (dialog == "supplier") "Tambah supplier" else "Edit supplier", ::close, {
                if (a.isBlank()) invalid()
                else {
                    vm.supplier(a, b, c, d, e, notes, existingSup?.active ?: true, existingSup?.id.orEmpty())
                    close()
                }
            }, enabled = !busy) {
                Entry("Nama", a) { a = it }
                Entry("Kontak / PIC", b) { b = it }
                Entry("Nomor telepon", c) { c = it }
                Entry("Email", d) { d = it }
                Entry("Alamat", e) { e = it }
                Entry("Catatan", notes) { notes = it }
            }
            "category" -> Form("Tambah kategori", ::close, {
                if (a.isBlank()) invalid() else { vm.category(a); close() }
            }, enabled = !busy) { Entry("Nama kategori", a) { a = it } }
            "renameCategory" -> Form("Ubah kategori", ::close, {
                if (selected.isBlank() || a.isBlank()) invalid() else { vm.renameCategory(selected, a); close() }
            }, enabled = !busy) {
                Pick("kategori", selected, data.categories.map { it to it }) { selected = it }
                Entry("Nama baru", a) { a = it }
            }
            "deleteCategory" -> Form("Hapus kategori", ::close, {
                if (selected.isBlank()) invalid() else { vm.deleteCategory(selected, second); close() }
            }, enabled = !busy) {
                Pick("kategori yang dihapus", selected, data.categories.map { it to it }) { selected = it }
                val usedCount = data.items.count { it.category == selected }
                if (usedCount > 0) {
                    Text("$usedCount barang memakai kategori ini. Pilih kategori tujuan.")
                    Pick("kategori tujuan", second, data.categories.filter { it != selected }.map { it to it }) { second = it }
                }
            }
            "cargo" -> Form("Buat kargo", ::close, {
                val amount = if (cost.isBlank()) 0L else number(cost)
                if (a.isBlank() || selected.isBlank() || lines.isEmpty() || amount == null) invalid()
                else { vm.cargo(a, selected, lines.mapValues { it.value.first }, c, date, notes, amount, courier, eta); close() }
            }, enabled = !busy) {
                Entry("Nama kargo", a) { a = it }; Pick("supplier", selected, suppliers) { selected = it }
                Entry("Ekspedisi / kurir (opsional)", courier) { courier = it }
                Entry("Nomor resi (opsional)", c) { c = it }
                Entry("Tanggal kirim YYYY-MM-DD (opsional)", date) { date = it }
                Entry("Estimasi tiba YYYY-MM-DD (opsional)", eta) { eta = it }
                Entry("Biaya kargo", cost) { cost = it }
                Entry("Catatan", notes) { notes = it }
                Pick("barang", second, products) { second = it }; Entry("Jumlah rencana", b) { b = it }
                TextButton({
                    val n = number(b)
                    if (second.isEmpty() || n == null || n <= 0) invalid() else { lines = lines + (second to (n to 0L)); b = ""; second = "" }
                }) { Text("Tambah barang") }
                lines.forEach { (id, v) -> Text("${products.find { it.first == id }?.second} · ${v.first}") }
            }
            "purchase" -> Form("Terima pembelian", ::close, {
                val costs = listOf(e, f, g, h).map { if (it.isBlank()) 0L else number(it) }
                val paidVal = if (paidInput.isBlank()) 0L else number(paidInput)
                val partialMissing = payment == "Dibayar sebagian" && (paidVal == null || paidVal <= 0L)
                if (selected.isEmpty() || a.isBlank() || lines.isEmpty() || costs.any { it == null } || paidVal == null || partialMissing) invalid()
                else {
                    vm.purchase(selected, a, lines, c, costs[0]!!, costs[1]!!, costs[2]!!, costs[3]!!,
                        date = date, payment = payment, notes = notes, paidAmount = paidVal)
                    close()
                }
            }, enabled = !busy) {
                Pick("supplier", selected, suppliers) { selected = it }; Entry("Nomor invoice", a) { a = it }
                Pick("kargo (opsional)", c, listOf("" to "Tanpa kargo") + data.cargos.map { it.id to it.name }) { c = it }
                Pick("barang", second, products) { second = it }; Entry("Jumlah", b) { b = it }; Entry("Modal per unit", d) { d = it }
                TextButton({
                    val qty = number(b); val unitCost = number(d)
                    if (second.isEmpty() || qty == null || qty <= 0 || unitCost == null) invalid()
                    else { lines = lines + (second to (qty to unitCost)); second = ""; b = ""; d = "" }
                }) { Text("Tambah baris") }
                lines.forEach { (id, v) ->
                    Text("${products.find { it.first == id }?.second} · ${v.first} × ${rp(v.second)}")
                    TextButton({ lines = lines - id }) { Text("Hapus baris") }
                }
                Entry("Diskon total", e) { e = it }; Entry("Pajak", f) { f = it }
                Entry("Ongkir", g) { g = it }; Entry("Biaya lain", h) { h = it }
                Entry("Tanggal pembelian YYYY-MM-DD (kosong = sekarang)", date) { date = it }
                Pick("pembayaran", payment, listOf("Belum dibayar", "Dibayar sebagian", "Lunas").map { it to it }) { payment = it }
                if (payment == "Dibayar sebagian") Entry("Nominal sudah dibayar (Rp)", paidInput) { paidInput = it }
                Entry("Catatan", notes) { notes = it }
                Text("Konfirmasi akan menambah stok.")
            }
            "payPurchase" -> if (existingPurchase != null) Form("Catat pembayaran · ${existingPurchase.invoice}", ::close, {
                val add = number(paidInput)
                if (add == null || add <= 0) invalid()
                else {
                    val nextPaid = existingPurchase.paidAmount + add
                    if (nextPaid > existingPurchase.total) vm.notify("Pembayaran melebihi sisa utang.")
                    else { vm.updatePurchasePayment(existingPurchase.id, nextPaid, notes); close() }
                }
            }, enabled = !busy) {
                Text("Total ${rp(existingPurchase.total)} · Sudah dibayar ${rp(existingPurchase.paidAmount)} · Sisa ${rp(InventoryRules.remainingDebt(existingPurchase))}")
                Entry("Nominal bayar (Rp)", paidInput) { paidInput = it }
                Entry("Catatan pembayaran", notes) { notes = it }
            }
            "job", "editJob" -> Form(if (dialog == "job") "Pekerjaan servis" else "Edit servis", ::close, {
                val fee = number(g)
                val est = if (h.isBlank()) 0L else number(h)
                val warr = if (warranty.isBlank()) 0 else warranty.toIntOrNull()?.takeIf { it >= 0 }
                if (a.isBlank() || c.isBlank() || fee == null || est == null || warr == null) invalid()
                else if (dialog == "job") {
                    vm.job(a, b, d, c, e, f, fee, condition, notes, selected, second, est, warr, payment)
                    close()
                } else if (existingJob != null) {
                    vm.updateJob(existingJob.copy(customer = a, phone = b, brand = d, model = c, complaint = e,
                        technician = f, fee = fee, deviceCondition = condition, notes = notes,
                        estimatedCost = est, warrantyDays = warr, paymentStatus = payment))
                    close()
                }
            }, enabled = !busy) {
                if (dialog == "job") {
                    Pick("pelanggan tersimpan (opsional)", selected, listOf("" to "Isi manual") + data.parties.filter { it.kind == "Pelanggan" && it.status == "Aktif" }.map { it.id to it.name }) { id ->
                        selected = id; data.parties.find { it.id == id }?.let { a = it.name; b = it.phone }
                    }
                    Pick("teknisi tersimpan (opsional)", second, listOf("" to "Isi manual") + data.parties.filter { it.kind == "Teknisi" && it.status == "Aktif" }.map { it.id to it.name }) { id ->
                        second = id; data.parties.find { it.id == id }?.let { f = it.name }
                    }
                }
                Entry("Pelanggan", a) { a = it }; Entry("Telepon", b) { b = it }; Entry("Model HP", c) { c = it }
                Entry("Merek HP", d) { d = it }; Entry("Keluhan", e) { e = it }; Entry("Teknisi", f) { f = it }
                Entry("Estimasi biaya (Rp)", h) { h = it }
                Entry("Biaya jasa (Rp)", g) { g = it }
                Entry("Garansi (hari)", warranty) { warranty = it }
                Pick("status bayar", payment, listOf("Belum dibayar", "Lunas").map { it to it }) { payment = it }
                Entry("Kondisi perangkat", condition) { condition = it }; Entry("Catatan", notes) { notes = it }
            }
            "use" -> Form("Konfirmasi pemakaian", ::close, {
                val qty = number(a)
                if (selected.isEmpty() || qty == null || qty <= 0) invalid() else { vm.usePart(target, selected, qty); close() }
            }, enabled = !busy) { Pick("barang", selected, products) { selected = it }; Entry("Jumlah", a) { a = it } }
            "return" -> Form("Catat retur", ::close, {
                val qty = number(a)
                if (selected.isEmpty() || qty == null || qty <= 0 || b.isBlank() || second.isEmpty()) invalid()
                else { vm.returnPart(selected, qty, b, second); close() }
            }, enabled = !busy) {
                Pick("transaksi asal", selected, data.movements.filter { it.type in listOf("SALE", "SERVICE", "PURCHASE", "RECEIVE") }
                    .map { it.id to "${it.productName} · ${it.type} · ${it.reference} · ${it.delta}" }) { selected = it }
                Entry("Jumlah", a) { a = it }; Entry("Alasan", b) { b = it }
                Pick("kondisi hasil pemeriksaan", second, listOf("Layak jual", "Rusak", "Karantina", "Garansi").map { it to it }) { second = it }
            }
            "inspectReturn" -> Form("Hasil pemeriksaan retur", ::close, {
                if (selected.isEmpty()) invalid() else { vm.inspectReturn(target, selected); close() }
            }, enabled = !busy) {
                Pick("hasil pemeriksaan", selected, listOf("Layak jual", "Rusak", "Garansi").map { it to it }) { selected = it }
                Text("Hanya barang layak jual yang kembali ke stok.")
            }
            "count" -> Form("Cakupan opname", ::close, {
                if (selected == "Sebagian" && selectedProducts.isEmpty()) invalid()
                else { vm.startCount(selected.ifEmpty { "Semua" }, selectedProducts); close() }
            }, enabled = !busy) {
                Pick("cakupan", selected, (listOf("Semua", "Sebagian") + data.categories +
                    data.items.map { it.location }.filter { it.isNotBlank() }).distinct().map { it to it }) { selected = it }
                if (selected == "Sebagian") data.items.filter { it.active }.forEach { p ->
                    Row {
                        Checkbox(p.id in selectedProducts, { checked ->
                            selectedProducts = if (checked) selectedProducts + p.id else selectedProducts - p.id
                        })
                        Text("${p.sku} · ${p.name}", Modifier.padding(top = 12.dp))
                    }
                }
            }
            "countLines" -> {
                val rows = data.countLines.filter { it.sessionId == target && it.actual == null }
                Form("Hasil hitung fisik", ::close, {
                    val valid = counts.mapValues { number(it.value) }
                    if (valid.isEmpty() || valid.values.any { it == null }) invalid()
                    else { vm.finishCount(target, valid.mapValues { it.value!! }, countNotes); close() }
                }, enabled = !busy) {
                    rows.forEach { row ->
                        Text("${data.items.find { it.id == row.productId }?.name} · sistem ${row.expected}", style = MaterialTheme.typography.titleSmall)
                        Entry("Stok fisik", counts[row.productId].orEmpty()) { counts = counts + (row.productId to it) }
                        Entry("Alasan / catatan selisih (opsional)", countNotes[row.productId].orEmpty()) {
                            countNotes = countNotes + (row.productId to it)
                        }
                        counts[row.productId]?.let { n -> number(n)?.let { Text("Selisih ${it - row.expected} · ${rp(kotlin.math.abs(it - row.expected) * row.unitCost)}") } }
                    }
                }
            }
            "cargoStatus" -> Form("Status kargo", ::close, { if (selected.isEmpty()) invalid() else { vm.cargoStatus(target, selected); close() } }, enabled = !busy) {
                Pick("status", selected, listOf("Dibuat", "Dikirim", "Dalam perjalanan", "Bermasalah", "Dibatalkan").map { it to it }) { selected = it }
            }
            "jobStatus" -> Form("Status servis", ::close, {
                val job = data.jobs.find { it.id == target }
                if (job == null || selected.isEmpty()) invalid() else { vm.jobStatus(job, selected); close() }
            }, enabled = !busy) {
                Pick("status", selected, listOf("Diterima", "Pemeriksaan", "Menunggu persetujuan", "Menunggu sparepart", "Dikerjakan",
                    "Selesai", "Diambil", "Dibatalkan").map { it to it }) { selected = it }
            }
        }
    }
}
