package io.github.jessicayy.healthtracker.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jessicayy.healthtracker.compartilhar.Formato
import io.github.jessicayy.healthtracker.compartilhar.GeradorArquivo
import io.github.jessicayy.healthtracker.nucleo.Categoria
import io.github.jessicayy.healthtracker.nucleo.Selecao
import io.github.jessicayy.healthtracker.nucleo.contar
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaEnviar(modelo: PrincipalViewModel) {
    val atividade = LocalActivity.current!!
    // Nada vem marcado: a pessoa escolhe o que sai do aparelho
    var categorias by rememberSaveable { mutableStateOf(emptyList<Categoria>()) }
    var dias by rememberSaveable { mutableStateOf(30) }
    var formato by rememberSaveable { mutableStateOf(Formato.PDF) }
    val alimentos by modelo.alimentos.collectAsStateWithLifecycle()
    val aguas by modelo.aguas.collectAsStateWithLifecycle()
    val sonos by modelo.sonos.collectAsStateWithLifecycle()

    val hoje = LocalDate.now()
    val selecao = Selecao(categorias.toSet(), hoje.minusDays(dias - 1L), hoje)
    val dados = remember(selecao, alimentos, aguas, sonos) { modelo.dados(selecao) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TituloTela("Enviar registros")
        Text("Escolha o que incluir. O arquivo é gerado aqui no aparelho e você decide para quem enviar.")
        Text("O que incluir", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Categoria.entries.forEach {
                FilterChip(
                    it in categorias,
                    { categorias = if (it in categorias) categorias - it else categorias + it },
                    { Text(it.rotulo) },
                )
            }
        }
        Text("Período", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7 to "7 dias", 30 to "30 dias", 90 to "90 dias", 365 to "12 meses").forEach { (valor, rotulo) ->
                FilterChip(dias == valor, { dias = valor }, { Text(rotulo) })
            }
        }
        Text("Formato", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Formato.entries.forEach { FilterChip(formato == it, { formato = it }, { Text(it.rotulo) }) }
        }

        if (categorias.isNotEmpty()) {
            Bloco("Prévia") {
                Text(selecao.descricao())
                if (dados.vazio) Text("Não há registros para esta escolha.")
                dados.secoes().forEach { secao ->
                    Text(secao.titulo, style = MaterialTheme.typography.titleSmall)
                    secao.resumo.forEach { Text(it) }
                    Text(contar(secao.linhas.size, "linha", "linhas") + " de detalhe no arquivo", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(
            "O arquivo enviado não é cifrado, para que o profissional consiga abrir. Depois do envio, " +
                "ele fica fora do controle deste aplicativo.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = {
                modelo.gerarArquivo(selecao, formato) {
                    atividade.startActivity(GeradorArquivo.intencaoDeEnvio(atividade, it, formato))
                }
            },
            Modifier.fillMaxWidth(),
            enabled = !dados.vazio,
        ) { Text("Gerar e enviar") }
    }
}
