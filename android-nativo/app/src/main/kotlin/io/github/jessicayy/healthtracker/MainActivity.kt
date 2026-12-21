package io.github.jessicayy.healthtracker

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import io.github.jessicayy.healthtracker.ui.Aplicativo
import io.github.jessicayy.healthtracker.ui.TemaHealthTracker

// FragmentActivity é exigência do BiometricPrompt
class MainActivity : FragmentActivity() {
    private var saiuEm = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Impede captura de tela e a miniatura com dados de saúde na lista de apps recentes
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent { TemaHealthTracker { Aplicativo() } }
    }

    override fun onStop() {
        super.onStop()
        saiuEm = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        if (saiuEm > 0 && SystemClock.elapsedRealtime() - saiuEm > TEMPO_ATE_BLOQUEAR) {
            (application as HealthTrackerApp).bloquear()
        }
    }

    private companion object {
        // Folga para ir ao leitor de código, ao Drive ou ao Health Connect e voltar
        const val TEMPO_ATE_BLOQUEAR = 2 * 60 * 1000L
    }
}
