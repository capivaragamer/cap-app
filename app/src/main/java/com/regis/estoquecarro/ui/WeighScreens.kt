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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.ProductSnapshot
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.StockPlanner
import com.regis.estoquecarro.core.WeighEntry
import com.regis.estoquecarro.core.WeighStatus
import com.regis.estoquecarro.core.weighStatus
import com.regis.estoquecarro.data.OrderItemEntity
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.OrderWithItems
import com.regis.estoquecarro.data.ProductEntity

// ------------------------------------------------------------------ ajudantes
fun weighedCount(o: OrderWithItems): Int = o.items.count { it.weighedMilli != null }
fun weighStatusOf(o: OrderWithItems): WeighStatus = weighStatus(o.items.size, weighedCount(o))

/** Pedido novo (com pesagem), não cancelado e ainda sem todos os produtos pesados. */
fun isPendingWeigh(o: OrderWithItems): Boolean =
    o.order.requiresWeighing && o.order.status == OrderStatus.ACTIVE && weighStatusOf(o) != WeighStatus.DONE

fun statusColor(s: WeighStatus): Color = when (s) {
    WeighStatus.PENDING -> Gold
    WeighStatus.PARTIAL -> Orange
    WeighStatus.DONE -> OkGreen
}

fun statusLabel(s: WeighStatus): String = when (s) {
    WeighStatus.PENDING -> "Aguardando pesagem"
    WeighStatus.PARTIAL -> "Pesagem parcial"
    WeighStatus.DONE -> "Pesagem concluída"
}

// ------------------------------------------------------------------ lista de pedidos a pesar
@Composable
fun PendingOrdersScreen(main: MainViewModel, onOpen: (Long) -> Unit) {
    val orders by main.orders.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var newestFirst by rememberSaveable { mutableStateOf(true) }

    val pending = remember(orders, query, newestFirst) {
        val q = query.trim().removePrefix("#")
        orders.filter { o ->
            isPendingWeigh(o) && (
                q.isEmpty() || o.order.id.toString().contains(q) ||
                    customerOf(o).contains(q, ignoreCase = true) || Fmt.date(o.order.createdAt).contains(q)
                )
        }.let { l -> if (newestFirst) l.sortedByDescending { it.order.id } else l.sortedBy { it.order.id } }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Pedidos", emoji = "⚖️")
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(query, { query = it }, hint = "Cliente, nº do pedido ou data...")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallChip("Mais recentes", newestFirst) { newestFirst = true }
                SmallChip("Mais antigos", !newestFirst) { newestFirst = false }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Legend(Gold, "Aguardando")
                Legend(Orange, "Parcial")
                Legend(OkGreen, "Concluída → Histórico")
            }
        }
        if (pending.isEmpty()) {
            EmptyState(
                if (query.isBlank()) "Nenhum pedido aguardando pesagem.\nOs pedidos novos aparecem aqui até todos os produtos serem pesados."
                else "Nenhum pedido encontrado."
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(pending, key = { it.order.id }) { o -> PendingRow(o) { onOpen(o.order.id) } }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 11.sp, color = TextDim)
    }
}

@Composable
private fun PendingRow(o: OrderWithItems, onClick: () -> Unit) {
    val st = weighStatusOf(o)
    val color = statusColor(st)
    val done = weighedCount(o)
    val total = o.items.size
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(shape).background(Panel)
            .border(1.dp, SoftLine, shape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(customerOf(o), fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
            Text("Pedido #${o.order.id}  ·  ${Fmt.dateTimeDash(o.order.createdAt)}", fontSize = 12.sp, color = TextDim)
            Text("$total ${if (total == 1) "produto" else "produtos"}  ·  ${statusLabel(st)}", fontSize = 12.sp, color = color, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(PanelHigh)) {
                    Box(Modifier.fillMaxWidth(if (total == 0) 0f else done.toFloat() / total).fillMaxHeight().background(color))
                }
                Spacer(Modifier.width(8.dp))
                Text("$done de $total", fontSize = 12.sp, color = TextDim)
            }
        }
        Icon(Icons.Default.KeyboardArrowRight, null, tint = TextDim)
    }
}

// ------------------------------------------------------------------ conferência de pesagem
private class WeighLine(
    val item: OrderItemEntity, val product: ProductEntity?, val newMilli: Long,
    val previousMilli: Long, val stockBefore: Long, val stockAfter: Long,
)

@Composable
fun WeighScreen(orderId: Long, main: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val data by remember(orderId) { main.orderFlow(orderId) }.collectAsState(initial = null)
    val catalog by main.catalog.collectAsState()
    var showReview by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val o = data
    val items: List<OrderItemEntity> =
        if (o != null && o.order.status == OrderStatus.ACTIVE && o.order.requiresWeighing) o.items else emptyList()

    fun draftKey(i: OrderItemEntity) = "$orderId:${i.productId}"
    // Rascunho digitado, ou o valor já salvo, ou vazio.
    fun textOf(i: OrderItemEntity): String =
        main.weighDrafts[draftKey(i)] ?: i.weighedMilli?.let { Quantity.format(it) } ?: ""

    val parsed: Map<Long, ParseResult> = items.associate { i ->
        i.productId to Quantity.parse(textOf(i), catalog[i.productId]?.allowsDecimal ?: true)
    }
    val hasError = parsed.values.any { it is ParseResult.Error }
    // Só entram no "salvar" os produtos cujo valor difere do já salvo (evita correção duplicada).
    val toSave = LinkedHashMap<Long, Long>()
    items.forEach { i ->
        val r = parsed[i.productId]
        if (r is ParseResult.Ok && i.weighedMilli != r.milli) toSave[i.productId] = r.milli
    }
    val total = items.size
    val savedCount = items.count { it.weighedMilli != null }
    val newlyWeighed = items.count { it.weighedMilli == null && toSave.containsKey(it.productId) }
    val st = if (o != null) weighStatusOf(o) else WeighStatus.PENDING

    // Plano pelas MESMAS regras que a gravação usa (aqui só para mostrar a revisão).
    var planError: String? = null
    val lines = ArrayList<WeighLine>()
    if (showReview) {
        try {
            val snaps = items.associate { i ->
                val p = catalog[i.productId]
                i.productId to ProductSnapshot(i.productId, i.productName, i.unit, p?.allowsDecimal ?: true, p?.stockMilli ?: 0L)
            }
            val entries = items.filter { toSave.containsKey(it.productId) }
                .map { WeighEntry(it.productId, it.weighedMilli ?: it.qtyMilli, toSave.getValue(it.productId)) }
            val changes = StockPlanner.planWeigh(snaps, entries).associateBy { it.productId }
            val byId = items.associateBy { it.productId }
            entries.forEach { e ->
                val before = snaps.getValue(e.productId).stockMilli
                lines += WeighLine(byId.getValue(e.productId), catalog[e.productId], e.newMilli, e.previousMilli, before, changes[e.productId]?.after ?: before)
            }
        } catch (e: Exception) {
            planError = e.message
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Pedido #$orderId", onBack = onBack)
        when {
            o == null -> EmptyState("Pedido não encontrado.")
            o.order.status != OrderStatus.ACTIVE -> EmptyState("Pedido cancelado: não é possível pesar.")
            !o.order.requiresWeighing -> EmptyState("Este pedido é anterior à pesagem real e não pode ser alterado.")
            else -> {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Cliente: ${customerOf(o)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Pedido #$orderId  ·  ${Fmt.dateTimeDash(o.order.createdAt)}", fontSize = 12.sp, color = TextDim)
                    if (st == WeighStatus.DONE) {
                        Box(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1B7A25)).padding(horizontal = 12.dp, vertical = 5.dp)) {
                            Text("PESAGEM CONCLUÍDA", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                    } else {
                        Text("$savedCount de $total produtos pesados", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = statusColor(st))
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(items, key = { it.id }) { i ->
                        WeighRow(i, catalog[i.productId], textOf(i)) { t -> main.weighDrafts[draftKey(i)] = t }
                    }
                }
                Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (toSave.isEmpty()) "Nenhuma alteração para salvar" else "${toSave.size} pesagem(ns) a salvar",
                        fontSize = 13.sp, color = TextDim,
                    )
                    RedButton(
                        "SALVAR PESAGENS E ATUALIZAR ESTOQUE", { errorMsg = null; showReview = true },
                        Modifier.fillMaxWidth(), enabled = toSave.isNotEmpty() && !hasError && !saving, textSize = 13.sp,
                    )
                }
            }
        }
    }

    if (showReview && o != null) {
        Dialog(onDismissRequest = { showReview = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = Black) {
                Column(Modifier.fillMaxSize()) {
                    ScreenHeader("Revisar Pesagem", onBack = { showReview = false })
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("Cliente: ${customerOf(o)}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("Pedido #$orderId", fontSize = 13.sp, color = Gold, fontWeight = FontWeight.SemiBold)
                    }
                    LazyColumn(Modifier.weight(1f)) {
                        items(lines, key = { it.item.id }) { l ->
                            val u = l.item.unit
                            val diff = l.newMilli - l.item.qtyMilli
                            ProductLine(
                                l.product?.photoFile, l.item.productName,
                                "Solicitado ${Quantity.format(l.item.qtyMilli)} → real ${Quantity.withUnit(l.newMilli, u)}",
                            ) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        if (diff == 0L) "igual" else Quantity.signed(diff) + " " + u,
                                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                        color = if (diff > 0) Orange else if (diff < 0) OkGreen else TextDim,
                                    )
                                    Text("Estoque ${Quantity.format(l.stockBefore)} → ${Quantity.format(l.stockAfter)}", fontSize = 11.sp, color = TextDim)
                                }
                            }
                        }
                    }
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(shape).background(Panel)
                            .border(1.dp, SoftLine, shape).padding(12.dp),
                    ) {
                        Text("Resumo da pesagem", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Produtos nesta pesagem: ${lines.size}", fontSize = 14.sp, color = TextDim)
                        Text("Ainda pendentes depois de salvar: ${total - savedCount - newlyWeighed}", fontSize = 14.sp, color = TextDim)
                    }
                    val err = errorMsg ?: planError
                    if (err != null) Text(err, color = Red, fontWeight = FontWeight.Medium, modifier = Modifier.padding(12.dp))
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RedButton(
                            if (saving) "Gravando…" else "✓ Confirmar e atualizar estoque",
                            {
                                saving = true
                                errorMsg = null
                                val finishesOrder = savedCount + newlyWeighed >= total
                                main.saveWeighings(orderId, LinkedHashMap(toSave)) { r ->
                                    saving = false
                                    r.onSuccess {
                                        showReview = false
                                        Toast.makeText(
                                            context,
                                            if (finishesOrder) "PESAGEM CONCLUÍDA" else "Pesagens salvas e estoque atualizado",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }.onFailure { errorMsg = it.message ?: "Não foi possível salvar." }
                                }
                            },
                            Modifier.fillMaxWidth(), enabled = planError == null && lines.isNotEmpty() && !saving,
                        )
                        GoldOutlineButton("✓ Voltar e Editar", { showReview = false }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** Um produto: solicitado (fixo) e saída real (editável) lado a lado, mais salvo anterior e diferença. */
@Composable
private fun WeighRow(i: OrderItemEntity, p: ProductEntity?, text: String, onText: (String) -> Unit) {
    val decimal = p?.allowsDecimal ?: true
    val parsed = Quantity.parse(text, decimal)
    val saved = i.weighedMilli
    val ok = parsed as? ParseResult.Ok
    val dirty = ok != null && ok.milli != saved
    val diff = ok?.let { it.milli - i.qtyMilli }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clip(shape).background(Panel)
            .border(1.dp, if (saved != null) OkGreen.copy(alpha = 0.55f) else SoftLine, shape).padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(p?.photoFile, i.productName, 44.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(i.productName, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                Text(
                    if (saved != null) "Último peso salvo: ${Quantity.withUnit(saved, i.unit)}" else "Ainda não pesado",
                    fontSize = 12.sp, color = if (saved != null) OkGreen else Gold,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(PanelHigh).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text("Solicitado", fontSize = 11.sp, color = TextDim)
                Text(Quantity.withUnit(i.qtyMilli, i.unit), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text("Saída real", fontSize = 11.sp, color = TextDim)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(10.dp)).background(Black)
                            .border(
                                if (dirty || parsed is ParseResult.Error) 2.dp else 1.dp,
                                if (parsed is ParseResult.Error) Red else if (dirty) Gold else Color(0xFF8A8B94),
                                RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (text.isEmpty()) Text("0", color = TextDim, fontSize = 22.sp)
                        BasicTextField(
                            value = text,
                            onValueChange = { v -> onText(v.filter { it.isDigit() || it == ',' || it == '.' }) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
                            textStyle = TextStyle(color = Color.White, fontSize = 22.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold),
                            cursorBrush = SolidColor(Gold),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(i.unit, fontSize = 14.sp, color = TextDim)
                }
            }
        }
        if (parsed is ParseResult.Error) {
            Text(parsed.message, color = Red, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        } else if (diff != null) {
            Text(
                if (diff == 0L) "Diferença: nenhuma" else "Diferença: ${Quantity.signed(diff)} ${i.unit} em relação ao solicitado",
                fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                color = if (diff > 0) Orange else if (diff < 0) OkGreen else TextDim,
            )
        }
    }
}
