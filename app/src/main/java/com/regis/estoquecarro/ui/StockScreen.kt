package com.regis.estoquecarro.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.StockLevel
import com.regis.estoquecarro.core.stockLevel
import com.regis.estoquecarro.data.ProductEntity
import kotlinx.coroutines.launch
import java.util.Collections

@Composable
fun StockScreen(
    main: MainViewModel,
    onOpenProduct: (Long) -> Unit,
    onAddProduct: () -> Unit,
    onOrganize: () -> Unit,
) {
    val products by main.products.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(products, query) { products.filter { it.name.contains(query.trim(), ignoreCase = true) } }
    val out = products.count { stockLevel(it.stockMilli, it.minStockMilli) == StockLevel.OUT }
    val low = products.count { stockLevel(it.stockMilli, it.minStockMilli) == StockLevel.LOW }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Estoque", emoji = "📦") {
            IconButton(onClick = onAddProduct) { Icon(Icons.Default.Add, "Novo produto", tint = Gold) }
        }
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(query, { query = it }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Red).clickable(onClick = onOrganize),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Menu, "Organizar produtos", tint = Gold) }
        }
        if (products.isNotEmpty()) {
            Text(
                "${products.size} produtos · $low com estoque baixo · $out esgotados",
                fontSize = 12.sp, color = TextDim, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
            )
        }
        when {
            products.isEmpty() -> EmptyState("Nenhum produto cadastrado.\nToque em + para cadastrar o primeiro.")
            filtered.isEmpty() -> EmptyState("Nenhum produto encontrado.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { p -> StockRow(p) { onOpenProduct(p.id) } }
            }
        }
    }
}

@Composable
fun StockRow(p: ProductEntity, onClick: () -> Unit) {
    ProductLine(
        photoFile = p.photoFile, name = p.name,
        subtitle = Quantity.withUnit(p.stockMilli, p.unit),
        level = stockLevel(p.stockMilli, p.minStockMilli), arrow = true, onClick = onClick,
    )
}

/** Lista com arrastar-e-soltar pela alça. A ordem é gravada no banco ao soltar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReorderList(products: List<ProductEntity>, onCommit: (List<Long>) -> Unit) {
    var items by remember(products) { mutableStateOf(products) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    val current by rememberUpdatedState(items)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        items(items, key = { it.id }) { p ->
            val dragging = draggingId == p.id
            Box(
                Modifier.zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                    .then(if (dragging) Modifier else Modifier.animateItemPlacement()),
            ) {
                Surface(color = if (dragging) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
                    ProductLine(p.photoFile, p.name, Quantity.withUnit(p.stockMilli, p.unit)) {
                        IconButton(
                            onClick = {
                                val l = current.toMutableList()
                                val i = l.indexOfFirst { it.id == p.id }
                                if (i > 0) { l.add(0, l.removeAt(i)); items = l; onCommit(l.map { it.id }) }
                            },
                            modifier = Modifier.size(40.dp),
                        ) { Icon(Icons.Default.KeyboardArrowUp, "Levar ao topo", tint = Gold) }
                        Box(
                            Modifier.size(44.dp).pointerInput(p.id) {
                                detectDragGestures(
                                    onDragStart = { draggingId = p.id; dragOffset = 0f },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val l = current.toMutableList()
                                        val idx = l.indexOfFirst { it.id == p.id }
                                        if (dragOffset > rowPx / 2 && idx < l.lastIndex) {
                                            Collections.swap(l, idx, idx + 1); items = l; dragOffset -= rowPx
                                        } else if (dragOffset < -rowPx / 2 && idx > 0) {
                                            Collections.swap(l, idx, idx - 1); items = l; dragOffset += rowPx
                                        }
                                        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == p.id }
                                        if (info != null) {
                                            val top = info.offset + dragOffset
                                            if (top < 0) scope.launch { listState.scrollBy(-24f) }
                                            else if (top + info.size > listState.layoutInfo.viewportEndOffset) scope.launch { listState.scrollBy(24f) }
                                        }
                                    },
                                    onDragEnd = { draggingId = null; dragOffset = 0f; onCommit(current.map { it.id }) },
                                    onDragCancel = { draggingId = null; dragOffset = 0f; onCommit(current.map { it.id }) },
                                )
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Menu, "Arrastar para reordenar", tint = Color.White) }
                    }
                }
            }
        }
    }
}
