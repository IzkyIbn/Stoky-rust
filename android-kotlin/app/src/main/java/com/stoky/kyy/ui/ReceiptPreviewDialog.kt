package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.core.ReceiptAnalysis
import com.stoky.kyy.core.ReceiptLine
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun ReceiptPreviewDialog(
    analysis: ReceiptAnalysis,
    onDismiss: () -> Unit,
    onConfirm: (List<ReceiptLine>, String) -> Unit,
) {
    val initiallySelected = remember(analysis) {
        analysis.items.mapIndexedNotNull { index, line ->
            val hasMatch = runCatching { !line.stockMatchId?.jsonPrimitive?.content.isNullOrBlank() }.getOrDefault(false)
            if (line.verified && hasMatch && line.stockMatchAmbiguous != true) index else null
        }.toSet()
    }
    var selected by remember(analysis) { mutableStateOf(initiallySelected) }
    var invoiceNumber by remember(analysis) { mutableStateOf("") }
    val selectedLines = analysis.items.filterIndexed { index, _ -> index in selected }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Periksa hasil OCR faktur") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(analysis.summary, style = MaterialTheme.typography.bodyMedium)
                if (analysis.droppedRows > 0) {
                    Text(
                        "${analysis.droppedRows} baris tidak terbaca dan tidak akan diimpor.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    "Centang hanya baris yang sudah cocok dengan barang stok. OCR tidak mengubah stok sampai transaksi pembelian dikonfirmasi.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    invoiceNumber,
                    { invoiceNumber = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Nomor faktur (opsional, koreksi manual)") },
                    singleLine = true,
                )
                LazyColumn(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(analysis.items) { index, line ->
                        val matchId = runCatching { line.stockMatchId?.jsonPrimitive?.content }.getOrNull()
                        val matched = !matchId.isNullOrBlank() && line.stockMatchAmbiguous != true
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Checkbox(
                                    checked = index in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + index else selected - index
                                    },
                                    enabled = matched,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(line.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "SKU ${line.sku.ifBlank { "—" }} · ${line.qty} pcs · modal ${rp(line.buyPrice)}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        if (matched) "Cocok: ${line.stockMatchName ?: "barang stok"}"
                                        else if (line.stockMatchAmbiguous == true) "Cocok ganda — perlu pemetaan manual"
                                        else "Belum cocok dengan stok — perlu tambah/pemetaan manual",
                                        color = if (matched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (!line.verified) {
                                        Text("Perlu pemeriksaan manual", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                    val warnings = listOf(line.flag, line.stockMatchFlag.orEmpty()).filter { it.isNotBlank() }
                                    if (warnings.isNotEmpty()) {
                                        Text(warnings.joinToString(" · "), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (line.lineTotal != runCatching { Math.multiplyExact(line.qty, line.buyPrice) }.getOrDefault(-1L)) {
                                        Text("Peringatan: total baris berbeda dari jumlah × harga.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                Text("${selectedLines.size} dari ${analysis.items.size} baris dipilih")
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedLines, invoiceNumber.trim()) },
                enabled = selectedLines.isNotEmpty(),
            ) { Text("Masukkan ke keranjang pembelian") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Batal") } },
    )
}
