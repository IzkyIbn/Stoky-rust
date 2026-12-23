package com.stoky.kyy.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
    val filtered = remember(catalog, onlySaved, saved, query) {
        catalog?.items?.filter {
            (!onlySaved || it.id in saved) &&
                listOf(it.deviceName, it.component, it.brand, it.partModel, it.batteryModel).any { s -> s.contains(query, true) }
        }.orEmpty()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            EyebrowText("KATALOG TEKNISI & STOK")
            Text("Saran Sparepart", style = MaterialTheme.typography.headlineSmall)
            Text("Identitas model, kode baterai, dan rujukan sumber dipisah agar mudah dicocokkan.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                label = { Text("Cari model, kode part, atau komponen") },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(onlySaved, { onlySaved = !onlySaved }, { Text("Tersimpan (${saved.size})") },
                    shape = RoundedCornerShape(999.dp))
                if (catalog != null) {
                    Text("${filtered.size} kandidat · Ref. ${catalog!!.date}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (error) StatusPill("Katalog tidak dapat dibaca.", PillTone.DANGER)
        val current = catalog
        if (current == null && !error) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        if (current != null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(filtered, key = { it.id }) { c ->
                    val matches = vm.data.items.filter { p -> p.active && c.inventoryCategories.any { p.category.contains(it, true) } &&
                        c.inventoryTerms.any { term -> p.matches(term) } }
                    val tone = when (c.confidence.lowercase()) {
                        "tinggi" -> PillTone.SUCCESS
                        "sedang" -> PillTone.WARNING
                        else -> PillTone.NEUTRAL
                    }
                    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                EyebrowText("${c.brand} · ${c.category}")
                                Text(c.deviceName, style = MaterialTheme.typography.titleMedium)
                            }
                            StatusPill(c.confidence, tone)
                        }
                        Text("${c.component}${if (c.partModel.isNotBlank()) " · ${c.partModel}" else ""}",
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        if (c.batteryModel.isNotBlank()) StatusPill("Kode baterai: ${c.batteryModel}", PillTone.INFO)
                        Text(c.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (matches.isNotEmpty()) {
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = StokyTheme.colors.successContainer,
                            ) {
                                Text("Stok terkait: " + matches.joinToString { "${it.name} (${it.qty})" },
                                    Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall,
                                    color = StokyTheme.colors.onSuccessContainer)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ expanded = if (expanded == c.id) null else c.id }) {
                                Text(if (expanded == c.id) "Tutup detail" else "Detail & sumber")
                            }
                            if (c.id in saved) {
                                SoftPillButton("Hapus simpan", { confirm = c.id })
                            } else {
                                GradientPillButton("Simpan saran", { confirm = c.id })
                            }
                        }
                        if (expanded == c.id) {
                            HorizontalDivider(color = StokyTheme.colors.cardBorder)
                            Text("Seri: ${c.seriesName}", style = MaterialTheme.typography.bodySmall)
                            c.models.forEach {
                                Text("• ${it.name} (${it.code})", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(c.confidenceNote, style = MaterialTheme.typography.bodySmall)
                            Text(c.caution, style = MaterialTheme.typography.bodySmall, color = StokyTheme.colors.warning)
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
