package io.github.jessicayy.healthtracker.nucleo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Categoria(val rotulo: String) { ALIMENTACAO("Alimentação"), AGUA("Água"), SONO("Sono") }

/** O que a pessoa escolheu compartilhar. Nada fora disto entra no arquivo. */
data class Selecao(val categorias: Set<Categoria>, val inicio: LocalDate, val fim: LocalDate) {
    fun inclui(registro: Registro): Boolean = LocalDate.parse(registro.dia).let { it in inicio..fim }
    fun descricao(): String =
        categorias.sorted().joinToString { it.rotulo } + ", de ${inicio.formatoBr()} a ${fim.formatoBr()}"
}

data class Secao(val titulo: String, val resumo: List<String>, val linhas: List<String>)

class DadosCompartilhados(
    val selecao: Selecao,
    alimentos: List<RegistroAlimento>,
    aguas: List<RegistroAgua>,
    sonos: List<RegistroSono>,
    private val fuso: ZoneId,
) {
    private val alimentos = alimentos.filter { Categoria.ALIMENTACAO in selecao.categorias && selecao.inclui(it) }
        .sortedBy { it.instante }
    private val aguas = aguas.filter { Categoria.AGUA in selecao.categorias && selecao.inclui(it) }
        .sortedBy { it.instante }
    private val sonos = sonos.filter { Categoria.SONO in selecao.categorias && selecao.inclui(it) }
        .sortedBy { it.inicio }

    val vazio: Boolean get() = alimentos.isEmpty() && aguas.isEmpty() && sonos.isEmpty()

    /** Conteúdo legível, usado na prévia na tela e no PDF. */
    fun secoes(): List<Secao> = buildList {
        if (alimentos.isNotEmpty()) {
            val dias = alimentos.groupBy { it.dia }
            add(
                Secao(
                    "Alimentação",
                    listOf("Média por dia com registro (${contar(dias.size, "dia", "dias")}):") + Nutriente.entries.mapNotNull { n ->
                        if (alimentos.none { n in it.nutrientes }) return@mapNotNull null
                        val semDado = alimentos.count { n !in it.nutrientes }
                        val aviso = if (semDado > 0) " (no mínimo; ${contar(semDado, "item", "itens")} sem este dado)" else ""
                        val media = alimentos.sumOf { it.nutrientes[n] ?: 0.0 } / dias.size
                        "${n.rotulo}: ${numero(media)} ${n.unidade}$aviso"
                    },
                    alimentos.map { r ->
                        val porcao = r.gramas?.let { ", ${numero(it)} g" }.orEmpty()
                        "${r.instante.dataHora()}  ${r.refeicao.rotulo}: ${r.nome}$porcao"
                    },
                ),
            )
        }
        if (aguas.isNotEmpty()) {
            val dias = aguas.groupBy { it.dia }
            add(
                Secao(
                    "Água",
                    listOf("Média por dia com registro (${contar(dias.size, "dia", "dias")}): ${numero(aguas.sumOf { it.ml } / 1000.0 / dias.size)} L"),
                    dias.toSortedMap().map { (dia, r) ->
                        "${LocalDate.parse(dia).formatoBr()}  ${numero(r.sumOf { it.ml } / 1000.0)} L"
                    },
                ),
            )
        }
        if (sonos.isNotEmpty()) {
            val porDia = sonos.groupBy { it.dia }.toSortedMap()
                .mapValues { MotorAlertas.minutosSemSobreposicao(it.value) / 60.0 }
            add(
                Secao(
                    "Sono",
                    listOf("Média por dia com registro (${contar(porDia.size, "dia", "dias")}): ${duracao(porDia.values.average())}"),
                    porDia.map { (dia, horas) -> "${LocalDate.parse(dia).formatoBr()}  ${duracao(horas)}" },
                ),
            )
        }
    }

    /**
     * Planilha CSV (valores separados por ponto e vírgula, padrão brasileiro),
     * com o sal e o hash de cada registro para permitir conferir a integridade.
     */
    fun csv(): String = buildString {
        val nutrientes = Nutriente.entries
        val colunas = listOf("categoria", "dia", "inicio", "fim", "descricao", "quantidade", "unidade") +
            nutrientes.map { "${it.name.lowercase()}_${it.unidade}" } + listOf("origem", "id", "sal", "hash")
        linha(colunas)
        val semNutrientes = nutrientes.map { "" }
        alimentos.forEach { r ->
            linha(
                listOf("alimentacao", r.dia, r.instante.dataHora(), "", "${r.refeicao.rotulo}: ${r.nome}",
                    r.gramas.decimal(), "g") + nutrientes.map { r.nutrientes[it].decimal() } +
                    listOf(r.origem.rotulo, r.id, r.sal, r.hash),
            )
        }
        aguas.forEach { r ->
            linha(
                listOf("agua", r.dia, r.instante.dataHora(), "", "Água", r.ml.toString(), "ml") +
                    semNutrientes + listOf(r.origem.rotulo, r.id, r.sal, r.hash),
            )
        }
        sonos.forEach { r ->
            linha(
                listOf("sono", r.dia, r.inicio.dataHora(), r.fim.dataHora(), "Sono", r.minutosDormidos.toString(), "min") +
                    semNutrientes + listOf(r.origem.rotulo, r.id, r.sal, r.hash),
            )
        }
    }

    private fun StringBuilder.linha(celulas: List<String>) {
        celulas.joinTo(this, ";") { celula ->
            // O apóstrofo impede que a planilha interprete um nome de alimento como fórmula.
            val seguro = if (celula.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$celula" else celula
            if (seguro.any { it in ";\"\n\r" }) "\"" + seguro.replace("\"", "\"\"") + "\"" else seguro
        }
        append("\r\n")
    }

    private fun Double?.decimal(): String =
        this?.let { String.format(PT_BR, "%.3f", it).trimEnd('0').trimEnd(',') }.orEmpty()

    private fun Long.dataHora(): String = Instant.ofEpochMilli(this).atZone(fuso).format(DATA_HORA)

    companion object {
        private val DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    }
}

fun LocalDate.formatoBr(): String = format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
