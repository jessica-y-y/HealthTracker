package io.github.jessicayy.healthtracker.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jessicayy.healthtracker.EstadoSessao
import io.github.jessicayy.healthtracker.HealthTrackerApp
import io.github.jessicayy.healthtracker.nucleo.AcaoConsentimento
import io.github.jessicayy.healthtracker.nucleo.FaixaEtaria
import io.github.jessicayy.healthtracker.nucleo.FinalidadeConsentimento
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.nucleo.SexoReferencia
import io.github.jessicayy.healthtracker.seguranca.autenticar
import kotlinx.coroutines.launch

@Composable
fun Aplicativo() {
    val atividade = LocalActivity.current as FragmentActivity
    val app = atividade.application as HealthTrackerApp
    val estado by app.estado.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        when (val atual = estado) {
            EstadoSessao.PrimeiroUso -> PrimeiroUso(app, atividade)
            EstadoSessao.Bloqueada -> Desbloqueio(app, atividade)
            EstadoSessao.ChavePerdida -> ChavePerdida(app)
            is EstadoSessao.Aberta -> TelaPrincipal(
                viewModel(key = atual.repositorio.toString()) { PrincipalViewModel(app, atual.repositorio) },
            )
        }
    }
}

@Composable
private fun Pagina(conteudo: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    content = conteudo,
)

@Composable
private fun Desbloqueio(app: HealthTrackerApp, atividade: FragmentActivity) {
    val escopo = rememberCoroutineScope()
    fun desbloquear() = escopo.launch { if (atividade.autenticar()) app.abrir() }
    LaunchedEffect(Unit) { desbloquear() }
    Pagina {
        TituloTela("HealthTracker bloqueado")
        Text("Use a biometria ou a senha do aparelho para abrir seus registros.")
        Button(onClick = { desbloquear() }, Modifier.fillMaxWidth()) { Text("Desbloquear") }
    }
}

@Composable
private fun ChavePerdida(app: HealthTrackerApp) {
    val escopo = rememberCoroutineScope()
    Pagina {
        TituloTela("Não é possível abrir os registros deste aparelho")
        Text(
            "O bloqueio de tela do aparelho foi removido ou redefinido, e o Android descartou a chave que " +
                "protegia os dados. Se você tem um backup, comece de novo e restaure em Ajustes.",
        )
        Button(onClick = { escopo.launch { app.apagarTudo() } }, Modifier.fillMaxWidth()) {
            Text("Começar de novo")
        }
    }
}

private enum class Etapa { APRESENTACAO, PUBLICO, FORA_DO_PUBLICO, CONSENTIMENTO, PERFIL }

/** Nada é gravado antes da última etapa: quem fica fora do público não deixa nenhum dado. */
@Composable
private fun PrimeiroUso(app: HealthTrackerApp, atividade: FragmentActivity) {
    val escopo = rememberCoroutineScope()
    var etapa by rememberSaveable { mutableStateOf(Etapa.APRESENTACAO) }
    var aceite by rememberSaveable { mutableStateOf(false) }
    var faixa by rememberSaveable { mutableStateOf<FaixaEtaria?>(null) }
    var sexo by rememberSaveable { mutableStateOf<SexoReferencia?>(null) }
    var peso by rememberSaveable { mutableStateOf("") }

    Pagina {
        when (etapa) {
            Etapa.APRESENTACAO -> {
                TituloTela("HealthTracker")
                Text(Textos.O_QUE_E)
                Text(Textos.O_QUE_NAO_E)
                Button(onClick = { etapa = Etapa.PUBLICO }, Modifier.fillMaxWidth()) { Text("Começar") }
            }

            Etapa.PUBLICO -> {
                TituloTela("Alguma destas situações se aplica a você?")
                Textos.SITUACOES_FORA_DO_PUBLICO.forEach { Text("•  $it") }
                Text(
                    "Os valores de referência usados aqui não servem para essas situações. " +
                        "A sua resposta não é guardada.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = { etapa = Etapa.CONSENTIMENTO }, Modifier.fillMaxWidth()) { Text("Nenhuma se aplica") }
                OutlinedButton(onClick = { etapa = Etapa.FORA_DO_PUBLICO }, Modifier.fillMaxWidth()) {
                    Text("Pelo menos uma se aplica")
                }
            }

            Etapa.FORA_DO_PUBLICO -> {
                TituloTela("Esta versão ainda não é para você")
                Text(
                    "As necessidades de alimentação, água e sono mudam nessas situações, e uma comparação genérica " +
                        "poderia atrapalhar. O acompanhamento com um profissional de saúde é o melhor caminho.",
                )
                Text("Nenhuma informação foi guardada.")
                TextButton(onClick = { etapa = Etapa.PUBLICO }) { Text("Voltar") }
            }

            Etapa.CONSENTIMENTO -> {
                TituloTela("Seus dados, sua decisão")
                TextoPrivacidade()
                Row(
                    Modifier.fillMaxWidth().toggleable(aceite, role = Role.Checkbox) { aceite = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(aceite, onCheckedChange = null, Modifier.padding(12.dp))
                    Text(Textos.CONSENTIMENTO)
                }
                Button(onClick = { etapa = Etapa.PERFIL }, Modifier.fillMaxWidth(), enabled = aceite) { Text("Continuar") }
                TextButton(onClick = { etapa = Etapa.PUBLICO }) { Text("Voltar") }
            }

            Etapa.PERFIL -> {
                TituloTela("Para escolher a referência certa")
                FormularioPerfil(faixa, { faixa = it }, sexo, { sexo = it }, peso, { peso = it })
                Text(Textos.AVISO_BLOQUEIO, style = MaterialTheme.typography.bodySmall)
                if (app.cofre.aparelhoProtegido) {
                    val pesoValido = pesoOuNulo(peso)
                    Button(
                        onClick = {
                            val perfil = Perfil(faixa!!, sexo!!, pesoValido)
                            escopo.launch {
                                if (!atividade.autenticar()) return@launch
                                app.abrir { repositorio ->
                                    repositorio.registrarConsentimento(
                                        FinalidadeConsentimento.REGISTRO_DE_SAUDE, AcaoConsentimento.CONCEDIDO,
                                    )
                                    repositorio.salvarPerfil(perfil)
                                }
                            }
                        },
                        Modifier.fillMaxWidth(),
                        enabled = faixa != null && sexo != null && (peso.isBlank() || pesoValido != null),
                    ) { Text("Proteger e concluir") }
                } else {
                    Text("Este aparelho está sem bloqueio de tela. Ative um PIN, senha ou biometria para continuar.")
                    Button(
                        onClick = { atividade.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                        Modifier.fillMaxWidth(),
                    ) { Text("Abrir configurações de segurança") }
                }
            }
        }
    }
}

/** Aceita vírgula ou ponto e recusa valores fora do plausível para uma pessoa adulta. */
fun pesoOuNulo(texto: String): Double? =
    texto.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 30.0..300.0 }

@Composable
fun FormularioPerfil(
    faixa: FaixaEtaria?, aoMudarFaixa: (FaixaEtaria) -> Unit,
    sexo: SexoReferencia?, aoMudarSexo: (SexoReferencia) -> Unit,
    peso: String, aoMudarPeso: (String) -> Unit,
) {
    Text("Faixa etária", style = MaterialTheme.typography.titleSmall)
    Column { FaixaEtaria.entries.forEach { Opcao(it.rotulo, it == faixa) { aoMudarFaixa(it) } } }
    Text("Sexo biológico, usado só para escolher a tabela", style = MaterialTheme.typography.titleSmall)
    Column { SexoReferencia.entries.forEach { Opcao(it.rotulo, it == sexo) { aoMudarSexo(it) } } }
    OutlinedTextField(
        value = peso,
        onValueChange = aoMudarPeso,
        label = { Text("Peso em kg (opcional)") },
        supportingText = { Text("Usado só na referência de proteína. De 30 a 300 kg.") },
        isError = peso.isNotBlank() && pesoOuNulo(peso) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Opcao(texto: String, marcada: Boolean, aoEscolher: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(marcada, role = Role.RadioButton, onClick = aoEscolher),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(marcada, onClick = null, Modifier.padding(12.dp))
    Text(texto)
}

@Composable
fun TextoPrivacidade() = Textos.PRIVACIDADE.forEach { (titulo, texto) ->
    Column {
        Text(titulo, style = MaterialTheme.typography.titleSmall)
        Text(texto)
    }
}

@Composable
fun TelaPrivacidade() = Surface(Modifier.fillMaxSize()) {
    Pagina {
        TituloTela("Como o HealthTracker usa seus dados")
        TextoPrivacidade()
        Text(Textos.O_QUE_NAO_E)
    }
}
