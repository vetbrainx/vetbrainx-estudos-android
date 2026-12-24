package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota

/**
 * Rede de conhecimento do estudo: wikilinks `[[assunto]]` escritos nas
 * notas (e nos cartões) viram ligações reais entre nota, cartão e
 * tema, com backlinks automáticos ("quem aponta para cá").
 *
 * Conceito clássico de caderno ligado, reescrito do zero para o nosso
 * domínio: sem sintaxe nova para aprender além dos colchetes duplos,
 * resolução sem acento/caixa (como a busca), link quebrado é contado
 * e mostrado — nunca some em silêncio nem derruba a leitura.
 */

enum class TipoNoRede { NOTA, CARTAO, TEMA }

/** Um nó da rede: nota, cartão ou tema, identificado de forma estável. */
data class NoRede(
    val tipo: TipoNoRede,
    /** Id da nota/cartão; 0 para tema (identificado pelo nome). */
    val id: Int,
    val rotulo: String
) {
    val chave: String get() = "${tipo.name}:$id:${rotulo.lowercase()}"
}

/** Ligação dirigida de um nó para outro, nascida de um `[[link]]`. */
data class VinculoRede(
    val de: NoRede,
    val para: NoRede,
    /** Texto como a pessoa escreveu dentro dos colchetes. */
    val textoLink: String
)

/**
 * A rede inteira num retrato: vínculos resolvidos, backlinks por nó,
 * links quebrados (apontam para o que ainda não existe — convite a
 * criar, não erro) e nós órfãos (sem nenhuma ligação).
 */
data class RedeConhecimento(
    val vinculos: List<VinculoRede> = emptyList(),
    val backlinks: Map<NoRede, List<NoRede>> = emptyMap(),
    val linksQuebrados: List<Pair<NoRede, String>> = emptyList(),
    val orfaos: List<NoRede> = emptyList()
) {
    /** Quem aponta para [no] (backlinks), sem repetição. */
    fun quemApontaPara(no: NoRede): List<NoRede> =
        backlinks[no].orEmpty()

    companion object {
        val VAZIA = RedeConhecimento()
    }
}

object RedeConhecimentoBuilder {

    private val padraoLink = Regex("""\[\[([^\[\]\n]{1,200})]]""")

    /** Textos de `[[links]]` num conteúdo, na ordem, sem repetição. */
    fun extrairLinks(texto: String): List<String> =
        padraoLink.findAll(texto)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { TextoNormalizado.normalizar(it) }
            .toList()

    /**
     * Monta a rede a partir de notas e cartões. Um `[[link]]` resolve,
     * nesta ordem: título de nota, frente de cartão, nome de tema —
     * tudo sem acento/caixa. Auto-ligação (nota ligando para si) é
     * ignorada. Cartão suspenso continua na rede: pausa de revisão
     * não é apagamento de conhecimento.
     */
    fun montar(
        notas: List<Nota>,
        cartoes: List<Flashcard>
    ): RedeConhecimento {
        val nosNotas = notas.map { NoRede(TipoNoRede.NOTA, it.id, it.titulo) }
        val nosCartoes = cartoes.map {
            NoRede(TipoNoRede.CARTAO, it.id, it.frente)
        }
        val temas = (cartoes.map { it.tema } + notas.map { it.tema })
            .filter { it.isNotBlank() }
            .distinctBy { TextoNormalizado.normalizar(it) }
        val nosTemas = temas.map { NoRede(TipoNoRede.TEMA, 0, it) }

        val porRotulo = mutableMapOf<String, NoRede>()
        // Ordem de precedência: tema entra primeiro (perde), depois
        // cartão, depois nota (vence) — sobrescrita intencional.
        for (no in nosTemas) {
            porRotulo[TextoNormalizado.normalizar(no.rotulo)] = no
        }
        for (no in nosCartoes) {
            porRotulo[TextoNormalizado.normalizar(no.rotulo)] = no
        }
        for (no in nosNotas) {
            if (no.rotulo.isNotBlank()) {
                porRotulo[TextoNormalizado.normalizar(no.rotulo)] = no
            }
        }

        val vinculos = mutableListOf<VinculoRede>()
        val quebrados = mutableListOf<Pair<NoRede, String>>()
        val vistos = mutableSetOf<Pair<String, String>>()

        fun processar(de: NoRede, textos: List<String>) {
            for (texto in textos) {
                for (link in extrairLinks(texto)) {
                    val alvo = porRotulo[TextoNormalizado.normalizar(link)]
                    if (alvo == null) {
                        quebrados += de to link
                    } else if (alvo.chave != de.chave &&
                        vistos.add(de.chave to alvo.chave)
                    ) {
                        vinculos += VinculoRede(de, alvo, link)
                    }
                }
            }
        }

        notas.forEachIndexed { indice, nota ->
            processar(nosNotas[indice], listOf(nota.titulo, nota.corpo))
        }
        cartoes.forEachIndexed { indice, cartao ->
            processar(
                nosCartoes[indice],
                listOf(cartao.frente, cartao.verso, cartao.explicacao)
            )
        }

        val backlinks = vinculos.groupBy { it.para }
            .mapValues { (_, lista) ->
                lista.map { it.de }.distinctBy { it.chave }
            }
        val ligados = mutableSetOf<String>()
        for (vinculo in vinculos) {
            ligados += vinculo.de.chave
            ligados += vinculo.para.chave
        }
        val orfaos = (nosNotas + nosCartoes)
            .filter { it.chave !in ligados }

        return RedeConhecimento(
            vinculos = vinculos,
            backlinks = backlinks,
            linksQuebrados = quebrados
                .distinctBy { it.first.chave to TextoNormalizado.normalizar(it.second) },
            orfaos = orfaos
        )
    }
}
