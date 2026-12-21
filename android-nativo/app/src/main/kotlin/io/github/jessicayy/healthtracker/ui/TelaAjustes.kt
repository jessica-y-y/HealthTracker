package io.github.jessicayy.healthtracker.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import io.github.jessicayy.healthtracker.nucleo.CifraBackup
import io.github.jessicayy.healthtracker.nucleo.ClienteDrive
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.saude.LeitorHealthConnect
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private fun Long.dataHora() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(DATA_HORA)

@Composable
fun TelaAjustes(modelo: PrincipalViewModel) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    TituloTela("Ajustes")
    BlocoHealthConnect(modelo)
    BlocoBackup(modelo)
    BlocoPerfil(modelo)
    BlocoConsentimentos(modelo)
    Bloco("Fontes") {
        Text(
            "Tabela Brasileira de Composição de Alimentos (TACO), 4ª edição, NEPA/Unicamp, 2011. " +
                "Produtos embalados: Open Food Facts, licença ODbL (Open Database License). " +
                "As referências de cada aviso aparecem no próprio aviso.",
        )
    }
    BlocoApagar(modelo)
}

@Composable
private fun BlocoHealthConnect(modelo: PrincipalViewModel) {
    val atividade = LocalActivity.current!!
    val ativo by modelo.healthConnectAtivo.collectAsStateWithLifecycle()
    val pedirPermissoes = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { modelo.aoResponderPermissoes(it) }

    Bloco("Health Connect") {
        Text("Traz sono, hidratação e nutrição de outros aplicativos, para você digitar menos. Só leitura.")
        when (modelo.leitorSaude.situacao()) {
            LeitorHealthConnect.Situacao.INDISPONIVEL -> Text("Não disponível neste aparelho.")
            LeitorHealthConnect.Situacao.PRECISA_INSTALAR -> OutlinedButton(onClick = {
                val loja = "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri()
                atividade.startActivity(Intent(Intent.ACTION_VIEW, loja))
            }) { Text("Instalar ou atualizar o Health Connect") }

            LeitorHealthConnect.Situacao.DISPONIVEL -> if (ativo) {
                Text("Se você também digita aqui o que outro aplicativo já registra, o valor conta duas vezes.")
                Button(onClick = modelo::sincronizarAgora) { Text("Sincronizar agora") }
                TextButton(onClick = modelo::desligarHealthConnect) { Text("Retirar autorização") }
            } else {
                Button(onClick = { pedirPermissoes.launch(LeitorHealthConnect.PERMISSOES) }) { Text("Conectar") }
            }
        }
    }
}

private enum class AcaoDrive { SALVAR, SUBSTITUIR, RESTAURAR }

@Composable
private fun BlocoBackup(modelo: PrincipalViewModel) {
    val atividade = LocalActivity.current!!
    val escopo = rememberCoroutineScope()
    val configurado by modelo.backupConfigurado.collectAsStateWithLifecycle()
    val ultimo by modelo.ultimoBackup.collectAsStateWithLifecycle()
    var definindoSenha by remember { mutableStateOf(false) }
    var existeOutro by remember { mutableStateOf(false) }
    var desligando by remember { mutableStateOf(false) }
    var acaoPendente by remember { mutableStateOf(AcaoDrive.SALVAR) }
    // Com a senha digitada, estas funções concluem a restauração
    var restaurarCom by remember { mutableStateOf<((CharArray) -> Unit)?>(null) }

    fun comToken(token: String?) {
        if (token == null) return modelo.avisar("O Google Drive não autorizou o acesso")
        when (acaoPendente) {
            AcaoDrive.SALVAR -> modelo.salvarNoDrive(token, substituir = false) { existeOutro = true }
            AcaoDrive.SUBSTITUIR -> modelo.salvarNoDrive(token, substituir = true) {}
            AcaoDrive.RESTAURAR -> restaurarCom = { senha -> modelo.restaurarDoDrive(token, senha) }
        }
    }

    val clienteAutorizacao = remember { Identity.getAuthorizationClient(atividade) }
    val telaGoogle = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { retorno ->
        if (retorno.resultCode == Activity.RESULT_OK) {
            try {
                comToken(clienteAutorizacao.getAuthorizationResultFromIntent(retorno.data).accessToken)
            } catch (_: ApiException) {
                comToken(null)
            }
        } else {
            comToken(null)
        }
    }

    fun usarDrive(acao: AcaoDrive) {
        acaoPendente = acao
        escopo.launch {
            try {
                // drive.file: o app só enxerga os arquivos que ele mesmo criou
                val pedido = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
                    .build()
                val resultado = clienteAutorizacao.authorize(pedido).await()
                if (resultado.hasResolution()) {
                    telaGoogle.launch(IntentSenderRequest.Builder(resultado.pendingIntent!!.intentSender).build())
                } else {
                    comToken(resultado.accessToken)
                }
            } catch (e: ApiException) {
                modelo.avisar("O Google não liberou o acesso ao Drive (código ${e.statusCode}). Você pode salvar em arquivo.")
            }
        }
    }

    val salvarArquivo = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { destino: Uri? -> destino?.let(modelo::salvarEmArquivo) }
    val abrirArquivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { origem: Uri? ->
        origem?.let { uri -> restaurarCom = { senha -> modelo.restaurarDeArquivo(uri, senha) } }
    }

    Bloco("Backup cifrado") {
        Text("O backup é cifrado aqui no aparelho com uma senha sua. O Google recebe só o arquivo ilegível.")
        Text(ultimo?.let { "Último backup: ${it.dataHora()}" } ?: "Nenhum backup feito ainda")
        if (configurado) {
            Button(onClick = { usarDrive(AcaoDrive.SALVAR) }, Modifier.fillMaxWidth()) { Text("Salvar no Google Drive") }
            OutlinedButton(onClick = { salvarArquivo.launch(ClienteDrive.NOME_ARQUIVO) }, Modifier.fillMaxWidth()) {
                Text("Salvar em arquivo")
            }
        } else {
            Button(onClick = { definindoSenha = true }, Modifier.fillMaxWidth()) { Text("Definir senha do backup") }
        }
        TextButton(onClick = { usarDrive(AcaoDrive.RESTAURAR) }) { Text("Restaurar do Google Drive") }
        TextButton(onClick = { abrirArquivo.launch(arrayOf("*/*")) }) { Text("Restaurar de arquivo") }
        if (configurado) {
            TextButton(onClick = { definindoSenha = true }) { Text("Trocar a senha") }
            TextButton(onClick = { desligando = true }) { Text("Desligar o backup") }
        }
    }

    if (definindoSenha) DialogoNovaSenha({ definindoSenha = false }, modelo::configurarBackup)
    restaurarCom?.let { restaurar -> DialogoSenhaRestaurar({ restaurarCom = null }, restaurar) }
    if (existeOutro) {
        Confirmacao(
            "Já existe um backup neste Google Drive",
            "Ele não foi feito por esta instalação do aplicativo. Se continuar, ele será substituído pelos registros " +
                "deste aparelho. Para juntar os dois, cancele e escolha Restaurar do Google Drive primeiro.",
            "Substituir",
            { usarDrive(AcaoDrive.SUBSTITUIR) },
            { existeOutro = false },
        )
    }
    if (desligando) {
        Confirmacao(
            "Desligar o backup?",
            "Os registros continuam só neste aparelho. O arquivo já salvo no Google Drive não é apagado: " +
                "se quiser removê-lo, apague ${ClienteDrive.NOME_ARQUIVO} pelo próprio Drive.",
            "Desligar", modelo::desligarBackup, { desligando = false },
        )
    }
}

@Composable
private fun CampoSenha(estado: TextFieldState, rotulo: String) =
    OutlinedSecureTextField(estado, label = { Text(rotulo) })

private fun TextFieldState.senha() = CharArray(text.length) { text[it] }

@Composable
private fun DialogoNovaSenha(aoFechar: () -> Unit, aoDefinir: (CharArray) -> Unit) {
    // remember, e não rememberTextFieldState: assim a senha não vai para o estado salvo pelo Android
    val senha = remember { TextFieldState() }
    val repetida = remember { TextFieldState() }
    var ciente by remember { mutableStateOf(false) }
    val valida = senha.text.length >= CifraBackup.TAMANHO_MINIMO_SENHA
    val iguais = senha.text.contentEquals(repetida.text)
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Senha do backup") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use pelo menos ${CifraBackup.TAMANHO_MINIMO_SENHA} caracteres. Uma frase com várias palavras é mais fácil de lembrar e mais difícil de descobrir.")
                CampoSenha(senha, "Senha")
                CampoSenha(repetida, "Repita a senha")
                if (repetida.text.isNotEmpty() && !iguais) Text("As senhas são diferentes", color = MaterialTheme.colorScheme.error)
                Row(
                    Modifier.toggleable(ciente, role = Role.Checkbox) { ciente = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(ciente, onCheckedChange = null, Modifier.padding(end = 12.dp))
                    Text(Textos.AVISO_SENHA)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { aoDefinir(senha.senha()); aoFechar() },
                enabled = valida && iguais && ciente,
            ) { Text("Definir") }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}

@Composable
private fun DialogoSenhaRestaurar(aoFechar: () -> Unit, aoConfirmar: (CharArray) -> Unit) {
    val senha = remember { TextFieldState() }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Restaurar backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Digite a senha usada quando o backup foi criado. Os registros atuais são mantidos.")
                CampoSenha(senha, "Senha do backup")
            }
        },
        confirmButton = {
            TextButton(onClick = { aoConfirmar(senha.senha()); aoFechar() }, enabled = senha.text.isNotEmpty()) {
                Text("Restaurar")
            }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}

@Composable
private fun BlocoPerfil(modelo: PrincipalViewModel) {
    val perfil by modelo.perfil.collectAsStateWithLifecycle()
    val atual = perfil ?: return
    var editando by remember { mutableStateOf(false) }
    Bloco("Perfil") {
        Text("${atual.faixaEtaria.rotulo}, ${atual.sexo.rotulo.lowercase()}")
        TextButton(onClick = { editando = true }) { Text("Editar") }
        Row(
            Modifier.fillMaxWidth().toggleable(!atual.dentroDoPublico, role = Role.Switch) {
                modelo.salvarPerfil(atual.copy(dentroDoPublico = !it))
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Estou em gestação, amamentando ou em outra situação de risco. Os avisos ficam desligados, " +
                    "e seus registros continuam disponíveis.",
                Modifier.weight(1f).padding(end = 12.dp),
            )
            Switch(!atual.dentroDoPublico, onCheckedChange = null)
        }
    }
    if (editando) DialogoPerfil(atual, { editando = false }, modelo::salvarPerfil)
}

@Composable
private fun DialogoPerfil(atual: Perfil, aoFechar: () -> Unit, aoSalvar: (Perfil) -> Unit) {
    var faixa by remember { mutableStateOf(atual.faixaEtaria) }
    var sexo by remember { mutableStateOf(atual.sexo) }
    var peso by remember { mutableStateOf(atual.pesoKg?.toString()?.replace('.', ',').orEmpty()) }
    val pesoValido = pesoOuNulo(peso)
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Perfil") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FormularioPerfil(faixa, { faixa = it }, sexo, { sexo = it }, peso, { peso = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { aoSalvar(atual.copy(faixaEtaria = faixa, sexo = sexo, pesoKg = pesoValido)); aoFechar() },
                enabled = peso.isBlank() || pesoValido != null,
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}

@Composable
private fun BlocoConsentimentos(modelo: PrincipalViewModel) {
    val eventos by modelo.consentimentos.collectAsStateWithLifecycle()
    var aberto by remember { mutableStateOf(false) }
    Bloco("Autorizações e envios") {
        Text("Histórico do que você autorizou, retirou ou compartilhou.")
        TextButton(onClick = { aberto = !aberto }) { Text(if (aberto) "Ocultar" else "Ver ${eventos.size} itens") }
        if (aberto) {
            eventos.take(100).forEach {
                Column {
                    Text("${it.acao.rotulo}: ${it.finalidade.rotulo}")
                    val detalhe = if (it.detalhe.isEmpty()) "" else ". ${it.detalhe}"
                    Text("${it.instante.dataHora()}, texto ${it.versaoTexto}$detalhe", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun BlocoApagar(modelo: PrincipalViewModel) {
    var confirmando by remember { mutableStateOf(false) }
    Bloco("Apagar tudo") {
        Text(
            "Retira o consentimento e apaga todos os registros, o perfil e a chave deste aparelho. " +
                "O backup salvo no Google Drive precisa ser apagado por lá.",
        )
        OutlinedButton(onClick = { confirmando = true }) { Text("Apagar meus dados") }
    }
    if (confirmando) {
        Confirmacao(
            "Apagar todos os dados?", "Sem um backup, não há como recuperar.", "Apagar tudo",
            { modelo.apagarTudo() }, { confirmando = false },
        )
    }
}
