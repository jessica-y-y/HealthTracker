package io.github.jessicayy.healthtracker.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jessicayy.healthtracker.HealthTrackerApp
import io.github.jessicayy.healthtracker.compartilhar.Formato
import io.github.jessicayy.healthtracker.compartilhar.GeradorArquivo
import io.github.jessicayy.healthtracker.dados.Repositorio
import io.github.jessicayy.healthtracker.nucleo.AcaoConsentimento
import io.github.jessicayy.healthtracker.nucleo.AlimentoBase
import io.github.jessicayy.healthtracker.nucleo.BaseTaco
import io.github.jessicayy.healthtracker.nucleo.BuscaAlimentos
import io.github.jessicayy.healthtracker.nucleo.ChaveBackup
import io.github.jessicayy.healthtracker.nucleo.CifraBackup
import io.github.jessicayy.healthtracker.nucleo.ClienteDrive
import io.github.jessicayy.healthtracker.nucleo.ConsultaProduto
import io.github.jessicayy.healthtracker.nucleo.DadosCompartilhados
import io.github.jessicayy.healthtracker.nucleo.ErroBackup
import io.github.jessicayy.healthtracker.nucleo.ErroDrive
import io.github.jessicayy.healthtracker.nucleo.FinalidadeConsentimento
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.Origem
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.nucleo.Registro
import io.github.jessicayy.healthtracker.nucleo.RegistroAlimento
import io.github.jessicayy.healthtracker.nucleo.Selecao
import io.github.jessicayy.healthtracker.nucleo.TipoRefeicao
import io.github.jessicayy.healthtracker.nucleo.lerAte
import io.github.jessicayy.healthtracker.saude.LeitorHealthConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Mensagem curta na base da tela, com opção de desfazer o que acabou de ser registrado. */
class Mensagem(val texto: String, val desfazer: List<Registro> = emptyList())

class RefeicaoRecente(val titulo: String, val itens: List<ItemRefeicao>)

fun RegistroAlimento.comoItem() = ItemRefeicao(nome, gramas, nutrientes, origem, referenciaOrigem)

class PrincipalViewModel(private val app: HealthTrackerApp, private val repositorio: Repositorio) : ViewModel() {
    private val fuso: ZoneId get() = ZoneId.systemDefault()
    private fun <T> Flow<T>.estado(inicial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), inicial)

    private val canalMensagens = Channel<Mensagem>(Channel.BUFFERED)
    val mensagens = canalMensagens.receiveAsFlow()
    val ocupado = MutableStateFlow(false)

    val perfil = repositorio.perfil.estado(null)
    val alimentos = repositorio.alimentos().estado(emptyList())
    val aguas = repositorio.aguas().estado(emptyList())
    val sonos = repositorio.sonos().estado(emptyList())
    val favoritas = repositorio.favoritas.estado(emptyList())
    val alertas = repositorio.alertas.estado(emptyList())
    val consentimentos = repositorio.consentimentos.estado(emptyList())
    val ultimoBackup = repositorio.ultimoBackup.estado(null)
    val backupConfigurado = repositorio.backupConfigurado.estado(false)
    val healthConnectAtivo = repositorio.healthConnectAtivo.estado(false)
    val semRegistros = combine(alimentos, aguas, sonos) { a, g, s -> a.isEmpty() && g.isEmpty() && s.isEmpty() }
        .estado(false)

    val refeicoesRecentes = repositorio.alimentos(LocalDate.now().minusDays(14)).map { registros ->
        registros.filter { it.origem != Origem.HEALTH_CONNECT }
            .groupBy { it.dia to it.refeicao }.values
            .distinctBy { refeicao -> refeicao.map { it.nome to it.gramas }.toSet() }
            .take(5)
            .map { r -> RefeicaoRecente("${r.first().refeicao.rotulo}: ${r.joinToString { it.nome.substringBefore(',') }}", r.map { it.comoItem() }) }
    }.estado(emptyList())

    /** Alimentos já usados, do mais recente ao mais antigo, com a última quantidade. */
    val alimentosRecentes = alimentos.map { registros ->
        registros.filter { it.origem != Origem.HEALTH_CONNECT && it.gramas != null }
            .distinctBy { it.nome }.take(20).map { it.comoItem() }
    }.estado(emptyList())

    private val busca by lazy { BuscaAlimentos(BaseTaco.alimentos) }
    val leitorSaude = LeitorHealthConnect(app)

    fun atualizarAoAbrir() = executar(silencioso = true) {
        if (repositorio.healthConnectAtivo.first()) sincronizarSaude()
        repositorio.atualizarAlertas()
    }

    // Registro

    suspend fun buscarAlimentos(consulta: String): List<AlimentoBase> =
        withContext(Dispatchers.Default) { busca.buscar(consulta) }

    fun registrarRefeicao(itens: List<ItemRefeicao>, refeicao: TipoRefeicao? = null, ontem: Boolean = false) = executar {
        val tipo = refeicao ?: TipoRefeicao.pelaHora(LocalTime.now().hour)
        val quando = if (ontem) {
            LocalDate.now().minusDays(1).atTime(
                when (tipo) {
                    TipoRefeicao.CAFE_DA_MANHA -> LocalTime.of(8, 0)
                    TipoRefeicao.ALMOCO -> LocalTime.of(12, 30)
                    TipoRefeicao.LANCHE -> LocalTime.of(16, 0)
                    TipoRefeicao.JANTAR -> LocalTime.of(20, 0)
                },
            ).atZone(fuso).toInstant()
        } else {
            Instant.now()
        }
        val registros = repositorio.registrarRefeicao(itens, tipo, quando)
        avisar("${tipo.rotulo} registrado", registros)
        repositorio.atualizarAlertas()
    }

    fun registrarAgua(ml: Int) = executar { avisar("$ml ml de água registrados", listOf(repositorio.registrarAgua(ml))) }

    fun registrarSono(dormiu: LocalTime, acordou: LocalTime, diaAcordou: LocalDate) = executar {
        val fim = diaAcordou.atTime(acordou).atZone(fuso)
        val inicio = (if (dormiu < acordou) diaAcordou else diaAcordou.minusDays(1)).atTime(dormiu).atZone(fuso)
        if (fim.toInstant() > Instant.now()) {
            avisar("O horário de acordar ainda não chegou")
        } else {
            avisar("Sono registrado", listOf(repositorio.registrarSono(inicio.toInstant(), fim.toInstant())))
            repositorio.atualizarAlertas()
        }
    }

    fun apagar(registros: List<Registro>) = executar { repositorio.apagar(registros) }

    fun salvarFavorita(nome: String, itens: List<ItemRefeicao>) = executar { repositorio.salvarFavorita(nome, itens) }
    fun apagarFavorita(id: String) = executar { repositorio.apagarFavorita(id) }

    fun autorizarConsultaProduto() =
        executar { consentir(FinalidadeConsentimento.CONSULTA_DE_PRODUTO, AcaoConsentimento.CONCEDIDO) }

    fun consultarProduto(codigo: String, aoEncontrar: (AlimentoBase) -> Unit) = executar {
        val produto = withContext(Dispatchers.IO) { ConsultaProduto(app.http).buscar(codigo) }
        if (produto != null) aoEncontrar(produto)
        else avisar("Produto não encontrado na Open Food Facts. Procure pelo nome do alimento.")
    }

    // Health Connect

    fun aoResponderPermissoes(concedidas: Set<String>) = executar {
        val aceitas = concedidas.intersect(LeitorHealthConnect.PERMISSOES)
        if (aceitas.isEmpty()) {
            avisar("Nenhuma leitura foi autorizada no Health Connect")
            return@executar
        }
        repositorio.definirHealthConnect(true)
        consentir(
            FinalidadeConsentimento.HEALTH_CONNECT, AcaoConsentimento.CONCEDIDO,
            aceitas.map { it.substringAfterLast("READ_") }.sorted().joinToString {
                when (it) { "SLEEP" -> "sono"; "HYDRATION" -> "hidratação"; else -> "nutrição" }
            },
        )
        sincronizarSaude()
        repositorio.atualizarAlertas()
        avisar("Health Connect sincronizado")
    }

    fun sincronizarAgora() = executar {
        sincronizarSaude()
        repositorio.atualizarAlertas()
        avisar("Health Connect sincronizado")
    }

    fun desligarHealthConnect() = executar {
        leitorSaude.revogar()
        repositorio.definirHealthConnect(false)
        consentir(FinalidadeConsentimento.HEALTH_CONNECT, AcaoConsentimento.REVOGADO)
        avisar("Leitura do Health Connect desligada")
    }

    private suspend fun sincronizarSaude() {
        if (leitorSaude.situacao() != LeitorHealthConnect.Situacao.DISPONIVEL) return
        val leitura = leitorSaude.ler()
        repositorio.sincronizar(leitura.desde, leitura.alimentos, leitura.aguas, leitura.sonos)
    }

    // Compartilhamento

    fun dados(selecao: Selecao) = DadosCompartilhados(selecao, alimentos.value, aguas.value, sonos.value, fuso)

    fun gerarArquivo(selecao: Selecao, formato: Formato, aoGerar: (File) -> Unit) = executar {
        val arquivo = withContext(Dispatchers.IO) { GeradorArquivo.gerar(app, dados(selecao), formato) }
        consentir(
            FinalidadeConsentimento.COMPARTILHAMENTO, AcaoConsentimento.USADO,
            "${selecao.descricao()} (${formato.name})",
        )
        aoGerar(arquivo)
    }

    // Perfil e exclusão

    fun salvarPerfil(perfil: Perfil) = executar {
        repositorio.salvarPerfil(perfil)
        repositorio.atualizarAlertas()
    }

    /** Roda fora deste modelo, porque ele mesmo precisa ser encerrado antes de o banco fechar. */
    fun apagarTudo() = app.escopo.launch {
        encerrar()
        app.apagarTudo()
    }

    /** Cancela e espera as leituras em andamento: fechar o banco no meio de uma delas derruba o app. */
    suspend fun encerrar() = viewModelScope.coroutineContext.job.cancelAndJoin()

    // Backup

    fun configurarBackup(senha: CharArray) = executar {
        val chave = withContext(Dispatchers.Default) { CifraBackup.derivarChave(senha) }
        senha.fill('\u0000')
        repositorio.salvarChaveBackup(chave)
        consentir(FinalidadeConsentimento.BACKUP, AcaoConsentimento.CONCEDIDO)
        avisar("Senha definida. Agora escolha onde salvar o backup.")
    }

    fun desligarBackup() = executar {
        repositorio.esquecerBackup()
        consentir(FinalidadeConsentimento.BACKUP, AcaoConsentimento.REVOGADO)
        avisar("Backup desligado. O arquivo já salvo continua onde está até você apagar.")
    }

    /**
     * Salva no Drive. Se já houver um backup que não foi feito por esta instalação, pergunta antes:
     * um aplicativo recém-instalado e vazio não pode apagar por engano o histórico bom.
     */
    fun salvarNoDrive(token: String, substituir: Boolean, aoExistirOutro: () -> Unit) = executar {
        val chave = repositorio.chaveBackup() ?: return@executar
        val drive = ClienteDrive(app.http)
        val existente = withContext(Dispatchers.IO) { drive.localizar(token) }
        if (existente != null && existente.id != repositorio.arquivoDrive() && !substituir) {
            aoExistirOutro()
            return@executar
        }
        val cifrado = cifrarTudo(chave)
        val id = withContext(Dispatchers.IO) { drive.enviar(token, cifrado, existente?.id) }
        repositorio.salvarArquivoDrive(id)
        concluirBackup("Google Drive")
    }

    fun salvarEmArquivo(destino: Uri) = executar {
        val chave = repositorio.chaveBackup() ?: return@executar
        val cifrado = cifrarTudo(chave)
        withContext(Dispatchers.IO) {
            val saida = app.contentResolver.openOutputStream(destino, "wt") ?: throw IOException("Destino indisponível")
            saida.use { it.write(cifrado) }
        }
        concluirBackup("arquivo")
    }

    fun restaurarDoDrive(token: String, senha: CharArray) = executar {
        val drive = ClienteDrive(app.http)
        val arquivo = withContext(Dispatchers.IO) { drive.localizar(token)?.let { it to drive.baixar(token, it.id) } }
        if (arquivo == null) {
            avisar("Nenhum backup do HealthTracker foi encontrado neste Google Drive")
        } else {
            restaurar(arquivo.second, senha)
            repositorio.salvarArquivoDrive(arquivo.first.id)
        }
    }

    fun restaurarDeArquivo(origem: Uri, senha: CharArray) = executar {
        val bytes = withContext(Dispatchers.IO) {
            val entrada = app.contentResolver.openInputStream(origem) ?: throw IOException("Arquivo indisponível")
            entrada.use { it.lerAte(TAMANHO_MAXIMO_ARQUIVO) }
        }
        restaurar(bytes, senha)
    }

    private suspend fun restaurar(bytes: ByteArray, senha: CharArray) {
        val (conteudo, chave) = withContext(Dispatchers.Default) { CifraBackup.decifrar(bytes, senha) }
        senha.fill('\u0000')
        repositorio.restaurar(conteudo)
        repositorio.salvarChaveBackup(chave)
        repositorio.atualizarAlertas()
        val total = conteudo.alimentos.size + conteudo.aguas.size + conteudo.sonos.size
        val alterados = conteudo.registrosAlterados()
        avisar(
            if (alterados == 0) "Backup restaurado: $total registros, todos íntegros"
            else "Backup restaurado: $total registros, $alterados não conferem com o código de integridade",
        )
    }

    private suspend fun cifrarTudo(chave: ChaveBackup): ByteArray {
        val conteudo = repositorio.conteudoParaBackup()
        return withContext(Dispatchers.Default) { CifraBackup.cifrar(conteudo, chave) }
    }

    private suspend fun concluirBackup(destino: String) {
        repositorio.marcarBackupFeito()
        consentir(FinalidadeConsentimento.BACKUP, AcaoConsentimento.USADO, destino)
        avisar("Backup salvo")
    }

    // Apoio

    private suspend fun consentir(finalidade: FinalidadeConsentimento, acao: AcaoConsentimento, detalhe: String = "") =
        repositorio.registrarConsentimento(finalidade, acao, detalhe)

    fun avisar(texto: String, desfazer: List<Registro> = emptyList()) {
        canalMensagens.trySend(Mensagem(texto, desfazer))
    }

    private fun executar(silencioso: Boolean = false, bloco: suspend () -> Unit) = viewModelScope.launch {
        if (!silencioso) ocupado.value = true
        try {
            bloco()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroBackup) {
            avisar(e.message!!)
        } catch (e: ErroDrive) {
            avisar("${e.message}. Tente de novo em instantes.")
        } catch (_: IOException) {
            avisar("Não foi possível concluir. Verifique a conexão ou o arquivo e tente de novo.")
        } catch (_: SecurityException) {
            avisar("Permissão retirada. Autorize de novo em Ajustes.")
        } finally {
            if (!silencioso) ocupado.value = false
        }
    }

    private companion object {
        const val TAMANHO_MAXIMO_ARQUIVO = 64 * 1024 * 1024
    }
}
