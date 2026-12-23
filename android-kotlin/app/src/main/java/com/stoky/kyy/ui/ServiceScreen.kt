package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.ServiceJob

private val SERVICE_STATUSES = listOf(
    "RECEIVED" to "Diterima",
    "DIAGNOSIS" to "Diagnosa",
    "WAITING_PART" to "Menunggu sparepart",
    "IN_PROGRESS" to "Dikerjakan",
    "READY" to "Siap diambil",
    "DELIVERED" to "Diserahkan",
    "CANCELLED" to "Dibatalkan",
)

private fun serviceStatusLabel(status: String): String =
    SERVICE_STATUSES.firstOrNull { it.first == status }?.second ?: status

@Composable
fun ServiceScreen(vm: StokViewModel) {
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var issue by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    val shown = vm.serviceJobs.filter { job ->
        query.isBlank() || listOf(
            job.ticketNumber, job.customerName, job.customerPhone, job.deviceBrand,
            job.deviceModel, job.issueDescription, job.technicianName,
        ).any { it.contains(query.trim(), ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Penerimaan servis baru", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(customer, { customer = it }, Modifier.fillMaxWidth(), label = { Text("Nama pelanggan *") }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Nomor telepon") }, singleLine = true)
                    OutlinedTextField(brand, { brand = it }, Modifier.fillMaxWidth(), label = { Text("Merek perangkat") }, singleLine = true)
                    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model perangkat *") }, singleLine = true)
                    OutlinedTextField(issue, { issue = it }, Modifier.fillMaxWidth(), label = { Text("Keluhan pelanggan *") }, minLines = 2)
                    OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Kelengkapan / catatan awal") }, minLines = 2)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Button(
                        onClick = {
                            error = vm.createServiceJob(
                                customer, phone, brand, model, issue, notes,
                                onSuccess = {
                                    customer = ""; phone = ""; brand = ""; model = ""; issue = ""; notes = ""
                                },
                            ).orEmpty()
                        },
                        enabled = !vm.serviceJobSaving && customer.isNotBlank() && model.isNotBlank() && issue.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (vm.serviceJobSaving) "Menyimpan tiket…" else "Buat tiket servis")
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                label = { Text("Cari tiket, pelanggan, perangkat") }, singleLine = true,
            )
            Text("Daftar servis · ${shown.size}", style = MaterialTheme.typography.titleMedium)
        }
        if (shown.isEmpty()) {
            item { Text("Belum ada tiket servis.") }
        } else {
            items(shown, key = { it.jobId }) { job ->
                ServiceJobCard(job, vm)
            }
        }
    }
}

@Composable
private fun ServiceJobCard(job: ServiceJob, vm: StokViewModel) {
    var expanded by remember(job.jobId) { mutableStateOf(false) }
    var editing by remember(job.jobId) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(job.ticketNumber, style = MaterialTheme.typography.titleSmall)
                Text(serviceStatusLabel(job.status), color = MaterialTheme.colorScheme.primary)
            }
            Text(job.customerName, style = MaterialTheme.typography.titleMedium)
            Text(
                listOf(job.customerPhone, job.deviceBrand, job.deviceModel)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            Text("Keluhan: ${job.issueDescription}")
            if (job.diagnosis.isNotBlank()) Text("Diagnosa: ${job.diagnosis}")
            if (job.technicianName.isNotBlank()) Text("Teknisi: ${job.technicianName}")
            if (job.estimatedCost > 0) Text("Estimasi: ${rp(job.estimatedCost)}")
            if (job.finalCost > 0) Text("Biaya akhir: ${rp(job.finalCost)}")
            Text("Diterima: ${job.receivedAt}", style = MaterialTheme.typography.bodySmall)
            if (job.notes.isNotBlank()) Text("Catatan: ${job.notes}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = true }, enabled = !vm.locked) {
                    Text("Diagnosa / biaya")
                }
                Box {
                    OutlinedButton(onClick = { expanded = true }, enabled = !vm.locked) {
                        Text("Ubah status")
                    }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    SERVICE_STATUSES.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                expanded = false
                                vm.updateServiceJob(job, value)?.let { vm.message = it }
                            },
                            enabled = value != job.status,
                        )
                    }
                    }
                }
            }
        }
    }
    if (editing) ServiceJobEditDialog(job, vm) { editing = false }
}

@Composable
private fun ServiceJobEditDialog(job: ServiceJob, vm: StokViewModel, onClose: () -> Unit) {
    var diagnosis by remember(job.jobId) { mutableStateOf(job.diagnosis) }
    var technician by remember(job.jobId) { mutableStateOf(job.technicianName) }
    var estimate by remember(job.jobId) { mutableStateOf(job.estimatedCost.toString()) }
    var finalCost by remember(job.jobId) { mutableStateOf(job.finalCost.toString()) }
    var error by remember(job.jobId) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Detail ${job.ticketNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(diagnosis, { diagnosis = it }, Modifier.fillMaxWidth(), label = { Text("Hasil diagnosa") }, minLines = 2)
                OutlinedTextField(technician, { technician = it }, Modifier.fillMaxWidth(), label = { Text("Teknisi") }, singleLine = true)
                OutlinedTextField(
                    estimate, { estimate = it }, Modifier.fillMaxWidth(),
                    label = { Text("Estimasi biaya (Rp)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    finalCost, { finalCost = it }, Modifier.fillMaxWidth(),
                    label = { Text("Biaya akhir (Rp)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val estimateValue = estimate.trim().toLongOrNull()?.takeIf { it >= 0 }
                val finalValue = finalCost.trim().toLongOrNull()?.takeIf { it >= 0 }
                if (estimateValue == null || finalValue == null) {
                    error = "Biaya harus berupa bilangan bulat 0 atau lebih."
                } else {
                    val result = vm.updateServiceJob(
                        job, job.status, technician, diagnosis, estimateValue, finalValue,
                        onSuccess = onClose,
                    )
                    if (result != null) error = result
                }
            }) { Text("Simpan detail") }
        },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}
