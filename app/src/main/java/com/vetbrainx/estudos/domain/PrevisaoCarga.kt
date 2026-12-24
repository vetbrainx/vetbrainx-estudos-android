package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import kotlin.math.floor

/**
 * Previsão de carga futura honesta: quantos cartões vencem por dia nos
 * próximos 14/30 dias — incluindo as revisões que NASCEM das revisões
 * de hoje. Contar só o vencimento atual subestima a semana: quem revisa
 * 40 cartões hoje os reencontra espalhados pelos dias seguintes.
 *
 * A simulação é determinística e otimista de propósito (acerto típico,
 * confiança neutra): é o cenário de quem mantém o ritmo. Erros trariam
 * retornos em minutos, não carga nova em dias distantes. Cartões
 * suspensos não geram carga; novos só entram se a cota diária de
 * estreia for informada.
 */
data class DiaCargaPrevista(
    /** 0 = hoje (janela de 24h a partir de agora), 1 = amanhã, ... */
    val deslocamentoDias: Int,
    /** Vencimentos já agendados que caem neste dia. */
    val vencimentosDiretos: Int,
    /** Revisões geradas pela simulação de acertos anteriores. */
    val revisoesSimuladas: Int,
    /** Cartões novos estreando neste dia (cota informada). */
    val novosIntroduzidos: Int,
    val total: Int,
    /** Vencidos hoje com retenção abaixo de 60% (só no dia 0). */
    val criticos: Int,
    val tempoEstimadoMinutos: Int,
    val sobrecarregado: Boolean
)

data class PrevisaoCargaDetalhada(
    val dias: List<DiaCargaPrevista>,
    val horizonteDias: Int,
    val totalPrevisto: Int,
    val mediaDiaria: Double,
    /** Deslocamento do dia mais pesado; 0 se tudo zerado. */
    val diaMaisPesado: Int,
    val diasSobrecarregados: List<Int>,
    val novosPendentes: Int,
    val suspensosIgnorados: Int,
    val recomendacao: String
)

object PrevisorCarga {

    const val HORIZONTE_MAXIMO_DIAS = 90

    fun prever14Dias(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        tetoDiario: Int = 40,
        novosPorDia: Int = 0
    ): PrevisaoCargaDetalhada = prever(cartoes, agoraMillis, 14, tetoDiario, novosPorDia)

    fun prever30Dias(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        tetoDiario: Int = 40,
        novosPorDia: Int = 0
    ): PrevisaoCargaDetalhada = prever(cartoes, agoraMillis, 30, tetoDiario, novosPorDia)

    fun prever(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        horizonteDias: Int = 14,
        tetoDiario: Int = 40,
        novosPorDia: Int = 0
    ): PrevisaoCargaDetalhada {
        require(horizonteDias in 1..HORIZONTE_MAXIMO_DIAS) {
            "horizonte fora de 1..$HORIZONTE_MAXIMO_DIAS: $horizonteDias"
        }
        require(tetoDiario >= 1) { "teto diário deve ser positivo: $tetoDiario" }
        require(novosPorDia >= 0) { "novos por dia não pode ser negativo" }

        val diretos = IntArray(horizonteDias)
        val simuladas = IntArray(horizonteDias)
        val introduzidos = IntArray(horizonteDias)
        val tempoMillis = LongArray(horizonteDias)
        var criticosHoje = 0

        fun balde(millis: Long): Int {
            val deslocamento = floor(
                (millis - agoraMillis).toDouble() / Flashcard.DIA_MILLIS
            ).toInt()
            return maxOf(0, deslocamento)
        }

        // Simula a trajetória de um cartão a partir de um vencimento:
        // acerta no dia, reagenda pelo motor real, repete no horizonte.
        fun simularTrajetoria(
            inicial: Flashcard,
            primeiroVencimento: Long,
            contarPrimeiro: Boolean = false
        ) {
            var cartao = inicial
            var vencimento = primeiroVencimento
            var voltas = 0
            while (voltas < 16) {
                val dia = balde(vencimento)
                if (dia >= horizonteDias) return
                if (voltas > 0 || contarPrimeiro) {
                    simuladas[dia]++
                    tempoMillis[dia] += MotorEspacamento.tempoEsperadoMillis(cartao)
                }
                val quando = maxOf(vencimento, agoraMillis)
                cartao = cartao.responderAdaptativo(
                    AvaliacaoResposta(Desempenho.ACERTOU, confianca = 3), quando
                ).first
                vencimento = cartao.proximaRevisaoMillis
                voltas++
            }
        }

        val ativos = cartoes.filter { !it.suspenso }
        for (cartao in ativos) {
            if (cartao.novo) continue
            val dia = balde(cartao.proximaRevisaoMillis)
            if (dia < horizonteDias) {
                diretos[dia]++
                tempoMillis[dia] += MotorEspacamento.tempoEsperadoMillis(cartao)
                if (dia == 0 && cartao.retencaoEstimada(agoraMillis) < 0.60) {
                    criticosHoje++
                }
            }
            simularTrajetoria(cartao, cartao.proximaRevisaoMillis)
        }

        // Estreia de novos na cota diária: cada estreia de hoje é uma
        // revisão amanhã — é assim que a carga futura nasce.
        val novos = ativos.filter { it.novo }
            .sortedWith(compareBy({ it.dificuldadeBase }, { it.id }))
        if (novosPorDia > 0) {
            var indice = 0
            for (dia in 0 until horizonteDias) {
                var estreias = 0
                while (estreias < novosPorDia && indice < novos.size) {
                    val cartao = novos[indice++]
                    introduzidos[dia]++
                    tempoMillis[dia] += MotorEspacamento.tempoEsperadoMillis(cartao)
                    val estreiaMillis = agoraMillis + dia * Flashcard.DIA_MILLIS
                    val estreado = cartao.responderAdaptativo(
                        AvaliacaoResposta(Desempenho.ACERTOU, confianca = 3),
                        estreiaMillis
                    ).first
                    simularTrajetoria(estreado, estreado.proximaRevisaoMillis, contarPrimeiro = true)
                    estreias++
                }
                if (indice >= novos.size) break
            }
        }

        val dias = (0 until horizonteDias).map { dia ->
            val total = diretos[dia] + simuladas[dia] + introduzidos[dia]
            DiaCargaPrevista(
                deslocamentoDias = dia,
                vencimentosDiretos = diretos[dia],
                revisoesSimuladas = simuladas[dia],
                novosIntroduzidos = introduzidos[dia],
                total = total,
                criticos = if (dia == 0) criticosHoje else 0,
                tempoEstimadoMinutos = (tempoMillis[dia] / 60_000.0)
                    .let { kotlin.math.ceil(it).toInt() },
                sobrecarregado = total > tetoDiario
            )
        }
        val totalPrevisto = dias.sumOf { it.total }
        val maisPesado = dias.maxByOrNull { it.total }
        val sobrecarregados = dias.filter { it.sobrecarregado }
            .map { it.deslocamentoDias }

        return PrevisaoCargaDetalhada(
            dias = dias,
            horizonteDias = horizonteDias,
            totalPrevisto = totalPrevisto,
            mediaDiaria = if (horizonteDias == 0) 0.0
            else totalPrevisto.toDouble() / horizonteDias,
            diaMaisPesado = maisPesado?.deslocamentoDias ?: 0,
            diasSobrecarregados = sobrecarregados,
            novosPendentes = novos.size,
            suspensosIgnorados = cartoes.count { it.suspenso },
            recomendacao = when {
                totalPrevisto == 0 && novos.isEmpty() ->
                    "Horizonte limpo: nada vencendo. Bom momento para " +
                        "criar cartões do que você está aprendendo agora."
                totalPrevisto == 0 ->
                    "Sem revisões no horizonte: avance nos ${novos.size} " +
                        "cartões novos em cota pequena e diária."
                sobrecarregados.isNotEmpty() ->
                    "Carga acima do teto em ${sobrecarregados.size} dia(s). " +
                        "Reduza a cota de novos e antecipe revisões em dias " +
                        "leves: constância espalha o que o mutirão empilha."
                criticosHoje > 0 ->
                    "$criticosHoje cartão(ões) crítico(s) hoje. Resgatar " +
                        "agora achata a curva dos próximos dias."
                else ->
                    "Carga sustentável no horizonte. Mantenha a cota de " +
                        "novos e o ritmo diário."
            }
        )
    }
}
