package io.github.jessicayy.healthtracker.seguranca

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Pede biometria ou a senha do aparelho. Devolve falso se a pessoa cancelar. */
suspend fun FragmentActivity.autenticar(): Boolean = suspendCancellableCoroutine { continuacao ->
    val retorno = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            if (continuacao.isActive) continuacao.resume(true)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (continuacao.isActive) continuacao.resume(false)
        }
    }
    val pedido = BiometricPrompt(this, ContextCompat.getMainExecutor(this), retorno)
    continuacao.invokeOnCancellation { pedido.cancelAuthentication() }
    pedido.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquear o HealthTracker")
            .setSubtitle("Seus registros ficam cifrados neste aparelho")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build(),
    )
}
