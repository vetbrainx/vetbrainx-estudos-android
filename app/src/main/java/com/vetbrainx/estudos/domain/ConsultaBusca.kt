package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota
import java.text.Normalizer
import java.util.Locale

/**
 * Normalização de texto para busca, deduplicação e canonização: sem
 * acentos, sem caixa, espaços colapsados. "Repetição  Espaçada" e
 * "repeticao espacada" viram a mesma chave — quem estuda digita como
 * lembra, não como o dicionário manda.
 *
 * Sem estado e seguro para qualquer thread. Tem caminho rápido para
 * texto já normalizado (o caso comum em chaves e termos sem acento).
 * Vive no domínio (sem Android) para repositório e UI usarem a MESMA
 * regra — busca local e busca do banco nunca divergem.
 */
object TextoNormalizado {

    private val marcasCombinantes = Regex("\\p{Mn}+")
    private val espacos = Regex("\\s+")

    fun normalizar(texto: String): String {
        if (jaNormalizado(texto)) return texto
        val decomposto = Normalizer.normalize(texto, Normalizer.Form.NFD)
        return marcasCombinantes.replace(decomposto, "")
            .lowercase(Locale.ROOT)
            .let { espacos.replace(it, " ") }
            .trim()
    }

    /**
     * true se [texto] já é a própria forma normalizada: só ASCII
     * minúsculo, sem espaço nas pontas nem duplicado. Qualquer dúvida
     * (acento, maiúscula, tabulação) cai no caminho completo.
     */
    private fun jaNormalizado(texto: String): Boolean {
        if (texto.isEmpty()) return true
        var anteriorEraEspaco = true // espaço inicial reprova
        for (c in texto) {
            when {
                c == ' ' -> {
                    if (anteriorEraEspaco) return false
                    anteriorEraEspaco = true
                }
                c.code in 33..126 && !c.isUpperCase() ->
                    anteriorEraEspaco = false
                else -> return false
            }
        }
        return !anteriorEraEspaco // espaço final reprova
    }
}

/**
 * Campos de um cartão já normalizados para a busca. Quem busca muito
 * (o repositório) guarda isto em cache por cartão: normalizar é a
 * parte cara, pontuar é barato.
 */
data class CamposBuscaCartao(
    val frente: String,
    val verso: String,
    val tema: String,
    val explicacao: String,
    val tags: List<String>
) {
    companion object {
        fun de(cartao: Flashcard): CamposBuscaCartao = CamposBuscaCartao(
            frente = TextoNormalizado.normalizar(cartao.frente),
            verso = TextoNormalizado.normalizar(cartao.verso),
            tema = TextoNormalizado.normalizar(cartao.tema),
            explicacao = TextoNormalizado.normalizar(cartao.explicacao),
            tags = cartao.tags.map { TextoNormalizado.normalizar(it) }
        )
    }
}

/** Campos de uma nota já normalizados para a busca. */
data class CamposBuscaNota(
    val titulo: String,
    val corpo: String,
    val tema: String,
    val tags: List<String>
) {
    companion object {
        fun de(nota: Nota): CamposBuscaNota = CamposBuscaNota(
            titulo = TextoNormalizado.normalizar(nota.titulo),
            corpo = TextoNormalizado.normalizar(nota.corpo),
            tema = TextoNormalizado.normalizar(nota.tema),
            tags = nota.tags.map { TextoNormalizado.normalizar(it) }
        )
    }
}

/**
 * Consulta de busca analisada: termos soltos (E entre eles), frases
 * exatas entre aspas, exclusões com `-`, e filtros nomeados.
 *
 * Sintaxe (tudo sem acento/caixa, como o resto da busca):
 *  - `memoria prova` — os dois termos, em qualquer campo;
 *  - `"repeticao espacada"` — a frase exata;
 *  - `-suino` — exclui quem contém o termo;
 *  - `tag:revisao`, `tema:matematica` — etiqueta/tema (contém);
 *  - `favorito`, `vencido`, `novo`, `dominado`, `suspenso`, `meu`
 *    (cartões) e `fixada` (notas) — filtros de estado;
 *  - prefixo desconhecido (`http:x`) é termo comum, não erro.
 *
 * Consulta só de filtros é válida: `favorito vencido` lista os
 * favoritos vencidos. Consulta vazia casa com tudo (pontuação 0).
 */
data class ConsultaBusca(
    val termos: List<String> = emptyList(),
    val frases: List<String> = emptyList(),
    val excluidos: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val temas: List<String> = emptyList(),
    val apenasFavoritos: Boolean = false,
    val apenasVencidos: Boolean = false,
    val apenasNovos: Boolean = false,
    val apenasDominados: Boolean = false,
    val apenasSuspensos: Boolean = false,
    val apenasMeus: Boolean = false,
    val apenasFixadas: Boolean = false
) {
    val vazia: Boolean
        get() = termos.isEmpty() && frases.isEmpty() && excluidos.isEmpty() &&
            tags.isEmpty() && temas.isEmpty() && !apenasFavoritos &&
            !apenasVencidos && !apenasNovos && !apenasDominados &&
            !apenasSuspensos && !apenasMeus && !apenasFixadas

    companion object {
        private val filtrosEstado = setOf(
            "favorito", "favoritos", "vencido", "vencidos", "novo", "novos",
            "dominado", "dominados", "suspenso", "suspensos", "meu", "meus",
            "fixada", "fixadas"
        )

        /** Analisa o texto digitado; nunca lança — texto estranho vira termo. */
        fun analisar(consulta: String): ConsultaBusca {
            val termos = mutableListOf<String>()
            val frases = mutableListOf<String>()
            val excluidos = mutableListOf<String>()
            val tags = mutableListOf<String>()
            val temas = mutableListOf<String>()
            var favoritos = false
            var vencidos = false
            var novos = false
            var dominados = false
            var suspensos = false
            var meus = false
            var fixadas = false

            for (pedaco in pedacos(consulta)) {
                if (pedaco.startsWith("\"")) {
                    val frase = TextoNormalizado.normalizar(
                        pedaco.trim('"')
                    )
                    if (frase.isNotEmpty()) frases += frase
                    continue
                }
                val normalizado = TextoNormalizado.normalizar(pedaco)
                if (normalizado.isEmpty()) continue
                when {
                    normalizado.startsWith("-") && normalizado.length > 1 ->
                        excluidos += normalizado.drop(1)
                    normalizado.startsWith("tag:") ->
                        normalizado.drop(4).takeIf { it.isNotEmpty() }
                            ?.let { tags += it }
                    normalizado.startsWith("tema:") ->
                        normalizado.drop(5).takeIf { it.isNotEmpty() }
                            ?.let { temas += it }
                    normalizado in filtrosEstado -> when (normalizado) {
                        "favorito", "favoritos" -> favoritos = true
                        "vencido", "vencidos" -> vencidos = true
                        "novo", "novos" -> novos = true
                        "dominado", "dominados" -> dominados = true
                        "suspenso", "suspensos" -> suspensos = true
                        "meu", "meus" -> meus = true
                        else -> fixadas = true
                    }
                    else -> termos += normalizado
                }
            }
            return ConsultaBusca(
                termos = termos.distinct(),
                frases = frases.distinct(),
                excluidos = excluidos.distinct(),
                tags = tags.distinct(),
                temas = temas.distinct(),
                apenasFavoritos = favoritos,
                apenasVencidos = vencidos,
                apenasNovos = novos,
                apenasDominados = dominados,
                apenasSuspensos = suspensos,
                apenasMeus = meus,
                apenasFixadas = fixadas
            )
        }

        /** Pedaços separados por espaço, respeitando aspas de frase. */
        private fun pedacos(consulta: String): List<String> {
            val resultado = mutableListOf<String>()
            var i = 0
            while (i < consulta.length) {
                while (i < consulta.length && consulta[i].isWhitespace()) i++
                if (i >= consulta.length) break
                if (consulta[i] == '"') {
                    val fecha = consulta.indexOf('"', i + 1)
                    if (fecha < 0) {
                        resultado += consulta.substring(i)
                        break
                    }
                    resultado += consulta.substring(i, fecha + 1)
                    i = fecha + 1
                } else {
                    var j = i
                    while (j < consulta.length &&
                        !consulta[j].isWhitespace()
                    ) j++
                    resultado += consulta.substring(i, j)
                    i = j
                }
            }
            return resultado
        }
    }
}

/**
 * Pontuação de busca: null = não casa; maior = mais relevante.
 * Frente/título pesam mais que tema/tags, que pesam mais que
 * verso/corpo/explicação; começo de palavra e frase exata ganham
 * bônus. Filtros de estado são portões (passa/não passa), não pontos.
 */
object PontuadorBusca {

    fun pontuarCartao(
        cartao: Flashcard,
        campos: CamposBuscaCartao,
        consulta: ConsultaBusca,
        agoraMillis: Long
    ): Int? {
        if (consulta.apenasFavoritos && !cartao.favorito) return null
        if (consulta.apenasSuspensos && !cartao.suspenso) return null
        if (consulta.apenasMeus && !cartao.criadoPeloUsuario) return null
        if (consulta.apenasNovos && !cartao.novo) return null
        if (consulta.apenasDominados && !cartao.dominado) return null
        if (consulta.apenasVencidos &&
            (cartao.suspenso || cartao.novo || !cartao.vencido(agoraMillis))
        ) return null
        if (!casaTemaETags(campos.tema, campos.tags, consulta)) return null

        var pontos = 0
        for (termo in consulta.termos) {
            pontos += when {
                campos.frente.startsWith(termo) -> 10
                comecaPalavra(campos.frente, termo) -> 7
                campos.frente.contains(termo) -> 5
                campos.tema.contains(termo) -> 4
                campos.tags.any { it == termo } -> 4
                campos.tags.any { it.contains(termo) } -> 3
                campos.verso.contains(termo) -> 2
                campos.explicacao.contains(termo) -> 1
                else -> return null
            }
        }
        for (frase in consulta.frases) {
            pontos += when {
                campos.frente.contains(frase) -> 12
                campos.verso.contains(frase) -> 6
                campos.explicacao.contains(frase) -> 4
                else -> return null
            }
        }
        for (excluido in consulta.excluidos) {
            if (campos.frente.contains(excluido) ||
                campos.verso.contains(excluido) ||
                campos.tema.contains(excluido) ||
                campos.explicacao.contains(excluido) ||
                campos.tags.any { it.contains(excluido) }
            ) return null
        }
        return pontos
    }

    fun pontuarNota(
        nota: Nota,
        campos: CamposBuscaNota,
        consulta: ConsultaBusca
    ): Int? {
        if (consulta.apenasFixadas && !nota.fixada) return null
        // Filtros de cartão não se aplicam a nota: ignorados, não fatais.
        if (!casaTemaETags(campos.tema, campos.tags, consulta)) return null

        var pontos = 0
        for (termo in consulta.termos) {
            pontos += when {
                campos.titulo.startsWith(termo) -> 10
                comecaPalavra(campos.titulo, termo) -> 7
                campos.titulo.contains(termo) -> 5
                campos.tema.contains(termo) -> 4
                campos.tags.any { it == termo } -> 4
                campos.tags.any { it.contains(termo) } -> 3
                campos.corpo.contains(termo) -> 2
                else -> return null
            }
        }
        for (frase in consulta.frases) {
            pontos += when {
                campos.titulo.contains(frase) -> 12
                campos.corpo.contains(frase) -> 6
                else -> return null
            }
        }
        for (excluido in consulta.excluidos) {
            if (campos.titulo.contains(excluido) ||
                campos.corpo.contains(excluido) ||
                campos.tema.contains(excluido) ||
                campos.tags.any { it.contains(excluido) }
            ) return null
        }
        return pontos
    }

    private fun casaTemaETags(
        temaNormalizado: String,
        tagsNormalizadas: List<String>,
        consulta: ConsultaBusca
    ): Boolean {
        for (tema in consulta.temas) {
            if (!temaNormalizado.contains(tema)) return false
        }
        for (tag in consulta.tags) {
            if (tagsNormalizadas.none { it.contains(tag) }) return false
        }
        return true
    }

    /** O termo aparece no começo de alguma palavra do texto? */
    private fun comecaPalavra(texto: String, termo: String): Boolean {
        var indice = texto.indexOf(termo)
        while (indice >= 0) {
            if (indice == 0 || !texto[indice - 1].isLetterOrDigit()) {
                return true
            }
            indice = texto.indexOf(termo, indice + 1)
        }
        return false
    }
}
