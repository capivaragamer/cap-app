package com.regis.estoquecarro.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.regis.estoquecarro.backup.BackupPreview
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(main: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            main.exportBackup(uri) { r ->
                busy = false
                r.onSuccess { c ->
                    statusIsError = false
                    status = "Backup salvo: " + c.entries.joinToString(", ") { "${it.value} ${it.key}" } + "."
                }.onFailure { statusIsError = true; status = it.message ?: "Falha ao exportar." }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            status = "Verificando o arquivo…"; statusIsError = false
            main.inspectBackup(uri) { r ->
                busy = false
                r.onSuccess { preview = it; status = null }
                    .onFailure { statusIsError = true; status = it.message ?: "Arquivo inválido." }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Backup e restauração", onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Exportar", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                "Gera um arquivo .zip com produtos, fotos, quantidades, pedidos, estornos, cargas, reposições, " +
                    "movimentações e a ordem personalizada. Guarde-o fora do celular (nuvem, e-mail, computador).",
                fontSize = 13.sp,
            )
            Button(
                onClick = {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    exportLauncher.launch("estoque-backup-$stamp.zip")
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Red),
            ) { Text("Exportar backup") }

            Text("Restaurar", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
            Text(
                "O arquivo é conferido por inteiro antes de qualquer mudança. Se estiver corrompido, nada é alterado. " +
                    "Restaurar SUBSTITUI todos os dados atuais pelos do backup (não mescla).",
                fontSize = 13.sp,
            )
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")) },
                enabled = !busy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Escolher arquivo de backup") }

            if (status != null) {
                Text(status!!, color = if (statusIsError) Red else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            }
        }
    }

    val pv = preview
    if (pv != null) {
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Substituir todos os dados?") },
            text = {
                Text(
                    "Backup de ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(pv.createdAt))} com " +
                        pv.counts.entries.joinToString(", ") { "${it.value} ${it.key}" } + ".\n\n" +
                        "Os dados ATUAIS do aplicativo serão apagados e trocados por estes. " +
                        "Se quiser guardar o que existe agora, exporte um backup antes."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    busy = true
                    main.restoreBackup(pv) { r ->
                        busy = false
                        r.onSuccess { statusIsError = false; status = "Backup restaurado com sucesso."; Toast.makeText(context, "Backup restaurado", Toast.LENGTH_SHORT).show() }
                            .onFailure { statusIsError = true; status = it.message ?: "Falha ao restaurar." }
                    }
                }) { Text("Substituir tudo", color = Red) }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancelar") } },
        )
    }
}
