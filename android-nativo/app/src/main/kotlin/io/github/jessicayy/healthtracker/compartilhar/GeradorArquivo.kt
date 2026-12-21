package io.github.jessicayy.healthtracker.compartilhar

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.withTranslation
import io.github.jessicayy.healthtracker.nucleo.DadosCompartilhados
import io.github.jessicayy.healthtracker.nucleo.formatoBr
import java.io.File
import java.time.LocalDate

enum class Formato(val rotulo: String, val extensao: String, val mime: String) {
    PDF("PDF, para ler", "pdf", "application/pdf"),
    CSV("Planilha CSV, com códigos de integridade", "csv", "text/csv"),
}

object GeradorArquivo {
    private const val LARGURA = 595
    private const val ALTURA = 842
    private const val MARGEM = 48f

    /** Gera o arquivo na área temporária do app. O anterior é apagado antes. */
    fun gerar(contexto: Context, dados: DadosCompartilhados, formato: Formato): File {
        val pasta = File(contexto.cacheDir, "compartilhar").apply { deleteRecursively(); mkdirs() }
        val arquivo = File(pasta, "healthtracker-${dados.selecao.inicio}-a-${dados.selecao.fim}.${formato.extensao}")
        when (formato) {
            Formato.PDF -> escreverPdf(dados, arquivo)
            // A marca inicial faz o Excel reconhecer os acentos
            Formato.CSV -> arquivo.writeText("\uFEFF" + dados.csv())
        }
        return arquivo
    }

    /** Quem escolhe o destino e envia é a pessoa, pela tela de compartilhamento do Android. */
    fun intencaoDeEnvio(contexto: Context, arquivo: File, formato: Formato): Intent {
        val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.arquivos", arquivo)
        val envio = Intent(Intent.ACTION_SEND).apply {
            type = formato.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(envio, "Enviar arquivo")
    }

    private fun escreverPdf(dados: DadosCompartilhados, arquivo: File) {
        val titulo = tinta(18f, negrito = true)
        val subtitulo = tinta(13f, negrito = true)
        val corpo = tinta(10f)
        val documento = PdfDocument()
        var numeroPagina = 0
        var pagina: PdfDocument.Page? = null
        var y = 0f

        fun novaPagina() {
            pagina?.let(documento::finishPage)
            numeroPagina++
            pagina = documento.startPage(PdfDocument.PageInfo.Builder(LARGURA, ALTURA, numeroPagina).create())
            pagina!!.canvas.drawText("Página $numeroPagina", MARGEM, ALTURA - 24f, corpo)
            y = MARGEM
        }

        fun escrever(texto: String, estilo: TextPaint, espacoAntes: Float = 0f) {
            val bloco = StaticLayout.Builder
                .obtain(texto, 0, texto.length, estilo, (LARGURA - 2 * MARGEM).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            if (y + espacoAntes + bloco.height > ALTURA - MARGEM) novaPagina() else y += espacoAntes
            pagina!!.canvas.withTranslation(MARGEM, y) { bloco.draw(this) }
            y += bloco.height + 3f
        }

        try {
            novaPagina()
            escrever("Registros pessoais de bem-estar", titulo)
            escrever("Conteúdo escolhido: ${dados.selecao.descricao()}", corpo)
            escrever("Gerado em ${LocalDate.now().formatoBr()} pelo aplicativo HealthTracker, a pedido da própria pessoa.", corpo)
            escrever(
                "Informações registradas pela pessoa ou importadas de outros aplicativos. " +
                    "Não são laudo, exame ou diagnóstico.",
                corpo,
            )
            dados.secoes().forEach { secao ->
                escrever(secao.titulo, subtitulo, espacoAntes = 14f)
                secao.resumo.forEach { escrever(it, corpo) }
                escrever("Registros", tinta(10f, negrito = true), espacoAntes = 6f)
                secao.linhas.forEach { escrever(it, corpo) }
            }
            escrever(
                "Composição dos alimentos: TACO 4ª edição (NEPA/Unicamp, 2011) e Open Food Facts (licença ODbL).",
                corpo, espacoAntes = 14f,
            )
            documento.finishPage(pagina)
            arquivo.outputStream().use(documento::writeTo)
        } finally {
            documento.close()
        }
    }

    private fun tinta(tamanho: Float, negrito: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = tamanho
        typeface = if (negrito) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}
