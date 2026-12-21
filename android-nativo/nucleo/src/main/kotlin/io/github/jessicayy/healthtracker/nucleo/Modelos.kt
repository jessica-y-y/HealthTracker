package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.Serializable

/**
 * Faixas etárias do perfil.
 *
 * Guardamos a faixa, e não a data de nascimento, para coletar o mínimo necessário (LGPD).
 * Os cortes existem para que cada faixa caia em uma única linha das duas referências usadas:
 * nutrientes (cortes em 31, 51 e 71 anos) e sono (cortes em 26 e 65 anos).
 *
 * Aproximação conhecida: a tabela de nutrientes para adultos começa aos 19 anos.
 * Pessoas de 18 anos usam a linha de 19 a 30.
 */
@Serializable
enum class FaixaEtaria(val rotulo: String) {
    DE_18_A_25("18 a 25 anos"),
    DE_26_A_30("26 a 30 anos"),
    DE_31_A_50("31 a 50 anos"),
    DE_51_A_64("51 a 64 anos"),
    DE_65_A_70("65 a 70 anos"),
    MAIS_DE_70("71 anos ou mais"),
}

/** Usado somente para escolher a linha da tabela de referência. */
@Serializable
enum class SexoReferencia(val rotulo: String) {
    FEMININO("Feminino"),
    MASCULINO("Masculino"),
}

@Serializable
data class Perfil(
    val faixaEtaria: FaixaEtaria,
    val sexo: SexoReferencia,
    val pesoKg: Double? = null,
    /**
     * Falso quando a pessoa informa gestação, amamentação ou condição de risco.
     * O motivo nunca é perguntado nem guardado. Com valor falso não há alertas.
     */
    val dentroDoPublico: Boolean = true,
)

@Serializable
enum class Nutriente(val rotulo: String, val unidade: String) {
    ENERGIA("Energia", "kcal"),
    PROTEINA("Proteína", "g"),
    CARBOIDRATO("Carboidrato", "g"),
    GORDURA("Gordura", "g"),
    FIBRA("Fibra alimentar", "g"),
    CALCIO("Cálcio", "mg"),
    FERRO("Ferro", "mg"),
    SODIO("Sódio", "mg"),
}

@Serializable
enum class TipoRefeicao(val rotulo: String) {
    CAFE_DA_MANHA("Café da manhã"),
    ALMOCO("Almoço"),
    LANCHE("Lanche"),
    JANTAR("Jantar");

    companion object {
        /** Sugere a refeição pela hora, para a pessoa não precisar escolher. */
        fun pelaHora(hora: Int): TipoRefeicao = when (hora) {
            in 4..10 -> CAFE_DA_MANHA
            in 11..14 -> ALMOCO
            in 15..17 -> LANCHE
            in 18..22 -> JANTAR
            else -> LANCHE
        }
    }
}

@Serializable
enum class Origem(val rotulo: String) {
    MANUAL("Digitado"),
    TACO("Tabela TACO"),
    OPEN_FOOD_FACTS("Open Food Facts"),
    HEALTH_CONNECT("Health Connect"),
}

/** Contrato comum aos registros: tudo o que é registrado tem dia, sal e hash. */
interface Registro {
    val id: String

    /** Dia local no formato ISO (2026-12-21), fixado no momento do registro. */
    val dia: String
    val sal: String
    val hash: String
}

/**
 * Um alimento consumido. Os nutrientes já são o total da porção.
 * Nutriente ausente do mapa significa "sem dado", que é diferente de zero.
 */
@Serializable
data class RegistroAlimento(
    override val id: String,
    val instante: Long,
    override val dia: String,
    val refeicao: TipoRefeicao,
    val nome: String,
    val gramas: Double?,
    val nutrientes: Map<Nutriente, Double>,
    val origem: Origem,
    val referenciaOrigem: String? = null,
    override val sal: String,
    override val hash: String = "",
) : Registro

@Serializable
data class RegistroAgua(
    override val id: String,
    val instante: Long,
    override val dia: String,
    val ml: Int,
    val origem: Origem,
    val referenciaOrigem: String? = null,
    override val sal: String,
    override val hash: String = "",
) : Registro

/** O dia do sono é o dia em que a pessoa acordou. */
@Serializable
data class RegistroSono(
    override val id: String,
    val inicio: Long,
    val fim: Long,
    val minutosAcordado: Int = 0,
    override val dia: String,
    val origem: Origem,
    val referenciaOrigem: String? = null,
    override val sal: String,
    override val hash: String = "",
) : Registro {
    val minutosDormidos: Long get() = ((fim - inicio) / 60_000 - minutosAcordado).coerceAtLeast(0)
}

/** Alimento pronto para ser escolhido, com nutrientes por 100 g. */
@Serializable
data class AlimentoBase(
    val chave: String,
    val nome: String,
    val categoria: String = "",
    val por100g: Map<Nutriente, Double>,
    val origem: Origem,
    /** Porção informada no rótulo, quando existir. */
    val porcaoGramas: Double? = null,
) {
    fun nutrientesPara(gramas: Double): Map<Nutriente, Double> =
        por100g.mapValues { (_, valor) -> valor * gramas / 100.0 }
}

/** Item de uma refeição favorita, suficiente para registrar de novo com um toque. */
@Serializable
data class ItemRefeicao(
    val nome: String,
    val gramas: Double?,
    val nutrientes: Map<Nutriente, Double>,
    val origem: Origem,
    val referenciaOrigem: String? = null,
)

@Serializable
data class RefeicaoFavorita(val id: String, val nome: String, val itens: List<ItemRefeicao>)

@Serializable
enum class FinalidadeConsentimento(val rotulo: String) {
    REGISTRO_DE_SAUDE("Guardar registros de saúde no aparelho"),
    HEALTH_CONNECT("Ler sono, hidratação e nutrição do Health Connect"),
    CONSULTA_DE_PRODUTO("Consultar código de barras na Open Food Facts"),
    BACKUP("Guardar backup cifrado fora do aparelho"),
    COMPARTILHAMENTO("Gerar arquivo para compartilhar"),
}

@Serializable
enum class AcaoConsentimento(val rotulo: String) { CONCEDIDO("Concedido"), REVOGADO("Revogado"), USADO("Realizado") }

/** Linha do histórico de consentimentos e compartilhamentos. Só se acrescenta, nunca se edita. */
@Serializable
data class EventoConsentimento(
    val id: String,
    val instante: Long,
    val finalidade: FinalidadeConsentimento,
    val acao: AcaoConsentimento,
    val versaoTexto: String,
    val detalhe: String = "",
)
