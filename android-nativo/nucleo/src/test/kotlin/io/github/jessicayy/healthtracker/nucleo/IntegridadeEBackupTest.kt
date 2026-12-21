package io.github.jessicayy.healthtracker.nucleo

import org.junit.Assert.*
import org.junit.Test

class IntegridadeEBackupTest {
    private val registro = alimento(1, nutrientes = mapOf(Nutriente.FIBRA to 2.7, Nutriente.FERRO to 0.3))
    private val conteudo = ConteudoBackup(
        criadoEm = 1, perfil = MULHER_31, alimentos = listOf(registro), aguas = listOf(agua(1, 200)),
        sonos = listOf(sono(1, 7.0)), favoritas = emptyList(), alertas = emptyList(), consentimentos = emptyList(),
    )
    private val senha = "uma frase longa de teste"
    // Poucas iterações só para o teste ser rápido
    private fun chave() = CifraBackup.derivarChave(senha.toCharArray(), iteracoes = 1000)

    @Test fun `hash tem formato bytes32 e detecta mudanca`() {
        assertTrue(registro.hash.matches(Regex("0x[0-9a-f]{64}")))
        assertTrue(HashRegistro.confere(registro))
        assertFalse(HashRegistro.confere(registro.copy(gramas = 101.0)))
        assertFalse(HashRegistro.confere(registro.copy(nutrientes = registro.nutrientes + (Nutriente.FIBRA to 3.0))))
    }

    @Test fun `ordem dos nutrientes nao muda o hash`() {
        val invertido = registro.copy(nutrientes = registro.nutrientes.entries.reversed().associate { it.toPair() })
        assertEquals(registro.hash, HashRegistro.calcular(invertido))
    }

    @Test fun `sal diferente gera hash diferente para o mesmo conteudo`() {
        val a = registro.copy(sal = HashRegistro.novoSal())
        val b = registro.copy(sal = HashRegistro.novoSal())
        assertNotEquals(HashRegistro.calcular(a), HashRegistro.calcular(b))
    }

    @Test fun `formato do hash e estavel entre versoes`() {
        // Se este valor mudar, registros antigos deixam de conferir: crie uma nova versão do formato.
        val fixo = RegistroAgua("id-1", 1_766_000_000_000, "2025-12-17", 200, Origem.MANUAL, null, "00112233")
        val canonico = "ht1\nid=4:id-1\ndia=10:2025-12-17\nsal=8:00112233\ntipo=4:agua\n" +
            "instante=13:1766000000000\nml=3:200\norigem=6:MANUAL\nreferencia=0:\n"
        val esperado = "0x" + java.security.MessageDigest.getInstance("SHA-256")
            .digest(canonico.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(esperado, HashRegistro.calcular(fixo))
    }

    @Test fun `backup volta igual`() {
        val (lido, _) = CifraBackup.decifrar(CifraBackup.cifrar(conteudo, chave()), senha.toCharArray())
        assertEquals(conteudo, lido)
        assertEquals(0, lido.registrosAlterados())
    }

    @Test fun `chave recuperada serve para o proximo backup`() {
        val (_, chave) = CifraBackup.decifrar(CifraBackup.cifrar(conteudo, chave()), senha.toCharArray())
        assertEquals(conteudo, CifraBackup.decifrar(CifraBackup.cifrar(conteudo, chave), senha.toCharArray()).first)
    }

    @Test fun `senha errada nao abre`() {
        val arquivo = CifraBackup.cifrar(conteudo, chave())
        assertThrows(ErroBackup.SenhaIncorretaOuArquivoAlterado::class.java) {
            CifraBackup.decifrar(arquivo, "outra frase longa".toCharArray())
        }
    }

    @Test fun `alterar qualquer parte invalida o arquivo`() {
        val arquivo = CifraBackup.cifrar(conteudo, chave())
        for (posicao in listOf(0, 4, 8, 12, 30, arquivo.size - 1)) {
            val alterado = arquivo.copyOf().also { it[posicao] = (it[posicao].toInt() xor 1).toByte() }
            assertThrows("posição $posicao", ErroBackup::class.java) {
                CifraBackup.decifrar(alterado, senha.toCharArray())
            }
        }
    }

    @Test fun `arquivo qualquer e recusado sem derivar chave`() {
        assertThrows(ErroBackup.ArquivoInvalido::class.java) { CifraBackup.decifrar(ByteArray(10), senha.toCharArray()) }
        val exagerado = "HTBK".toByteArray() + byteArrayOf(1, 127, 127, 127, 127) + ByteArray(60)
        assertThrows(ErroBackup.ArquivoInvalido::class.java) { CifraBackup.decifrar(exagerado, senha.toCharArray()) }
    }

    @Test fun `arquivo cifrado nao contem texto legivel`() {
        val texto = CifraBackup.cifrar(conteudo, chave()).toString(Charsets.ISO_8859_1)
        assertFalse("Arroz" in texto)
        assertFalse("FEMININO" in texto)
    }

    @Test fun `leitura recusa conteudo acima do limite`() {
        val dados = ByteArray(40_000) { it.toByte() }
        assertArrayEquals(dados, dados.inputStream().lerAte(40_000))
        assertThrows(ErroBackup.ArquivoInvalido::class.java) { dados.inputStream().lerAte(39_999) }
    }
}
