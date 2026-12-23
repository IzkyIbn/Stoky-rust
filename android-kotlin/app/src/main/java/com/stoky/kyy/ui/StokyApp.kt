package com.stoky.kyy.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus

private data class Destination(
    val route: String,
    val title: String,
    val icon: ImageVector,
)

// 5 tab utama selaras desain Cyber Obsidian: tanpa login, langsung ke Beranda.
private val destinations = listOf(
    Destination("dashboard", "Beranda", Icons.Default.Home),
    Destination("stock", "Inventaris", Icons.AutoMirrored.Filled.List),
    Destination("cart", "Kasir", Icons.Default.ShoppingCart),
    Destination("service", "Servis", Icons.Default.Build),
    Destination("more", "Lainnya", Icons.Default.Menu),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokyApp(vm: StokViewModel = viewModel()) {
    val data by vm.state.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val accentHex by vm.accentHex.collectAsStateWithLifecycle()
    val glassLevel by vm.glassLevel.collectAsStateWithLifecycle()
    val logoPath by vm.logoPath.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val cart by vm.cartState.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var stockPresetFilter by remember { mutableStateOf<String?>(null) }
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
    val criticalCount = remember(data) {
        data?.items?.count { it.active && vm.status(it) != StockStatus.OK } ?: 0
    }
    val isMainTab = destinations.any { it.route == route }

    StokyTheme(darkTheme = useDark, accentHex = accentHex, glassLevel = glassLevel) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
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
            val subLabel = when (route) {
                "scanner" -> "Pindai nota"; "phoneScanner" -> "Scan HP"; "reports" -> "Laporan"
                "suggestions" -> "Saran sparepart"; "directory" -> "Pelanggan & teknisi"
                "expenses" -> "Biaya operasional"; "history" -> "Riwayat aktivitas"
                "operations" -> "Supplier & pembelian"; "settings" -> "Pengaturan"
                else -> ""
            }
            Row(Modifier.fillMaxSize()) {
                if (wide) NavigationRail(containerColor = StokyTheme.colors.navBarBg) {
                    destinations.forEach { d ->
                        NavigationRailItem(
                            selected = route == d.route,
                            onClick = { navigate(d.route) },
                            icon = {
                                if (d.route == "cart" && cartCount > 0) {
                                    BadgedBox(badge = { Badge { Text("$cartCount") } }) { Icon(d.icon, d.title) }
                                } else Icon(d.icon, d.title)
                            },
                            label = { Text(d.title) },
                        )
                    }
                }
                Scaffold(
                    Modifier.weight(1f),
                    containerColor = Color.Transparent,
                    topBar = {
                        Column(Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))) {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Transparent,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                title = {
                                    if (isMainTab) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            BrandBadge(36.dp, logoPath)
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    "STOKY",
                                                    style = MaterialTheme.typography.titleLarge,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    letterSpacing = 1.4.sp,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    data?.storeName ?: "Toko Sparepart",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            subLabel,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                    }
                                },
                                navigationIcon = {
                                    if (!isMainTab) IconButton({ controller.popBackStack() }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali")
                                    }
                                },
                                actions = {
                                    if (isMainTab) {
                                        IconButton({ navigate("phoneScanner") }) {
                                            Icon(Icons.Default.Phone, "Scan HP", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton({
                                            stockPresetFilter = if (criticalCount > 0) "CRITICAL" else null
                                            navigate("stock")
                                        }) {
                                            if (criticalCount > 0) {
                                                BadgedBox(badge = { Badge { Text("$criticalCount") } }) {
                                                    Icon(Icons.Default.Notifications, "Stok kritis")
                                                }
                                            } else {
                                                Icon(Icons.Default.Notifications, "Stok aman")
                                            }
                                        }
                                    }
                                },
                            )
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else HorizontalDivider(color = StokyTheme.colors.cardBorder.copy(alpha = 0.7f))
                        }
                    },
                    snackbarHost = { SnackbarHost(snack) },
                ) { padding ->
                    BlueprintBackground(Modifier.fillMaxSize().padding(padding)) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp)
                                .padding(top = 10.dp, bottom = if (wide) 12.dp else 72.dp),
                        ) {
                            if (data == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (messages == null) CircularProgressIndicator()
                                    else Text("Data belum dapat dibuka. Periksa pesan pemulihan.")
                                }
                            } else NavHost(
                                controller, startDestination = "dashboard",
                                enterTransition = { fadeIn(tween(StokyMotion.FAST, easing = StokyMotion.SmoothOut)) },
                                exitTransition = { fadeOut(tween(StokyMotion.QUICK, easing = StokyMotion.SmoothOut)) },
                                popEnterTransition = { fadeIn(tween(StokyMotion.FAST, easing = StokyMotion.SmoothOut)) },
                                popExitTransition = { fadeOut(tween(StokyMotion.QUICK, easing = StokyMotion.SmoothOut)) },
                            ) {
                                composable("dashboard") {
                                    DashboardScreen(
                                        vm = vm,
                                        openOperations = { navigate("operations") },
                                        openSuggestions = { navigate("suggestions") },
                                        openStockFilter = { filter ->
                                            stockPresetFilter = filter
                                            navigate("stock")
                                        },
                                        openPhoneScanner = { navigate("phoneScanner") },
                                        openScanner = { navigate("scanner") },
                                        openHistory = { navigate("history") },
                                        openService = { navigate("service") },
                                        openReports = { navigate("reports") },
                                    )
                                }
                                composable("stock") {
                                    StockScreen(vm, initialStatusFilter = stockPresetFilter, onFilterConsumed = { stockPresetFilter = null })
                                }
                                composable("cart") { CartScreen(vm) }
                                composable("service") { ServiceScreen(vm) }
                                composable("more") {
                                    MoreScreen(
                                        vm = vm,
                                        openPhoneScanner = { navigate("phoneScanner") },
                                        openScanner = { navigate("scanner") },
                                        openReports = { navigate("reports") },
                                        openOperations = { navigate("operations") },
                                        openExpenses = { navigate("expenses") },
                                        openDirectory = { navigate("directory") },
                                        openSuggestions = { navigate("suggestions") },
                                        openHistory = { navigate("history") },
                                        openSettings = { navigate("settings") },
                                    )
                                }
                                composable("suggestions") { SuggestionsScreen(vm) }
                                composable("operations") {
                                    OperationsScreen(vm, { navigate("history") }, { navigate("scanner") }, { navigate("reports") },
                                        { navigate("directory") }, { navigate("expenses") }, { navigate("phoneScanner") })
                                }
                                composable("phoneScanner") { PhoneScannerScreen(vm) }
                                composable("directory") { DirectoryScreen(vm) }
                                composable("expenses") { ExpensesScreen(vm) }
                                composable("scanner") { ScannerScreen(vm) { controller.popBackStack() } }
                                composable("reports") { ReportsScreen(vm) }
                                composable("history") { HistoryScreen(vm) }
                                composable("settings") { SettingsScreen(vm) { navigate("history") } }
                            }
                        }

                        if (!wide) {
                            CyberBottomNavBar(
                                destinations = destinations,
                                currentRoute = route,
                                cartCount = cartCount,
                                onSelect = ::navigate,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Bilah navigasi bawah 5 tab minimalis Cyber Obsidian dengan indikator garis neon aktif. */
@Composable
private fun CyberBottomNavBar(
    destinations: List<Destination>,
    currentRoute: String,
    cartCount: Long,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = StokyTheme.colors
    Column(modifier.fillMaxWidth().background(c.navBarBg)) {
        HorizontalDivider(color = c.cardBorder)
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { d ->
                val active = currentRoute == d.route || (d.route == "more" && currentRoute in listOf(
                    "settings", "operations", "reports", "expenses", "directory", "suggestions", "history", "scanner", "phoneScanner",
                ))
                val tint by animateColorAsState(
                    if (active) Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(StokyMotion.QUICK),
                    label = "nav-tint",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { selected = active }
                        .clickable { onSelect(d.route) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (d.route == "cart" && cartCount > 0) {
                            BadgedBox(badge = { Badge { Text("$cartCount") } }) {
                                Icon(d.icon, d.title, tint = if (c.isDark) tint else if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                            }
                        } else {
                            Icon(d.icon, d.title, tint = if (c.isDark) tint else if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                        }
                        Text(
                            d.title,
                            color = if (c.isDark) tint else if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    if (active) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 3.dp)
                                .width(28.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (c.isDark) Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF7C3AED)))
                                    else Brush.horizontalGradient(listOf(c.btnGradStart, c.btnGradEnd)),
                                ),
                        )
                    }
                }
            }
        }
    }
}
