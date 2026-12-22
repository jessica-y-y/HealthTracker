package io.github.jessicayy.healthtracker

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jessicayy.healthtracker.dados.Banco
import io.github.jessicayy.healthtracker.dados.Repositorio
import io.github.jessicayy.healthtracker.ui.PrincipalViewModel
import io.github.jessicayy.healthtracker.ui.TelaPrincipal
import io.github.jessicayy.healthtracker.ui.TemaHealthTracker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Registra pela TACO e repete com um toque, sobre o banco cifrado. */
@RunWith(AndroidJUnit4::class)
class RefeicaoTest {
    @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
    private val app get() = tela.activity.application as HealthTrackerApp
    private val banco by lazy { app.deleteDatabase(NOME); Banco.abrir(app, ByteArray(32) { 1 }, NOME) }

    private lateinit var modelo: PrincipalViewModel

    @After fun fechar() {
        runBlocking { modelo.encerrar() }
        banco.close()
        app.deleteDatabase(NOME)
    }

    private fun esperar(texto: String) =
        tela.waitUntil(15_000) { tela.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun registraPelaTacoERepete() {
        val repositorio = Repositorio(banco)
        modelo = PrincipalViewModel(app, repositorio)
        tela.setContent { TemaHealthTracker { Surface { TelaPrincipal(modelo) } } }

        tela.onNodeWithText("Adicionar refeição").performScrollTo().performClick()
        tela.onNode(hasText("Buscar alimento")).performTextInput("feijao carioca coz")
        esperar("Feijão, carioca, cozido")
        tela.onNodeWithText("Feijão, carioca, cozido").performClick()
        tela.onNodeWithText("Adicionar").performClick()
        esperar("Tirar")
        tela.onNode(hasText("Registrar ", substring = true)).performClick()
        esperar("Repetir uma refeição recente")
        tela.waitUntil(15_000) { tela.onAllNodesWithText("Desfazer").fetchSemanticsNodes().isEmpty() }
        tela.onAllNodesWithText("Repetir").onFirst().performScrollTo().performClick()
        tela.waitUntil(15_000) { runBlocking { repositorio.alimentos().first().size == 2 } }

        val registro = runBlocking { repositorio.alimentos().first().first() }
        assertEquals("Feijão, carioca, cozido", registro.nome)
        assertEquals(100.0, registro.gramas!!, 0.0)
    }

    private companion object {
        const val NOME = "teste-refeicao.db"
    }
}
