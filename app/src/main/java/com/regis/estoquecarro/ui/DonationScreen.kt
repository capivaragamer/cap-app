package com.regis.estoquecarro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PIX_KEY = "ca0c6578-4516-455e-b3a7-c819ac5f8b95"

@Composable
fun DonationScreen(onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Apoiar o aplicativo", onBack = onBack, emoji = "❤️")
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(18.dp)).background(Panel).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ajude a manter o projeto ❤️", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Nosso aplicativo é gratuito e continuará gratuito. Se ele ajuda no seu trabalho, você pode contribuir voluntariamente para ajudar a manter e melhorar o projeto.", fontSize = 15.sp, color = Color.White)
            Text("Valores sugeridos", fontWeight = FontWeight.Bold, color = Gold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("R$ 5,00", "R$ 10,00", "R$ 20,00").forEach { value ->
                    Surface(color = PanelHigh, shape = RoundedCornerShape(10.dp)) {
                        Text(value, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("R$ 50,00", "R$ 100,00", "Outro valor").forEach { value ->
                    Surface(color = PanelHigh, shape = RoundedCornerShape(10.dp)) {
                        Text(value, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("Chave Pix", fontWeight = FontWeight.Bold, color = Gold)
            Text(PIX_KEY, fontSize = 14.sp, color = Color.White)
            GoldButton("COPIAR CHAVE PIX", { clipboard.setText(AnnotatedString(PIX_KEY)) }, Modifier.fillMaxWidth())
            Text("A contribuição é totalmente voluntária. Copiar a chave não realiza um pagamento. Todas as funções do aplicativo permanecem gratuitas.", fontSize = 12.sp, color = TextDim)
        }
    }
}
