package com.stoky.kyy.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.Data
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val MAX_BYTES = 20 * 1024 * 1024

@Composable
fun SettingsScreen(vm: StokViewModel) {
    val resolver = LocalContext.current.contentResolver
    var name by remember(vm.data.storeName) { mutableStateOf(vm.data.storeName) }
    var pending by remember { mutableStateOf<Data?>(null) }

    var rows by remember { mutableStateOf<JsonArray?>(null) }
    var mode by remember { mutableStateOf("MERGE") }
    var supplierName by remember { mutableStateOf("") }
    var supplierPhone by remember { mutableStateOf("") }
    var supplierAddress by remember { mutableStateOf("") }

    fun readText(uri: Uri): String {
        val out = ByteArrayOutputStream()
        resolver.openInputStream(uri)!!.use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                require(out.size() <= MAX_BYTES) { "File terlalu besar (maksimal 20 MB)." }
            }
        }
        return out.toString("UTF-8")
    }

    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try { rows = vm.readCsv(readText(uri)) } catch (e: Exception) { vm.message = e.message }
    }
    val template = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            resolver.openOutputStream(uri, "wt")!!.use { it.write(vm.csvTemplate().toByteArray()) }
            vm.message = "Template CSV disimpan"
        } catch (e: Exception) { vm.message = "Gagal menyimpan: ${e.message}" }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            resolver.openOutputStream(uri, "wt")!!.use { it.write(vm.backupText().toByteArray()) }
            vm.message = "Backup disimpan"
        } catch (e: Exception) { vm.message = "Backup gagal: ${e.message}" }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            pending = vm.readBackup(readText(uri))
        } catch (e: Exception) { vm.message = e.message }
    }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nama toko") }, singleLine = true)
        Button({ vm.rename(name) }) { Text("Simpan nama") }
        Button({ export.launch("backup-stoky-${LocalDate.now()}.json") }, enabled = vm.data.items.isNotEmpty() || vm.purchases.isNotEmpty() || vm.suppliers.isNotEmpty() || vm.serviceJobs.isNotEmpty()) { Text("Backup JSON") }
        OutlinedButton({ restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Pulihkan dari backup") }
        HorizontalDivider()
        Button({ importCsv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }) { Text("Impor CSV") }
        OutlinedButton({ template.launch("template-stokhp.csv") }) { Text("Simpan template CSV") }
        HorizontalDivider()
        Text("Pemasok", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(supplierName, { supplierName = it }, Modifier.fillMaxWidth(), label = { Text("Nama pemasok") }, singleLine = true)
        OutlinedTextField(supplierPhone, { supplierPhone = it }, Modifier.fillMaxWidth(), label = { Text("Telepon") }, singleLine = true)
        OutlinedTextField(supplierAddress, { supplierAddress = it }, Modifier.fillMaxWidth(), label = { Text("Alamat") })
        Button({
            val error = vm.addSupplier(
                supplierName, supplierPhone, supplierAddress,
                onSuccess = { supplierName = ""; supplierPhone = ""; supplierAddress = "" },
            )
            if (error != null) vm.message = error
        }, enabled = supplierName.isNotBlank()) { Text("Tambah pemasok") }
        if (vm.suppliers.isEmpty()) Text("Belum ada pemasok tersimpan.")
        vm.suppliers.forEach { supplier ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(supplier.name, style = MaterialTheme.typography.bodyLarge)
                if (supplier.phone.isNotBlank() || supplier.address.isNotBlank()) {
                    Text(listOf(supplier.phone, supplier.address).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider()
        }
        HorizontalDivider()
        Text("Jurnal pemulihan transaksi", style = MaterialTheme.typography.titleMedium)
        val interrupted = vm.recoveryJournal.count { it.status == "INTERRUPTED" }
        val failed = vm.recoveryJournal.count { it.status == "FAILED" }
        Text("Terputus: $interrupted · Gagal: $failed")
        if (vm.recoveryJournal.isEmpty()) {
            Text("Belum ada catatan operasi. Transaksi baru akan tercatat otomatis.")
        } else {
            vm.recoveryJournal.take(8).forEach { entry ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(entry.summary, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${entry.operationType} · ${entry.status} · ${entry.updatedAt}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (entry.errorMessage.isNotBlank()) {
                        Text(entry.errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }
    }
    rows?.let { list ->
        AlertDialog(
            onDismissRequest = { rows = null }, title = { Text("Impor ${list.size} baris") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MERGE" to "Gabung", "OVERWRITE" to "Timpa", "SKIP" to "Lewati").forEach { (value, label) ->
                            FilterChip(mode == value, { mode = value }, { Text(label) })
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(list) { element ->
                            val row = element.jsonObject
                            fun v(key: String) = row[key]?.jsonPrimitive?.content.orEmpty()
                            fun price(key: String) = rp(v(key).toDoubleOrNull()?.toLong() ?: 0)
                            Text("${v("name")} · ${v("qty")} pcs · modal ${price("buy_price")} · jual ${price("sell_price")}", Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ vm.commitImport(list, mode); rows = null }) { Text("Impor") } },
            dismissButton = { TextButton({ rows = null }) { Text("Batal") } },
        )
    }
    pending?.let { restored ->
        AlertDialog(
            onDismissRequest = { pending = null }, title = { Text("Pulihkan Backup?") },
            text = {
                Text(
                    if (vm.restoreIncludesNativeData) {
                        if (vm.restoreIncludesServiceJobs) {
                            "Stok (${vm.data.items.size} barang), pemasok, pembelian, rincian pembelian, ledger, dan tiket servis (${vm.serviceJobs.size}) akan DIGANTI dengan isi backup."
                        } else {
                            "Stok, pemasok, pembelian, rincian pembelian, dan ledger akan DIGANTI. Tiket servis yang sudah ada tetap dipertahankan karena backup native versi lama belum menyimpannya."
                        }
                    } else {
                        "Stok saat ini (${vm.data.items.size} barang) akan DIGANTI dengan ${restored.items.size} barang. Riwayat pembelian native yang ada tetap dipertahankan karena backup lama tidak memuatnya."
                    },
                )
            },
            confirmButton = { TextButton({ vm.apply(restored); pending = null }) { Text("Pulihkan") } },
            dismissButton = { TextButton({ pending = null }) { Text("Batal") } },
        )
    }
}
