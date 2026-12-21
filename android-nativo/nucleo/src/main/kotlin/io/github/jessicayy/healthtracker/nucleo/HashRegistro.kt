package io.github.jessicayy.healthtracker.nucleo

import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Hash de integridade de cada registro, no formato 0x + 64 hexadecimais (bytes32 do Solidity),
 * o mesmo que o contrato da primeira versão recebe.
 *
 * Por que existe um sal aleatório por registro: "água, 200 ml, 10h" tem pouquíssimas
 * combinações. Sem o sal, quem visse o hash em uma blockchain pública descobriria o
 * conteúdo por tentativa. Com o sal guardado só no aparelho, isso deixa de ser viável.
 */
object HashRegistro {
    private const val VERSAO = "ht1"
    private val aleatorio = SecureRandom()

    fun novoSal(): String = ByteArray(16).also(aleatorio::nextBytes).emHex()

    fun calcular(registro: Registro): String {
        val campos: List<Pair<String, String>> = when (registro) {
            is RegistroAlimento -> listOf(
                "tipo" to "alimento",
                "instante" to registro.instante.toString(),
                "refeicao" to registro.refeicao.name,
                "nome" to registro.nome,
                "gramas" to (registro.gramas?.canonico() ?: ""),
                "origem" to registro.origem.name,
                "referencia" to (registro.referenciaOrigem ?: ""),
            ) + registro.nutrientes.entries
                .sortedBy { it.key.name }
                .map { "nutriente.${it.key.name}" to it.value.canonico() }

            is RegistroAgua -> listOf(
                "tipo" to "agua",
                "instante" to registro.instante.toString(),
                "ml" to registro.ml.toString(),
                "origem" to registro.origem.name,
                "referencia" to (registro.referenciaOrigem ?: ""),
            )

            is RegistroSono -> listOf(
                "tipo" to "sono",
                "inicio" to registro.inicio.toString(),
                "fim" to registro.fim.toString(),
                "minutosAcordado" to registro.minutosAcordado.toString(),
                "origem" to registro.origem.name,
                "referencia" to (registro.referenciaOrigem ?: ""),
            )

            else -> error("Tipo de registro sem formato de hash definido")
        }
        val comuns = listOf("id" to registro.id, "dia" to registro.dia, "sal" to registro.sal)

        // O tamanho antes de cada valor impede que textos diferentes gerem a mesma sequência.
        val canonico = buildString {
            append(VERSAO).append('\n')
            (comuns + campos).forEach { (chave, valor) ->
                append(chave).append('=').append(valor.toByteArray().size).append(':').append(valor).append('\n')
            }
        }
        return "0x" + MessageDigest.getInstance("SHA-256").digest(canonico.toByteArray()).emHex()
    }

    fun confere(registro: Registro): Boolean = registro.hash == calcular(registro)

    private fun Double.canonico(): String =
        BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()

    private fun ByteArray.emHex(): String = joinToString("") { "%02x".format(it) }
}

fun RegistroAlimento.comHash() = copy(hash = HashRegistro.calcular(this))
fun RegistroAgua.comHash() = copy(hash = HashRegistro.calcular(this))
fun RegistroSono.comHash() = copy(hash = HashRegistro.calcular(this))
