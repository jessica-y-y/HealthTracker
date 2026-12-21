package io.github.jessicayy.healthtracker.seguranca

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.github.jessicayy.healthtracker.dados.Banco
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** O Android descartou a chave (por exemplo, o bloqueio de tela foi removido). O banco não abre mais. */
class ChavePerdida : Exception()

/**
 * Guarda a chave do banco.
 *
 * A chave que cifra o banco é aleatória e fica gravada somente cifrada por outra chave, que vive
 * no Android Keystore e só funciona logo após biometria ou senha do aparelho. Assim o desbloqueio
 * protege de verdade os dados, em vez de ser só uma tela na frente deles.
 *
 * Custo desta escolha: se a pessoa remover o bloqueio de tela, o Android invalida a chave e os
 * dados locais se perdem. Por isso o app avisa e insiste no backup.
 */
class Cofre(private val contexto: Context) {
    private val preferencias = contexto.getSharedPreferences("cofre", Context.MODE_PRIVATE)

    val existe: Boolean get() = preferencias.contains(CHAVE_CIFRADA)

    val aparelhoProtegido: Boolean
        get() = contexto.getSystemService(KeyguardManager::class.java).isDeviceSecure

    /** Devolve a chave do banco. Chame só depois da autenticação. */
    fun abrirOuCriar(): ByteArray {
        val guardada = preferencias.getString(CHAVE_CIFRADA, null) ?: return criar()
        val (nonce, cifrada) = guardada.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val mestra = armazem().getKey(APELIDO, null) as? SecretKey ?: throw ChavePerdida()
        return try {
            Cipher.getInstance(TRANSFORMACAO).run {
                init(Cipher.DECRYPT_MODE, mestra, GCMParameterSpec(128, nonce))
                doFinal(cifrada)
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            throw ChavePerdida()
        }
    }

    private fun criar(): ByteArray {
        // Sem chave guardada, um banco que tenha sobrado é ilegível e só impediria a criação do novo
        contexto.deleteDatabase(Banco.NOME)
        val mestra = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVEDOR).run {
            init(
                KeyGenParameterSpec.Builder(APELIDO, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(
                        SEGUNDOS_APOS_AUTENTICAR,
                        KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                    )
                    .build(),
            )
            generateKey()
        }
        val chave = ByteArray(32).also(SecureRandom()::nextBytes)
        val cifra = Cipher.getInstance(TRANSFORMACAO).apply { init(Cipher.ENCRYPT_MODE, mestra) }
        val cifrada = cifra.doFinal(chave)
        val texto = listOf(cifra.iv, cifrada).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
        // commit, e não apply: sem esta gravação confirmada o banco ficaria sem chave
        check(preferencias.edit().putString(CHAVE_CIFRADA, texto).commit()) { "Não foi possível guardar a chave" }
        return chave
    }

    /** Apaga banco, chave e arquivos temporários. Não há como voltar atrás. */
    fun apagarTudo() {
        contexto.deleteDatabase(Banco.NOME)
        File(contexto.cacheDir, "compartilhar").deleteRecursively()
        armazem().deleteEntry(APELIDO)
        preferencias.edit(commit = true) { clear() }
    }

    private fun armazem() = KeyStore.getInstance(PROVEDOR).apply { load(null) }

    private companion object {
        const val PROVEDOR = "AndroidKeyStore"
        const val APELIDO = "chave_mestra_banco"
        const val TRANSFORMACAO = "AES/GCM/NoPadding"
        const val CHAVE_CIFRADA = "chave_cifrada"
        const val SEGUNDOS_APOS_AUTENTICAR = 30
    }
}
