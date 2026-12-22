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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.WeighStatus
import com.regis.estoquecarro.data.MovementEntity
import com.regis.estoquecarro.data.MovementType
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.OrderWithItems
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private fun dayRange(utcMidnight: Long): LongRange {
    val d: LocalDate = Instant.ofEpochMilli(utcMidnight).atZone(ZoneOffset.UTC).toLocalDate()
    val zone = ZoneId.systemDefault()
    val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    return start..end
}

fun customerOf(o: OrderWithItems) = o.order.customerName ?: OrderStatus.NO_CUSTOMER
fun itemsText(n: Int) = if (n == 1) "1 item" else "$n itens"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(main: MainViewModel, onOpenOrder: (Long) -> Unit) {
    val orders by main.orders.collectAsState()
    val movements by main.movements.collectAsState()
    val catalog by main.catalog.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableIntStateOf(0) } // 0 todos, 1 realizados, 2 cancelados
    var dateMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }

    val range = dateMillis?.let { dayRange(it) }

    val filteredOrders = remember(orders, query, statusFilter, range) {
        val q = query.trim().removePrefix("#")
        orders.filter { o ->
            !isPendingWeigh(o) &&
            (q.isEmpty() || o.order.id.toString().contains(q) || customerOf(o).contains(q, ignoreCase = true)) &&
                (statusFilter == 0 || (statusFilter == 1 && o.order.status == OrderStatus.ACTIVE) ||
                    (statusFilter == 2 && o.order.status == OrderStatus.CANCELLED)) &&
                (range == null || o.order.createdAt in range)
        }
    }
    val sold = remember(orders, range) {
        val agg = LinkedHashMap<Long, Triple<String, String, Long>>() // id -> nome, unidade, total
        val counts = HashMap<Long, Int>()
        orders.filter { it.order.status == OrderStatus.ACTIVE && (range == null || it.order.createdAt in range) }
            .forEach { o ->
                o.items.forEach { i ->
                    val cur = agg[i.productId]
                    agg[i.productId] = Triple(i.productName, i.unit, (cur?.third ?: 0L) + (i.weighedMilli ?: i.qtyMilli))
                    counts[i.productId] = (counts[i.productId] ?: 0) + 1
                }
            }
        agg.entries.sortedByDescending { it.value.third }.map { Triple(it.key, it.value, counts[it.key] ?: 0) }
    }
    val filteredMoves = remember(movements, query, range) {
        val q = query.trim()
        movements.filter { m ->
            (q.isEmpty() || m.productName.contains(q, ignoreCase = true)) && (range == null || m.createdAt in range)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Histórico", emoji = "🕘")
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tab != 1) {
                    SearchField(
                        query, { query = it }, modifier = Modifier.weight(1f),
                        hint = if (tab == 0) "Buscar pedido ou cliente..." else "Buscar produto...",
                    )
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(if (showFilters) Gold else Red).clickable { showFilters = !showFilters },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.KeyboardArrowDown, "Filtros", tint = if (showFilters) Black else Gold) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallChip("Pedidos", tab == 0) { tab = 0 }
                SmallChip("Produtos vendidos", tab == 1) { tab = 1 }
                SmallChip("Movimentações", tab == 2) { tab = 2 }
            }
            if (showFilters) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallChip(if (dateMillis == null) "Filtrar por data" else "Dia ${Fmt.date(range!!.first)}", dateMillis != null) { showPicker = true }
                    if (dateMillis != null) SmallChip("Limpar data", false) { dateMillis = null }
                }
                if (tab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChip("Todos", statusFilter == 0) { statusFilter = 0 }
                        SmallChip("Realizados", statusFilter == 1) { statusFilter = 1 }
                        SmallChip("Cancelados", statusFilter == 2) { statusFilter = 2 }
                    }
                }
            }
        }
        when (tab) {
            0 -> if (filteredOrders.isEmpty()) EmptyState("Nenhum pedido encontrado.")
            else LazyColumn(Modifier.fillMaxSize()) {
                items(filteredOrders, key = { it.order.id }) { o -> OrderRow(o) { onOpenOrder(o.order.id) } }
            }
            1 -> if (sold.isEmpty()) EmptyState("Nenhuma venda no período.")
            else LazyColumn(Modifier.fillMaxSize()) {
                items(sold, key = { it.first }) { (id, v, n) ->
                    ProductLine(catalog[id]?.photoFile, v.first, "$n pedido(s)") {
                        Text(Quantity.withUnit(v.third, v.second), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
            }
            else -> if (filteredMoves.isEmpty()) EmptyState("Nenhuma movimentação encontrada.")
            else LazyColumn(Modifier.fillMaxSize()) {
                items(filteredMoves, key = { it.id }) { m ->
                    MovementRow(m, catalog[m.productId]?.photoFile) { m.orderId?.let(onOpenOrder) }
                }
            }
        }
    }

    if (showPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = dateMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = { TextButton(onClick = { dateMillis = state.selectedDateMillis; showPicker = false }) { Text("OK", color = Gold) } },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancelar") } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun StatusBadge(o: OrderWithItems) {
    val (label, bg, fg) = when {
        o.order.status == OrderStatus.CANCELLED -> Triple("Cancelado", Red, Color.White)
        !o.order.requiresWeighing -> Triple("Realizado", Color(0xFF1B7A25), Color.White)
        else -> when (weighStatusOf(o)) {
            WeighStatus.PENDING -> Triple("Aguardando", Gold, Black)
            WeighStatus.PARTIAL -> Triple("Parcial", Orange, Black)
            WeighStatus.DONE -> Triple("Concluído", Color(0xFF1B7A25), Color.White)
        }
    }
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(label, fontSize = 12.sp, color = fg, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CustomerAvatar() {
    Box(Modifier.size(40.dp).clip(CircleShape).background(PanelHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Person, null, tint = Gold, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun OrderRow(o: OrderWithItems, onClick: () -> Unit) {
    val cancelled = o.order.status == OrderStatus.CANCELLED
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(shape).background(Panel)
            .border(1.dp, SoftLine, shape).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CustomerAvatar()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                customerOf(o), fontWeight = FontWeight.Bold, fontSize = 17.sp,
                color = if (o.order.customerName == null) TextDim else Color.White, maxLines = 1,
            )
            Text("Pedido #${o.order.id}", fontSize = 12.sp, color = Gold, fontWeight = FontWeight.SemiBold)
            Text("${Fmt.dateTimeDash(o.order.createdAt)}  ·  ${itemsText(o.items.size)}", fontSize = 12.sp, color = TextDim)
        }
        StatusBadge(o)
        Icon(Icons.Default.KeyboardArrowRight, null, tint = TextDim)
    }
}

@Composable
private fun MovementRow(m: MovementEntity, photo: String?, onClick: () -> Unit) {
    val label = MovementType.label(m.type) + (m.orderId?.let { " · Pedido #$it" } ?: "")
    ProductLine(
        photo, m.productName,
        "$label · ${Fmt.dateTime(m.createdAt)}",
        onClick = if (m.orderId != null) onClick else null,
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Quantity.signed(m.deltaMilli) + " " + m.unit, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                color = if (m.deltaMilli < 0) Red else if (m.deltaMilli > 0) OkGreen else TextDim,
            )
            Text("${Quantity.format(m.beforeMilli)} → ${Quantity.format(m.afterMilli)}", fontSize = 11.sp, color = TextDim)
        }
    }
}

@Composable
fun OrderDetailScreen(orderId: Long, main: MainViewModel, onBack: () -> Unit, onWeigh: (Long) -> Unit, onEdit: (Long) -> Unit) {
    val context = LocalContext.current
    val data by remember(orderId) { main.orderFlow(orderId) }.collectAsState(initial = null)
    val logs by remember(orderId) { main.weighingLogsFlow(orderId) }.collectAsState(initial = emptyList())
    val catalog by main.catalog.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val o = data

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Pedido #$orderId", onBack = onBack)
        if (o == null) { EmptyState("Pedido não encontrado."); return@Column }
        val cancelled = o.order.status == OrderStatus.CANCELLED
        val weighing = o.order.requiresWeighing
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CustomerAvatar()
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(customerOf(o), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("${Fmt.dateTimeDash(o.order.createdAt)}  ·  ${itemsText(o.items.size)}", fontSize = 12.sp, color = TextDim)
            }
            StatusBadge(o)
        }
        if (cancelled && o.order.cancelledAt != null) {
            Text(
                "Cancelado (estornado) em ${Fmt.dateTime(o.order.cancelledAt)}. Voltou ao estoque a quantidade realmente retirada (peso real, ou a solicitada onde não houve pesagem).",
                color = Red, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        if (weighing && !cancelled) {
            val st = weighStatusOf(o)
            Text(
                if (st == WeighStatus.DONE) "PESAGEM CONCLUÍDA" else "${weighedCount(o)} de ${o.items.size} produtos pesados",
                color = statusColor(st), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(o.items, key = { it.id }) { i ->
                val w = i.weighedMilli
                ProductLine(
                    catalog[i.productId]?.photoFile, i.productName,
                    if (!weighing) i.unit
                    else "Solicitado: ${Quantity.withUnit(i.qtyMilli, i.unit)}" + (if (w == null) " · não pesado" else ""),
                ) {
                    if (!weighing) {
                        Text(Quantity.withUnit(i.qtyMilli, i.unit), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    } else if (w != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Quantity.withUnit(w, i.unit), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            val d = w - i.qtyMilli
                            Text(if (d == 0L) "igual ao pedido" else Quantity.signed(d) + " " + i.unit, fontSize = 11.sp, color = TextDim)
                        }
                    } else Text("—", color = TextDim)
                }
            }
            if (logs.isNotEmpty()) {
                item { Text("Histórico de pesagem", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(12.dp)) }
                items(logs, key = { "log${it.id}" }) { l ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(shape).background(Panel)
                            .border(1.dp, SoftLine, shape).padding(10.dp),
                    ) {
                        Text(l.productName, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "Saída ${Quantity.format(l.previousMilli)} → ${Quantity.withUnit(l.newMilli, l.unit)}  ·  ajuste de estoque ${Quantity.signed(l.stockDeltaMilli)} ${l.unit}",
                            fontSize = 13.sp, color = TextDim,
                        )
                        Text(Fmt.dateTime(l.createdAt), fontSize = 11.sp, color = TextDim)
                    }
                }
            }
        }
        if (!cancelled) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (weighing) GoldButton("Conferir / corrigir pesagem", { onWeigh(orderId) }, Modifier.fillMaxWidth())
                if (!isPendingWeigh(o)) GoldOutlineButton("Editar pedido e quantidades", { onEdit(orderId) }, Modifier.fillMaxWidth())
                RedButton("Cancelar / estornar pedido", { confirm = true }, Modifier.fillMaxWidth())
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Cancelar pedido #$orderId?") },
            text = { Text("Voltará ao estoque a quantidade realmente retirada: o peso real nos produtos já pesados e a quantidade solicitada nos ainda não pesados. O pedido continua no histórico, marcado como cancelado. Isto não pode ser repetido.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    main.cancelOrder(orderId) { r ->
                        r.onSuccess { Toast.makeText(context, "Pedido cancelado e estornado", Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(context, it.message ?: "Erro ao estornar", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Cancelar pedido", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Voltar") } },
        )
    }
}
