package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer

/**
 * Tabela Brasileira de Composição de Alimentos (TACO), 4ª edição, NEPA/Unicamp, 2011.
 * Valores por 100 g de parte comestível. Nutriente ausente significa "sem dado na tabela".
 */
object BaseTaco {
    @Serializable
    private data class Arquivo(val fonte: String, val alimentos: List<Item>)

    @Serializable
    private data class Item(
        val id: Int,
        val nome: String,
        val categoria: String,
        val n: Map<Nutriente, Double>,
    )

    fun ler(json: String): List<AlimentoBase> =
        Json.decodeFromString(Arquivo.serializer(), json).alimentos.map {
            AlimentoBase("taco:${it.id}", it.nome, it.categoria, it.n, Origem.TACO)
        }

    val alimentos: List<AlimentoBase> by lazy {
        val recurso = BaseTaco::class.java.getResourceAsStream("/taco.json")
        recurso?.bufferedReader()?.use { ler(it.readText()) }.orEmpty()
    }
}

/** Busca por nome sem depender de acento, maiúscula ou ordem das palavras. */
class BuscaAlimentos(alimentos: List<AlimentoBase>) {
    private val indice = alimentos.map { it to normalizar(it.nome) }

    fun buscar(consulta: String, limite: Int = 30): List<AlimentoBase> {
        val termos = normalizar(consulta).split(' ').filter { it.isNotBlank() && it !in LIGACAO }
        if (termos.isEmpty()) return emptyList()
        return indice
            .filter { (_, nome) -> termos.all { termo -> nome.split(' ').any { it.startsWith(termo) } } }
            .sortedWith(
                compareBy(
                    // Primeiro o que começa com o termo buscado; depois o que já está pronto para comer.
                    { (_, nome) -> if (nome.startsWith(termos.first())) 0 else 1 },
                    { (_, nome) -> if (nome.split(' ').any { it in CRU }) 1 else 0 },
                    { (_, nome) -> nome.length },
                ),
            )
            .take(limite)
            .map { it.first }
    }

    companion object {
        private val LIGACAO = setOf("de", "da", "do", "das", "dos", "com", "e")
        private val CRU = setOf("cru", "crua")

        fun normalizar(texto: String): String =
            Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
    }
}
