package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class ConteudoBackup(
    val versao: Int = 1,
    val criadoEm: Long,
    val perfil: Perfil?,
    val alimentos: List<RegistroAlimento>,
    val aguas: List<RegistroAgua>,
    val sonos: List<RegistroSono>,
    val favoritas: List<RefeicaoFavorita>,
    val alertas: List<Alerta>,
    val consentimentos: List<EventoConsentimento>,
) {
    /** Registros cujo conteúdo não bate mais com o hash gravado. */
    fun registrosAlterados(): Int =
        (alimentos + aguas + sonos).count { !HashRegistro.confere(it) }
}

/** Chave derivada da senha. A senha em si nunca é guardada. */
class ChaveBackup(val chave: ByteArray, val sal: ByteArray, val iteracoes: Int)

sealed class ErroBackup(mensagem: String) : Exception(mensagem) {
    class ArquivoInvalido : ErroBackup("O arquivo não é um backup do HealthTracker ou está incompleto.")
    class SenhaIncorretaOuArquivoAlterado :
        ErroBackup("Não foi possível abrir o backup: senha incorreta ou arquivo alterado.")
}

/**
 * Cifra o backup no aparelho, antes de qualquer envio.
 *
 * Formato: "HTBK" | versão (1) | iterações (4) | sal (16) | nonce (12) | AES-256-GCM.
 * O cabeçalho entra como dado autenticado: qualquer alteração nele invalida o arquivo.
 * As iterações ficam no arquivo para poderem aumentar no futuro sem perder backups antigos.
 */
object CifraBackup {
    const val ITERACOES = 600_000
    const val TAMANHO_MINIMO_SENHA = 12
    private const val ITERACOES_MAXIMO = 5_000_000
    private const val VERSAO: Byte = 1
    private const val TAMANHO_SAL = 16
    private const val TAMANHO_NONCE = 12
    private const val TAMANHO_CABECALHO = 4 + 1 + 4 + TAMANHO_SAL + TAMANHO_NONCE
    private const val TAMANHO_MAXIMO = 64 * 1024 * 1024
    private val MAGICO = "HTBK".toByteArray()
    private val aleatorio = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun derivarChave(
        senha: CharArray,
        sal: ByteArray = ByteArray(TAMANHO_SAL).also(aleatorio::nextBytes),
        iteracoes: Int = ITERACOES,
    ): ChaveBackup {
        val especificacao = PBEKeySpec(senha, sal, iteracoes, 256)
        try {
            val chave = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(especificacao).encoded
            return ChaveBackup(chave, sal, iteracoes)
        } finally {
            especificacao.clearPassword()
        }
    }

    fun cifrar(conteudo: ConteudoBackup, chave: ChaveBackup): ByteArray {
        val nonce = ByteArray(TAMANHO_NONCE).also(aleatorio::nextBytes)
        val cabecalho = ByteBuffer.allocate(TAMANHO_CABECALHO)
            .put(MAGICO).put(VERSAO).putInt(chave.iteracoes).put(chave.sal).put(nonce).array()
        val claro = comprimir(json.encodeToString(ConteudoBackup.serializer(), conteudo).toByteArray())
        val cifra = Cipher.getInstance("AES/GCM/NoPadding")
        cifra.init(Cipher.ENCRYPT_MODE, SecretKeySpec(chave.chave, "AES"), GCMParameterSpec(128, nonce))
        cifra.updateAAD(cabecalho)
        return cabecalho + cifra.doFinal(claro)
    }

    /** Devolve também a chave, para que o próximo backup não precise pedir a senha de novo. */
    fun decifrar(arquivo: ByteArray, senha: CharArray): Pair<ConteudoBackup, ChaveBackup> {
        if (arquivo.size <= TAMANHO_CABECALHO) throw ErroBackup.ArquivoInvalido()
        val leitor = ByteBuffer.wrap(arquivo)
        val magico = ByteArray(4).also(leitor::get)
        val versao = leitor.get()
        val iteracoes = leitor.int
        val sal = ByteArray(TAMANHO_SAL).also(leitor::get)
        val nonce = ByteArray(TAMANHO_NONCE).also(leitor::get)
        // O limite evita que um arquivo malicioso trave o aparelho com iterações demais.
        if (!magico.contentEquals(MAGICO) || versao != VERSAO || iteracoes !in 1..ITERACOES_MAXIMO) {
            throw ErroBackup.ArquivoInvalido()
        }
        val chave = derivarChave(senha, sal, iteracoes)
        val claro = try {
            val cifra = Cipher.getInstance("AES/GCM/NoPadding")
            cifra.init(Cipher.DECRYPT_MODE, SecretKeySpec(chave.chave, "AES"), GCMParameterSpec(128, nonce))
            cifra.updateAAD(arquivo, 0, TAMANHO_CABECALHO)
            cifra.doFinal(arquivo, TAMANHO_CABECALHO, arquivo.size - TAMANHO_CABECALHO)
        } catch (_: GeneralSecurityException) {
            throw ErroBackup.SenhaIncorretaOuArquivoAlterado()
        }
        val conteudo = try {
            json.decodeFromString(ConteudoBackup.serializer(), descomprimir(claro).decodeToString())
        } catch (_: IllegalArgumentException) {
            throw ErroBackup.ArquivoInvalido()
        }
        return conteudo to chave
    }

    private fun comprimir(dados: ByteArray): ByteArray =
        ByteArrayOutputStream().also { saida -> GZIPOutputStream(saida).use { it.write(dados) } }.toByteArray()

    private fun descomprimir(dados: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(dados)).use { entrada ->
            entrada.lerAte(TAMANHO_MAXIMO)
        }
}

/**
 * Lê tudo, recusando conteúdo acima do limite para não esgotar a memória.
 * Substitui InputStream.readNBytes, que só existe a partir do Android 13.
 */
fun InputStream.lerAte(limite: Int): ByteArray {
    val saida = ByteArrayOutputStream()
    val bloco = ByteArray(16 * 1024)
    while (true) {
        val lidos = read(bloco)
        if (lidos < 0) return saida.toByteArray()
        if (saida.size() + lidos > limite) throw ErroBackup.ArquivoInvalido()
        saida.write(bloco, 0, lidos)
    }
}
