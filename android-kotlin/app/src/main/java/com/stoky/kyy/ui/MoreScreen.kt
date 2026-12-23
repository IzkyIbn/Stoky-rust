package com.stoky.kyy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stoky.kyy.StokViewModel

@Composable
fun MoreScreen(
    vm: StokViewModel,
    openPhoneScanner: () -> Unit,
    openScanner: () -> Unit,
    openReports: () -> Unit,
    openOperations: () -> Unit,
    openExpenses: () -> Unit,
    openDirectory: () -> Unit,
    openSuggestions: () -> Unit,
    openHistory: () -> Unit,
    openSettings: () -> Unit,
) {
    val logoPath by vm.logoPath.collectAsStateWithLifecycle()
    val c = StokyTheme.colors

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            EyebrowText("PUSAT ALAT & PREFERENSI")
            Text("Lainnya", style = MaterialTheme.typography.headlineSmall)
        }

        // Kartu profil lokal (tanpa login!)
        StokyCard(Modifier.fillMaxWidth(), onClick = openSettings, contentPadding = PaddingValues(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandBadge(52.dp, logoPath)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(vm.data.storeName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text("Mode lokal · Tanpa login akun", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatusPill("OFFLINE-FIRST", PillTone.SUCCESS)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Buka Pengaturan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        EyebrowText("ALAT PINTAR & OPERASIONAL")
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp)) {
            MenuRow(Icons.Default.Phone, Color(0xFF38BDF8), "Scan HP", "OCR model belakang HP & cek stok", openPhoneScanner)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.Search, Color(0xFF818CF8), "Pindai Nota OCR", "Baca nota pembelian otomatis", openScanner)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.DateRange, Color(0xFFA78BFA), "Laporan & Export", "Grafik penjualan, stok, servis & PDF", openReports)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.ShoppingCart, Color(0xFF22C55E), "Supplier, Kargo & Pembelian", "Terima barang, utang, retur & opname", openOperations)
        }

        EyebrowText("BISNIS & REFERENSI")
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp)) {
            MenuRow(Icons.Default.Star, Color(0xFFF59E0B), "Saran Sparepart", "Katalog persamaan model & baterai", openSuggestions)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.Person, Color(0xFF06B6D4), "Pelanggan & Teknisi", "Direktori kontak toko", openDirectory)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.Info, Color(0xFFFB7185), "Biaya Operasional", "Catat sewa, listrik, dan pengeluaran", openExpenses)
            HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
            MenuRow(Icons.Default.Refresh, Color(0xFF60A5FA), "Riwayat Aktivitas", "Jurnal audit seluruh mutasi stok", openHistory)
        }

        EyebrowText("APLIKASI")
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp)) {
            MenuRow(Icons.Default.Settings, Color(0xFF94A3B8), "Pengaturan", "Tema, Color Studio, logo, database & keamanan", openSettings)
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
