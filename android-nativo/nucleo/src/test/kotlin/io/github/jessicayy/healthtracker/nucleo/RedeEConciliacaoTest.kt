package io.github.jessicayy.healthtracker.nucleo

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class RedeEConciliacaoTest {
    private val servidor = MockWebServer()
    private val drive = ClienteDrive(OkHttpClient(), servidor.url("/"))
    private val produto = ConsultaProduto(OkHttpClient()) { servidor.url("/$it").toString() }

    @After fun parar() = servidor.shutdown()

    private fun responder(corpo: String, codigo: Int = 200) =
        servidor.enqueue(MockResponse().setResponseCode(codigo).setBody(corpo))

    @Test fun `localiza o backup mais recente ou nenhum`() {
        responder("""{"files":[{"id":"abc","modifiedTime":"2026-12-20T10:00:00Z"}]}""")
        responder("""{"files":[]}""")
        assertEquals("abc", drive.localizar("t")!!.id)
        assertNull(drive.localizar("t"))
        val pedido = servidor.takeRequest()
        assertEquals("Bearer t", pedido.getHeader("Authorization"))
        assertTrue(pedido.requestUrl!!.queryParameter("q")!!.contains("trashed = false"))
    }

    @Test fun `cria na primeira vez e atualiza depois`() {
        responder("""{"id":"novo"}"""); responder("""{"id":"novo"}""")
        assertEquals("novo", drive.enviar("t", byteArrayOf(1, 2), null))
        assertEquals("novo", drive.enviar("t", byteArrayOf(3, 4), "novo"))
        val criar = servidor.takeRequest()
        assertEquals("POST", criar.method)
        assertEquals("multipart", criar.requestUrl!!.queryParameter("uploadType"))
        assertTrue(criar.getHeader("Content-Type")!!.startsWith("multipart/related"))
        val atualizar = servidor.takeRequest()
        assertEquals("PATCH", atualizar.method)
        assertEquals("/upload/drive/v3/files/novo", atualizar.requestUrl!!.encodedPath)
        assertArrayEquals(byteArrayOf(3, 4), atualizar.body.readByteArray())
    }

    @Test fun `erro do drive informa o codigo`() {
        responder("{}", 401)
        assertEquals(401, assertThrows(ErroDrive::class.java) { drive.baixar("t", "x") }.codigo)
    }

    @Test fun `consulta de produto envia so o codigo`() {
        responder("""{"product":{"product_name":"Leite","nutriments":{"calcium_100g":0.12}}}""")
        assertEquals("Leite", produto.buscar("7891000100103")!!.nome)
        val pedido = servidor.takeRequest()
        assertEquals("/7891000100103", pedido.path)
        assertEquals("HealthTracker/2.0 (Android)", pedido.getHeader("User-Agent"))
    }

    @Test fun `produto ausente e diferente de falha de rede`() {
        responder("{}", 404); responder("", 500); responder("<html>")
        assertNull(produto.buscar("7891000100103"))
        repeat(2) { assertThrows(IOException::class.java) { produto.buscar("7891000100103") } }
    }

    @Test fun `sincronizar duas vezes nao muda nada`() {
        fun lido(ml: Int, id: String = "hc:1") = RegistroAgua(
            id, 1, HOJE.toString(), ml, Origem.HEALTH_CONNECT, null, HashRegistro.novoSal(),
        ).comHash()
        val comSal = { r: RegistroAgua, sal: String -> r.copy(sal = sal).comHash() }
        val gravado = lido(200)
        val repetida = conciliar(listOf(gravado), listOf(lido(200)), comSal)
        assertTrue(repetida.gravar.isEmpty() && repetida.apagarIds.isEmpty())

        val mudou = conciliar(listOf(gravado, lido(1, "hc:2")), listOf(lido(300)), comSal)
        assertEquals(gravado.sal, mudou.gravar.single().sal)
        assertNotEquals(gravado.hash, mudou.gravar.single().hash)
        assertEquals(listOf("hc:2"), mudou.apagarIds)
    }
}
