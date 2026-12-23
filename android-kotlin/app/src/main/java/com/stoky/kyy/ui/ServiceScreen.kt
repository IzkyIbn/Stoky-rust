package com.stoky.kyy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.ServiceJob

private val allJobStatuses = listOf(
    "Diterima", "Pemeriksaan", "Menunggu persetujuan", "Menunggu sparepart",
    "Dikerjakan", "Selesai", "Diambil", "Dibatalkan",
)

private fun jobStep(status: String): Int = when (status) {
    "Diterima" -> 0
    "Selesai", "Diambil" -> 2
    "Dibatalkan" -> -1
    else -> 1
}

private fun jobTone(status: String): PillTone = when (status) {
    "Selesai", "Diambil" -> PillTone.SUCCESS
    "Dibatalkan" -> PillTone.DANGER
    "Diterima" -> PillTone.INFO
    else -> PillTone.WARNING
}

@Composable
fun ServiceScreen(vm: StokViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val data = vm.data
    val products = remember(data.items) {
        data.items.filter { it.active }.map { it.id to "${it.sku} · ${it.name} (${it.qty})" }
    }
    var filter by remember { mutableStateOf("Semua") }
    var dialog by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<ServiceJob?>(null) }

    val shown = remember(data.jobs, filter) {
        data.jobs.filter { job ->
            when (filter) {
                "Semua" -> true
                "Proses" -> jobStep(job.status) == 1
                "Selesai" -> job.status in listOf("Selesai", "Diambil")
                else -> job.status == filter
            }
        }
    }

    val c = StokyTheme.colors

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EyebrowText("ASISTEN TEKNISI")
                    Text("Servis HP", style = MaterialTheme.typography.headlineSmall)
                    Text("${data.jobs.count { it.status !in listOf("Diambil", "Dibatalkan") }} pekerjaan aktif",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GradientPillButton("Servis", { target = null; dialog = "form" }, icon = Icons.Default.Add)
            }
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Semua", "Diterima", "Proses", "Selesai", "Dibatalkan").forEach { label ->
                    FilterChip(
                        selected = filter == label,
                        onClick = { filter = label },
                        label = { Text(label) },
                        shape = RoundedCornerShape(999.dp),
                    )
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (data.jobs.isEmpty()) "Belum ada servis HP" else "Tidak ada servis pada filter ini",
                    message = "Catat keluhan perangkat, pantau progres Diterima → Proses → Selesai, dan pakai part langsung dari stok.",
                    icon = Icons.Default.Build,
                    actionLabel = if (data.jobs.isEmpty()) "+ Tambah Servis" else null,
                    onAction = { target = null; dialog = "form" },
                )
            }
        } else {
            items(shown, key = { it.id }) { job ->
                val usedParts = data.movements.filter { it.type == "SERVICE" && it.reference == job.id }
                val step = jobStep(job.status)
                val shortCode = "#SV-${job.id.takeLast(6).uppercase()}"

                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(shortCode, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text("${job.brand} ${job.model}".trim(), style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(job.customer + if (job.phone.isNotBlank()) " · ${job.phone}" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        StatusPill(job.status, jobTone(job.status))
                    }

                    // 3-step glowing progress stepper (Diterima → Proses → Selesai)
                    if (step >= 0) {
                        ServiceStepper(currentStep = step)
                    }

                    HorizontalDivider(color = c.cardBorder)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Detail Servis", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (job.complaint.isNotBlank()) {
                            Text(job.complaint, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Jasa ${rp(job.fee)} · ${job.paymentStatus}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (job.warrantyDays > 0) {
                                Text("Garansi ${job.warrantyDays} hr", style = MaterialTheme.typography.labelSmall,
                                    color = c.success)
                            }
                        }
                        if (job.technician.isNotBlank()) {
                            Text("Teknisi: ${job.technician}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (job.estimatedCost > 0) {
                            Text("Estimasi biaya: ${rp(job.estimatedCost)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (usedParts.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            Text("Komponen dipakai:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            usedParts.forEach { m ->
                                Text("• ${m.productName} × ${-m.delta} pcs", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientPillButton("Ubah Status", { target = job; dialog = "status" }, Modifier.weight(1f), enabled = !busy)
                        SoftPillButton("Pakai Part", { target = job; dialog = "use" }, Modifier.weight(1f), enabled = !busy)
                        SoftPillButton("Edit", { target = job; dialog = "form" }, enabled = !busy)
                    }
                }
            }
        }
    }

    if (dialog == "form") {
        val existing = target
        var customer by remember(existing) { mutableStateOf(existing?.customer.orEmpty()) }
        var phone by remember(existing) { mutableStateOf(existing?.phone.orEmpty()) }
        var brand by remember(existing) { mutableStateOf(existing?.brand.orEmpty()) }
        var model by remember(existing) { mutableStateOf(existing?.model.orEmpty()) }
        var complaint by remember(existing) { mutableStateOf(existing?.complaint.orEmpty()) }
        var tech by remember(existing) { mutableStateOf(existing?.technician.orEmpty()) }
        var fee by remember(existing) { mutableStateOf(existing?.fee?.toString().orEmpty()) }
        var est by remember(existing) { mutableStateOf(existing?.estimatedCost?.toString().orEmpty()) }
        var warranty by remember(existing) { mutableStateOf(existing?.warrantyDays?.toString().orEmpty()) }
        var condition by remember(existing) { mutableStateOf(existing?.deviceCondition.orEmpty()) }
        var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
        var payment by remember(existing) { mutableStateOf(existing?.paymentStatus ?: "Belum dibayar") }
        var custId by remember { mutableStateOf("") }
        var techId by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(if (existing == null) "Tambah Servis HP" else "Edit Servis HP") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (existing == null) {
                        Pick("pelanggan tersimpan", custId, listOf("" to "Isi manual") +
                            data.parties.filter { it.kind == "Pelanggan" && it.status == "Aktif" }.map { it.id to it.name }) { id ->
                            custId = id; data.parties.find { it.id == id }?.let { customer = it.name; phone = it.phone }
                        }
                        Pick("teknisi tersimpan", techId, listOf("" to "Isi manual") +
                            data.parties.filter { it.kind == "Teknisi" && it.status == "Aktif" }.map { it.id to it.name }) { id ->
                            techId = id; data.parties.find { it.id == id }?.let { tech = it.name }
                        }
                    }
                    Entry("Nama pelanggan", customer) { customer = it }
                    Entry("Telepon", phone) { phone = it }
                    Entry("Merek HP", brand) { brand = it }
                    Entry("Model HP", model) { model = it }
                    Entry("Keluhan / perbaikan", complaint) { complaint = it }
                    Entry("Teknisi", tech) { tech = it }
                    Entry("Estimasi biaya (Rp)", est) { est = it }
                    Entry("Biaya jasa (Rp)", fee) { fee = it }
                    Entry("Garansi (hari)", warranty) { warranty = it }
                    Pick("status bayar", payment, listOf("Belum dibayar", "Lunas").map { it to it }) { payment = it }
                    Entry("Kondisi fisik", condition) { condition = it }
                    Entry("Catatan", notes) { notes = it }
                }
            },
            confirmButton = {
                TextButton({
                    val feeVal = fee.ifBlank { "0" }.toLongOrNull()?.takeIf { it >= 0 }
                    val estVal = est.ifBlank { "0" }.toLongOrNull()?.takeIf { it >= 0 }
                    val warrVal = warranty.ifBlank { "0" }.toIntOrNull()?.takeIf { it >= 0 }
                    if (customer.isBlank() || model.isBlank() || feeVal == null || estVal == null || warrVal == null) {
                        vm.notify("Lengkapi nama pelanggan, model HP, dan nominal yang valid.")
                    } else if (existing == null) {
                        vm.job(customer, phone, brand, model, complaint, tech, feeVal, condition, notes, custId, techId, estVal, warrVal, payment)
                        dialog = ""
                    } else {
                        vm.updateJob(existing.copy(customer = customer, phone = phone, brand = brand, model = model,
                            complaint = complaint, technician = tech, fee = feeVal, deviceCondition = condition,
                            notes = notes, estimatedCost = estVal, warrantyDays = warrVal, paymentStatus = payment))
                        dialog = ""
                    }
                }, enabled = !busy) { Text("Simpan") }
            },
            dismissButton = { TextButton({ dialog = "" }) { Text("Batal") } },
        )
    }

    if (dialog == "status" && target != null) {
        val job = target!!
        var nextStatus by remember(job) { mutableStateOf(job.status) }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Status Servis") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${job.brand} ${job.model} · ${job.customer}", style = MaterialTheme.typography.bodySmall)
                    Pick("status", nextStatus, allJobStatuses.map { it to it }) { nextStatus = it }
                }
            },
            confirmButton = {
                TextButton({ vm.jobStatus(job, nextStatus); dialog = "" }, enabled = !busy) { Text("Simpan") }
            },
            dismissButton = { TextButton({ dialog = "" }) { Text("Batal") } },
        )
    }

    if (dialog == "use" && target != null) {
        val job = target!!
        var productId by remember { mutableStateOf("") }
        var qtyStr by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Pakai Komponen dari Stok") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pick("barang", productId, products) { productId = it }
                    Entry("Jumlah", qtyStr) { qtyStr = it }
                    Text("Stok akan dikurangi secara atomik dan dicatat di jurnal servis.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton({
                    val q = qtyStr.toLongOrNull()?.takeIf { it > 0 }
                    if (productId.isBlank() || q == null) vm.notify("Pilih komponen dan jumlah valid.")
                    else { vm.usePart(job.id, productId, q); dialog = "" }
                }, enabled = !busy) { Text("Konfirmasi") }
            },
            dismissButton = { TextButton({ dialog = "" }) { Text("Batal") } },
        )
    }
}

@Composable
private fun ServiceStepper(currentStep: Int) {
    val steps = listOf("Diterima", "Proses", "Selesai")
    val c = StokyTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { idx, label ->
            val reached = idx <= currentStep
            val isCurrent = idx == currentStep
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .size(if (isCurrent) 24.dp else 18.dp)
                        .clip(CircleShape)
                        .background(
                            if (reached) Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF7C3AED)))
                            else Brush.linearGradient(listOf(c.cardBorder, c.cardBorder)),
                        )
                        .then(if (isCurrent) Modifier.border(2.dp, Color(0xFF7DD3FC).copy(alpha = 0.65f), CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (idx < currentStep) {
                        Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    } else if (isCurrent) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
                    }
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (idx < steps.lastIndex) {
                Box(
                    Modifier
                        .weight(1f)
                        .padding(bottom = 18.dp, start = 4.dp, end = 4.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (idx < currentStep) Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF7C3AED)))
                            else Brush.horizontalGradient(listOf(c.cardBorder, c.cardBorder)),
                        ),
                )
            }
        }
    }
}
