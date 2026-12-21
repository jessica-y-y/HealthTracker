package io.github.jessicayy.healthtracker.nucleo

import org.junit.Assert.*
import org.junit.Test

class AlimentosECompartilhamentoTest {
    private fun base(nome: String) = AlimentoBase(nome, nome, "", mapOf(Nutriente.FIBRA to 2.0), Origem.TACO)
    private val busca = BuscaAlimentos(
        listOf("Arroz, tipo 1, cru", "Arroz, tipo 1, cozido", "Feijão, carioca, cozido", "Bolinho de arroz").map(::base),
    )

    @Test fun `busca ignora acento e prefere o que esta pronto`() {
        assertEquals("Feijão, carioca, cozido", busca.buscar("FEIJAO").single().nome)
        assertEquals(
            listOf("Arroz, tipo 1, cozido", "Arroz, tipo 1, cru", "Bolinho de arroz"),
            busca.buscar("arroz").map { it.nome },
        )
        assertEquals("Feijão, carioca, cozido", busca.buscar("carioca feij").single().nome)
        assertTrue(busca.buscar("  ").isEmpty())
    }

    @Test fun `nutriente sem dado continua sem dado na porcao`() {
        val porcao = base("x").nutrientesPara(50.0)
        assertEquals(1.0, porcao.getValue(Nutriente.FIBRA), 1e-9)
        assertFalse(Nutriente.SODIO in porcao)
    }

    @Test fun `le a base TACO no formato do aplicativo`() {
        val json = """{"fonte":"TACO","alimentos":[{"id":1,"nome":"Arroz, integral, cozido","categoria":"Cereais e derivados","n":{"ENERGIA":124,"FIBRA":2.7}}]}"""
        val lido = BaseTaco.ler(json).single()
        assertEquals("taco:1", lido.chave)
        assertEquals(2.7, lido.por100g.getValue(Nutriente.FIBRA), 0.0)
        assertFalse(Nutriente.CALCIO in lido.por100g)
    }

    @Test fun `base oficial separa nao aplicavel de sem dado`() {
        assertEquals(597, BaseTaco.alimentos.size)
        val porChave = BaseTaco.alimentos.associateBy { it.chave }
        val arroz = porChave.getValue("taco:3")
        assertEquals("Arroz, tipo 1, cozido", arroz.nome)
        assertEquals(128.0, arroz.por100g.getValue(Nutriente.ENERGIA), 0.0)
        assertEquals(1.56, arroz.por100g.getValue(Nutriente.FIBRA), 0.0)
        // Leite integral: fibra não se aplica (zero); proteína está em reavaliação (sem dado)
        val leite = porChave.getValue("taco:458").por100g
        assertEquals(0.0, leite.getValue(Nutriente.FIBRA), 0.0)
        assertFalse(Nutriente.PROTEINA in leite)
        assertEquals("Arroz, tipo 1, cozido", BuscaAlimentos(BaseTaco.alimentos).buscar("arroz cozido").first().nome)
    }

    @Test fun `open food facts converte minerais para miligramas`() {
        val resposta = """{"status":1,"product":{"product_name":"Biscoito","brands":"Marca A, Outra",
            "serving_quantity":"30","nutriments":{"energy-kcal_100g":450,"sodium_100g":0.4,"calcium_100g":0.12,"fiber_100g":"3.5"}}}"""
        val produto = OpenFoodFacts.ler("7891000100103", resposta)!!
        assertEquals("Biscoito (Marca A)", produto.nome)
        assertEquals(400.0, produto.por100g.getValue(Nutriente.SODIO), 1e-9)
        assertEquals(120.0, produto.por100g.getValue(Nutriente.CALCIO), 1e-9)
        assertEquals(3.5, produto.por100g.getValue(Nutriente.FIBRA), 1e-9)
        assertEquals(30.0, produto.porcaoGramas!!, 0.0)
        assertFalse(Nutriente.FERRO in produto.por100g)
    }

    @Test fun `produto inexistente ou codigo invalido`() {
        assertNull(OpenFoodFacts.ler("7891000100103", """{"status":0,"status_verbose":"product not found"}"""))
        assertFalse(OpenFoodFacts.codigoValido("123/../x"))
        assertThrows(IllegalArgumentException::class.java) { OpenFoodFacts.url("abc") }
    }

    private fun dados(selecao: Selecao) = DadosCompartilhados(
        selecao,
        listOf(alimento(1, nome = "=CMD();perigo", nutrientes = mapOf(Nutriente.FIBRA to 2.5)), alimento(20, nome = "Antigo", nutrientes = emptyMap())),
        listOf(agua(1, 500), agua(2, 1500)),
        listOf(sono(1, 7.5)),
        FUSO,
    )

    @Test fun `so entra o que foi escolhido`() {
        val soAgua = dados(Selecao(setOf(Categoria.AGUA), HOJE.minusDays(7), HOJE))
        assertEquals(listOf("Água"), soAgua.secoes().map { it.titulo })
        assertFalse("alimentacao" in soAgua.csv())
        assertFalse("sono" in soAgua.csv())
        assertTrue("1 L" in soAgua.secoes().single().resumo.single())
        val tudo = dados(Selecao(Categoria.entries.toSet(), HOJE.minusDays(7), HOJE))
        assertEquals(3, tudo.secoes().size)
        assertFalse("Antigo" in tudo.csv())
        assertTrue(dados(Selecao(setOf(Categoria.SONO), HOJE.minusDays(40), HOJE.minusDays(30))).vazio)
    }

    @Test fun `csv neutraliza formula e mantem colunas alinhadas`() {
        val linhas = dados(Selecao(setOf(Categoria.AGUA), HOJE.minusDays(7), HOJE)).csv().trim().lines()
        assertEquals(1, linhas.map { it.split(";").size }.distinct().size)
        val csv = dados(Selecao(setOf(Categoria.ALIMENTACAO), HOJE.minusDays(7), HOJE)).csv()
        assertTrue("\"Almoço: =CMD();perigo\"" in csv)
    }

    @Test fun `numeros em formato brasileiro`() {
        assertEquals("2,7", numero(2.7))
        assertEquals("1.000", numero(1000.0))
        assertEquals("7 h 30 min", duracao(7.5))
        assertEquals("7 h 00 min", duracao(6.9999))
    }
}
