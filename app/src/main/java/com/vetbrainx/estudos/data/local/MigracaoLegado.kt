package com.vetbrainx.estudos.data.local

import com.vetbrainx.estudos.domain.model.Flashcard

/** Progresso guardado pela versão anterior (SharedPreferences). */
data class ProgressoLegado(
    val intervaloDias: Int,
    val proximaRevisaoMillis: Long,
    val acertos: Int,
    val erros: Int
)

/** Fonte do progresso legado; abstraída para o repositório ser testável. */
interface FonteProgressoLegado {
    fun ler(): Map<Int, ProgressoLegado>
    fun limpar()
}

/**
 * Aplica o progresso legado sobre o baralho semente. Puro e defensivo:
 * valores fora do intervalo são presos ao válido em vez de derrubar a
 * primeira abertura após o upgrade.
 */
object MigracaoLegado {

    /** Teto de revisões por cartão vindo de dado legado/importado. */
    const val MAXIMO_REVISOES = 1_000_000

    fun aplicar(
        cartoes: List<Flashcard>,
        legado: Map<Int, ProgressoLegado>
    ): List<Flashcard> {
        if (legado.isEmpty()) return cartoes
        return cartoes.map { cartao ->
            val progresso = legado[cartao.id] ?: return@map cartao
            cartao.copy(
                intervaloDias = progresso.intervaloDias
                    .coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS),
                proximaRevisaoMillis = progresso.proximaRevisaoMillis.coerceAtLeast(0L),
                // Teto generoso: contador absurdo não transborda
                // acertos+erros nem envenena as estatísticas.
                acertos = progresso.acertos.coerceIn(0, MAXIMO_REVISOES),
                erros = progresso.erros.coerceIn(0, MAXIMO_REVISOES)
            )
        }
    }
}
