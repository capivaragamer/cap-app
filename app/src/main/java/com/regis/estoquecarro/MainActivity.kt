package com.regis.estoquecarro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.regis.estoquecarro.ui.AlertsScreen
import com.regis.estoquecarro.ui.BackupScreen
import com.regis.estoquecarro.ui.Black
import com.regis.estoquecarro.ui.Gold
import com.regis.estoquecarro.ui.HomeScreen
import com.regis.estoquecarro.ui.OrganizeScreen
import com.regis.estoquecarro.ui.SettingsScreen
import com.regis.estoquecarro.ui.EntryKind
import com.regis.estoquecarro.ui.EntryScreen
import com.regis.estoquecarro.ui.EntryViewModel
import com.regis.estoquecarro.ui.EstoqueTheme
import com.regis.estoquecarro.ui.HistoryScreen
import com.regis.estoquecarro.ui.LocalPhotoStore
import com.regis.estoquecarro.ui.MainViewModel
import com.regis.estoquecarro.ui.OrderDetailScreen
import com.regis.estoquecarro.ui.ProductDetailScreen
import com.regis.estoquecarro.ui.DonationScreen
import com.regis.estoquecarro.ui.EditOrderScreen
import com.regis.estoquecarro.ui.ProductEditScreen
import com.regis.estoquecarro.ui.Red
import com.regis.estoquecarro.ui.PendingOrdersScreen
import com.regis.estoquecarro.ui.StockScreen
import com.regis.estoquecarro.ui.WeighScreen
import com.regis.estoquecarro.ui.isPendingWeigh

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            EstoqueTheme {
                CompositionLocalProvider(LocalPhotoStore provides EstoqueApp.container.photos) { AppRoot() }
            }
        }
    }
}

private class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("stock", "Estoque", Icons.Default.List),
    Tab("history", "Histórico", Icons.Default.DateRange),
    Tab("order", "Novo", Icons.Default.ShoppingCart),
    Tab("pending", "Pedidos", Icons.Default.CheckCircle), // pedidos aguardando pesagem
    Tab("restock", "Reposição", Icons.Default.Refresh),
    Tab("load", "Carga", Icons.Default.Send),
)

@Composable
private fun AppRoot() {
    val main: MainViewModel = viewModel()
    val orderVm: EntryViewModel = viewModel(key = "order", factory = EntryViewModel.factory(EntryKind.ORDER))
    val restockVm: EntryViewModel = viewModel(key = "restock", factory = EntryViewModel.factory(EntryKind.RESTOCK))
    val loadVm: EntryViewModel = viewModel(key = "load", factory = EntryViewModel.factory(EntryKind.LOAD))

    val orders by main.orders.collectAsState()
    val pendingCount = remember(orders) { orders.count { isPendingWeigh(it) } }

    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val longArg = listOf(navArgument("id") { type = NavType.LongType })
    val context = LocalContext.current
    var showDonationReminder by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(route) {
        if (route == "home") {
            kotlinx.coroutines.delay(1500)
            val month = java.time.YearMonth.now().toString()
            val prefs = context.getSharedPreferences("estoquecarro_reminders", android.content.Context.MODE_PRIVATE)
            if (prefs.getString("donation_month", null) != month) {
                prefs.edit().putString("donation_month", month).apply()
                showDonationReminder = true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (route == "home" || route == "settings" || tabs.any { it.route == route }) {
                BottomBar(if (route == "home") "order" else route, pendingCount) { target ->
                    nav.navigate(target) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") {
                HomeScreen(
                    main,
                    onSettings = { nav.navigate("settings") },
                    onOpenStock = { nav.navigate("stock") },
                    onOpenHistory = { nav.navigate("history") },
                )
            }
            composable("settings") {
                SettingsScreen(
                    onOrganize = { nav.navigate("organize") },
                    onBackup = { nav.navigate("backup") },
                    onAlerts = { nav.navigate("alerts") },
                    onDonation = { nav.navigate("donation") },
                )
            }
            composable("organize") { OrganizeScreen(main) { nav.popBackStack() } }
            composable("alerts") { AlertsScreen(main) { nav.popBackStack() } }
            composable("stock") {
                StockScreen(
                    main,
                    onOpenProduct = { nav.navigate("product/$it") },
                    onAddProduct = { nav.navigate("productEdit/0") },
                    onOrganize = { nav.navigate("organize") },
                )
            }
            composable("history") { HistoryScreen(main) { nav.navigate("orderDetail/$it") } }
            composable("order") { EntryScreen(EntryKind.ORDER, main, orderVm) }
            composable("pending") { PendingOrdersScreen(main) { nav.navigate("weigh/$it") } }
            composable("restock") { EntryScreen(EntryKind.RESTOCK, main, restockVm) }
            composable("load") { EntryScreen(EntryKind.LOAD, main, loadVm) }
            composable("product/{id}", arguments = longArg) { e ->
                ProductDetailScreen(
                    e.arguments!!.getLong("id"), main,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("productEdit/$it") },
                    onOpenOrder = { nav.navigate("orderDetail/$it") },
                )
            }
            composable("productEdit/{id}", arguments = longArg) { e ->
                ProductEditScreen(e.arguments!!.getLong("id"), main) { nav.popBackStack() }
            }
            composable("orderDetail/{id}", arguments = longArg) { e ->
                OrderDetailScreen(
                    e.arguments!!.getLong("id"), main,
                    onBack = { nav.popBackStack() },
                    onWeigh = { nav.navigate("weigh/$it") },
                    onEdit = { nav.navigate("editOrder/$it") },
                )
            }
            composable("weigh/{id}", arguments = longArg) { e ->
                WeighScreen(e.arguments!!.getLong("id"), main) { nav.popBackStack() }
            }
            composable("editOrder/{id}", arguments = longArg) { e ->
                EditOrderScreen(e.arguments!!.getLong("id"), main) { nav.popBackStack() }
            }
            composable("backup") { BackupScreen(main) { nav.popBackStack() } }
            composable("donation") { DonationScreen { nav.popBackStack() } }
        }
    }

    if (showDonationReminder) {
        AlertDialog(
            onDismissRequest = { showDonationReminder = false },
            title = { Text("Ajude a manter o aplicativo ❤️", fontWeight = FontWeight.Bold) },
            text = { Text("O EstoqueCarro é gratuito. Se ele ajuda no seu trabalho, você pode contribuir voluntariamente para manter e melhorar o projeto. A contribuição nunca é obrigatória.") },
            confirmButton = {
                TextButton(onClick = {
                    showDonationReminder = false
                    nav.navigate("donation")
                }) { Text("Contribuir", color = Gold) }
            },
            dismissButton = {
                TextButton(onClick = { showDonationReminder = false }) { Text("Agora não", color = Color.White) }
            },
        )
    }
}

/** Cinco abas fixas. A aba selecionada ganha o disco amarelo; na tela inicial o destaque fica em "Pedido". */
@Composable
private fun BottomBar(current: String?, pendingCount: Int, onSelect: (String) -> Unit) {
    Surface(color = Color(0xFF0B0B0E), shadowElevation = 8.dp) {
        Row(Modifier.fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { t ->
                val selected = current == t.route
                Column(
                    Modifier.weight(1f).height(66.dp).clickable { onSelect(t.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box {
                        Box(
                            Modifier.size(if (selected) 38.dp else 28.dp).clip(CircleShape).background(if (selected) Gold else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) { Icon(t.icon, t.label, tint = if (selected) Black else Color.White, modifier = Modifier.size(22.dp)) }
                        if (t.route == "pending" && pendingCount > 0) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(6.dp, (-2).dp).size(18.dp).clip(CircleShape).background(Red),
                                contentAlignment = Alignment.Center,
                            ) { Text(if (pendingCount > 9) "9+" else pendingCount.toString(), fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Text(
                        t.label, fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) Gold else Color.White,
                    )
                }
            }
        }
    }
}
