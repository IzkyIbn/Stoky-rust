package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel

@Composable
fun HistoryScreen(vm: StokViewModel) {
    var query by remember { mutableStateOf("") }
    val shown = vm.data.logs.filter { it.text.contains(query.trim(), ignoreCase = true) || it.kind.contains(query.trim(), ignoreCase = true) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari riwayat") }, singleLine = true)
        if (shown.isEmpty()) Text("Belum ada riwayat.")
        LazyColumn {
            items(shown) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(it.text)
                    Text("${it.ts} · ${it.kind}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}
