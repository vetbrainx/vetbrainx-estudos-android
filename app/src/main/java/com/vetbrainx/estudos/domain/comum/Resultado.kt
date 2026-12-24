package com.vetbrainx.estudos.domain.comum

/**
 * Resultado explícito de operações que podem falhar. Nada de exceção
 * vazando para a UI nem de null ambíguo: quem chama decide o que mostrar.
 *
 * Imutável e seguro para compartilhar entre threads. Se a
 * transformação de [mapear]/[dobrar] lançar, é erro de programação e
 * propaga — Resultado não é um try/catch disfarçado.
 */
sealed interface Resultado<out T> {
    data class Sucesso<T>(val valor: T) : Resultado<T>
    data class Falha(val erro: ErroEstudo) : Resultado<Nothing>

    val ehSucesso: Boolean get() = this is Sucesso

    fun <R> mapear(transformar: (T) -> R): Resultado<R> = when (this) {
        is Sucesso -> Sucesso(transformar(valor))
        is Falha -> this
    }

    /** Valor ou null — só para onde a falha já foi tratada antes. */
    fun valorOuNull(): T? = (this as? Sucesso)?.valor

    /** Valor ou um padrão gentil quando a operação falhou. */
    fun ouPadrao(padrao: @UnsafeVariance T): T = valorOuNull() ?: padrao

    /** Trata sucesso e falha num ponto só, sem exceção vazando. */
    fun <R> dobrar(
        aoSucesso: (T) -> R,
        aoFalhar: (ErroEstudo) -> R
    ): R = when (this) {
        is Sucesso -> aoSucesso(valor)
        is Falha -> aoFalhar(erro)
    }
}
