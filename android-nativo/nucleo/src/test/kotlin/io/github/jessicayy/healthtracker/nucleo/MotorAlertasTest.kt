package io.github.jessicayy.healthtracker.nucleo

import org.junit.Assert.*
import org.junit.Test

class MotorAlertasTest {
    private fun tipos(
        perfil: Perfil = MULHER_31,
        alimentos: List<RegistroAlimento> = emptyList(),
        aguas: List<RegistroAgua> = emptyList(),
        sonos: List<RegistroSono> = emptyList(),
    ) = MotorAlertas.avaliar(perfil, alimentos, aguas, sonos, HOJE).map { it.tipo }

    @Test fun `quatro dias nao bastam e cinco bastam`() {
        assertTrue(tipos(sonos = (1L..4L).map { sono(it, 5.0) }).isEmpty())
        assertEquals(listOf("SONO_ABAIXO"), tipos(sonos = (1L..5L).map { sono(it, 5.0) }))
    }

    @Test fun `hoje e dias fora da janela nao contam`() {
        assertTrue(tipos(sonos = (0L..4L).map { sono(it, 5.0) }).isEmpty())
        assertTrue(tipos(sonos = (4L..8L).map { sono(it, 5.0) }).isEmpty())
        assertEquals(listOf("SONO_ABAIXO"), tipos(sonos = (3L..7L).map { sono(it, 5.0) }))
    }

    @Test fun `fora do publico nunca recebe alerta`() {
        val perfil = MULHER_31.copy(dentroDoPublico = false)
        assertTrue(tipos(perfil, sonos = (1L..7L).map { sono(it, 4.0) }).isEmpty())
    }

    @Test fun `sete horas exatas nao geram alerta`() {
        assertTrue(tipos(sonos = (1L..7L).map { sono(it, 7.0) }).isEmpty())
    }

    @Test fun `sono longo considera a idade`() {
        val noites = (1L..7L).map { sono(it, 9.5) }
        assertTrue(tipos(sonos = noites).isEmpty())
        assertEquals(listOf("SONO_ACIMA"), tipos(MULHER_31.copy(faixaEtaria = FaixaEtaria.MAIS_DE_70), sonos = noites))
    }

    @Test fun `mesma noite em dois aparelhos conta uma vez`() {
        val relogio = sono(1, 7.0)
        val celular = sono(1, 6.0, inicioHora = 0)
        val cochilo = sono(1, 1.0, inicioHora = 14)
        assertEquals(8 * 60L, MotorAlertas.minutosSemSobreposicao(listOf(celular, relogio, cochilo)))
    }

    @Test fun `cochilo isolado nao vale como noite`() {
        assertTrue(tipos(sonos = (1L..7L).map { sono(it, 1.0, 14) }).isEmpty())
    }

    @Test fun `agua usa margem sobre a ingestao adequada`() {
        // Mulher: 1600 ml em bebidas; limiar de 75% = 1200 ml
        fun dias(ml: Int) = (1L..5L).flatMap { listOf(agua(it, ml / 2), agua(it, ml / 2)) }
        assertEquals(listOf("AGUA_ABAIXO"), tipos(aguas = dias(1100)))
        assertTrue(tipos(aguas = dias(1200)).isEmpty())
        // Homem: 2000 ml; limiar de 1500 ml
        assertEquals(listOf("AGUA_ABAIXO"), tipos(MULHER_31.copy(sexo = SexoReferencia.MASCULINO), aguas = dias(1400)))
    }

    @Test fun `um copo por dia indica registro incompleto`() {
        assertTrue(tipos(aguas = (1L..7L).map { agua(it, 200) }).isEmpty())
    }

    @Test fun `ferro muda com idade e sexo`() {
        val comida = diasDeComida(1L..5L, mapOf(Nutriente.FERRO to 7.0))
        assertEquals(listOf("FERRO_ABAIXO"), tipos(alimentos = comida))
        assertTrue(tipos(MULHER_31.copy(faixaEtaria = FaixaEtaria.DE_51_A_64), alimentos = comida).isEmpty())
        assertTrue(tipos(MULHER_31.copy(sexo = SexoReferencia.MASCULINO), alimentos = comida).isEmpty())
    }

    @Test fun `proteina usa o peso quando informado`() {
        val comida = diasDeComida(1L..5L, mapOf(Nutriente.PROTEINA to 45.0))
        assertTrue(tipos(alimentos = comida).isEmpty())
        assertEquals(listOf("PROTEINA_ABAIXO"), tipos(MULHER_31.copy(pesoKg = 80.0), alimentos = comida))
    }

    @Test fun `falta de dado nao vira alerta de falta`() {
        val comDado = diasDeComida(1L..5L, mapOf(Nutriente.FIBRA to 5.0))
        val semDado = (1L..5L).map { alimento(it, nutrientes = emptyMap()) }
        assertEquals(listOf("FIBRA_ABAIXO"), tipos(alimentos = comDado))
        assertTrue(tipos(alimentos = comDado + semDado).isEmpty())
    }

    @Test fun `excesso de sodio vale mesmo com dado parcial`() {
        val salgado = diasDeComida(1L..5L, mapOf(Nutriente.SODIO to 2600.0))
        val semDado = (1L..5L).map { alimento(it, nutrientes = emptyMap()) }
        assertEquals(listOf("SODIO_ACIMA"), tipos(alimentos = salgado + semDado))
    }

    @Test fun `dia com uma refeicao so nao conta`() {
        val parcial = (1L..7L).map { alimento(it, nutrientes = mapOf(Nutriente.FIBRA to 2.0)) }
        assertTrue(tipos(alimentos = parcial).isEmpty())
    }

    @Test fun `texto fala em possibilidade e nunca em doenca`() {
        val alertas = MotorAlertas.avaliar(
            MULHER_31,
            diasDeComida(1L..5L, mapOf(
                Nutriente.PROTEINA to 1.0, Nutriente.FIBRA to 1.0, Nutriente.CALCIO to 1.0,
                Nutriente.FERRO to 1.0, Nutriente.SODIO to 5000.0,
            )),
            (1L..5L).flatMap { listOf(agua(it, 200), agua(it, 200)) },
            (1L..5L).map { sono(it, 5.0) },
            HOJE,
        )
        assertEquals(7, alertas.size)
        val proibidas = listOf("deficiência", "carência", "anemia", "doença", "diagnóstico", "você tem", "tratamento", "desidrat")
        alertas.forEach { alerta ->
            assertTrue(alerta.titulo.startsWith("Possibilidade de"))
            assertTrue(alerta.fonte.isNotBlank())
            val texto = (alerta.titulo + alerta.texto).lowercase()
            proibidas.forEach { assertFalse("$it em: $texto", it in texto) }
        }
        assertTrue("não é um diagnóstico" in MotorAlertas.ORIENTACAO)
        assertTrue("profissional de saúde habilitado" in MotorAlertas.ORIENTACAO)
    }

    @Test fun `mesmo aviso nao se repete na mesma semana`() {
        val sonos = (1L..5L).map { sono(it, 5.0) }
        val atual = MotorAlertas.avaliar(MULHER_31, emptyList(), emptyList(), sonos, HOJE)
        val deOntem = atual.map { it.copy(geradoEm = HOJE.minusDays(1).toString()) }
        val antigo = atual.map { it.copy(geradoEm = HOJE.minusDays(7).toString()) }
        assertTrue(MotorAlertas.somenteNovos(atual, deOntem, HOJE).isEmpty())
        assertEquals(1, MotorAlertas.somenteNovos(atual, antigo, HOJE).size)
    }
}
