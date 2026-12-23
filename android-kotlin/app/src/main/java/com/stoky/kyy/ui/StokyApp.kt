package com.stoky.kyy.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stoky.kyy.StokViewModel

private val ICONS = listOf(Icons.Default.Home, Icons.Default.List, Icons.Default.ShoppingCart, Icons.Default.Build, Icons.Default.DateRange, Icons.Default.Settings)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokyApp(vm: StokViewModel = viewModel()) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        var tab by rememberSaveable { mutableIntStateOf(1) }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }
        Scaffold(
            topBar = { TopAppBar(title = { Text(vm.data.storeName) }) },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    val pcs = vm.cart.values.sum()
                    listOf("Dasbor", "Stok", if (pcs > 0) "Kasir ($pcs)" else "Kasir", "Servis", "Riwayat", "Atur").forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(ICONS[i], contentDescription = null) }, label = { Text(label, maxLines = 1) }, modifier = Modifier.testTag("tab$i"))
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                if (!vm.ready) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Memuat dan memeriksa data STOKY…")
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        when (tab) {
                            0 -> DashboardScreen(vm)
                            1 -> StockScreen(vm)
                            2 -> CartScreen(vm)
                            3 -> ServiceScreen(vm)
                            4 -> HistoryScreen(vm)
                            else -> SettingsScreen(vm)
                        }
                    }
                }
            }
        }
    }
}
