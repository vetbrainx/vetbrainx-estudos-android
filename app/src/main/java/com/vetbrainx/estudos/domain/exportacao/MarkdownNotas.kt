package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.model.Nota

/**
 * Notas em Markdown com propriedades (frontmatter), formato aberto
 * que qualquer caderno de notas lê — posse vitalícia também no texto
 * livre. Reescrito do zero: exportamos título, tema, tags, fixada e
 * tempos como propriedades simples `chave: valor`; importamos isso de
 * volta e também Markdown comum (primeiro `# título` vira o título,
 * o resto é o corpo). Wikilinks `[[assunto]]` no corpo viajam como
 * texto e voltam a ligar na rede de conhecimento ao importar.
 *
 * Várias notas num arquivo só: separadas por uma linha `---` seguida
 * do frontmatter da próxima (o mesmo separador do frontmatter).
 */
internal object MarkdownNotas {

    fun exportar(notas: List<Nota>): String {
        val sb = StringBuilder()
        notas.forEachIndexed { indice, nota ->
            if (indice > 0) sb.append("\n")
            sb.append("---\n")
            sb.append("titulo: ").append(escaparValor(nota.titulo)).append('\n')
            if (nota.tema.isNotEmpty()) {
                sb.append("tema: ").append(escaparValor(nota.tema)).append('\n')
            }
            if (nota.tags.isNotEmpty()) {
                sb.append("tags: [")
                    .append(nota.tags.joinToString(", ") { escaparValor(it) })
                    .append("]\n")
            }
            sb.append("fixada: ").append(nota.fixada).append('\n')
            sb.append("criadaMillis: ").append(nota.criadaMillis).append('\n')
            sb.append("atualizadaMillis: ")
                .append(nota.atualizadaMillis).append('\n')
            sb.append("---\n\n")
            if (nota.titulo.isNotBlank()) {
                sb.append("# ").append(nota.titulo.trim()).append("\n\n")
            }
            sb.append(nota.corpo.trim()).append('\n')
        }
        return sb.toString()
    }

    /** true quando o texto parece Markdown de nota (frontmatter ou título). */
    fun pareceMarkdown(texto: String): Boolean {
        val limpo = texto.trimStart().removePrefix("\uFEFF").trimStart()
        return limpo.startsWith("---\n") || limpo.startsWith("---\r\n") ||
            limpo.startsWith("# ")
    }

    fun importar(texto: String): DadosImportados {
        val blocos = dividirBlocos(texto.removePrefix("\uFEFF"))
        var invalidos = 0
        val notas = mutableListOf<Nota>()
        for (bloco in blocos) {
            val nota = analisarBloco(bloco)
            if (nota == null) {
                if (bloco.isNotBlank()) invalidos++
            } else {
                notas += nota
            }
            if (notas.size >= ImportadorDados.MAXIMO_ITENS) break
        }
        if (notas.isEmpty()) {
            throw IllegalArgumentException(
                "Este arquivo não parece uma nota em Markdown: " +
                    "nenhum título ou texto foi encontrado."
            )
        }
        return DadosImportados(
            cartoes = emptyList(),
            notas = notas,
            virada = null,
            plano = null,
            formatoProprio = false,
            invalidos = invalidos,
            formato = FormatoImportacao.MARKDOWN
        )
    }

    /**
     * Divide em blocos: cada frontmatter `---...---` abre um bloco
     * novo. Sem frontmatter, o arquivo inteiro é uma nota só.
     */
    private fun dividirBlocos(texto: String): List<String> {
        val linhas = texto.lines()
        val blocos = mutableListOf<String>()
        var atual = mutableListOf<String>()
        var i = 0
        var dentroFrontmatter = false
        while (i < linhas.size) {
            val linha = linhas[i]
            if (linha.trim() == "---") {
                if (!dentroFrontmatter && atual.any { it.isNotBlank() } &&
                    pareceFrontmatter(linhas, i)
                ) {
                    // Começo da próxima nota.
                    blocos += atual.joinToString("\n")
                    atual = mutableListOf()
                }
                dentroFrontmatter = !dentroFrontmatter &&
                    pareceFrontmatter(linhas, i)
                atual += linha
                i++
                continue
            }
            atual += linha
            i++
        }
        if (atual.any { it.isNotBlank() }) {
            blocos += atual.joinToString("\n")
        }
        return blocos
    }

    /** O `---` em [indice] abre um frontmatter (fecha adiante com chave:)? */
    private fun pareceFrontmatter(linhas: List<String>, indice: Int): Boolean {
        var j = indice + 1
        var viuChave = false
        while (j < linhas.size && j <= indice + 30) {
            val linha = linhas[j].trim()
            if (linha == "---") return viuChave
            if (linha.contains(':')) viuChave = true
            j++
        }
        return false
    }

    private fun analisarBloco(bloco: String): Nota? {
        val linhas = bloco.lines()
        var propriedades = emptyMap<String, String>()
        var inicioCorpo = 0
        if (linhas.firstOrNull { it.isNotBlank() }?.trim() == "---") {
            val abertura = linhas.indexOfFirst { it.trim() == "---" }
            val fechamento = (abertura + 1 until linhas.size)
                .firstOrNull { linhas[it].trim() == "---" }
            if (fechamento != null) {
                propriedades = linhas.subList(abertura + 1, fechamento)
                    .mapNotNull { linha ->
                        val corte = linha.indexOf(':')
                        if (corte <= 0) {
                            null
                        } else {
                            linha.substring(0, corte).trim().lowercase() to
                                linha.substring(corte + 1).trim()
                        }
                    }
                    .toMap()
                inicioCorpo = fechamento + 1
            }
        }
        var corpoLinhas = linhas.drop(inicioCorpo)
        // Primeiro "# título" vira título se a propriedade não declara.
        var titulo = propriedades["titulo"]?.let { desescaparValor(it) } ?: ""
        val indiceTitulo = corpoLinhas.indexOfFirst { it.isNotBlank() }
        if (indiceTitulo >= 0 &&
            corpoLinhas[indiceTitulo].trimStart().startsWith("# ")
        ) {
            if (titulo.isBlank()) {
                titulo = corpoLinhas[indiceTitulo].trimStart()
                    .removePrefix("# ").trim()
            }
            corpoLinhas = corpoLinhas.drop(indiceTitulo + 1)
        }
        val corpo = corpoLinhas.joinToString("\n").trim()
        if (titulo.isBlank() && corpo.isBlank()) return null
        if (titulo.length > ImportadorDados.MAXIMO_CARACTERES_TITULO_NOTA ||
            corpo.length > ImportadorDados.MAXIMO_CARACTERES_CORPO_NOTA
        ) return null
        return Nota(
            id = 0,
            titulo = titulo,
            corpo = corpo,
            tema = propriedades["tema"]?.let { desescaparValor(it) }
                ?.take(ImportadorDados.MAXIMO_CARACTERES_TEMA) ?: "",
            fixada = propriedades["fixada"]?.lowercase() in
                setOf("true", "sim", "1"),
            criadaMillis = propriedades["criadamillis"]
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            atualizadaMillis = propriedades["atualizadamillis"]
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            tags = analisarTagsPropriedade(propriedades["tags"])
        )
    }

    private fun analisarTagsPropriedade(bruto: String?): List<String> {
        if (bruto.isNullOrBlank()) return emptyList()
        return bruto.trim()
            .removePrefix("[").removeSuffix("]")
            .split(',')
            .map { desescaparValor(it.trim()) }
            .filter { it.isNotEmpty() }
    }

    /** Valor de propriedade: aspas quando o texto pede (dois-pontos etc.). */
    private fun escaparValor(valor: String): String {
        val limpo = valor.replace("\n", " ").trim()
        return if (limpo.any { it in ":#[]{}'\"" } || limpo.isEmpty()) {
            "\"" + limpo.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        } else {
            limpo
        }
    }

    private fun desescaparValor(valor: String): String {
        val limpo = valor.trim()
        return if (limpo.length >= 2 && limpo.first() == '"' &&
            limpo.last() == '"'
        ) {
            limpo.substring(1, limpo.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        } else {
            limpo.removeSurrounding("'")
        }
    }
}
