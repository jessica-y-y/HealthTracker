package io.github.jessicayy.healthtracker.nucleo

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Busca um produto pelo código de barras.
 * O único dado que sai do aparelho é o próprio código: nada do perfil ou dos registros.
 */
class ConsultaProduto(
    private val http: OkHttpClient,
    private val url: (String) -> String = OpenFoodFacts::url,
) {
    /** Nulo quando o produto não está na base. Lança IOException em falha de rede. */
    fun buscar(codigo: String): AlimentoBase? {
        val pedido = Request.Builder().url(url(codigo))
            .header("User-Agent", "HealthTracker/2.0 (Android)")
            .build()
        return http.newCall(pedido).execute().use { resposta ->
            when {
                resposta.code == 404 -> null
                !resposta.isSuccessful -> throw IOException("Open Food Facts respondeu ${resposta.code}")
                else -> try {
                    OpenFoodFacts.ler(codigo, resposta.body!!.string())
                } catch (e: IllegalArgumentException) {
                    throw IOException("Resposta inesperada da Open Food Facts", e)
                }
            }
        }
    }
}
