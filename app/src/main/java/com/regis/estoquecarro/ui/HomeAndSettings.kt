package com.regis.estoquecarro.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.StockLevel
import com.regis.estoquecarro.core.stockLevel
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.ProductEntity
import com.regis.estoquecarro.data.SortMode
import java.time.LocalDate
import java.time.ZoneId

private fun Modifier.panel() = this.clip(RoundedCornerShape(16.dp)).background(Panel)
    .border(1.dp, SoftLine, RoundedCornerShape(16.dp))

@Composable
fun HomeScreen(main: MainViewModel, onSettings: () -> Unit, onOpenStock: () -> Unit, onOpenHistory: () -> Unit) {
    val products by main.products.collectAsState()
    val orders by main.orders.collectAsState()
    val todayCount = remember(orders) {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        orders.count { it.order.status == OrderStatus.ACTIVE && it.order.createdAt >= start }
    }
    val low = products.count { stockLevel(it.stockMilli, it.minStockMilli) == StockLevel.LOW }
    val out = products.count { stockLevel(it.stockMilli, it.minStockMilli) == StockLevel.OUT }
    val operating = products.any { it.stockMilli > 0 }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().height(190.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFB00000), Color(0xFF4A0000), Black))),
        ) {
            IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Default.Settings, "Configurações", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Bem-vindo!", fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, color = Color.White)
                Text("Sistema de Vendas", fontSize = 18.sp, color = Color.White)
            }
            GoldSwoosh(Modifier.align(Alignment.BottomCenter))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().panel().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🚚", fontSize = 36.sp)
                Spacer(Modifier.weight(1f))
                Text(if (operating) "Carro em operação" else "Carro sem carga", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (operating) OkGreen else WarnYellow))
                Spacer(Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("📦", "Total de Produtos", products.size.toString(), Modifier.weight(1f), onOpenStock)
                Tile("🛒", "Pedidos Hoje", todayCount.toString(), Modifier.weight(1f), onOpenHistory)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("⚠️", "Estoque Baixo", low.toString(), Modifier.weight(1f), onOpenStock)
                Tile("❗", "Esgotados", out.toString(), Modifier.weight(1f), onOpenStock)
            }
            Text(
                "Qualidade em cada pedido!", color = Gold, fontSize = 18.sp, fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Tile(emoji: String, label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.panel().clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 32.sp)
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Gold)
    }
}

@Composable
fun SettingsScreen(onOrganize: () -> Unit, onBackup: () -> Unit, onAlerts: () -> Unit, onDonation: () -> Unit) {
    var showAbout by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Configurações", emoji = "⚙️")
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsRow("☰", "Organizar Produtos", "Arraste para reordenar", onOrganize)
            SettingsRow("💾", "Backup e Restauração", "Salvar ou restaurar dados", onBackup)
            SettingsRow("⚠️", "Alertas de Estoque", "Configurar limites", onAlerts)
            SettingsRow("❤️", "Apoiar o aplicativo", "Contribuição voluntária via Pix", onDonation)
            SettingsRow("ℹ️", "Sobre o Aplicativo", "Versão 1.0.0", { showAbout = true })
        }
    }
    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("Estoque do Carro") },
            text = { Text("Versão 1.0.0\n\nControle de estoque, pedidos, reposição e carga de um carro de vendas. Funciona 100% offline; os dados ficam só neste celular. Faça backups com frequência.") },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("OK", color = Gold) } },
        )
    }
}

@Composable
private fun SettingsRow(emoji: String, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().panel().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Gold), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 22.sp, color = Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 13.sp, color = TextDim)
        }
        Icon(Icons.Default.KeyboardArrowRight, null, tint = Color.White)
    }
}

@Composable
fun OrganizeScreen(main: MainViewModel, onBack: () -> Unit) {
    val products by main.products.collectAsState()
    val sortMode by main.sortMode.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Organizar Produtos", onBack = onBack)
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallChip("Ordem personalizada", sortMode == SortMode.CUSTOM) { main.setSortMode(SortMode.CUSTOM) }
            SmallChip("Ordem alfabética", sortMode == SortMode.ALPHA) { main.setSortMode(SortMode.ALPHA) }
        }
        when {
            products.isEmpty() -> EmptyState("Nenhum produto cadastrado.")
            sortMode == SortMode.CUSTOM -> {
                Text(
                    "Segure a alça ≡ e arraste, ou toque na seta ↑ para levar ao topo. A mesma ordem vale em Estoque, Pedido e Reposição.",
                    fontSize = 12.sp, color = Gold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
                ReorderList(products, onCommit = { main.reorder(it) })
            }
            else -> EmptyState("Na ordem alfabética a lista é automática.\nEscolha \"Ordem personalizada\" para arrastar os produtos.")
        }
    }
}

@Composable
fun AlertsScreen(main: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val products by main.products.collectAsState()
    var editing by remember { mutableStateOf<ProductEntity?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Alertas de Estoque", onBack = onBack)
        Text(
            "Toque num produto para definir a quantidade mínima. Abaixo dela o produto aparece em amarelo; em zero, em vermelho.",
            fontSize = 12.sp, color = TextDim, modifier = Modifier.padding(12.dp),
        )
        if (products.isEmpty()) EmptyState("Nenhum produto cadastrado.")
        else LazyColumn(Modifier.fillMaxSize()) {
            items(products, key = { it.id }) { p ->
                ProductLine(
                    p.photoFile, p.name,
                    if (p.minStockMilli > 0) "Mínimo: ${Quantity.withUnit(p.minStockMilli, p.unit)}" else "Sem alerta definido",
                    arrow = true, onClick = { editing = p },
                )
            }
        }
    }
    val p = editing
    if (p != null) {
        var text by remember(p.id) { mutableStateOf(if (p.minStockMilli > 0) Quantity.format(p.minStockMilli) else "") }
        val parsed = Quantity.parse(text, p.allowsDecimal)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(p.name) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    label = { Text("Estoque mínimo (${p.unit})") }, singleLine = true,
                    isError = parsed is ParseResult.Error,
                    supportingText = { if (parsed is ParseResult.Error) Text(parsed.message) },
                    keyboardOptions = KeyboardOptions(keyboardType = if (p.allowsDecimal) KeyboardType.Decimal else KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(enabled = parsed !is ParseResult.Error, onClick = {
                    val v = (parsed as? ParseResult.Ok)?.milli ?: 0L
                    editing = null
                    main.setMinStock(p.id, v) { r ->
                        r.onFailure { Toast.makeText(context, it.message ?: "Erro", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Salvar", color = Gold) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
        )
    }
}
