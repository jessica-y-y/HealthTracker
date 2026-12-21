package io.github.jessicayy.healthtracker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EntradaTest {
    @get:Rule val tela = createAndroidComposeRule<MainActivity>()

    @Test fun quemEstaForaDoPublicoNaoEntraENaoDeixaDados() {
        tela.onNodeWithText("Começar").performClick()
        tela.onNodeWithText("Pelo menos uma se aplica").performScrollTo().performClick()
        tela.onNodeWithText("Esta versão ainda não é para você").assertIsDisplayed()
        val app = tela.activity.application as HealthTrackerApp
        assertFalse(app.cofre.existe)
        assertFalse(app.getDatabasePath("healthtracker.db").exists())
    }

    @Test fun consentimentoPrecisaSerMarcado() {
        tela.onNodeWithText("Começar").performClick()
        tela.onNodeWithText("Nenhuma se aplica").performScrollTo().performClick()
        tela.onNodeWithText("Continuar").performScrollTo().assertIsNotEnabled()
    }
}
