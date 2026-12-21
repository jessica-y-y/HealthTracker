package io.github.jessicayy.healthtracker.nucleo

class Conciliacao<T>(val gravar: List<T>, val apagarIds: List<String>)

/**
 * Compara o que está gravado com o que o Health Connect devolveu para o mesmo período.
 *
 * Reaproveita o sal de quem já existe: sem isso, cada sincronização geraria um hash novo
 * para o mesmo conteúdo e a prova de integridade perderia o sentido.
 * O que sumiu da origem é apagado aqui também.
 */
fun <T : Registro> conciliar(existentes: List<T>, lidos: List<T>, comSal: (T, String) -> T): Conciliacao<T> {
    val porId = existentes.associateBy { it.id }
    val finais = lidos.map { lido -> porId[lido.id]?.let { comSal(lido, it.sal) } ?: lido }
    val idsLidos = lidos.map { it.id }.toSet()
    return Conciliacao(
        gravar = finais.filter { it != porId[it.id] },
        apagarIds = existentes.map { it.id }.filter { it !in idsLidos },
    )
}
