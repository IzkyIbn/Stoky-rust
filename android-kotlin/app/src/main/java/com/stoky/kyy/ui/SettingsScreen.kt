package com.stoky.kyy.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.Data
import java.io.ByteArrayOutputStream
import java.time.LocalDate

private const val MAX_BYTES = 20 * 1024 * 1024

@Composable
fun SettingsScreen(vm: StokViewModel) {
    val resolver = LocalContext.current.contentResolver
    var name by remember(vm.data.storeName) { mutableStateOf(vm.data.storeName) }
    var pending by remember { mutableStateOf<Data?>(null) }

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
            val out = ByteArrayOutputStream()
            resolver.openInputStream(uri)!!.use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    require(out.size() <= MAX_BYTES) { "File backup terlalu besar (maksimal 20 MB)." }
                }
            }
            pending = vm.readBackup(out.toString("UTF-8"))
        } catch (e: Exception) { vm.message = e.message }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nama toko") }, singleLine = true)
        Button({ vm.rename(name) }) { Text("Simpan nama") }
        Button({ export.launch("backup-stoky-${LocalDate.now()}.json") }, enabled = vm.data.items.isNotEmpty()) { Text("Backup JSON") }
        OutlinedButton({ restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Pulihkan dari backup") }
    }
    pending?.let { restored ->
        AlertDialog(
            onDismissRequest = { pending = null }, title = { Text("Pulihkan Backup?") },
            text = { Text("Stok saat ini (${vm.data.items.size} barang) akan DIGANTI dengan ${restored.items.size} barang.") },
            confirmButton = { TextButton({ vm.apply(restored); pending = null }) { Text("Pulihkan") } },
            dismissButton = { TextButton({ pending = null }) { Text("Batal") } },
        )
    }
}
