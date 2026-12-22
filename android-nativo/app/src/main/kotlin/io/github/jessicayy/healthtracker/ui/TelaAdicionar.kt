package io.github.jessicayy.healthtracker.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.jessicayy.healthtracker.nucleo.AlimentoBase
import io.github.jessicayy.healthtracker.nucleo.FinalidadeConsentimento
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.OpenFoodFacts
import io.github.jessicayy.healthtracker.nucleo.Origem
import io.github.jessicayy.healthtracker.nucleo.TipoRefeicao
import io.github.jessicayy.healthtracker.nucleo.contar
import io.github.jessicayy.healthtracker.nucleo.numero
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaAdicionar(modelo: PrincipalViewModel, aoConcluir: () -> Unit) {
    val atividade = LocalActivity.current!!
    val foco = LocalFocusManager.current
    val prato = remember { mutableStateListOf<ItemRefeicao>() }
    var consulta by rememberSaveable { mutableStateOf("") }
    var refeicao by rememberSaveable { mutableStateOf(TipoRefeicao.pelaHora(LocalTime.now().hour)) }
    var ontem by rememberSaveable { mutableStateOf(false) }
    var resultados by remember { mutableStateOf(emptyList<AlimentoBase>()) }
    var escolhido by remember { mutableStateOf<AlimentoBase?>(null) }
    var pedindoAutorizacao by remember { mutableStateOf(false) }
    val recentes by modelo.alimentosRecentes.collectAsStateWithLifecycle()
    val consentimentos by modelo.consentimentos.collectAsStateWithLifecycle()

    LaunchedEffect(consulta) { resultados = modelo.buscarAlimentos(consulta) }

    // O leitor é do Google Play Services: o app não pede acesso à câmera nem recebe a imagem.
    fun lerCodigo() {
        val opcoes = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .build()
        GmsBarcodeScanning.getClient(atividade, opcoes).startScan()
            .addOnSuccessListener { lido ->
                val codigo = lido.rawValue.orEmpty()
                if (OpenFoodFacts.codigoValido(codigo)) modelo.consultarProduto(codigo) { escolhido = it }
                else modelo.avisar("Este código não é de um produto alimentício")
            }
            .addOnFailureListener { modelo.avisar("O leitor de código não está disponível agora. Tente de novo em instantes.") }
    }

    // Tudo rola, menos o botão de registrar: ele precisa continuar ao alcance em tela pequena,
    // com teclado aberto ou prato cheio.
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(Modifier.weight(1f)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { TituloTela("Adicionar refeição") }
                    TextButton(onClick = aoConcluir) { Text("Fechar") }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TipoRefeicao.entries.forEach { FilterChip(refeicao == it, { refeicao = it }, { Text(it.rotulo) }) }
                    FilterChip(ontem, { ontem = !ontem }, { Text("Foi ontem") })
                }
            }
            item(key = "busca") {
                OutlinedTextField(
                    consulta, { consulta = it }, Modifier.fillMaxWidth(),
                    label = { Text("Buscar alimento") }, singleLine = true,
                )
            }
            item {
                OutlinedButton(
                    onClick = {
                        if (consentimentos.any { it.finalidade == FinalidadeConsentimento.CONSULTA_DE_PRODUTO }) lerCodigo()
                        else pedindoAutorizacao = true
                    },
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) { Text("Ler código de barras") }
            }

            if (consulta.isBlank()) {
                if (prato.isNotEmpty()) {
                    item { Text("Nesta refeição", style = MaterialTheme.typography.titleSmall) }
                    itemsIndexed(prato) { indice, item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.nome + item.gramas?.let { ", ${numero(it)} g" }.orEmpty(), Modifier.weight(1f))
                            TextButton(onClick = { prato.removeAt(indice) }) { Text("Tirar") }
                        }
                    }
                }
                if (recentes.isNotEmpty()) item { Text("Usados recentemente", style = MaterialTheme.typography.titleSmall) }
                items(recentes) { item ->
                    Linha(item.nome, item.gramas?.let { "${numero(it)} g" }.orEmpty()) { prato += item }
                }
            } else {
                items(resultados, key = { it.chave }) { alimento ->
                    Linha(alimento.nome, alimento.categoria) { foco.clearFocus(); escolhido = alimento }
                }
                item {
                    Linha("Registrar \"${consulta.trim()}\" sem nutrientes", "Fica no histórico, mas não entra nas médias") {
                        foco.clearFocus()
                        prato += ItemRefeicao(consulta.trim(), null, emptyMap(), Origem.MANUAL)
                        consulta = ""
                    }
                }
            }
        }

        if (prato.isNotEmpty()) {
            Button(
                onClick = { modelo.registrarRefeicao(prato.toList(), refeicao, ontem); aoConcluir() },
                Modifier.fillMaxWidth(),
            ) { Text("Registrar ${refeicao.rotulo.lowercase()} (${contar(prato.size, "item", "itens")})") }
        }
    }

    escolhido?.let { alimento ->
        DialogoQuantidade(
            alimento,
            sugestao = recentes.firstOrNull { it.nome == alimento.nome }?.gramas ?: alimento.porcaoGramas ?: 100.0,
            aoFechar = { escolhido = null },
        ) { gramas ->
            prato += ItemRefeicao(alimento.nome, gramas, alimento.nutrientesPara(gramas), alimento.origem, alimento.chave)
            escolhido = null
            consulta = ""
        }
    }
    if (pedindoAutorizacao) {
        Confirmacao(
            "Consultar produto na internet?",
            "O número do código de barras será enviado à Open Food Facts, uma base pública e colaborativa. " +
                "Nada do seu perfil ou dos seus registros vai junto.",
            "Autorizar",
            { modelo.autorizarConsultaProduto(); lerCodigo() },
            { pedindoAutorizacao = false },
        )
    }
}

@Composable
private fun Linha(titulo: String, detalhe: String, aoTocar: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = aoTocar).padding(vertical = 10.dp)) {
        Text(titulo)
        if (detalhe.isNotEmpty()) Text(detalhe, style = MaterialTheme.typography.bodySmall)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogoQuantidade(
    alimento: AlimentoBase,
    sugestao: Double,
    aoFechar: () -> Unit,
    aoConfirmar: (Double) -> Unit,
) {
    fun texto(gramas: Double) = numero(gramas).replace(".", "")
    var quantidade by remember(alimento) { mutableStateOf(texto(sugestao)) }
    val gramas = quantidade.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 5000 }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(alimento.nome) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    quantidade, { quantidade = it }, label = { Text("Quantidade em gramas") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = gramas == null, singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    alimento.porcaoGramas?.let {
                        SuggestionChip({ quantidade = texto(it) }, { Text("Porção (${numero(it)} g)") })
                    }
                    listOf(50.0, 100.0, 150.0, 200.0).forEach {
                        SuggestionChip({ quantidade = texto(it) }, { Text("${numero(it)} g") })
                    }
                }
                Text("Fonte: ${alimento.origem.rotulo}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton({ gramas?.let(aoConfirmar) }, enabled = gramas != null) { Text("Adicionar") } },
        dismissButton = { TextButton(aoFechar) { Text("Cancelar") } },
    )
}
