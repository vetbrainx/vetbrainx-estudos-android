package com.vetbrainx.estudos.data.repository

import com.vetbrainx.estudos.domain.CamposBuscaCartao
import com.vetbrainx.estudos.domain.CamposBuscaNota
import com.vetbrainx.estudos.domain.TextoNormalizado
import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota

/**
 * Chaves de deduplicação e canonização, sobre a normalização única do
 * domínio ([TextoNormalizado]): "Repetição  Espaçada" e "repeticao
 * espacada" são a mesma chave — quem estuda digita como lembra, não
 * como o dicionário manda. A pontuação da busca mora no domínio
 * (ConsultaBusca/PontuadorBusca) para UI e repositório concordarem.
 */
internal object TextoBusca {

    fun normalizar(texto: String): String = TextoNormalizado.normalizar(texto)

    /** Chave de duplicado exato de cartão: frente + verso normalizados. */
    fun chaveCartao(frente: String, verso: String): String =
        normalizar(frente) + "\u0000" + normalizar(verso)

    /** Chave de duplicado exato de nota: título + corpo normalizados. */
    fun chaveNota(titulo: String, corpo: String): String =
        normalizar(titulo) + "\u0000" + normalizar(corpo)

    /** Só a frente normalizada: detectar quase-duplicado na importação. */
    fun chaveFrente(frente: String): String = normalizar(frente)

    /**
     * Pontuação por termos soltos (E entre eles), delegando ao
     * pontuador único do domínio. A busca completa, com operadores,
     * é [com.vetbrainx.estudos.domain.ConsultaBusca] +
     * [com.vetbrainx.estudos.domain.PontuadorBusca].
     */
    fun pontuar(cartao: Flashcard, termos: List<String>): Int? =
        com.vetbrainx.estudos.domain.PontuadorBusca.pontuarCartao(
            cartao,
            CamposBuscaCartao.de(cartao),
            com.vetbrainx.estudos.domain.ConsultaBusca(termos = termos),
            agoraMillis = Long.MAX_VALUE
        )
}

/**
 * Cache dos campos normalizados de busca, por cartão e por nota.
 *
 * Normalizar (NFD + remover marcas) é a parte cara da busca; pontuar
 * é barato. Sem cache, cada tecla (após o debounce) e cada emissão do
 * banco renormalizava o baralho inteiro — com 10 mil cartões
 * importados, trabalho repetido à toa. A entrada é validada pela
 * impressão digital do conteúdo buscável: cartão editado renormaliza,
 * cartão intacto reaproveita. Teto de entradas com limpeza simples:
 * memória limitada, nunca cresce sem fim.
 *
 * Seguro para concorrência (mapa sincronizado; a normalização em si
 * roda fora da trava sempre que possível).
 */
internal class CacheBusca {

    private data class EntradaCartao(
        val impressao: Int,
        val campos: CamposBuscaCartao
    )

    private data class EntradaNota(
        val impressao: Int,
        val campos: CamposBuscaNota
    )

    private val cartoes = HashMap<Int, EntradaCartao>()
    private val notas = HashMap<Int, EntradaNota>()
    private val trava = Any()

    fun camposDe(cartao: Flashcard): CamposBuscaCartao {
        val impressao = impressaoCartao(cartao)
        synchronized(trava) {
            cartoes[cartao.id]?.takeIf { it.impressao == impressao }
                ?.let { return it.campos }
        }
        val campos = CamposBuscaCartao.de(cartao)
        synchronized(trava) {
            if (cartoes.size >= MAXIMO_ENTRADAS) cartoes.clear()
            cartoes[cartao.id] = EntradaCartao(impressao, campos)
        }
        return campos
    }

    fun camposDe(nota: Nota): CamposBuscaNota {
        val impressao = impressaoNota(nota)
        synchronized(trava) {
            notas[nota.id]?.takeIf { it.impressao == impressao }
                ?.let { return it.campos }
        }
        val campos = CamposBuscaNota.de(nota)
        synchronized(trava) {
            if (notas.size >= MAXIMO_ENTRADAS) notas.clear()
            notas[nota.id] = EntradaNota(impressao, campos)
        }
        return campos
    }

    /** Entradas guardadas (diagnóstico e teste). */
    fun tamanho(): Int = synchronized(trava) { cartoes.size + notas.size }

    private fun impressaoCartao(cartao: Flashcard): Int {
        var resultado = cartao.frente.hashCode()
        resultado = 31 * resultado + cartao.verso.hashCode()
        resultado = 31 * resultado + cartao.tema.hashCode()
        resultado = 31 * resultado + cartao.explicacao.hashCode()
        resultado = 31 * resultado + cartao.tags.hashCode()
        return resultado
    }

    private fun impressaoNota(nota: Nota): Int {
        var resultado = nota.titulo.hashCode()
        resultado = 31 * resultado + nota.corpo.hashCode()
        resultado = 31 * resultado + nota.tema.hashCode()
        resultado = 31 * resultado + nota.tags.hashCode()
        return resultado
    }

    private companion object {
        /** Acima do teto de importação: o baralho inteiro cabe. */
        const val MAXIMO_ENTRADAS = 20_000
    }
}

/**
 * Sanitização das tags que a pessoa digita: apara, remove caracteres
 * de controle (o separador de armazenamento é um deles), descarta
 * vazias, deduplica ignorando acento/caixa mantendo a primeira forma
 * escrita, e limita quantidade e tamanho para o cartão continuar
 * legível em qualquer tela.
 */
internal object SanitizadorTags {

    const val MAXIMO_TAGS = 20
    const val TAMANHO_MAXIMO = 40

    fun sanitizar(tags: List<String>): List<String> {
        val vistas = mutableSetOf<String>()
        val resultado = mutableListOf<String>()
        for (bruta in tags) {
            val limpa = limpar(bruta)
            if (limpa.isEmpty()) continue
            if (!vistas.add(TextoBusca.normalizar(limpa))) continue
            resultado.add(limpa)
            if (resultado.size >= MAXIMO_TAGS) break
        }
        return resultado
    }

    /**
     * Equivale a `filter { !isISOControl }.trim().take(40).trim()`, mas
     * numa passada só e parando ao atingir o tamanho máximo: tag colada
     * de um arquivo gigante não é copiada inteira para virar 40 letras.
     */
    private fun limpar(bruta: String): String {
        val sb = StringBuilder(TAMANHO_MAXIMO)
        var comecou = false
        for (c in bruta) {
            if (c.isISOControl()) continue
            if (!comecou && c.isWhitespace()) continue
            comecou = true
            sb.append(c)
            if (sb.length >= TAMANHO_MAXIMO) break
        }
        // O take(40) pode cortar no meio de espaços: apara o fim,
        // como o trim() final da forma original.
        var fim = sb.length
        while (fim > 0 && sb[fim - 1].isWhitespace()) fim--
        return sb.substring(0, fim)
    }
}
