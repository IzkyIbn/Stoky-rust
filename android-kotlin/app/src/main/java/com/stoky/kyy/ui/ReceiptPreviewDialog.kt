package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
    var quantities by remember(analysis) { mutableStateOf(analysis.items.map { it.qty.toString() }) }
    var prices by remember(analysis) { mutableStateOf(analysis.items.map { it.buyPrice.toString() }) }
    var correctionError by remember(analysis) { mutableStateOf("") }
    val selectedLines = analysis.items.mapIndexedNotNull { index, line ->
        if (index !in selected) null else {
            val qty = quantities[index].trim().toLongOrNull()?.takeIf { it > 0 }
            val price = prices[index].trim().toLongOrNull()?.takeIf { it >= 0 }
            if (qty == null || price == null) null
            else runCatching { line.copy(qty = qty, buyPrice = price, lineTotal = Math.multiplyExact(qty, price)) }.getOrNull()
        }
    }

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
                                        "SKU ${line.sku.ifBlank { "—" }} · total OCR ${rp(line.lineTotal)}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = quantities[index],
                                            onValueChange = { value ->
                                                quantities = quantities.toMutableList().also { it[index] = value }
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("Qty") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        )
                                        OutlinedTextField(
                                            value = prices[index],
                                            onValueChange = { value ->
                                                prices = prices.toMutableList().also { it[index] = value }
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("Modal/unit") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        )
                                    }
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
                                    val editedQty = quantities[index].trim().toLongOrNull()
                                    val editedPrice = prices[index].trim().toLongOrNull()
                                    val editedTotal = if (editedQty != null && editedPrice != null && editedQty > 0 && editedPrice >= 0) {
                                        runCatching { Math.multiplyExact(editedQty, editedPrice) }.getOrNull()
                                    } else null
                                    if (editedTotal == null) {
                                        Text("Qty/harga harus bilangan bulat valid; periksa sebelum memilih.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    } else if (editedTotal != line.lineTotal) {
                                        Text("Total koreksi: ${rp(editedTotal)} (total OCR ${rp(line.lineTotal)}).", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                if (correctionError.isNotBlank()) {
                    Text(correctionError, color = MaterialTheme.colorScheme.error)
                }
                Text("${selectedLines.size} dari ${analysis.items.size} baris dipilih")
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (selectedLines.size != selected.size) {
                        correctionError = "Ada baris terpilih dengan qty atau harga tidak valid."
                    } else {
                        correctionError = ""
                        onConfirm(selectedLines, invoiceNumber.trim())
                    }
                },
                enabled = selectedLines.isNotEmpty(),
            ) { Text("Masukkan ke keranjang pembelian") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Batal") } },
    )
}
