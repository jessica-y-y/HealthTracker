package io.github.jessicayy.healthtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.jessicayy.healthtracker.ui.TelaPrivacidade
import io.github.jessicayy.healthtracker.ui.TemaHealthTracker

class PrivacidadeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TemaHealthTracker { TelaPrivacidade() } }
    }
}
