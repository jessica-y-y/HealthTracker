package io.github.jessicayy.healthtracker.nucleo

import io.github.jessicayy.healthtracker.nucleo.FaixaEtaria.*
import io.github.jessicayy.healthtracker.nucleo.SexoReferencia.FEMININO

enum class Sentido { ABAIXO, ACIMA }

/**
 * @property recomendacao valor mostrado para a pessoa
 * @property limiar valor a partir do qual a possibilidade é sinalizada
 */
data class Referencia(
    val recomendacao: Double,
    val limiar: Double,
    val sentido: Sentido,
    val fonte: String,
)

data class ReferenciaSono(
    val minimoHoras: Double,
    val maximoHoras: Double,
    val limiarAcimaHoras: Double,
    val fonte: String,
)

/**
 * Valores públicos de referência para adultos, fora de gestação e amamentação.
 *
 * Critério para sinalizar (mais tolerante que a recomendação, para reduzir alarme falso):
 * - Nutriente com necessidade média estimada (EAR): sinaliza abaixo da EAR. A própria
 *   publicação orienta não usar a recomendação (RDA) para avaliar o consumo de uma pessoa.
 * - Nutriente ou água só com ingestão adequada (AI): sinaliza abaixo de 75% da AI.
 *   Esta margem é uma escolha do produto e precisa de validação por nutricionista.
 */
object Referencias {
    const val MARGEM_AI = 0.75

    private const val DRI_MACRO =
        "Institute of Medicine (EUA), Dietary Reference Intakes: Energy, Carbohydrate, Fiber, Fat, Protein, 2005"
    private const val DRI_CALCIO =
        "Institute of Medicine (EUA), Dietary Reference Intakes: Calcium and Vitamin D, 2011"
    private const val DRI_FERRO =
        "Institute of Medicine (EUA), Dietary Reference Intakes: Vitamin A, Iron, Zinc e outros, 2001"
    private const val OMS_SODIO =
        "Organização Mundial da Saúde (OMS), Guideline: Sodium intake for adults and children, 2012"
    private const val EFSA_AGUA =
        "European Food Safety Authority (EFSA), Dietary Reference Values for water, 2010"
    private const val NSF_SONO =
        "National Sleep Foundation (EUA), recomendações de duração do sono, 2015"

    fun nutrientes(perfil: Perfil): Map<Nutriente, Referencia> {
        val mulher = perfil.sexo == FEMININO
        val aPartirDe51 = perfil.faixaEtaria in listOf(DE_51_A_64, DE_65_A_70, MAIS_DE_70)

        // Sem peso informado, usa os pesos de referência da própria publicação (57 e 70 kg).
        val peso = perfil.pesoKg ?: if (mulher) 57.0 else 70.0
        val fibra = when {
            mulher && aPartirDe51 -> 21.0
            mulher -> 25.0
            aPartirDe51 -> 30.0
            else -> 38.0
        }
        val (calcioRecomendado, calcioMedio) = when {
            perfil.faixaEtaria == MAIS_DE_70 -> 1200.0 to 1000.0
            mulher && aPartirDe51 -> 1200.0 to 1000.0
            else -> 1000.0 to 800.0
        }
        val (ferroRecomendado, ferroMedio) = when {
            !mulher -> 8.0 to 6.0
            aPartirDe51 -> 8.0 to 5.0
            else -> 18.0 to 8.1
        }

        return mapOf(
            Nutriente.PROTEINA to Referencia(0.80 * peso, 0.66 * peso, Sentido.ABAIXO, DRI_MACRO),
            Nutriente.FIBRA to Referencia(fibra, fibra * MARGEM_AI, Sentido.ABAIXO, DRI_MACRO),
            Nutriente.CALCIO to Referencia(calcioRecomendado, calcioMedio, Sentido.ABAIXO, DRI_CALCIO),
            Nutriente.FERRO to Referencia(ferroRecomendado, ferroMedio, Sentido.ABAIXO, DRI_FERRO),
            Nutriente.SODIO to Referencia(2000.0, 2000.0, Sentido.ACIMA, OMS_SODIO),
        )
    }

    /** Água vinda de bebidas: 80% da água total (2,0 L para mulheres e 2,5 L para homens). */
    fun aguaMl(perfil: Perfil): Referencia {
        val bebidas = if (perfil.sexo == FEMININO) 1600.0 else 2000.0
        return Referencia(bebidas, bebidas * MARGEM_AI, Sentido.ABAIXO, EFSA_AGUA)
    }

    fun sono(perfil: Perfil): ReferenciaSono = when (perfil.faixaEtaria) {
        DE_18_A_25 -> ReferenciaSono(7.0, 9.0, 11.0, NSF_SONO)
        DE_26_A_30, DE_31_A_50, DE_51_A_64 -> ReferenciaSono(7.0, 9.0, 10.0, NSF_SONO)
        DE_65_A_70, MAIS_DE_70 -> ReferenciaSono(7.0, 8.0, 9.0, NSF_SONO)
    }
}
