package io.github.jessicayy.healthtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.MotorAlertas
import io.github.jessicayy.healthtracker.nucleo.duracao
import io.github.jessicayy.healthtracker.nucleo.numero
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaHoje(modelo: PrincipalViewModel, aoAdicionar: () -> Unit, aoVerAvisos: () -> Unit, aoAbrirAjustes: () -> Unit) {
    val hoje = LocalDate.now().toString()
    val alimentos by modelo.alimentos.collectAsStateWithLifecycle()
    val aguas by modelo.aguas.collectAsStateWithLifecycle()
    val sonos by modelo.sonos.collectAsStateWithLifecycle()
    val favoritas by modelo.favoritas.collectAsStateWithLifecycle()
    val recentes by modelo.refeicoesRecentes.collectAsStateWithLifecycle()
    val alertas by modelo.alertas.collectAsStateWithLifecycle()
    val perfil by modelo.perfil.collectAsStateWithLifecycle()
    val semRegistros by modelo.semRegistros.collectAsStateWithLifecycle()
    val ultimoBackup by modelo.ultimoBackup.collectAsStateWithLifecycle()
    var registrandoSono by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TituloTela("Hoje")

        val avisosDeHoje = if (perfil?.dentroDoPublico == true) alertas.count { it.geradoEm == hoje } else 0
        if (avisosDeHoje > 0) {
            OutlinedButton(onClick = aoVerAvisos, Modifier.fillMaxWidth()) {
                Text(if (avisosDeHoje == 1) "1 aviso novo sobre a sua média de 7 dias" else "$avisosDeHoje avisos novos sobre a sua média de 7 dias")
            }
        }
        if (semRegistros) {
            Bloco("Já usava o HealthTracker?") {
                Text("Restaure o seu backup ou conecte o Health Connect para começar com o histórico preenchido.")
                TextButton(onClick = aoAbrirAjustes) { Text("Abrir Ajustes") }
            }
        } else if (ultimoBackup == null) {
            Bloco("Seus registros só existem neste aparelho") {
                Text("Ative o backup cifrado para não perder o histórico em caso de perda ou troca de celular.")
                TextButton(onClick = aoAbrirAjustes) { Text("Configurar backup") }
            }
        }

        Bloco("Água") {
            Text("${numero(aguas.filter { it.dia == hoje }.sumOf { it.ml } / 1000.0)} L registrados")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(200, 300, 500).forEach { ml ->
                    FilledTonalButton(onClick = { modelo.registrarAgua(ml) }) { Text("$ml ml") }
                }
            }
        }

        Bloco("Alimentação") {
            alimentos.filter { it.dia == hoje }.groupBy { it.refeicao }.toSortedMap().forEach { (refeicao, itens) ->
                Text("${refeicao.rotulo}: ${itens.joinToString { it.nome.substringBefore(',') }}")
            }
            Button(onClick = aoAdicionar, Modifier.fillMaxWidth()) { Text("Adicionar refeição") }
            if (favoritas.isNotEmpty()) {
                Text("Favoritas", style = MaterialTheme.typography.titleSmall)
                favoritas.forEach { favorita ->
                    LinhaRepetir(favorita.nome, favorita.itens, modelo) {
                        TextButton(onClick = { modelo.apagarFavorita(favorita.id) }) { Text("Remover") }
                    }
                }
            }
            if (recentes.isNotEmpty()) {
                Text("Repetir uma refeição recente", style = MaterialTheme.typography.titleSmall)
                recentes.forEach { recente ->
                    LinhaRepetir(recente.titulo, recente.itens, modelo) {
                        TextButton(
                            onClick = { modelo.salvarFavorita(recente.titulo.substringAfter(": "), recente.itens) },
                        ) { Text("Favoritar") }
                    }
                }
            }
        }

        Bloco("Sono") {
            val minutos = MotorAlertas.minutosSemSobreposicao(sonos.filter { it.dia == hoje })
            Text(if (minutos > 0) "Última noite: ${duracao(minutos / 60.0)}" else "Sem registro da última noite")
            OutlinedButton(onClick = { registrandoSono = true }) { Text("Registrar sono") }
        }
        // Espaço para rolar o último bloco acima da mensagem de "Desfazer"
        Spacer(Modifier.height(72.dp))
    }
    if (registrandoSono) DialogoSono(modelo) { registrandoSono = false }
}

@Composable
private fun LinhaRepetir(
    titulo: String,
    itens: List<ItemRefeicao>,
    modelo: PrincipalViewModel,
    acaoExtra: @Composable () -> Unit,
) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(titulo, Modifier.weight(1f), maxLines = 2)
    acaoExtra()
    FilledTonalButton(onClick = { modelo.registrarRefeicao(itens) }) { Text("Repetir") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogoSono(modelo: PrincipalViewModel, aoFechar: () -> Unit) {
    val dormiu = rememberTimePickerState(23, 0, is24Hour = true)
    val acordou = rememberTimePickerState(7, 0, is24Hour = true)
    var ontem by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Registrar sono") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Dormi às")
                TimeInput(dormiu)
                Text("Acordei às")
                TimeInput(acordou)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!ontem, { ontem = false }, { Text("Acordei hoje") })
                    FilterChip(ontem, { ontem = true }, { Text("Acordei ontem") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val dia = LocalDate.now().minusDays(if (ontem) 1 else 0)
                modelo.registrarSono(LocalTime.of(dormiu.hour, dormiu.minute), LocalTime.of(acordou.hour, acordou.minute), dia)
                aoFechar()
            }) { Text("Registrar") }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}
