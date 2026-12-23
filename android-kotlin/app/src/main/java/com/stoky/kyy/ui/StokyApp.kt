package com.stoky.kyy.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.stoky.kyy.StokViewModel

private data class Destination(val route: String, val title: String, val icon: ImageVector)
private val destinations = listOf(
    Destination("dashboard", "Dasbor", Icons.Default.Home),
    Destination("stock", "Stok", Icons.AutoMirrored.Filled.List),
    Destination("cart", "Kasir", Icons.Default.ShoppingCart),
    Destination("operations", "Operasi", Icons.Default.DateRange),
    Destination("settings", "Atur", Icons.Default.Settings),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokyApp(vm: StokViewModel = viewModel()) {
    val data by vm.state.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val cart by vm.cartState.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val controller = rememberNavController()
    val route = controller.currentBackStackEntryAsState().value?.destination?.route ?: "dashboard"
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(messages) { messages?.let { snack.showSnackbar(it); vm.clearMessage() } }
    val useDark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val controllerCompat = WindowCompat.getInsetsController(window, view)
        controllerCompat.isAppearanceLightStatusBars = !useDark
        controllerCompat.isAppearanceLightNavigationBars = !useDark
    }
    val cartCount = cart.values.sum()
    val isMainTab = destinations.any { it.route == route }
    StokyTheme(darkTheme = useDark) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val wide = maxWidth >= 600.dp
            fun navigate(target: String) {
                if (destinations.none { it.route == target }) {
                    controller.navigate(target) { launchSingleTop = true }
                    return
                }
                controller.navigate(target) {
                    popUpTo(controller.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
            val pageSubtitle = destinations.find { it.route == route }?.title ?: when (route) {
                "scanner" -> "Pindai nota"; "reports" -> "Laporan"; "suggestions" -> "Saran sparepart"
                "directory" -> "Pelanggan dan teknisi"; "expenses" -> "Biaya operasional"; else -> "Riwayat"
            }
            Row(Modifier.fillMaxSize()) {
                if (wide) NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    destinations.forEach { d ->
                        NavigationRailItem(
                            selected = route == d.route,
                            onClick = { navigate(d.route) },
                            icon = {
                                if (d.route == "cart" && cartCount > 0) {
                                    BadgedBox(badge = { Badge { Text("$cartCount") } }) { Icon(d.icon, null) }
                                } else Icon(d.icon, null)
                            },
                            label = { Text(d.title) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
                Scaffold(
                    Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        Column {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                title = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (isMainTab) BrandBadge()
                                        Column {
                                            Text(data?.storeName ?: "Stoky", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(pageSubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                },
                                navigationIcon = {
                                    if (!isMainTab) IconButton({ controller.popBackStack() }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali")
                                    }
                                },
                            )
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else HorizontalDivider(color = StokyTheme.colors.cardBorder)
                        }
                    },
                    snackbarHost = { SnackbarHost(snack) },
                    bottomBar = {
                        if (!wide) Column {
                            HorizontalDivider(color = StokyTheme.colors.cardBorder)
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                                destinations.forEach { d ->
                                    NavigationBarItem(
                                        selected = route == d.route,
                                        onClick = { navigate(d.route) },
                                        icon = {
                                            if (d.route == "cart" && cartCount > 0) {
                                                BadgedBox(badge = { Badge { Text("$cartCount") } }) { Icon(d.icon, null) }
                                            } else Icon(d.icon, null)
                                        },
                                        label = { Text(d.title, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    Box(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (data == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (messages == null) CircularProgressIndicator() else Text("Data belum dapat dibuka. Periksa pesan pemulihan.")
                            }
                        } else NavHost(
                            controller, startDestination = "dashboard",
                            enterTransition = { fadeIn(tween(180)) }, exitTransition = { fadeOut(tween(120)) },
                            popEnterTransition = { fadeIn(tween(180)) }, popExitTransition = { fadeOut(tween(120)) },
                        ) {
                            composable("dashboard") { DashboardScreen(vm, { navigate("operations") }, { navigate("suggestions") }) }
                            composable("suggestions") { SuggestionsScreen(vm) }
                            composable("stock") { StockScreen(vm) }
                            composable("cart") { CartScreen(vm) }
                            composable("operations") {
                                OperationsScreen(vm, { navigate("history") }, { navigate("scanner") }, { navigate("reports") },
                                    { navigate("directory") }, { navigate("expenses") })
                            }
                            composable("directory") { DirectoryScreen(vm) }
                            composable("expenses") { ExpensesScreen(vm) }
                            composable("scanner") { ScannerScreen(vm) { controller.popBackStack() } }
                            composable("reports") { ReportsScreen(vm) }
                            composable("history") { HistoryScreen(vm) }
                            composable("settings") { SettingsScreen(vm) { navigate("history") } }
                        }
                    }
                }
            }
        }
    }
}
