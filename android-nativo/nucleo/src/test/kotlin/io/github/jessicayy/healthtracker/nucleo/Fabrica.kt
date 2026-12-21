package io.github.jessicayy.healthtracker.nucleo

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

val FUSO: ZoneId = ZoneId.of("America/Sao_Paulo")
val HOJE: LocalDate = LocalDate.of(2026, 12, 21)
val MULHER_31 = Perfil(FaixaEtaria.DE_31_A_50, SexoReferencia.FEMININO)
private var contador = 0

fun instante(dia: LocalDate, hora: Int, minuto: Int = 0): Long =
    dia.atTime(LocalTime.of(hora, minuto)).atZone(FUSO).toInstant().toEpochMilli()

fun alimento(
    diasAtras: Long,
    refeicao: TipoRefeicao = TipoRefeicao.ALMOCO,
    nome: String = "Arroz",
    nutrientes: Map<Nutriente, Double>,
) = HOJE.minusDays(diasAtras).let { dia ->
    RegistroAlimento(
        "a${contador++}", instante(dia, 12), dia.toString(), refeicao, nome, 100.0,
        nutrientes, Origem.TACO, "taco:1", "00ff",
    ).comHash()
}

fun agua(diasAtras: Long, ml: Int) = HOJE.minusDays(diasAtras).let { dia ->
    RegistroAgua("g${contador++}", instante(dia, 10), dia.toString(), ml, Origem.MANUAL, null, "00ff").comHash()
}

fun sono(diasAtras: Long, horas: Double, inicioHora: Int = 0) = HOJE.minusDays(diasAtras).let { dia ->
    val inicio = instante(dia, inicioHora)
    RegistroSono(
        "s${contador++}", inicio, inicio + (horas * 3_600_000).toLong(), 0, dia.toString(),
        Origem.MANUAL, null, "00ff",
    ).comHash()
}

/** Dois registros por dia, em refeições diferentes, somando o total informado. */
fun diasDeComida(dias: LongRange, totalPorDia: Map<Nutriente, Double>) = dias.flatMap { d ->
    val metade = totalPorDia.mapValues { it.value / 2 }
    listOf(alimento(d, TipoRefeicao.ALMOCO, nutrientes = metade), alimento(d, TipoRefeicao.JANTAR, nutrientes = metade))
}
