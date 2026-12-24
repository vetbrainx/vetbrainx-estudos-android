package com.vetbrainx.estudos.domain.comum

/**
 * Relógio injetável: produção usa o do aparelho; teste usa um fixo.
 * Sem isso, regra de agendamento não é testável de forma determinística.
 * Implementações devem ser seguras para leitura de qualquer thread.
 */
fun interface Relogio {
    fun agoraMillis(): Long

    companion object {
        val SISTEMA: Relogio = Relogio { System.currentTimeMillis() }
    }
}

/**
 * Relógio manual para testes e simulações (previsão de carga, Virada):
 * o tempo só anda quando mandam, e anda de forma explícita — nunca para
 * trás e nunca transbordando em silêncio. Leitura é `@Volatile`: outra
 * thread enxerga o avanço sem sincronização extra.
 */
class RelogioManual(agoraInicial: Long) : Relogio {

    @Volatile
    var agora: Long = agoraInicial
        private set

    override fun agoraMillis(): Long = agora

    fun avancarMillis(millis: Long): Long {
        require(millis >= 0) { "relógio manual não anda para trás: $millis" }
        agora = Math.addExact(agora, millis)
        return agora
    }

    fun avancarDias(dias: Long): Long =
        avancarMillis(Math.multiplyExact(dias, MILLIS_POR_DIA))

    private companion object {
        const val MILLIS_POR_DIA: Long = 24L * 60L * 60L * 1000L
    }
}
