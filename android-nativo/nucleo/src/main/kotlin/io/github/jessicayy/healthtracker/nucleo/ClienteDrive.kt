package io.github.jessicayy.healthtracker.nucleo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

data class ArquivoDrive(val id: String, val modificadoEm: String)

class ErroDrive(val codigo: Int) : IOException("O Google Drive respondeu com o erro $codigo")

/**
 * Acesso mínimo ao Google Drive, com a permissão drive.file: o app só enxerga os arquivos
 * que ele mesmo criou, e a pessoa vê o backup normalmente na pasta dela.
 *
 * Só recebe bytes já cifrados por [CifraBackup]. O arquivo é atualizado no mesmo lugar,
 * e o próprio Drive mantém as versões anteriores por um período.
 */
class ClienteDrive(
    private val http: OkHttpClient,
    private val base: HttpUrl = "https://www.googleapis.com/".toHttpUrl(),
) {
    fun localizar(token: String): ArquivoDrive? {
        val url = base.newBuilder().addPathSegments("drive/v3/files")
            .addQueryParameter("q", "name = '$NOME_ARQUIVO' and trashed = false")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("pageSize", "1")
            .addQueryParameter("fields", "files(id,modifiedTime)")
            .build()
        return executar(Request.Builder().url(url), token) { resposta ->
            Json.parseToJsonElement(resposta.body!!.string()).jsonObject["files"]!!.jsonArray
                .firstOrNull()?.jsonObject
                ?.let { ArquivoDrive(it.texto("id"), it.texto("modifiedTime")) }
        }
    }

    /** Cria o arquivo quando [id] é nulo; senão atualiza o existente. Devolve o identificador. */
    fun enviar(token: String, cifrado: ByteArray, id: String?): String {
        val url = base.newBuilder().addPathSegments("upload/drive/v3/files")
            .apply { if (id != null) addPathSegment(id) }
            .addQueryParameter("fields", "id")
        val pedido = if (id != null) {
            Request.Builder().url(url.addQueryParameter("uploadType", "media").build())
                .patch(cifrado.toRequestBody(BINARIO))
        } else {
            val corpo = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart("""{"name":"$NOME_ARQUIVO"}""".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .addPart(cifrado.toRequestBody(BINARIO))
                .build()
            Request.Builder().url(url.addQueryParameter("uploadType", "multipart").build()).post(corpo)
        }
        return executar(pedido, token) {
            Json.parseToJsonElement(it.body!!.string()).jsonObject.texto("id")
        }
    }

    fun baixar(token: String, id: String): ByteArray {
        val url = base.newBuilder().addPathSegments("drive/v3/files").addPathSegment(id)
            .addQueryParameter("alt", "media").build()
        return executar(Request.Builder().url(url), token) { it.body!!.bytes() }
    }

    private fun <T> executar(pedido: Request.Builder, token: String, ler: (Response) -> T): T =
        http.newCall(pedido.header("Authorization", "Bearer $token").build()).execute().use {
            if (!it.isSuccessful) throw ErroDrive(it.code)
            ler(it)
        }

    private fun kotlinx.serialization.json.JsonObject.texto(campo: String) = getValue(campo).jsonPrimitive.content

    companion object {
        const val NOME_ARQUIVO = "HealthTracker-backup.htbk"
        private val BINARIO = "application/octet-stream".toMediaType()
    }
}
