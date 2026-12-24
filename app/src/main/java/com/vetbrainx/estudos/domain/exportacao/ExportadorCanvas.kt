package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.Constelacao
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Constelações como quadro aberto (.canvas): nós e arestas em JSON,
 * no formato público de quadro que outros cadernos leem — o mapa do
 * conhecimento da pessoa não fica preso neste app (posse vitalícia
 * como interoperabilidade). Reescrito do zero: posições em círculo
 * determinístico a partir do brilho de cada tema, arestas com a força
 * da sinapse. Importar um .canvas de volta traz os nós de texto como
 * notas (ver [ImportadorCanvas]).
 */
object ExportadorCanvas {

    fun exportar(constelacao: Constelacao): String {
        val sb = StringBuilder()
        sb.append("{\n  \"nodes\": [")
        val total = constelacao.estrelas.size
        constelacao.estrelas.forEachIndexed { indice, estrela ->
            val angulo = if (total <= 1) {
                0.0
            } else {
                2.0 * PI * indice / total
            }
            // Tema mais brilhante, mais perto do centro do céu.
            val raio = 600.0 * (1.15 - estrela.brilho.coerceIn(0.0, 1.0))
            val x = (cos(angulo) * raio).toInt()
            val y = (sin(angulo) * raio).toInt()
            val largura = (220 + 180 * estrela.raioRelativo).toInt()
            if (indice > 0) sb.append(',')
            sb.append("\n    {")
            sb.append("\"id\": ").append(jsonTexto(idTema(estrela.tema)))
            sb.append(", \"type\": \"text\"")
            sb.append(", \"text\": ").append(
                jsonTexto(
                    "# ${estrela.tema}\n\n" +
                        "Domínio ${(estrela.dominio * 100).toInt()}% · " +
                        "${estrela.dominados}/${estrela.total} dominados · " +
                        estrela.nivel.rotulo
                )
            )
            sb.append(", \"x\": $x, \"y\": $y")
            sb.append(", \"width\": $largura, \"height\": 140")
            sb.append('}')
        }
        if (total > 0) sb.append("\n  ")
        sb.append("],\n  \"edges\": [")
        constelacao.sinapses.forEachIndexed { indice, sinapse ->
            if (indice > 0) sb.append(',')
            sb.append("\n    {")
            sb.append("\"id\": ").append(jsonTexto("sinapse-$indice"))
            sb.append(", \"fromNode\": ").append(jsonTexto(idTema(sinapse.temaA)))
            sb.append(", \"toNode\": ").append(jsonTexto(idTema(sinapse.temaB)))
            sb.append(", \"label\": ").append(
                jsonTexto("força ${(sinapse.forca * 100).toInt()}%")
            )
            sb.append('}')
        }
        if (constelacao.sinapses.isNotEmpty()) sb.append("\n  ")
        sb.append("]\n}\n")
        return sb.toString()
    }

    /** Id estável de nó a partir do tema (sem acento/caixa/espaço). */
    internal fun idTema(tema: String): String =
        "tema-" + tema.lowercase()
            .map { if (it.isLetterOrDigit()) it else '-' }
            .joinToString("")
            .trim('-')
            .ifEmpty { "sem-nome" }

    private fun jsonTexto(texto: String): String {
        val sb = StringBuilder("\"")
        for (ch in texto) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.append('"').toString()
    }
}

/**
 * Importação de quadro .canvas: cada nó de texto vira uma nota (o
 * primeiro "# título" do nó é o título), para o mapa feito fora
 * entrar no caderno sem perder o conteúdo. Arestas não viram dado —
 * as ligações renascem dos [[wikilinks]] e das tags.
 */
internal object ImportadorCanvas {

    fun pareceCanvas(texto: String): Boolean {
        val limpo = texto.trimStart().removePrefix("\uFEFF").trimStart()
        return limpo.startsWith("{") && limpo.contains("\"nodes\"") &&
            limpo.contains("\"edges\"")
    }

    fun importar(texto: String): DadosImportados {
        val raiz = JsonMinimo.analisar(
            texto.trim().removePrefix("\uFEFF").trim()
        ) as? JsonValor.Objeto
            ?: throw IllegalArgumentException(
                "Este arquivo não parece um quadro .canvas válido."
            )
        val nos = (raiz.campos["nodes"] as? JsonValor.Lista)?.itens
            .orEmpty()
        var invalidos = 0
        val notas = mutableListOf<com.vetbrainx.estudos.domain.model.Nota>()
        for (no in nos.take(ImportadorDados.MAXIMO_ITENS)) {
            val obj = no as? JsonValor.Objeto
            val textoNo = obj?.let {
                ImportadorDados.texto(it, "text")
            }?.trim()
            if (textoNo.isNullOrEmpty()) {
                invalidos++
                continue
            }
            val linhas = textoNo.lines()
            val primeira = linhas.firstOrNull { it.isNotBlank() }?.trim()
            val titulo: String
            val corpo: String
            if (primeira != null && primeira.startsWith("# ")) {
                titulo = primeira.removePrefix("# ").trim()
                corpo = linhas.dropWhile { it.isBlank() }
                    .drop(1).joinToString("\n").trim()
            } else {
                titulo = primeira?.take(120) ?: ""
                corpo = textoNo
            }
            if (titulo.isBlank() && corpo.isBlank()) {
                invalidos++
                continue
            }
            notas += com.vetbrainx.estudos.domain.model.Nota(
                titulo = titulo.take(
                    ImportadorDados.MAXIMO_CARACTERES_TITULO_NOTA
                ),
                corpo = corpo.take(
                    ImportadorDados.MAXIMO_CARACTERES_CORPO_NOTA
                )
            )
        }
        if (notas.isEmpty()) {
            throw IllegalArgumentException(
                "Este quadro .canvas não tem nós de texto para importar."
            )
        }
        return DadosImportados(
            cartoes = emptyList(),
            notas = notas,
            virada = null,
            plano = null,
            formatoProprio = false,
            invalidos = invalidos,
            formato = FormatoImportacao.CANVAS
        )
    }
}
