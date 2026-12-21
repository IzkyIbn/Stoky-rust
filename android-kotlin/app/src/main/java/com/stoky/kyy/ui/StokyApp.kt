package com.stoky.kyy.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stoky.kyy.StokViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokyApp(vm: StokViewModel = viewModel()) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }
        Scaffold(
            topBar = { TopAppBar(title = { Text(vm.data.storeName) }) },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    val pcs = vm.cart.values.sum()
                    listOf("Stok", if (pcs > 0) "Kasir ($pcs)" else "Kasir", "Pengaturan").forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = {}, label = { Text(label) })
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize().padding(horizontal = 12.dp)) {
                when (tab) {
                    0 -> StockScreen(vm)
                    1 -> CartScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
        }
    }
}
