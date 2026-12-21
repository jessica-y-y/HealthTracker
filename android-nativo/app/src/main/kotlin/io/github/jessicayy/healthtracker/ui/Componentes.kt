package io.github.jessicayy.healthtracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun TemaHealthTracker(conteudo: @Composable () -> Unit) {
    val cores = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF7FD8C7), onPrimary = Color(0xFF00382F), secondaryContainer = Color(0xFF244B44))
    } else {
        lightColorScheme(primary = Color(0xFF0B6B5D), onPrimary = Color.White, secondaryContainer = Color(0xFFCDEAE3))
    }
    MaterialTheme(colorScheme = cores, content = conteudo)
}

@Composable
fun Bloco(titulo: String, modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            conteudo()
        }
    }
}

@Composable
fun TituloTela(texto: String) =
    Text(texto, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })

@Composable
fun Confirmacao(titulo: String, texto: String, acao: String, aoConfirmar: () -> Unit, aoFechar: () -> Unit) {
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = { aoFechar(); aoConfirmar() }) { Text(acao) } },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}
