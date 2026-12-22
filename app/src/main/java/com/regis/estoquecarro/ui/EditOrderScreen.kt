package com.regis.estoquecarro.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.data.OrderStatus

@Composable
fun EditOrderScreen(orderId: Long, main: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val data by remember(orderId) { main.orderFlow(orderId) }.collectAsState(initial = null)
    val catalog by main.catalog.collectAsState()
    val selected = remember(orderId) { mutableStateMapOf<Long, Boolean>() }
    val requested = remember(orderId) { mutableStateMapOf<Long, String>() }
    val actual = remember(orderId) { mutableStateMapOf<Long, String>() }
    var customer by remember(orderId) { mutableStateOf("") }
    var initialized by remember(orderId) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(data) {
        val order = data ?: return@LaunchedEffect
        if (!initialized) {
            customer = order.order.customerName.orEmpty()
            order.items.forEach { item ->
                selected[item.productId] = true
                requested[item.productId] = Quantity.format(item.qtyMilli)
                actual[item.productId] = Quantity.format(item.weighedMilli ?: item.qtyMilli)
            }
            initialized = true
        }
    }

    val products = catalog.values.sortedBy { it.name.lowercase() }
    val selectedIds = selected.filterValues { it }.keys
    val parsedItems = selectedIds.mapNotNull { id ->
        val product = catalog[id] ?: return@mapNotNull null
        val req = Quantity.parse(requested[id].orEmpty(), product.allowsDecimal)
        val real = Quantity.parse(actual[id].orEmpty(), product.allowsDecimal)
        if (req is ParseResult.Ok && real is ParseResult.Ok && req.milli > 0L) id to (req.milli to real.milli) else null
    }.toMap()
    val valid = initialized && selectedIds.isNotEmpty() && parsedItems.size == selectedIds.size && !saving

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Editar pedido #$orderId", onBack = onBack)
        when {
            data == null -> EmptyState("Carregando pedido…")
            data!!.order.status != OrderStatus.ACTIVE -> EmptyState("Pedidos cancelados não podem ser editados.")
            !data!!.order.requiresWeighing -> EmptyState("Este pedido antigo não possui dados de pesagem real para edição.")
            else -> {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = customer, onValueChange = { customer = it.take(80) }, label = { Text("Cliente") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Marque os produtos que devem permanecer no pedido. Ajuste as duas quantidades.", color = Color.LightGray, fontSize = 12.sp)
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(products, key = { it.id }) { product ->
                        val checked = selected[product.id] == true
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Panel).padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = checked, onCheckedChange = { enabled ->
                                    selected[product.id] = enabled
                                    if (enabled && requested[product.id].isNullOrBlank()) {
                                        requested[product.id] = ""
                                        actual[product.id] = "0"
                                    }
                                })
                                Thumb(product.photoFile, product.name, 42.dp)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(product.name, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text("Estoque atual: ${Quantity.withUnit(product.stockMilli, product.unit)}", color = TextDim, fontSize = 11.sp)
                                }
                            }
                            if (checked) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = requested[product.id].orEmpty(), onValueChange = { requested[product.id] = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' } },
                                        label = { Text("Solicitado (${product.unit})") }, singleLine = true, modifier = Modifier.weight(1f),
                                        keyboardOptions = KeyboardOptions(keyboardType = if (product.allowsDecimal) KeyboardType.Decimal else KeyboardType.Number),
                                    )
                                    OutlinedTextField(
                                        value = actual[product.id].orEmpty(), onValueChange = { actual[product.id] = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' } },
                                        label = { Text("Retirado (${product.unit})") }, singleLine = true, modifier = Modifier.weight(1f),
                                        keyboardOptions = KeyboardOptions(keyboardType = if (product.allowsDecimal) KeyboardType.Decimal else KeyboardType.Number),
                                    )
                                }
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RedButton(if (saving) "Salvando…" else "Salvar alterações e ajustar estoque", {
                        saving = true
                        main.editOrder(orderId, customer, parsedItems) { result ->
                            saving = false
                            result.onSuccess {
                                Toast.makeText(context, "Pedido atualizado e estoque ajustado pela diferença", Toast.LENGTH_LONG).show()
                                onBack()
                            }.onFailure { Toast.makeText(context, it.message ?: "Erro ao editar pedido", Toast.LENGTH_LONG).show() }
                        }
                    }, Modifier.fillMaxWidth(), enabled = valid)
                }
            }
        }
    }
}
