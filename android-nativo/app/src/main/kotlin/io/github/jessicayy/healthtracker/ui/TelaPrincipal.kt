package io.github.jessicayy.healthtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jessicayy.healthtracker.nucleo.MotorAlertas
import io.github.jessicayy.healthtracker.nucleo.Origem
import io.github.jessicayy.healthtracker.nucleo.Registro
import io.github.jessicayy.healthtracker.nucleo.RegistroAgua
import io.github.jessicayy.healthtracker.nucleo.RegistroAlimento
import io.github.jessicayy.healthtracker.nucleo.RegistroSono
import io.github.jessicayy.healthtracker.nucleo.duracao
import io.github.jessicayy.healthtracker.nucleo.formatoBr
import io.github.jessicayy.healthtracker.nucleo.numero
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate

private enum class Aba(val rotulo: String, val icone: ImageVector) {
    HOJE("Hoje", Icons.Default.Home),
    HISTORICO("Histórico", Icons.AutoMirrored.Default.List),
    AVISOS("Avisos", Icons.Default.Notifications),
    ENVIAR("Enviar", Icons.Default.Share),
    AJUSTES("Ajustes", Icons.Default.Settings),
}

@Composable
fun TelaPrincipal(modelo: PrincipalViewModel) {
    var aba by rememberSaveable { mutableStateOf(Aba.HOJE) }
    var adicionando by rememberSaveable { mutableStateOf(false) }
    val barra = remember { SnackbarHostState() }
    val ocupado by modelo.ocupado.collectAsStateWithLifecycle()

    // Esta tela volta à composição a cada desbloqueio, então isto roda sempre que o app é aberto
    LaunchedEffect(Unit) { modelo.atualizarAoAbrir() }
    LaunchedEffect(modelo) {
        // collectLatest: a mensagem nova substitui a anterior, e "Desfazer" vale sempre para o último registro
        modelo.mensagens.collectLatest { mensagem ->
            val resultado = barra.showSnackbar(
                mensagem.texto,
                actionLabel = if (mensagem.desfazer.isEmpty()) null else "Desfazer",
                withDismissAction = true,
                // Sem isto, uma mensagem com ação ficaria na tela por tempo indefinido
                duration = SnackbarDuration.Long,
            )
            if (resultado == SnackbarResult.ActionPerformed) modelo.apagar(mensagem.desfazer)
        }
    }
    BackHandler(adicionando || aba != Aba.HOJE) { if (adicionando) adicionando = false else aba = Aba.HOJE }

    Scaffold(
        snackbarHost = { SnackbarHost(barra) },
        bottomBar = {
            if (!adicionando) {
                NavigationBar {
                    Aba.entries.forEach {
                        NavigationBarItem(
                            selected = aba == it,
                            onClick = { aba = it },
                            icon = { Icon(it.icone, contentDescription = null) },
                            label = { Text(it.rotulo) },
                        )
                    }
                }
            }
        },
    ) { margens ->
        Column(Modifier.fillMaxSize().padding(margens)) {
            if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f)) {
                if (adicionando) {
                    TelaAdicionar(modelo, aoConcluir = { adicionando = false })
                } else {
                    when (aba) {
                        Aba.HOJE -> TelaHoje(modelo, { adicionando = true }, { aba = Aba.AVISOS }, { aba = Aba.AJUSTES })
                        Aba.HISTORICO -> TelaHistorico(modelo)
                        Aba.AVISOS -> TelaAvisos(modelo)
                        Aba.ENVIAR -> TelaEnviar(modelo)
                        Aba.AJUSTES -> TelaAjustes(modelo)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelaHistorico(modelo: PrincipalViewModel) {
    val alimentos by modelo.alimentos.collectAsStateWithLifecycle()
    val aguas by modelo.aguas.collectAsStateWithLifecycle()
    val sonos by modelo.sonos.collectAsStateWithLifecycle()
    var apagando by remember { mutableStateOf<Registro?>(null) }
    val porDia = remember(alimentos, aguas, sonos) {
        (alimentos + aguas + sonos).groupBy { it.dia }.toSortedMap(reverseOrder())
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { TituloTela("Histórico") }
        if (porDia.isEmpty()) item { Text("Seus registros aparecem aqui, organizados por dia.") }
        porDia.forEach { (dia, registros) ->
            item(key = dia) {
                Text(
                    LocalDate.parse(dia).formatoBr(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(registros, key = { it.id }) { LinhaRegistro(it) { apagando = it } }
        }
    }
    apagando?.let { registro ->
        Confirmacao(
            "Apagar este registro?", "Esta ação não pode ser desfeita.", "Apagar",
            { modelo.apagar(listOf(registro)) }, { apagando = null },
        )
    }
}

@Composable
private fun LinhaRegistro(registro: Registro, aoApagar: () -> Unit) {
    val (texto, origem) = when (registro) {
        is RegistroAlimento -> {
            val porcao = registro.gramas?.let { ", ${numero(it)} g" }.orEmpty()
            "${registro.refeicao.rotulo}: ${registro.nome}$porcao" to registro.origem
        }
        is RegistroAgua -> "Água: ${registro.ml} ml" to registro.origem
        is RegistroSono -> "Sono: ${duracao(registro.minutosDormidos / 60.0)}" to registro.origem
        else -> return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(texto)
            Text(origem.rotulo, style = MaterialTheme.typography.bodySmall)
        }
        // O que veio do Health Connect voltaria na próxima leitura; precisa ser apagado na origem.
        if (origem != Origem.HEALTH_CONNECT) TextButton(onClick = aoApagar) { Text("Apagar") }
    }
}

@Composable
private fun TelaAvisos(modelo: PrincipalViewModel) {
    val alertas by modelo.alertas.collectAsStateWithLifecycle()
    val perfil by modelo.perfil.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TituloTela("Avisos") }
        item { Text(MotorAlertas.ORIENTACAO) }
        if (perfil?.dentroDoPublico == false) {
            item { Text("Os avisos estão desligados, porque as referências não servem para a sua situação atual.") }
            return@LazyColumn
        }
        if (alertas.isEmpty()) {
            item {
                Text(
                    "Nenhum aviso até agora. A comparação começa quando houver pelo menos " +
                        "${MotorAlertas.MINIMO_DIAS} dos últimos ${MotorAlertas.JANELA_DIAS} dias com registro suficiente.",
                )
            }
        }
        items(alertas, key = { it.id }) { alerta ->
            Bloco(alerta.titulo) {
                Text(alerta.texto)
                Text("Fonte: ${alerta.fonte}.", style = MaterialTheme.typography.bodySmall)
                Text("Gerado em ${LocalDate.parse(alerta.geradoEm).formatoBr()}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
