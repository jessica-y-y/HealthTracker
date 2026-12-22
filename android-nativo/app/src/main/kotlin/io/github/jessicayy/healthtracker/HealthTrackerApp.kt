package io.github.jessicayy.healthtracker

import android.app.Application
import android.security.keystore.UserNotAuthenticatedException
import io.github.jessicayy.healthtracker.dados.Banco
import io.github.jessicayy.healthtracker.dados.Repositorio
import io.github.jessicayy.healthtracker.seguranca.ChavePerdida
import io.github.jessicayy.healthtracker.seguranca.Cofre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

sealed interface EstadoSessao {
    data object PrimeiroUso : EstadoSessao
    data object Bloqueada : EstadoSessao
    data object ChavePerdida : EstadoSessao
    data class Aberta(val repositorio: Repositorio) : EstadoSessao
}

class HealthTrackerApp : Application() {
    val cofre by lazy { Cofre(this) }
    val escopo = MainScope()
    val http by lazy { OkHttpClient() }

    private var banco: Banco? = null
    private var repositorio: Repositorio? = null
    private val estadoInterno by lazy {
        MutableStateFlow(if (cofre.existe) EstadoSessao.Bloqueada else EstadoSessao.PrimeiroUso)
    }
    val estado: StateFlow<EstadoSessao> get() = estadoInterno

    /** Abre o banco. Precisa ser chamado logo depois da autenticação. */
    suspend fun abrir(preparar: suspend (Repositorio) -> Unit = {}) = withContext(Dispatchers.IO) {
        try {
            val aberto = repositorio
                ?: Banco.abrir(this@HealthTrackerApp, cofre.abrirOuCriar()).let { banco = it; Repositorio(it) }
            repositorio = aberto
            preparar(aberto)
            estadoInterno.value = EstadoSessao.Aberta(aberto)
        } catch (_: ChavePerdida) {
            estadoInterno.value = EstadoSessao.ChavePerdida
        } catch (_: UserNotAuthenticatedException) {
            // A autenticação expirou antes do uso da chave: continua bloqueado e a pessoa tenta de novo
        }
    }

    fun bloquear() {
        if (estadoInterno.value is EstadoSessao.Aberta) estadoInterno.value = EstadoSessao.Bloqueada
    }

    suspend fun apagarTudo() = withContext(Dispatchers.IO) {
        estadoInterno.value = EstadoSessao.PrimeiroUso
        banco?.close()
        banco = null
        repositorio = null
        cofre.apagarTudo()
    }
}
