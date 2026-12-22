package io.github.jessicayy.healthtracker

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jessicayy.healthtracker.dados.Banco
import io.github.jessicayy.healthtracker.dados.Repositorio
import io.github.jessicayy.healthtracker.nucleo.FaixaEtaria
import io.github.jessicayy.healthtracker.nucleo.Perfil
import io.github.jessicayy.healthtracker.nucleo.SexoReferencia
import io.github.jessicayy.healthtracker.ui.PrincipalViewModel
import io.github.jessicayy.healthtracker.ui.TelaPrincipal
import io.github.jessicayy.healthtracker.ui.TemaHealthTracker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Percorre as telas com um banco em memória, sem cifra (a cifra é testada em aparelho).
 * As imagens das telas ficam em app/build/telas, para conferência visual.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h850dp-xhdpi")
class FluxoPrincipalTest {
    @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<HealthTrackerApp>()
    private lateinit var banco: Banco
    private lateinit var repositorio: Repositorio
    private lateinit var modelo: PrincipalViewModel

    @Before fun preparar() {
        banco = Room.inMemoryDatabaseBuilder(app, Banco::class.java).build()
        repositorio = Repositorio(banco)
        runBlocking { repositorio.salvarPerfil(Perfil(FaixaEtaria.DE_31_A_50, SexoReferencia.FEMININO)) }
    }

    @After fun fechar() {
        val fim = app.escopo.launch { modelo.encerrar() }
        val limite = System.currentTimeMillis() + 5_000
        while (!fim.isCompleted && System.currentTimeMillis() < limite) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("As leituras do banco não terminaram", fim.isCompleted)
        banco.close()
    }

    private fun abrir() {
        modelo = PrincipalViewModel(app, repositorio)
        tela.setContent { TemaHealthTracker { Surface { TelaPrincipal(modelo) } } }
        tela.waitForIdle()
    }

    private fun fotografar(nome: String) {
        tela.waitForIdle()
        val pasta = File("build/telas").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use {
            tela.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun esperar(texto: String) =
        tela.waitUntil(10_000) { tela.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun registraAguaComUmToqueEPermiteDesfazer() {
        abrir()
        tela.onNodeWithText("300 ml").performScrollTo().performClick()
        esperar("0,3 L registrados")
        esperar("Desfazer")
        fotografar("hoje")
        tela.onNodeWithText("Desfazer").performClick()
        esperar("0 L registrados")
        assertTrue(runBlocking { repositorio.aguas().first() }.isEmpty())
    }

    @Test fun buscaNaTacoIgnoraAcento() {
        abrir()
        tela.onNodeWithText("Adicionar refeição").performScrollTo().performClick()
        tela.onNode(hasText("Buscar alimento")).performTextInput("feijao carioca coz")
        esperar("Feijão, carioca, cozido")
        fotografar("adicionar")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h560dp-xhdpi")
    fun pratoCheioEmTelaPequenaAindaPodeSerRegistrado() {
        abrir()
        tela.onNodeWithText("Adicionar refeição").performScrollTo().performClick()
        repeat(8) { i ->
            tela.onNode(hasText("Buscar alimento")).performTextInput("prato caseiro $i")
            esperar("sem nutrientes")
            tela.onNodeWithText("sem nutrientes", substring = true).performClick()
            tela.waitForIdle()
        }
        fotografar("prato_cheio")
        tela.onNodeWithText("Registrar ", substring = true).assertIsDisplayed().performClick()
        tela.waitUntil(10_000) { runBlocking { repositorio.alimentos().first().size == 8 } }
    }

    @Test fun mensagemNovaSubstituiAAnteriorESomeSozinha() {
        abrir()
        tela.onNodeWithText("200 ml").performScrollTo().performClick()
        esperar("200 ml de água registrados")
        tela.onNodeWithText("500 ml").performScrollTo().performClick()
        esperar("500 ml de água registrados")
        tela.mainClock.advanceTimeBy(15_000)
        tela.waitForIdle()
        assertTrue(tela.onAllNodesWithText("Desfazer").fetchSemanticsNodes().isEmpty())
    }

    @Test fun situacaoDeRiscoEscondeAvisosAntigos() {
        runBlocking {
            (1L..5L).forEach { d ->
                val acordou = LocalDate.now().minusDays(d).atTime(LocalTime.of(6, 0)).atZone(ZoneId.systemDefault()).toInstant()
                repositorio.registrarSono(acordou.minusSeconds(5 * 3600), acordou)
            }
            repositorio.atualizarAlertas()
            assertEquals(1, repositorio.alertas.first().size)
            repositorio.salvarPerfil(repositorio.perfil.first()!!.copy(dentroDoPublico = false))
        }
        abrir()
        tela.onNodeWithText("Avisos").performClick()
        esperar("Os avisos estão desligados")
        assertTrue(tela.onAllNodesWithText("Possibilidade", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun cincoNoitesCurtasGeramAvisoComFonteEOrientacao() {
        runBlocking {
            (1L..5L).forEach { d ->
                val acordou = LocalDate.now().minusDays(d).atTime(LocalTime.of(6, 0)).atZone(ZoneId.systemDefault()).toInstant()
                repositorio.registrarSono(acordou.minusSeconds(5 * 3600), acordou)
            }
        }
        abrir()
        tela.onNodeWithText("Avisos").performClick()
        esperar("Possibilidade de tempo de sono abaixo da referência")
        esperar("National Sleep Foundation")
        esperar("não é um diagnóstico")
        fotografar("avisos")
    }

    @Test fun enviarComecaSemNadaMarcadoEMostraPrevia() {
        runBlocking { repositorio.registrarAgua(500, Instant.now()) }
        abrir()
        tela.onNodeWithText("Enviar").performClick()
        tela.waitForIdle()
        assertTrue(tela.onAllNodesWithText("Prévia").fetchSemanticsNodes().isEmpty())
        tela.onNodeWithText("Água").performClick()
        esperar("0,5 L")
        fotografar("enviar")
    }

    @Test fun ajustesEHistoricoAbrem() {
        runBlocking { repositorio.registrarAgua(500, Instant.now()) }
        abrir()
        tela.onNodeWithText("Histórico").performClick()
        esperar("Água: 500 ml")
        fotografar("historico")
        tela.onNodeWithText("Ajustes").performClick()
        esperar("Backup cifrado")
        tela.onNodeWithText("Definir senha do backup").performScrollTo().performClick()
        esperar("perder a senha significa perder o backup")
        tela.onNodeWithText("Cancelar").performClick()
        fotografar("ajustes")
    }
}
