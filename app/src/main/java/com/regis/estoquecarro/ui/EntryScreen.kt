package com.regis.estoquecarro.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.regis.estoquecarro.core.LoadMode
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.PlannedChange
import com.regis.estoquecarro.core.ProductSnapshot
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.StockPlanner
import com.regis.estoquecarro.data.ProductEntity

private class ReviewLine(val product: ProductEntity, val before: Long, val delta: Long, val after: Long)

/** Tela única usada por Novo Pedido, Reposição e Carga (mesma lista compacta, mesmos controles). */
@Composable
fun EntryScreen(kind: EntryKind, main: MainViewModel, vm: EntryViewModel) {
    val context = LocalContext.current
    val products by main.products.collectAsState()
    val inputs by vm.inputs.collectAsState()
    val customer by vm.customerName.collectAsState()
    val submitting by vm.submitting.collectAsState()
    val ready by vm.ready.collectAsState()
    var query by rememberSaveable(kind.name) { mutableStateOf("") }
    var showModeDialog by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(LoadMode.ADD) }
    var showReview by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val title = when (kind) { EntryKind.ORDER -> "Novo Pedido"; EntryKind.RESTOCK -> "Reposição"; EntryKind.LOAD -> "Carga Inicial" }
    val emoji = when (kind) { EntryKind.ORDER -> "🛒"; EntryKind.RESTOCK -> "📦"; EntryKind.LOAD -> "🚚" }

    val parsed = remember(products, inputs) {
        products.associate { it.id to Quantity.parse(inputs[it.id].orEmpty(), it.allowsDecimal) }
    }
    val hasParseError = parsed.values.any { it is ParseResult.Error }
    val items: Map<Long, Long> = remember(parsed, kind) {
        val m = LinkedHashMap<Long, Long>()
        for (p in products) {
            val r = parsed[p.id]
            if (r is ParseResult.Ok && (kind == EntryKind.LOAD || r.milli > 0)) m[p.id] = r.milli
        }
        m
    }
    val overStock: Set<Long> = remember(items, products, kind) {
        if (kind != EntryKind.ORDER) emptySet()
        else products.filter { (items[it.id] ?: 0L) > it.stockMilli }.map { it.id }.toSet()
    }
    val byId = remember(products) { products.associateBy { it.id } }
    val filtered = remember(products, query) { products.filter { it.name.contains(query.trim(), ignoreCase = true) } }
    val selectedCount = items.count { kind == EntryKind.LOAD || it.value > 0 }
    val total = Quantity.sumByUnit(items.mapNotNull { (id, q) -> byId[id]?.let { q to it.unit } })
    val canAct = selectedCount > 0 && !hasParseError && overStock.isEmpty() && !submitting

    fun startReview() {
        errorMsg = null
        if (kind == EntryKind.LOAD && products.any { it.stockMilli > 0 }) showModeDialog = true
        else { mode = LoadMode.ADD; showReview = true }
    }

    // Plano calculado pelas MESMAS regras que a gravação usa.
    var planError: String? = null
    var lines: List<ReviewLine> = emptyList()
    if (showReview) {
        try {
            val snaps = products.associate { it.id to ProductSnapshot(it.id, it.name, it.unit, it.allowsDecimal, it.stockMilli) }
            val changes: List<PlannedChange> = when (kind) {
                EntryKind.ORDER -> StockPlanner.planSale(snaps, items)
                EntryKind.RESTOCK -> StockPlanner.planRestock(snaps, items)
                EntryKind.LOAD -> StockPlanner.planLoad(snaps, items, mode)
            }
            lines = changes.mapNotNull { ch -> byId[ch.productId]?.let { ReviewLine(it, ch.before, ch.delta, ch.after) } }
        } catch (e: Exception) {
            planError = e.message
        }
    }

    fun doSubmit() {
        vm.submit(items, mode) { r ->
            r.onSuccess { id ->
                showReview = false
                errorMsg = null
                Toast.makeText(
                    context,
                    when (kind) {
                        EntryKind.ORDER -> "Pedido #$id registrado — aguardando pesagem"
                        EntryKind.RESTOCK -> "Reposição registrada"
                        EntryKind.LOAD -> "Carga registrada"
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            }.onFailure { errorMsg = it.message ?: "Não foi possível registrar." }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, emoji = emoji)
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(query, { query = it })
            if (kind == EntryKind.ORDER) CustomerField(customer, { vm.setCustomer(it) })
        }
        if (kind == EntryKind.ORDER && !ready) {
            EmptyState("Recuperando pedido em andamento…")
        } else if (products.isEmpty()) {
            EmptyState("Nenhum produto cadastrado.\nCadastre os produtos na aba Estoque (botão +).")
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(filtered, key = { it.id }) { p ->
                    val r = parsed[p.id]
                    val over = p.id in overStock
                    val subtitle = when {
                        r is ParseResult.Error -> r.message
                        over -> "Acima do estoque (${Quantity.withUnit(p.stockMilli, p.unit)})"
                        kind == EntryKind.LOAD -> "Atual: ${Quantity.withUnit(p.stockMilli, p.unit)}"
                        else -> Quantity.withUnit(p.stockMilli, p.unit)
                    }
                    ProductLine(p.photoFile, p.name, subtitle, subtitleColor = if (over || r is ParseResult.Error) Red else TextDim) {
                        QtyStepper(
                            text = inputs[p.id].orEmpty(),
                            onText = { vm.setInput(p.id, it) },
                            decimal = p.allowsDecimal,
                            isError = over || r is ParseResult.Error,
                            onMinus = { vm.bump(p, -1) },
                            onPlus = { vm.bump(p, +1) },
                        )
                    }
                }
            }
            // Barra inferior fixa (fora da lista: nunca esconde produtos)
            Column(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (kind) {
                    EntryKind.ORDER -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🛒 Itens: $selectedCount", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("Total: ", fontSize = 15.sp)
                            Text(if (selectedCount == 0) "—" else total, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = OkGreen)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RedButton("Revisar Pedido", { startReview() }, Modifier.weight(1f), canAct)
                            GoldButton("✓ Confirmar", { startReview() }, Modifier.weight(1f), canAct)
                        }
                    }
                    EntryKind.RESTOCK -> {
                        Text(
                            if (selectedCount == 0) "Total a repor: —" else "Total a repor: $total",
                            fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth(),
                        )
                        RedButton("Confirmar Reposição", { startReview() }, Modifier.fillMaxWidth(), canAct)
                    }
                    EntryKind.LOAD -> {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Gold).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("❗ ", fontSize = 18.sp)
                            Text(
                                "Esta operação registra a carga do dia. Se já houver estoque no carro, você escolhe como aplicá-la.",
                                color = Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                        RedButton("Registrar Carga", { startReview() }, Modifier.fillMaxWidth(), canAct)
                    }
                }
            }
        }
    }

    if (showModeDialog) {
        AlertDialog(
            onDismissRequest = { showModeDialog = false },
            title = { Text("Já existe estoque no carro") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nada será apagado sem a sua confirmação. Escolha como registrar esta carga:", fontSize = 13.sp)
                    ModeOption(mode == LoadMode.ADD, { mode = LoadMode.ADD }, "Somar à carga existente",
                        "Mantém o estoque atual e soma as quantidades informadas.")
                    ModeOption(mode == LoadMode.ADJUST, { mode = LoadMode.ADJUST }, "Ajustar o inventário",
                        "Deixa os produtos informados exatamente com a quantidade digitada. Os não informados ficam como estão.")
                    ModeOption(mode == LoadMode.REPLACE, { mode = LoadMode.REPLACE }, "Substituir o estoque",
                        "Zera todo o estoque atual e deixa só o que foi informado. Pede uma confirmação adicional.")
                }
            },
            confirmButton = { TextButton(onClick = { showModeDialog = false; showReview = true }) { Text("Continuar", color = Gold) } },
            dismissButton = { TextButton(onClick = { showModeDialog = false }) { Text("Cancelar") } },
        )
    }

    if (showReview) {
        ReviewDialog(
            title = when (kind) {
                EntryKind.ORDER -> "Revisar Pedido"
                EntryKind.RESTOCK -> "Revisar Reposição"
                EntryKind.LOAD -> when (mode) {
                    LoadMode.ADD -> "Revisar Carga (somar)"
                    LoadMode.ADJUST -> "Revisar Carga (ajustar)"
                    LoadMode.REPLACE -> "Revisar Carga (substituir)"
                }
            },
            kind = kind, lines = lines, errorText = errorMsg ?: planError, submitting = submitting,
            confirmLabel = when (kind) { EntryKind.ORDER -> "✓ Confirmar Pedido"; EntryKind.RESTOCK -> "✓ Confirmar Reposição"; EntryKind.LOAD -> "✓ Confirmar Carga" },
            canConfirm = planError == null && lines.isNotEmpty(),
            customer = if (kind == EntryKind.ORDER) customer else null,
            onCustomer = { vm.setCustomer(it) },
            summaryTotal = total, summaryCount = lines.size,
            onBack = { showReview = false; errorMsg = null },
            onConfirm = { if (kind == EntryKind.LOAD && mode == LoadMode.REPLACE) confirmReplace = true else doSubmit() },
        )
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Substituir todo o estoque?") },
            text = { Text("O estoque atual de ${lines.size} produto(s) será trocado pelo informado e os demais ficarão zerados. Cada alteração fica registrada no histórico, mas esta ação muda o estoque do carro inteiro.") },
            confirmButton = { TextButton(onClick = { confirmReplace = false; doSubmit() }) { Text("Sim, substituir", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Voltar") } },
        )
    }
}

@Composable
private fun ModeOption(selected: Boolean, onSelect: () -> Unit, title: String, desc: String) {
    Row(Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect), verticalAlignment = Alignment.Top) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.padding(top = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(desc, fontSize = 12.sp, color = TextDim)
        }
    }
}

@Composable
private fun ReviewDialog(
    title: String, kind: EntryKind, lines: List<ReviewLine>, errorText: String?, submitting: Boolean,
    confirmLabel: String, canConfirm: Boolean, customer: String?, onCustomer: (String) -> Unit,
    summaryTotal: String, summaryCount: Int, onBack: () -> Unit, onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Black) {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(title, onBack = onBack)
                if (customer != null) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Cliente:", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        CustomerField(customer, onCustomer)
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(lines, key = { it.product.id }) { l ->
                        val u = l.product.unit
                        val detail = when (kind) {
                            EntryKind.ORDER -> "Estoque ${Quantity.format(l.before)} → resta ${Quantity.withUnit(l.after, u)}"
                            EntryKind.RESTOCK -> "Atual ${Quantity.format(l.before)} + ${Quantity.format(l.delta)} = ${Quantity.withUnit(l.after, u)}"
                            EntryKind.LOAD -> "Antes ${Quantity.format(l.before)} → depois ${Quantity.withUnit(l.after, u)}"
                        }
                        ProductLine(l.product.photoFile, l.product.name, detail) {
                            Text(
                                Quantity.signed(l.delta) + " " + u, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                color = if (l.delta < 0) Red else OkGreen,
                            )
                        }
                    }
                }
                val shape = RoundedCornerShape(14.dp)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(shape).background(Panel)
                        .border(1.dp, SoftLine, shape).padding(12.dp),
                ) {
                    Text(
                        when (kind) { EntryKind.ORDER -> "Resumo do Pedido"; EntryKind.RESTOCK -> "Resumo da Reposição"; EntryKind.LOAD -> "Resumo da Carga" },
                        fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    )
                    Text("Total de produtos: $summaryCount", fontSize = 14.sp, color = TextDim)
                    Text("Total geral: $summaryTotal", fontSize = 14.sp, color = TextDim)
                }
                if (errorText != null) {
                    Text(errorText, color = Red, fontWeight = FontWeight.Medium, modifier = Modifier.padding(12.dp))
                }
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RedButton(if (submitting) "Gravando…" else confirmLabel, onConfirm, Modifier.fillMaxWidth(), canConfirm && !submitting)
                    GoldOutlineButton("✓ Voltar e Editar", onBack, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
