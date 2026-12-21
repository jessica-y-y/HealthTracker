package io.github.jessicayy.healthtracker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jessicayy.healthtracker.compartilhar.Formato
import io.github.jessicayy.healthtracker.compartilhar.GeradorArquivo
import io.github.jessicayy.healthtracker.dados.Banco
import io.github.jessicayy.healthtracker.dados.Repositorio
import io.github.jessicayy.healthtracker.nucleo.BaseTaco
import io.github.jessicayy.healthtracker.nucleo.Categoria
import io.github.jessicayy.healthtracker.nucleo.CifraBackup
import io.github.jessicayy.healthtracker.nucleo.DadosCompartilhados
import io.github.jessicayy.healthtracker.nucleo.FaixaEtaria
import io.github.jessicayy.healthtracker.nucleo.HashRegistro
import io.github.jessicayy.healthtracker.nucleo.ItemRefeicao
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.nucleo.Selecao
import io.github.jessicayy.healthtracker.nucleo.SexoReferencia
import io.github.jessicayy.healthtracker.nucleo.TipoRefeicao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Precisa de aparelho ou emulador: o SQLCipher usa código nativo do Android. */
@RunWith(AndroidJUnit4::class)
class BancoCifradoTest {
    private val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    private val chave = ByteArray(32) { it.toByte() }
    private lateinit var banco: Banco

    @Before fun abrir() {
        contexto.deleteDatabase(NOME)
        banco = Banco.abrir(contexto, chave, NOME)
    }

    @After fun fechar() {
        banco.close()
        contexto.deleteDatabase(NOME)
    }

    private fun arroz(): ItemRefeicao {
        val base = BaseTaco.alimentos.first { it.chave == "taco:3" }
        return ItemRefeicao(base.nome, 150.0, base.nutrientesPara(150.0), base.origem, base.chave)
    }

    @Test fun gravaLeEConfereHash() = runBlocking {
        val repositorio = Repositorio(banco)
        repositorio.registrarRefeicao(listOf(arroz()), TipoRefeicao.ALMOCO)
        repositorio.registrarAgua(300)
        repositorio.registrarSono(Instant.now().minusSeconds(8 * 3600), Instant.now())
        assertTrue(HashRegistro.confere(repositorio.alimentos().first().single()))
        assertTrue(HashRegistro.confere(repositorio.aguas().first().single()))
        assertTrue(HashRegistro.confere(repositorio.sonos().first().single()))
    }

    @Test fun arquivoNaoTemTextoLegivelENaoAbreComOutraChave() {
        runBlocking { Repositorio(banco).registrarRefeicao(listOf(arroz()), TipoRefeicao.ALMOCO) }
        banco.close()
        val bytes = contexto.getDatabasePath(NOME).readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(bytes.startsWith("SQLite format 3"))
        assertFalse("Arroz" in bytes)

        val outra = Banco.abrir(contexto, ByteArray(32) { 9 }, NOME)
        assertThrows(Exception::class.java) { runBlocking { Repositorio(outra).alimentos().first() } }
        outra.close()
    }

    @Test fun backupRestauraEmBancoVazioSemDuplicar() = runBlocking {
        val repositorio = Repositorio(banco)
        repositorio.salvarPerfil(Perfil(FaixaEtaria.DE_31_A_50, SexoReferencia.FEMININO, 60.0))
        repositorio.registrarRefeicao(listOf(arroz()), TipoRefeicao.ALMOCO)
        repositorio.registrarAgua(300)
        val senha = "frase longa de teste".toCharArray()
        val arquivo = CifraBackup.cifrar(repositorio.conteudoParaBackup(), CifraBackup.derivarChave(senha))

        val (conteudo, _) = CifraBackup.decifrar(arquivo, senha)
        assertEquals(0, conteudo.registrosAlterados())
        repositorio.restaurar(conteudo)
        assertEquals(1, repositorio.alimentos().first().size)

        repositorio.apagar(repositorio.alimentos().first() + repositorio.aguas().first())
        repositorio.restaurar(conteudo)
        assertEquals(conteudo.alimentos, repositorio.alimentos().first())
        assertEquals(conteudo.aguas, repositorio.aguas().first())
    }

    @Test fun geraPdfECsv() = runBlocking {
        val repositorio = Repositorio(banco)
        // Volume suficiente para passar de uma página
        repeat(120) { repositorio.registrarRefeicao(listOf(arroz()), TipoRefeicao.ALMOCO) }
        val hoje = LocalDate.now()
        val dados = DadosCompartilhados(
            Selecao(setOf(Categoria.ALIMENTACAO), hoje.minusDays(1), hoje),
            repositorio.alimentos().first(), emptyList(), emptyList(), ZoneId.systemDefault(),
        )
        val pdf = GeradorArquivo.gerar(contexto, dados, Formato.PDF).readBytes()
        assertEquals("%PDF", pdf.copyOf(4).decodeToString())
        assertTrue(pdf.size > 1000)
        assertEquals(122, GeradorArquivo.gerar(contexto, dados, Formato.CSV).readText().split("\r\n").size)
    }

    private companion object {
        const val NOME = "teste.db"
    }
}
