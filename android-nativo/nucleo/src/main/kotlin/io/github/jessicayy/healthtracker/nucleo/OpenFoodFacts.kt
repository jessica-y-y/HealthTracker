package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Leitura da resposta da API (interface de programação) da Open Food Facts.
 * Dados sob licença ODbL (Open Database License), que exige citar a fonte.
 */
object OpenFoodFacts {
    private const val CAMPOS =
        "code,product_name,product_name_pt,brands,nutriments,serving_quantity,serving_quantity_unit"

    /** Aceita apenas EAN/UPC (números de 8 a 14 dígitos), o que também impede injeção na URL. */
    fun codigoValido(codigo: String) = codigo.matches(Regex("\\d{8,14}"))

    fun url(codigo: String): String {
        require(codigoValido(codigo)) { "Código de barras inválido" }
        return "https://world.openfoodfacts.org/api/v2/product/$codigo.json?fields=$CAMPOS"
    }

    /** Devolve nulo quando o produto não existe ou não tem nenhum nutriente útil. */
    fun ler(codigo: String, resposta: String): AlimentoBase? {
        val raiz = Json.parseToJsonElement(resposta).jsonObject
        val produto = raiz["product"] as? JsonObject ?: return null
        val nutrientes = produto["nutriments"] as? JsonObject ?: return null

        // Na API, os valores _100g de minerais vêm em gramas; aqui usamos miligramas.
        val por100g = buildMap {
            fun ler(nutriente: Nutriente, campo: String, fator: Double = 1.0) {
                nutrientes.decimal(campo)?.takeIf { it >= 0 }?.let { put(nutriente, it * fator) }
            }
            ler(Nutriente.ENERGIA, "energy-kcal_100g")
            ler(Nutriente.PROTEINA, "proteins_100g")
            ler(Nutriente.CARBOIDRATO, "carbohydrates_100g")
            ler(Nutriente.GORDURA, "fat_100g")
            ler(Nutriente.FIBRA, "fiber_100g")
            ler(Nutriente.CALCIO, "calcium_100g", 1000.0)
            ler(Nutriente.FERRO, "iron_100g", 1000.0)
            ler(Nutriente.SODIO, "sodium_100g", 1000.0)
        }
        if (por100g.isEmpty()) return null

        val nome = listOf("product_name_pt", "product_name")
            .firstNotNullOfOrNull { produto.texto(it) } ?: "Produto $codigo"
        val marca = produto.texto("brands")?.substringBefore(',')?.trim()
        val unidade = produto.texto("serving_quantity_unit")
        return AlimentoBase(
            chave = "off:$codigo",
            nome = if (marca == null) nome else "$nome ($marca)",
            categoria = "Produto embalado",
            por100g = por100g,
            origem = Origem.OPEN_FOOD_FACTS,
            porcaoGramas = produto.decimal("serving_quantity")
                ?.takeIf { it > 0 && (unidade == null || unidade == "g" || unidade == "ml") },
        )
    }

    private fun JsonObject.texto(campo: String): String? =
        (this[campo] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.decimal(campo: String): Double? =
        (this[campo] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
}
