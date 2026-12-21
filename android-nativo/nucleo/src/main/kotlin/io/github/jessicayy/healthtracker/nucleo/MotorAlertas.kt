package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.Serializable
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

@Serializable
data class Alerta(
    val id: String,
    /** Assunto e sentido, por exemplo FIBRA_ABAIXO. Evita repetir o mesmo aviso todo dia. */
    val tipo: String,
    val geradoEm: String,
    val titulo: String,
    val texto: String,
    val diasConsiderados: Int,
    val fonte: String,
)

/**
 * Gera avisos de possibilidade a partir da média dos 7 dias completos anteriores a hoje.
 *
 * Nunca afirma doença, deficiência ou diagnóstico: compara uma média registrada com um valor
 * público de referência e indica procurar profissional habilitado.
 */
object MotorAlertas {
    const val JANELA_DIAS = 7L
    const val MINIMO_DIAS = 5

    /** Um dia só conta para alimentação se tiver ao menos duas refeições diferentes. */
    const val MINIMO_REFEICOES_NO_DIA = 2
    const val MINIMO_REGISTROS_AGUA_NO_DIA = 2

    /** Menos que isso costuma ser cochilo ou relógio fora do pulso, não uma noite. */
    const val MINIMO_HORAS_SONO_NO_DIA = 2.0

    /** Fração mínima de alimentos com dado do nutriente para poder dizer que ele está baixo. */
    const val COBERTURA_MINIMA = 0.8

    const val ORIENTACAO =
        "Este aviso não é um diagnóstico. Ele depende do que foi registrado e pode não refletir " +
            "a sua rotina completa. Para avaliar a sua situação, procure um profissional de saúde habilitado."

    fun avaliar(
        perfil: Perfil,
        alimentos: List<RegistroAlimento>,
        aguas: List<RegistroAgua>,
        sonos: List<RegistroSono>,
        hoje: LocalDate,
    ): List<Alerta> {
        if (!perfil.dentroDoPublico) return emptyList()
        val inicio = hoje.minusDays(JANELA_DIAS)
        fun naJanela(r: Registro) = LocalDate.parse(r.dia).let { it >= inicio && it < hoje }

        return avaliarAlimentacao(perfil, alimentos.filter(::naJanela), hoje) +
            listOfNotNull(
                avaliarAgua(perfil, aguas.filter(::naJanela), hoje),
                avaliarSono(perfil, sonos.filter(::naJanela), hoje),
            )
    }

    /** Descarta avisos do mesmo tipo já mostrados nos últimos 7 dias. */
    fun somenteNovos(candidatos: List<Alerta>, anteriores: List<Alerta>, hoje: LocalDate): List<Alerta> {
        val recentes = anteriores
            .filter { LocalDate.parse(it.geradoEm) > hoje.minusDays(JANELA_DIAS) }
            .map { it.tipo }.toSet()
        return candidatos.filter { it.tipo !in recentes }
    }

    private fun avaliarAlimentacao(
        perfil: Perfil,
        registros: List<RegistroAlimento>,
        hoje: LocalDate,
    ): List<Alerta> {
        val dias = registros.groupBy { it.dia }
            .filterValues { doDia -> doDia.map { it.refeicao }.distinct().size >= MINIMO_REFEICOES_NO_DIA }
        if (dias.size < MINIMO_DIAS) return emptyList()
        val considerados = dias.values.flatten()

        return Referencias.nutrientes(perfil).mapNotNull { (nutriente, referencia) ->
            val comDado = considerados.count { nutriente in it.nutrientes }
            val media = considerados.sumOf { it.nutrientes[nutriente] ?: 0.0 } / dias.size
            val sinaliza = when (referencia.sentido) {
                // Dado faltando reduz a soma; sem cobertura não dá para afirmar que está baixo.
                Sentido.ABAIXO ->
                    comDado >= considerados.size * COBERTURA_MINIMA && media < referencia.limiar
                // Para excesso, a soma parcial já basta: o valor real só pode ser maior.
                Sentido.ACIMA -> media > referencia.limiar
            }
            if (!sinaliza) return@mapNotNull null

            val rotulo = nutriente.rotulo.lowercase(PT_BR)
            val observacao = if (nutriente == Nutriente.SODIO) {
                " O cálculo não inclui o sal adicionado no preparo."
            } else {
                ""
            }
            criar(
                assunto = nutriente.name,
                nome = rotulo,
                sentido = referencia.sentido,
                media = "${numero(media)} ${nutriente.unidade}",
                recomendacao = when (referencia.sentido) {
                    Sentido.ABAIXO -> "${numero(referencia.recomendacao)} ${nutriente.unidade} por dia"
                    Sentido.ACIMA -> "até ${numero(referencia.recomendacao)} ${nutriente.unidade} por dia"
                },
                observacao = observacao,
                dias = dias.size,
                fonte = "${referencia.fonte}. Composição dos alimentos: TACO 4ª edição " +
                    "(NEPA/Unicamp, 2011), rótulos na Open Food Facts e Health Connect",
                hoje = hoje,
            )
        }
    }

    private fun avaliarAgua(perfil: Perfil, registros: List<RegistroAgua>, hoje: LocalDate): Alerta? {
        val dias = registros.groupBy { it.dia }.filterValues { it.size >= MINIMO_REGISTROS_AGUA_NO_DIA }
        if (dias.size < MINIMO_DIAS) return null
        val media = dias.values.flatten().sumOf { it.ml } / dias.size.toDouble()
        val referencia = Referencias.aguaMl(perfil)
        if (media >= referencia.limiar) return null
        return criar(
            assunto = "AGUA", nome = "consumo de água", sentido = Sentido.ABAIXO,
            media = "${numero(media / 1000)} L",
            recomendacao = "cerca de ${numero(referencia.recomendacao / 1000)} L por dia em bebidas",
            dias = dias.size, fonte = referencia.fonte, hoje = hoje,
        )
    }

    private fun avaliarSono(perfil: Perfil, registros: List<RegistroSono>, hoje: LocalDate): Alerta? {
        val horasPorDia = registros.groupBy { it.dia }
            .mapValues { (_, doDia) -> minutosSemSobreposicao(doDia) / 60.0 }
            .filterValues { it >= MINIMO_HORAS_SONO_NO_DIA }
        if (horasPorDia.size < MINIMO_DIAS) return null
        val media = horasPorDia.values.average()
        val referencia = Referencias.sono(perfil)
        val sentido = when {
            media < referencia.minimoHoras -> Sentido.ABAIXO
            media > referencia.limiarAcimaHoras -> Sentido.ACIMA
            else -> return null
        }
        return criar(
            assunto = "SONO", nome = "tempo de sono", sentido = sentido,
            media = duracao(media),
            recomendacao = "de ${numero(referencia.minimoHoras)} a ${numero(referencia.maximoHoras)} horas por noite",
            dias = horasPorDia.size, fonte = referencia.fonte, hoje = hoje,
        )
    }

    /**
     * Relógio e celular podem registrar a mesma noite. Entre sessões que se sobrepõem,
     * fica só a mais longa, para não contar o mesmo sono duas vezes.
     */
    fun minutosSemSobreposicao(sessoes: List<RegistroSono>): Long {
        var total = 0L
        var fimDoGrupo = Long.MIN_VALUE
        var maiorDoGrupo = 0L
        for (sessao in sessoes.sortedBy { it.inicio }) {
            if (sessao.inicio >= fimDoGrupo) {
                total += maiorDoGrupo
                maiorDoGrupo = 0
            }
            maiorDoGrupo = maxOf(maiorDoGrupo, sessao.minutosDormidos)
            fimDoGrupo = maxOf(fimDoGrupo, sessao.fim)
        }
        return total + maiorDoGrupo
    }

    private fun criar(
        assunto: String,
        nome: String,
        sentido: Sentido,
        media: String,
        recomendacao: String,
        observacao: String = "",
        dias: Int,
        fonte: String,
        hoje: LocalDate,
    ): Alerta {
        val lado = if (sentido == Sentido.ABAIXO) "abaixo" else "acima"
        return Alerta(
            id = "$hoje-$assunto",
            tipo = "${assunto}_${sentido.name}",
            geradoEm = hoje.toString(),
            titulo = "Possibilidade de $nome $lado da referência",
            texto = "Nos últimos $JANELA_DIAS dias, com $dias dias de registro suficiente, a sua média " +
                "foi de $media por dia. A referência para o seu perfil é $recomendacao.$observacao",
            diasConsiderados = dias,
            fonte = fonte,
        )
    }
}

val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

/** Número em formato brasileiro, sem casas quando for grande. */
fun numero(valor: Double): String = NumberFormat.getNumberInstance(PT_BR).apply {
    maximumFractionDigits = if (valor >= 100) 0 else 1
    roundingMode = RoundingMode.HALF_UP
}.format(valor)

fun contar(quantidade: Int, singular: String, plural: String): String =
    "$quantidade ${if (quantidade == 1) singular else plural}"

fun duracao(horas: Double): String {
    val minutos = Math.round(horas * 60)
    return "${minutos / 60} h ${"%02d".format(minutos % 60)} min"
}
