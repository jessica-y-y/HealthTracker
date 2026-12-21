package io.github.jessicayy.healthtracker.dados

import androidx.room.withTransaction
import io.github.jessicayy.healthtracker.nucleo.AcaoConsentimento
import io.github.jessicayy.healthtracker.nucleo.ChaveBackup
import io.github.jessicayy.healthtracker.nucleo.ConteudoBackup
import io.github.jessicayy.healthtracker.nucleo.EventoConsentimento
import io.github.jessicayy.healthtracker.nucleo.FinalidadeConsentimento
import io.github.jessicayy.healthtracker.nucleo.HashRegistro
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.MotorAlertas
import io.github.jessicayy.healthtracker.nucleo.Origem
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.nucleo.RefeicaoFavorita
import io.github.jessicayy.healthtracker.nucleo.Registro
import io.github.jessicayy.healthtracker.nucleo.RegistroAgua
import io.github.jessicayy.healthtracker.nucleo.RegistroAlimento
import io.github.jessicayy.healthtracker.nucleo.RegistroSono
import io.github.jessicayy.healthtracker.nucleo.TipoRefeicao
import io.github.jessicayy.healthtracker.nucleo.comHash
import io.github.jessicayy.healthtracker.nucleo.conciliar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import java.util.UUID

/** Versão do texto de consentimento. Mude sempre que o texto mudar, para o histórico ser fiel. */
const val VERSAO_CONSENTIMENTO = "2026-12-21"

private const val INICIO_DE_TUDO = "0001-01-01"

class Repositorio(private val banco: Banco) {
    private val dao = banco.registros()
    private val fuso: ZoneId get() = ZoneId.systemDefault()

    val perfil: Flow<Perfil?> = dao.observarConfiguracao(PERFIL).map { it?.let(Json::decodeFromString) }
    val ultimoBackup: Flow<Long?> = dao.observarConfiguracao(ULTIMO_BACKUP).map { it?.toLong() }
    val backupConfigurado: Flow<Boolean> = dao.observarConfiguracao(CHAVE_BACKUP).map { it != null }
    val healthConnectAtivo: Flow<Boolean> = dao.observarConfiguracao(HEALTH_CONNECT).map { it == "sim" }
    val favoritas = dao.favoritas().map { l -> l.map { it.favorita } }
    val alertas = dao.alertas().map { l -> l.map { it.alerta } }
    val consentimentos = dao.consentimentos().map { l -> l.map { it.evento } }

    fun alimentos(desde: LocalDate? = null) =
        dao.alimentosDesde(desde?.toString() ?: INICIO_DE_TUDO).map { l -> l.map { it.registro } }
    fun aguas(desde: LocalDate? = null) =
        dao.aguasDesde(desde?.toString() ?: INICIO_DE_TUDO).map { l -> l.map { it.registro } }
    fun sonos(desde: LocalDate? = null) =
        dao.sonosDesde(desde?.toString() ?: INICIO_DE_TUDO).map { l -> l.map { it.registro } }

    suspend fun salvarPerfil(perfil: Perfil) = dao.gravarConfiguracao(Configuracao(PERFIL, Json.encodeToString(perfil)))

    /** Registra os itens de uma refeição e devolve os registros criados, para permitir desfazer. */
    suspend fun registrarRefeicao(
        itens: List<ItemRefeicao>,
        refeicao: TipoRefeicao,
        instante: Instant = Instant.now(),
    ): List<RegistroAlimento> {
        val registros = itens.map {
            RegistroAlimento(
                id = UUID.randomUUID().toString(),
                instante = instante.toEpochMilli(),
                dia = instante.atZone(fuso).toLocalDate().toString(),
                refeicao = refeicao,
                nome = it.nome,
                gramas = it.gramas,
                nutrientes = it.nutrientes,
                origem = it.origem,
                referenciaOrigem = it.referenciaOrigem,
                sal = HashRegistro.novoSal(),
            ).comHash()
        }
        dao.gravarAlimentos(registros.map(::AlimentoEntidade))
        return registros
    }

    suspend fun registrarAgua(ml: Int, instante: Instant = Instant.now()): RegistroAgua {
        val registro = RegistroAgua(
            id = UUID.randomUUID().toString(),
            instante = instante.toEpochMilli(),
            dia = instante.atZone(fuso).toLocalDate().toString(),
            ml = ml,
            origem = Origem.MANUAL,
            sal = HashRegistro.novoSal(),
        ).comHash()
        dao.gravarAguas(listOf(AguaEntidade(registro)))
        return registro
    }

    suspend fun registrarSono(inicio: Instant, fim: Instant): RegistroSono {
        val registro = RegistroSono(
            id = UUID.randomUUID().toString(),
            inicio = inicio.toEpochMilli(),
            fim = fim.toEpochMilli(),
            dia = fim.atZone(fuso).toLocalDate().toString(),
            origem = Origem.MANUAL,
            sal = HashRegistro.novoSal(),
        ).comHash()
        dao.gravarSonos(listOf(SonoEntidade(registro)))
        return registro
    }

    suspend fun apagar(registros: List<Registro>) = banco.withTransaction {
        dao.apagarAlimentos(registros.filterIsInstance<RegistroAlimento>().map { it.id })
        dao.apagarAguas(registros.filterIsInstance<RegistroAgua>().map { it.id })
        dao.apagarSonos(registros.filterIsInstance<RegistroSono>().map { it.id })
    }

    suspend fun salvarFavorita(nome: String, itens: List<ItemRefeicao>) =
        dao.gravarFavoritas(listOf(FavoritaEntidade(RefeicaoFavorita(UUID.randomUUID().toString(), nome, itens))))

    suspend fun apagarFavorita(id: String) = dao.apagarFavorita(id)

    suspend fun registrarConsentimento(
        finalidade: FinalidadeConsentimento,
        acao: AcaoConsentimento,
        detalhe: String = "",
    ) = dao.gravarConsentimentos(
        listOf(
            ConsentimentoEntidade(
                EventoConsentimento(
                    UUID.randomUUID().toString(), Instant.now().toEpochMilli(), finalidade, acao,
                    VERSAO_CONSENTIMENTO, detalhe,
                ),
            ),
        ),
    )

    suspend fun definirHealthConnect(ativo: Boolean) =
        dao.gravarConfiguracao(Configuracao(HEALTH_CONNECT, if (ativo) "sim" else "nao"))

    /** Substitui o que veio do Health Connect desde [desde] pelo que ele devolveu agora. */
    suspend fun sincronizar(
        desde: LocalDate,
        alimentos: List<RegistroAlimento>?,
        aguas: List<RegistroAgua>?,
        sonos: List<RegistroSono>?,
    ) = banco.withTransaction {
        fun <T : Registro> List<T>.doHealthConnect(origem: (T) -> Origem) = filter { origem(it) == Origem.HEALTH_CONNECT }
        // Lista nula significa sem permissão para aquela categoria: não mexe no que já existe.
        alimentos?.let { lidos ->
            val c = conciliar(alimentos(desde).first().doHealthConnect { it.origem }, lidos) { r, s -> r.copy(sal = s).comHash() }
            dao.gravarAlimentos(c.gravar.map(::AlimentoEntidade)); dao.apagarAlimentos(c.apagarIds)
        }
        aguas?.let { lidos ->
            val c = conciliar(aguas(desde).first().doHealthConnect { it.origem }, lidos) { r, s -> r.copy(sal = s).comHash() }
            dao.gravarAguas(c.gravar.map(::AguaEntidade)); dao.apagarAguas(c.apagarIds)
        }
        sonos?.let { lidos ->
            val c = conciliar(sonos(desde).first().doHealthConnect { it.origem }, lidos) { r, s -> r.copy(sal = s).comHash() }
            dao.gravarSonos(c.gravar.map(::SonoEntidade)); dao.apagarSonos(c.apagarIds)
        }
    }

    suspend fun atualizarAlertas(hoje: LocalDate = LocalDate.now(fuso)) {
        val perfil = perfil.first() ?: return
        val desde = hoje.minusDays(MotorAlertas.JANELA_DIAS)
        val candidatos = MotorAlertas.avaliar(
            perfil, alimentos(desde).first(), aguas(desde).first(), sonos(desde).first(), hoje,
        )
        val novos = MotorAlertas.somenteNovos(candidatos, alertas.first(), hoje)
        dao.gravarAlertas(novos.map(::AlertaEntidade))
    }

    // Backup

    suspend fun conteudoParaBackup() = ConteudoBackup(
        criadoEm = Instant.now().toEpochMilli(),
        perfil = perfil.first(),
        alimentos = alimentos().first(),
        aguas = aguas().first(),
        sonos = sonos().first(),
        favoritas = favoritas.first(),
        alertas = alertas.first(),
        consentimentos = consentimentos.first(),
    )

    /**
     * Junta o backup ao que já existe: registros com o mesmo identificador não se duplicam.
     * O perfil deste aparelho prevalece, para um backup antigo não religar alertas de quem
     * informou gestação ou outra situação de risco depois.
     */
    suspend fun restaurar(conteudo: ConteudoBackup) = banco.withTransaction {
        if (perfil.first() == null) conteudo.perfil?.let { salvarPerfil(it) }
        dao.gravarAlimentos(conteudo.alimentos.map(::AlimentoEntidade))
        dao.gravarAguas(conteudo.aguas.map(::AguaEntidade))
        dao.gravarSonos(conteudo.sonos.map(::SonoEntidade))
        dao.gravarFavoritas(conteudo.favoritas.map(::FavoritaEntidade))
        dao.gravarAlertas(conteudo.alertas.map(::AlertaEntidade))
        dao.gravarConsentimentos(conteudo.consentimentos.map(::ConsentimentoEntidade))
    }

    /** A chave derivada fica dentro do banco cifrado; a senha não é guardada em lugar nenhum. */
    suspend fun chaveBackup(): ChaveBackup? = dao.configuracao(CHAVE_BACKUP)?.split(':')?.let { (chave, sal, iteracoes) ->
        ChaveBackup(Base64.getDecoder().decode(chave), Base64.getDecoder().decode(sal), iteracoes.toInt())
    }

    suspend fun salvarChaveBackup(chave: ChaveBackup) {
        val codificador = Base64.getEncoder()
        val valor = "${codificador.encodeToString(chave.chave)}:${codificador.encodeToString(chave.sal)}:${chave.iteracoes}"
        dao.gravarConfiguracao(Configuracao(CHAVE_BACKUP, valor))
    }

    suspend fun esquecerBackup() {
        listOf(CHAVE_BACKUP, ARQUIVO_DRIVE, ULTIMO_BACKUP).forEach { dao.apagarConfiguracao(it) }
    }

    suspend fun arquivoDrive(): String? = dao.configuracao(ARQUIVO_DRIVE)
    suspend fun salvarArquivoDrive(id: String) = dao.gravarConfiguracao(Configuracao(ARQUIVO_DRIVE, id))
    suspend fun marcarBackupFeito() =
        dao.gravarConfiguracao(Configuracao(ULTIMO_BACKUP, Instant.now().toEpochMilli().toString()))

    private companion object {
        const val PERFIL = "perfil"
        const val CHAVE_BACKUP = "chave_backup"
        const val ARQUIVO_DRIVE = "arquivo_drive"
        const val ULTIMO_BACKUP = "ultimo_backup"
        const val HEALTH_CONNECT = "health_connect"
    }
}
