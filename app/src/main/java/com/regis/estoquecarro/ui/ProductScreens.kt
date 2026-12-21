package com.regis.estoquecarro.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.Units
import com.regis.estoquecarro.core.stockLevel
import com.regis.estoquecarro.data.DeleteResult
import com.regis.estoquecarro.data.MovementEntity
import com.regis.estoquecarro.data.MovementType
import com.regis.estoquecarro.data.ProductEntity
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun ProductDetailScreen(
    id: Long, main: MainViewModel, onBack: () -> Unit, onEdit: (Long) -> Unit, onOpenOrder: (Long) -> Unit,
) {
    val context = LocalContext.current
    val product by remember(id) { main.productFlow(id) }.collectAsState(initial = null)
    val moves by remember(id) { main.movementsOf(id) }.collectAsState(initial = emptyList())
    var filter by rememberSaveable { mutableStateOf(0) } // 0 todos 1 entradas 2 saídas 3 estornos 4 ajustes
    var showAdjust by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val p = product

    val shown = remember(moves, filter) {
        moves.filter {
            when (filter) {
                1 -> it.type == MovementType.LOAD || it.type == MovementType.RESTOCK
                2 -> it.type == MovementType.SALE
                3 -> it.type == MovementType.REFUND
                4 -> it.type == MovementType.ADJUST
                else -> true
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(p?.name ?: "Produto", onBack = onBack)
        if (p == null) { EmptyState("Produto não encontrado."); return@Column }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(p.photoFile, p.name, size = 72.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(stockLevel(p.stockMilli, p.minStockMilli))
                    Spacer(Modifier.width(8.dp))
                    Text(Quantity.withUnit(p.stockMilli, p.unit), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Mínimo: " + (if (p.minStockMilli > 0) Quantity.withUnit(p.minStockMilli, p.unit) else "não definido"),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Unidade: ${p.unit} · cadastrado em ${Fmt.date(p.createdAt)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onEdit(p.id) }, modifier = Modifier.weight(1f)) { Text("Editar") }
            OutlinedButton(onClick = { showAdjust = true }, modifier = Modifier.weight(1f)) { Text("Ajustar") }
            OutlinedButton(onClick = { showDelete = true }, modifier = Modifier.weight(1f)) { Text("Excluir", color = Red) }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Todos", "Entradas", "Saídas", "Estornos", "Ajustes").forEachIndexed { i, l ->
                SmallChip(l, filter == i) { filter = i }
            }
        }
        Divider()
        if (shown.isEmpty()) EmptyState("Nenhuma movimentação.")
        else LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { m ->
                MovementLine(m) { m.orderId?.let(onOpenOrder) }
                Divider()
            }
        }
    }

    if (showAdjust && p != null) {
        AdjustDialog(p, onDismiss = { showAdjust = false }) { qty, reason ->
            showAdjust = false
            main.adjustStock(p.id, qty, reason) { r ->
                r.onSuccess { Toast.makeText(context, "Estoque ajustado", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, it.message ?: "Erro", Toast.LENGTH_LONG).show() }
            }
        }
    }
    if (showDelete && p != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Excluir \"${p.name}\"?") },
            text = { Text("O produto some das listas. Se ele já tem movimentações, o histórico continua guardado. O estoque precisa estar zerado.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    main.deleteProduct(p.id, p.photoFile) { r ->
                        r.onSuccess { res ->
                            Toast.makeText(context, if (res == DeleteResult.DELETED) "Produto excluído" else "Produto removido (histórico preservado)", Toast.LENGTH_SHORT).show()
                            onBack()
                        }.onFailure { Toast.makeText(context, it.message ?: "Erro", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Excluir", color = Red) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun MovementLine(m: MovementEntity, onClick: () -> Unit) {
    val label = MovementType.label(m.type) + (m.orderId?.let { " · Pedido #$it" } ?: "")
    Row(
        Modifier.fillMaxWidth().then(if (m.orderId != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(Fmt.dateTime(m.createdAt) + (m.note?.let { " · $it" } ?: ""), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Quantity.signed(m.deltaMilli) + " " + m.unit, fontWeight = FontWeight.Bold,
                color = if (m.deltaMilli < 0) Red else if (m.deltaMilli > 0) OkGreen else MaterialTheme.colorScheme.onSurface,
            )
            Text("${Quantity.format(m.beforeMilli)} → ${Quantity.format(m.afterMilli)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AdjustDialog(p: ProductEntity, onDismiss: () -> Unit, onConfirm: (Long, String?) -> Unit) {
    var text by remember { mutableStateOf(Quantity.format(p.stockMilli)) }
    var reason by remember { mutableStateOf("") }
    val parsed = Quantity.parse(text, p.allowsDecimal)
    val diff = (parsed as? ParseResult.Ok)?.let { it.milli - p.stockMilli }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustar estoque") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${p.name}: o sistema tem ${Quantity.withUnit(p.stockMilli, p.unit)}. Informe a quantidade REAL no carro.", fontSize = 13.sp)
                OutlinedTextField(
                    value = text, onValueChange = { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    label = { Text("Quantidade correta (${p.unit})") }, singleLine = true,
                    isError = parsed is ParseResult.Error,
                    supportingText = { if (parsed is ParseResult.Error) Text(parsed.message) },
                    keyboardOptions = KeyboardOptions(keyboardType = if (p.allowsDecimal) KeyboardType.Decimal else KeyboardType.Number),
                )
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo (opcional)") }, singleLine = true)
                if (diff != null) Text("Diferença: ${Quantity.signed(diff)} ${p.unit}", fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            TextButton(enabled = parsed is ParseResult.Ok && diff != 0L, onClick = { onConfirm((parsed as ParseResult.Ok).milli, reason) }) {
                Text("Confirmar ajuste", color = Red)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ProductEditScreen(id: Long, main: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalog by main.catalog.collectAsState()
    val existing = if (id == 0L) null else catalog[id]

    var loaded by rememberSaveable(id) { mutableStateOf(id == 0L) }
    var name by rememberSaveable(id) { mutableStateOf("") }
    var unit by rememberSaveable(id) { mutableStateOf("kg") }
    var customUnit by rememberSaveable(id) { mutableStateOf("") }
    var customDecimal by rememberSaveable(id) { mutableStateOf(false) }
    var minText by rememberSaveable(id) { mutableStateOf("") }
    var photo by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var newPhoto by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var unitMenu by remember { mutableStateOf(false) }
    var confirmConvert by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(existing) {
        if (!loaded && existing != null) {
            name = existing.name
            if (Units.isPreset(existing.unit)) unit = Units.presets.first { it.equals(existing.unit, true) }
            else { unit = OTHER; customUnit = existing.unit; customDecimal = existing.allowsDecimal }
            minText = if (existing.minStockMilli > 0) Quantity.format(existing.minStockMilli) else ""
            photo = existing.photoFile
            loaded = true
        }
    }

    // Foto nova que não chegou a ser salva no produto é apagada ao sair.
    DisposableEffect(Unit) {
        onDispose { if (!saved) main.deletePhotoFile(newPhoto) }
    }

    val effectiveUnit = if (unit == OTHER) customUnit.trim() else unit
    val allowsDecimal = if (unit == OTHER) customDecimal else Units.isPresetDecimal(unit)

    fun setPhoto(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            runCatching { main.importPhoto(uri) }
                .onSuccess { fresh ->
                    if (newPhoto != null) main.deletePhotoFile(newPhoto)
                    newPhoto = fresh; photo = fresh
                }
                .onFailure { Toast.makeText(context, it.message ?: "Erro ao importar a foto", Toast.LENGTH_LONG).show() }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { setPhoto(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) {
            val uri = Uri.parse(u)
            scope.launch {
                runCatching { main.importPhoto(uri) }
                    .onSuccess { fresh ->
                        if (newPhoto != null) main.deletePhotoFile(newPhoto)
                        newPhoto = fresh; photo = fresh
                    }
                    .onFailure { Toast.makeText(context, it.message ?: "Erro ao importar a foto", Toast.LENGTH_LONG).show() }
                File(context.cacheDir, "camera").deleteRecursively()
            }
        }
    }

    fun doSave() {
        val minParsed = Quantity.parse(minText, allowsDecimal)
        if (name.isBlank()) { error = "Informe o nome do produto."; return }
        if (effectiveUnit.isEmpty()) { error = "Informe a unidade de medida."; return }
        if (minParsed is ParseResult.Error) { error = "Estoque mínimo: ${minParsed.message}"; return }
        val min = (minParsed as? ParseResult.Ok)?.milli ?: 0L
        main.saveProduct(id, name, effectiveUnit, allowsDecimal, photo, min) { r ->
            r.onSuccess {
                saved = true
                // foto antiga substituída: apaga o arquivo antigo
                if (existing?.photoFile != null && existing.photoFile != photo) main.deletePhotoFile(existing.photoFile)
                onBack()
            }.onFailure { error = it.message ?: "Não foi possível salvar." }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (id == 0L) "Novo produto" else "Editar produto", onBack = onBack)
        Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Thumb(photo, name.ifBlank { "?" }, size = 80.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                            val f = File(dir, "cap_${UUID.randomUUID()}.jpg")
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                            cameraUri = uri.toString()
                            camera.launch(uri)
                        }) { Text("Câmera") }
                        OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Galeria") }
                    }
                    if (photo != null) TextButton(onClick = { photo = null }) { Text("Remover foto", color = Red) }
                }
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it; error = null }, label = { Text("Nome do produto") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Box {
                OutlinedButton(onClick = { unitMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Unidade: " + if (unit == OTHER) "Outra" else unit)
                }
                DropdownMenu(expanded = unitMenu, onDismissRequest = { unitMenu = false }) {
                    (Units.presets + OTHER).forEach { u ->
                        DropdownMenuItem(text = { Text(if (u == OTHER) "Outra (personalizada)" else u) }, onClick = { unit = u; unitMenu = false })
                    }
                }
            }
            if (unit == OTHER) {
                OutlinedTextField(
                    value = customUnit, onValueChange = { customUnit = it }, label = { Text("Unidade personalizada (ex.: caixa, pacote)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = customDecimal, onCheckedChange = { customDecimal = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Aceita quantidades fracionadas", fontSize = 14.sp)
                }
            }
            OutlinedTextField(
                value = minText, onValueChange = { minText = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                label = { Text("Estoque mínimo (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = if (allowsDecimal) KeyboardType.Decimal else KeyboardType.Number),
            )
            if (id == 0L) {
                Text("O estoque inicial do produto é registrado na aba Carga.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (error != null) Text(error!!, color = Red, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancelar") }
            Button(
                onClick = {
                    if (existing != null && !existing.unit.equals(effectiveUnit, ignoreCase = false) && effectiveUnit.isNotEmpty()) confirmConvert = true
                    else doSave()
                },
                modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red),
            ) { Text("Salvar") }
        }
    }

    if (confirmConvert && existing != null) {
        val conv = Units.convert(existing.stockMilli, existing.unit, effectiveUnit)
        AlertDialog(
            onDismissRequest = { confirmConvert = false },
            title = { Text("Trocar a unidade?") },
            text = {
                Text(
                    if (Units.conversion(existing.unit, effectiveUnit) != null && conv != null)
                        "O estoque atual (${Quantity.withUnit(existing.stockMilli, existing.unit)}) será convertido para ${Quantity.withUnit(conv, effectiveUnit)}."
                    else "As unidades são incompatíveis. Isso só é permitido se o produto nunca teve movimentações."
                )
            },
            confirmButton = { TextButton(onClick = { confirmConvert = false; doSave() }) { Text("Continuar", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmConvert = false }) { Text("Voltar") } },
        )
    }
}

private const val OTHER = "__outra__"
