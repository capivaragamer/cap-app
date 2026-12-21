package com.regis.estoquecarro.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.regis.estoquecarro.core.StockLevel
import com.regis.estoquecarro.data.PhotoStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val LocalPhotoStore = staticCompositionLocalOf<PhotoStore> { error("PhotoStore não fornecido") }

val ROW_HEIGHT = 64.dp

object Fmt {
    private val loc = Locale("pt", "BR")
    fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", loc).format(Date(ms))
    fun dateTimeDash(ms: Long): String = SimpleDateFormat("dd/MM/yyyy - HH:mm", loc).format(Date(ms))
    fun date(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", loc).format(Date(ms))
}

/** Miniatura quadrada (recorta pelo centro, sem deformar). Mesma foto em todas as abas. */
@Composable
fun Thumb(photoFile: String?, name: String, size: Dp = 48.dp) {
    val store = LocalPhotoStore.current
    Box(
        Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(PanelHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (photoFile != null) {
            AsyncImage(
                model = store.file(photoFile), contentDescription = name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = TextDim)
        }
    }
}

@Composable
fun StatusDot(level: StockLevel) {
    val c = when (level) {
        StockLevel.OK -> OkGreen
        StockLevel.LOW -> WarnYellow
        StockLevel.OUT -> Red
    }
    Box(Modifier.size(11.dp).clip(CircleShape).background(c))
}

/** Faixa amarela curva do cabeçalho. */
@Composable
fun GoldSwoosh(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0f, h * 0.95f)
            quadraticBezierTo(w * 0.55f, h * 1.1f, w, 0f)
        }
        drawPath(
            path,
            brush = Brush.horizontalGradient(listOf(Color.Transparent, Gold, Gold)),
            style = Stroke(width = 4.dp.toPx()),
        )
    }
}

@Composable
fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    emoji: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFFA30000), Color(0xFF4A0000), Black))),
    ) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Voltar", tint = Gold) }
            } else if (emoji != null) {
                Text(emoji, fontSize = 28.sp, modifier = Modifier.padding(horizontal = 8.dp))
            } else Spacer(Modifier.width(8.dp))
            Text(
                title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White,
            )
            actions()
        }
        GoldSwoosh(Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "Buscar produto...") {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().height(46.dp).clip(shape).background(PanelHigh).border(1.dp, SoftLine, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, Modifier.size(22.dp), tint = Color.White)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = TextDim, fontSize = 15.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Gold), modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Clear, "Limpar", Modifier.size(18.dp), tint = Color.White)
            }
        }
    }
}

/** Nome do cliente (opcional, sem cadastro): digitação direta, com ícone de edição. */
@Composable
fun CustomerField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().height(46.dp).clip(shape).background(PanelHigh).border(1.dp, SoftLine, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Person, null, Modifier.size(24.dp), tint = Gold)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Nome do cliente (opcional)", color = TextDim, fontSize = 15.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Gold), modifier = Modifier.fillMaxWidth(),
            )
        }
        Icon(Icons.Default.Edit, "Editar nome", Modifier.size(18.dp), tint = Gold)
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Red).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White) }
}

/** Campo de quantidade com − e + (vermelhos). Aceita digitação direta (vírgula ou ponto). */
@Composable
fun QtyStepper(
    text: String, onText: (String) -> Unit, decimal: Boolean, isError: Boolean,
    onMinus: () -> Unit, onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StepButton("−", onMinus)
        Box(
            Modifier.width(52.dp).height(38.dp).clip(RoundedCornerShape(8.dp)).background(PanelHigh)
                .border(BorderStroke(if (isError) 2.dp else 1.dp, if (isError) Red else Color(0xFF8A8B94)), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (text.isEmpty()) Text("0", color = TextDim, fontSize = 18.sp)
            BasicTextField(
                value = text,
                onValueChange = { v -> onText(v.filter { it.isDigit() || it == ',' || it == '.' }) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
                textStyle = TextStyle(color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold),
                cursorBrush = SolidColor(Gold),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        }
        StepButton("+", onPlus)
    }
}

@Composable
fun SmallChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (selected) Red else PanelHigh)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, fontSize = 13.sp, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = TextDim)
    }
}

@Composable
fun RedButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    textSize: androidx.compose.ui.unit.TextUnit = 15.sp,
) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(46.dp), shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Red, contentColor = Color.White,
            disabledContainerColor = Color(0xFF3B2323), disabledContentColor = Color(0xFF8A8A8A),
        ),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = textSize, maxLines = 1) }
}

@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(46.dp), shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Gold, contentColor = Black,
            disabledContainerColor = Color(0xFF3B3523), disabledContentColor = Color(0xFF8A8A8A),
        ),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
fun GoldOutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick, modifier = modifier.height(46.dp), shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.5.dp, Gold),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Gold),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

/** Linha em "painel" arredondado (altura fixa 64 dp): foto, nome, subtítulo/indicador e conteúdo à direita. */
@Composable
fun ProductLine(
    photoFile: String?, name: String, subtitle: String, modifier: Modifier = Modifier,
    subtitleColor: Color = TextDim, level: StockLevel? = null, arrow: Boolean = false,
    onClick: (() -> Unit)? = null, end: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.fillMaxWidth().height(ROW_HEIGHT).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Row(
            Modifier.fillMaxSize().clip(shape).background(Panel).border(1.dp, SoftLine, shape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumb(photoFile, name, 46.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = subtitleColor, modifier = Modifier.weight(1f, fill = false))
                    if (level != null) { Spacer(Modifier.width(6.dp)); StatusDot(level) }
                }
            }
            Spacer(Modifier.width(6.dp))
            end()
            if (arrow) Icon(Icons.Default.KeyboardArrowRight, null, tint = TextDim)
        }
    }
}

/** Mantido por compatibilidade: as linhas agora são painéis separados, sem divisória. */
@Composable
fun Divider() {}
