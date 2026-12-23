package com.stoky.kyy.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.backupJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

@Serializable private data class Catalog(val items: List<Candidate>, val sources: Map<String, Source>, val date: String)
@Serializable private data class Source(val label: String, val url: String)
@Serializable private data class DeviceModel(val name: String, val code: String)
@Serializable private data class Candidate(val id: String, val category: String, val brand: String, val deviceName: String,
    val seriesName: String, val models: List<DeviceModel>, val component: String, val partModel: String,
    val batteryModel: String, val reason: String, val caution: String, val confidence: String, val confidenceNote: String,
    val sources: List<String>, val inventoryCategories: List<String>, val inventoryTerms: List<String>)

@Composable
fun SuggestionsScreen(vm: StokViewModel) {
    val context = LocalContext.current
    val saved by vm.savedSuggestions.collectAsStateWithLifecycle()
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var error by remember { mutableStateOf(false) }
    var onlySaved by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            catalog = withContext(Dispatchers.IO) {
                context.assets.open("sparepart-catalog.json").bufferedReader().use { backupJson.decodeFromString<Catalog>(it.readText()) }
            }
        } catch (_: Exception) { error = true }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Saran sparepart", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari model atau komponen") }, singleLine = true)
        FilterChip(onlySaved, { onlySaved = !onlySaved }, { Text("Tersimpan") })
        if (error) Text("Katalog tidak dapat dibaca.")
        val current = catalog
        if (current == null && !error) CircularProgressIndicator()
        if (current != null) {
            Text("Referensi ${current.date}. Periksa kecocokan dengan pemasok.", style = MaterialTheme.typography.bodySmall)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(current.items.filter { (!onlySaved || it.id in saved) &&
                    listOf(it.deviceName, it.component, it.brand).any { s -> s.contains(query, true) } }, key = { it.id }) { c ->
                    val matches = vm.data.items.filter { p -> p.active && c.inventoryCategories.any { p.category.contains(it, true) } &&
                        c.inventoryTerms.any { term -> p.matches(term) } }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(c.deviceName, style = MaterialTheme.typography.titleMedium)
                            Text("${c.component} · Keyakinan ${c.confidence}")
                            Text(c.reason)
                            if (matches.isNotEmpty()) Text("Stok terkait: " + matches.joinToString { "${it.name} (${it.qty})" })
                            TextButton({ expanded = if (expanded == c.id) null else c.id }) { Text("Detail dan sumber") }
                            if (expanded == c.id) {
                                Text(c.seriesName)
                                c.models.forEach { Text("${it.name} · ${it.code}") }
                                Text(c.partModel); if (c.batteryModel.isNotBlank()) Text(c.batteryModel)
                                Text(c.confidenceNote); Text(c.caution)
                                c.sources.mapNotNull { current.sources[it] }.forEach { source ->
                                    TextButton({
                                        runCatching {
                                            val uri = Uri.parse(source.url)
                                            require(uri.scheme == "https")
                                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                        }.onFailure { vm.notify("Tautan tidak dapat dibuka.") }
                                    }) { Text(source.label) }
                                }
                            }
                            OutlinedButton({ confirm = c.id }) { Text(if (c.id in saved) "Hapus dari saran tersimpan" else "Simpan saran") }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { id ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Perbarui saran tersimpan?") },
            text = { Text("Jumlah stok tetap sama.") },
            confirmButton = { TextButton({ vm.toggleSuggestion(id); confirm = null }) { Text("Konfirmasi") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Batal") } })
    }
}
