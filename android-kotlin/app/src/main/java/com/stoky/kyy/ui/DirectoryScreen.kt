package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.Party
import java.time.LocalDate

@Composable
fun DirectoryScreen(vm: StokViewModel) {
    var editing by remember { mutableStateOf<Party?>(null) }
    var history by remember { mutableStateOf<Party?>(null) }
    var query by remember { mutableStateOf("") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Pelanggan dan teknisi", style = MaterialTheme.typography.headlineSmall)
            Entry("Cari kontak", query) { query = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ editing = Party("", "Pelanggan", "") }) { Text("Pelanggan baru") }
                OutlinedButton({ editing = Party("", "Teknisi", "") }) { Text("Teknisi baru") }
            }
        }
        items(vm.data.parties.filter { it.name.contains(query, true) }, key = { it.id }) { party ->
            StokyCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(party.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(party.status, if (party.status == "Aktif") PillTone.SUCCESS else PillTone.NEUTRAL)
                }
                Text("${party.kind}${if (party.phone.isNotBlank()) " · ${party.phone}" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton({ editing = party }) { Text("Edit") }
                    TextButton({ history = party }) { Text("Riwayat") }
                }
            }
        }
    }
    editing?.let { party -> key(party.id, party.kind) {
        var name by remember { mutableStateOf(party.name) }
        var phone by remember { mutableStateOf(party.phone) }
        var address by remember { mutableStateOf(party.address) }
        var notes by remember { mutableStateOf(party.notes) }
        var active by remember { mutableStateOf(party.status == "Aktif") }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(party.kind) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Entry("Nama", name) { name = it }; Entry("Telepon", phone) { phone = it }
                Entry("Alamat", address) { address = it }; Entry("Catatan", notes) { notes = it }
                Row { Checkbox(active, { active = it }); Text("Aktif", Modifier.padding(top = 12.dp)) }
            } }, confirmButton = { TextButton({
                vm.party(party.kind, name, phone, address, notes, if (active) "Aktif" else "Nonaktif", party.id)
                editing = null
            }, enabled = name.isNotBlank()) { Text("Simpan") } }, dismissButton = { TextButton({ editing = null }) { Text("Batal") } })
    } }
    history?.let { party ->
        val links = vm.data.partyLinks.filter { it.partyId == party.id }
        AlertDialog(onDismissRequest = { history = null }, title = { Text("Riwayat ${party.name}") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (links.isEmpty()) Text("Belum ada riwayat terhubung.")
                links.forEach { link ->
                    if (link.type == "SALE") {
                        val rows = vm.data.movements.filter { it.type == "SALE" && it.reference == link.reference }
                        Text("Penjualan ${rows.firstOrNull()?.timestamp?.take(10).orEmpty()} · ${rp(rows.sumOf { -it.delta * it.unitPrice })}")
                    } else {
                        val job = vm.data.jobs.find { it.id == link.reference }
                        if (job != null) Text("Servis ${job.model} · ${job.status} · ${job.createdAt.take(10)}")
                    }
                }
            } }, confirmButton = { TextButton({ history = null }) { Text("Tutup") } })
    }
}

@Composable
fun ExpensesScreen(vm: StokViewModel) {
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var category by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val valid = category.isNotBlank() && (amount.toLongOrNull() ?: 0) > 0 && runCatching { LocalDate.parse(date) }.isSuccess
    val totalExpenses = vm.data.expenses.sumOf { it.amount }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Biaya operasional", style = MaterialTheme.typography.headlineSmall)
        StokyCard(Modifier.fillMaxWidth()) {
            Text("Total tercatat (${vm.data.expenses.size} item)", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(rp(totalExpenses), style = MaterialTheme.typography.headlineSmall)
        }
        Entry("Tanggal YYYY-MM-DD", date) { date = it }; Entry("Kategori biaya", category) { category = it }
        Entry("Nominal rupiah", amount) { amount = it }; Entry("Catatan", notes) { notes = it }
        Button({ vm.expense(date, category, amount.toLong(), notes); amount = ""; notes = "" }, enabled = valid) { Text("Catat biaya") }
        Text("Riwayat biaya", style = MaterialTheme.typography.titleLarge)
        LazyColumn { items(vm.data.expenses, key = { it.id }) { e ->
            Text("${e.date} · ${e.category} · ${rp(e.amount)}", Modifier.padding(vertical = 6.dp))
            if (e.notes.isNotBlank()) Text(e.notes)
        } }
    }
}
