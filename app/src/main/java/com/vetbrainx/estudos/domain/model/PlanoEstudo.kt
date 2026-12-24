package com.vetbrainx.estudos.domain.model

/**
 * Dia da semana sem depender de java.time (que exige API 26 ou desugar;
 * o minSdk é 24). A conversão a partir de "dias desde 1970-01-01"
 * (uma quinta-feira) é aritmética pura e testável.
 */
enum class DiaSemana(val rotulo: String) {
    SEGUNDA("segunda"), TERCA("terça"), QUARTA("quarta"), QUINTA("quinta"),
    SEXTA("sexta"), SABADO("sábado"), DOMINGO("domingo");

    companion object {
        /** [epochDay] = dias desde 1970-01-01 (quinta-feira). */
        fun deEpochDay(epochDay: Long): DiaSemana {
            // 1970-01-01 foi quinta (índice 3 com segunda=0).
            val indice = Math.floorMod(epochDay + 3, 7L).toInt()
            return entries[indice]
        }

        fun deMillis(millis: Long): DiaSemana =
            deEpochDay(Math.floorDiv(millis, Flashcard.DIA_MILLIS))
    }
}

/**
 * Plano de estudo de quem estuda: quantos cartões por dia, em quais
 * dias, em sessões de quantos minutos. É planejamento como compromisso
 * gentil — meta alcançável, não cobrança.
 */
data class PlanoEstudo(
    val metaDiariaCartoes: Int = 10,
    val diasSemana: Set<DiaSemana> = DiaSemana.entries.toSet(),
    val minutosPorSessao: Int = 15
) {
    init {
        require(metaDiariaCartoes in 1..META_MAXIMA) {
            "meta diária fora do intervalo 1..$META_MAXIMA: $metaDiariaCartoes"
        }
        require(diasSemana.isNotEmpty()) { "o plano precisa de ao menos um dia" }
        require(minutosPorSessao in 1..MINUTOS_MAXIMOS) {
            "minutos por sessão fora do intervalo: $minutosPorSessao"
        }
    }

    companion object {
        const val META_MAXIMA = 200
        const val MINUTOS_MAXIMOS = 240
        val PADRAO = PlanoEstudo()
    }
}
