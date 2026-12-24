package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Estatísticas profundas: o retrato que orienta decisão, não vaidade.
 * Retenção por tema ponderada pela dificuldade, domínio ponderado pelo
 * tamanho do tema, consistência real dos últimos 30 dias, melhor
 * horário QUANDO há amostra que sustente (senão, null honesto) e
 * recomendações derivadas dos números — nunca frases genéricas.
 */
enum class TendenciaConsistencia(val rotulo: String) {
    SUBINDO("Subindo"), ESTAVEL("Estável"), CAINDO("Caindo"),
    SEM_DADOS("Sem dados suficientes")
}

data class RetencaoTema(
    val tema: String,
    val retencaoMedia: Double,
    /** Cartão difícil retido pesa mais que cartão fácil retido. */
    val retencaoPonderadaDificuldade: Double,
    val dominio: Double,
    val respostas: Int,
    val taxaAcerto: Double
)

data class FaixaHorario(
    /** Hora local de início da faixa (0..23), já com o fuso aplicado. */
    val horaInicio: Int,
    val amostras: Int,
    /**
     * Índice de desempenho 0..1 dos cartões cuja última revisão caiu
     * nesta faixa (taxa de acerto histórica deles). É um indício para
     * experimentar horário, não uma sentença fisiológica.
     */
    val indiceDesempenho: Double
)

data class ConsistenciaEstudo(
    val diasUltimos7: Int,
    val diasUltimos14: Int,
    val diasUltimos30: Int,
    /** 0..1: presença nos últimos 30 dias, penalizando pausas longas. */
    val regularidade: Double,
    val maiorPausaRecenteDias: Int,
    val tendencia: TendenciaConsistencia
)

data class AnaliseProfundaEstudo(
    /** Domínio médio ponderado pelo tamanho de cada tema ativo. */
    val dominioPonderado: Double,
    val retencaoPonderada: Double,
    val retencaoPorTema: List<RetencaoTema>,
    val consistencia: ConsistenciaEstudo,
    /** Null quando a amostra não sustenta a afirmação. */
    val melhorHorario: FaixaHorario?,
    val calibracao: PerfilAprendizagem,
    /** Chaves: novo, 1 dia, 2–7, 8–21, 22–60, 61+ dias de intervalo. */
    val distribuicaoIntervalos: Map<String, Int>,
    val velocidadeMediaSegundos: Double,
    /** Ativos aprendidos cuja retenção cai abaixo de 70% em até 7 dias. */
    val cartoesEmRisco7Dias: Int,
    val temasMaisFracos: List<String>,
    val temasMaisFortes: List<String>,
    val recomendacoes: List<String>
)

object EstatisticasProfundas {

    /** Amostra mínima para ousar falar de melhor horário. */
    const val AMOSTRA_MINIMA_HORARIO = 15
    const val AMOSTRA_MINIMA_FAIXA = 5

    fun analisar(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long,
        deslocamentoFusoMinutos: Int = 0
    ): AnaliseProfundaEstudo {
        val ativos = cartoes.filter { !it.suspenso }
        val aprendidos = ativos.filter { it.aprendido }
        val dominios = Estatisticas.dominios(ativos, agoraMillis)

        val pesoTotal = dominios.sumOf { it.total }
        val dominioPonderado = if (pesoTotal == 0) 0.0 else {
            dominios.sumOf { it.dominio * it.total } / pesoTotal
        }
        val retencaoPonderada = if (aprendidos.isEmpty()) 0.0 else {
            val pesos = aprendidos.map { 0.6 + it.dificuldadeEfetiva }
            aprendidos.mapIndexed { i, cartao ->
                cartao.retencaoEstimada(agoraMillis) * pesos[i]
            }.sum() / pesos.sum()
        }

        val retencaoPorTema = dominios.map { dominio ->
            val doTema = ativos.filter { it.tema == dominio.tema }
            val aprendidosTema = doTema.filter { it.aprendido }
            val ponderada = if (aprendidosTema.isEmpty()) 0.0 else {
                val pesos = aprendidosTema.map { 0.6 + it.dificuldadeEfetiva }
                aprendidosTema.mapIndexed { i, cartao ->
                    cartao.retencaoEstimada(agoraMillis) * pesos[i]
                }.sum() / pesos.sum()
            }
            RetencaoTema(
                tema = dominio.tema,
                retencaoMedia = dominio.retencaoMedia,
                retencaoPonderadaDificuldade = ponderada,
                dominio = dominio.dominio,
                respostas = doTema.sumOf { it.revisoes },
                taxaAcerto = dominio.taxaAcerto
            )
        }.sortedWith(
            compareByDescending<RetencaoTema> { it.dominio }
                .thenBy { it.tema }
        )

        val consistencia = consistencia(diasEstudados, agoraMillis)
        val perfil = CalibracaoEstudo.perfil(cartoes)
        val diagnostico = DiagnosticoEstudo.diagnosticarBaralho(cartoes, agoraMillis)

        val comTempo = ativos.filter { it.tempoMedioRespostaMillis > 0L }
        val velocidade = if (comTempo.isEmpty()) 0.0 else {
            comTempo.sumOf {
                it.tempoMedioRespostaMillis.toDouble() * it.revisoes
            } / comTempo.sumOf { it.revisoes } / 1000.0
        }

        val emRisco = aprendidos.count { cartao ->
            MotorEspacamento.retencaoEm(
                cartao,
                diasDecorridos(cartao, agoraMillis) + 7.0
            ) < 0.70 && cartao.retencaoEstimada(agoraMillis) >= 0.70
        }

        val recomendacoes = mutableListOf<String>()
        if (diagnostico.sanguessugas.isNotEmpty()) {
            recomendacoes += diagnostico.recomendacaoPrincipal
        }
        retencaoPorTema.lastOrNull { it.respostas >= 5 }?.let { fraco ->
            if (fraco.dominio < 0.45) {
                recomendacoes += "Tema mais fraco: ${fraco.tema}. Sessões " +
                    "curtas e frequentes nele rendem mais que um mutirão."
            }
        }
        if (consistencia.tendencia == TendenciaConsistencia.CAINDO) {
            recomendacoes += "A consistência caiu nas últimas semanas. " +
                "Reduza a meta diária em vez de abandonar: bloco curto " +
                "todo dia reconstrói o ritmo."
        }
        if (perfil.nivel == NivelPerfil.SUPERCONFIANTE) {
            recomendacoes += perfil.recomendacao
        }
        if (emRisco >= 5) {
            recomendacoes += "$emRisco cartões entram em risco nos " +
                "próximos 7 dias: a previsão de carga mostra onde espalhar."
        }
        if (recomendacoes.isEmpty()) {
            recomendacoes += "Nada pedindo correção: mantenha cota de " +
                "novos pequena e revisão diária."
        }

        return AnaliseProfundaEstudo(
            dominioPonderado = dominioPonderado,
            retencaoPonderada = retencaoPonderada,
            retencaoPorTema = retencaoPorTema,
            consistencia = consistencia,
            melhorHorario = melhorHorario(ativos, deslocamentoFusoMinutos),
            calibracao = perfil,
            distribuicaoIntervalos = distribuicao(ativos),
            velocidadeMediaSegundos = velocidade,
            cartoesEmRisco7Dias = emRisco,
            temasMaisFracos = retencaoPorTema.takeLast(2)
                .map { it.tema }.reversed(),
            temasMaisFortes = retencaoPorTema.take(2).map { it.tema },
            recomendacoes = recomendacoes
        )
    }

    fun consistencia(
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): ConsistenciaEstudo {
        val hoje = Math.floorDiv(agoraMillis, Flashcard.DIA_MILLIS)
        fun naJanela(dias: Int): Int =
            diasEstudados.count { it in (hoje - dias + 1)..hoje }
        val ultimos7 = naJanela(7)
        val ultimos14 = naJanela(14)
        val ultimos30 = naJanela(30)
        val semanaAnterior = diasEstudados.count { it in (hoje - 13)..(hoje - 7) }

        // Maior pausa dentro dos últimos 30 dias (dias sem estudo seguidos),
        // contada só a partir do primeiro dia estudado da janela: quem
        // começou há uma semana não é punido pelos dias anteriores ao início.
        val primeiroDia = diasEstudados.filter { it in (hoje - 29)..hoje }
            .minOrNull() ?: hoje
        var maiorPausa = 0
        var pausaAtual = 0
        for (dia in primeiroDia..hoje) {
            if (dia in diasEstudados) {
                pausaAtual = 0
            } else {
                pausaAtual++
                maiorPausa = maxOf(maiorPausa, pausaAtual)
            }
        }
        // Sem nenhum dia nos últimos 30, regularidade é zero — o
        // termo da pausa não pode presentear quem parou há meses.
        val regularidade = if (ultimos30 == 0) 0.0 else {
            (ultimos30 / 30.0 * 0.75 +
                (1.0 - maiorPausa / 30.0) * 0.25).coerceIn(0.0, 1.0)
        }
        val tendencia = when {
            diasEstudados.size < 7 -> TendenciaConsistencia.SEM_DADOS
            // Parou de vez (nada em 14 dias, com histórico): é queda,
            // não estabilidade — 0 contra 0 não é ritmo mantido.
            ultimos14 == 0 -> TendenciaConsistencia.CAINDO
            ultimos7 >= semanaAnterior + 2 -> TendenciaConsistencia.SUBINDO
            ultimos7 <= semanaAnterior - 2 -> TendenciaConsistencia.CAINDO
            else -> TendenciaConsistencia.ESTAVEL
        }
        return ConsistenciaEstudo(
            diasUltimos7 = ultimos7,
            diasUltimos14 = ultimos14,
            diasUltimos30 = ultimos30,
            regularidade = regularidade,
            maiorPausaRecenteDias = maiorPausa,
            tendencia = tendencia
        )
    }

    /**
     * Melhor faixa de horário pelo histórico local. Exige amostra total
     * e por faixa; sem isso devolve null em vez de inventar um "seu
     * cérebro rende às 7h" sem evidência.
     */
    fun melhorHorario(
        cartoes: List<Flashcard>,
        deslocamentoFusoMinutos: Int = 0
    ): FaixaHorario? {
        val comHistorico = cartoes.filter {
            !it.suspenso && it.ultimaRevisaoMillis > 0L && it.revisoes >= 2
        }
        if (comHistorico.size < AMOSTRA_MINIMA_HORARIO) return null
        val porHora = comHistorico.groupBy { cartao ->
            val local = cartao.ultimaRevisaoMillis +
                deslocamentoFusoMinutos * 60_000L
            (Math.floorMod(local, Flashcard.DIA_MILLIS) / 3_600_000L).toInt()
        }
        return porHora.entries
            .filter { it.value.size >= AMOSTRA_MINIMA_FAIXA }
            .map { (hora, lista) ->
                val respostas = lista.sumOf { it.revisoes }
                val taxa = lista.sumOf { it.acertos }.toDouble() / respostas
                // Suaviza faixas pequenas para não coroar ruído.
                val indice = taxa * lista.size /
                    (lista.size + 3.0) + 0.5 * 3.0 / (lista.size + 3.0)
                FaixaHorario(hora, lista.size, indice)
            }
            // Desempate determinístico: mais amostras, depois a
            // faixa mais cedo do dia.
            .sortedWith(
                compareByDescending<FaixaHorario> { it.indiceDesempenho }
                    .thenByDescending { it.amostras }
                    .thenBy { it.horaInicio }
            )
            .firstOrNull()
    }

    private fun distribuicao(ativos: List<Flashcard>): Map<String, Int> {
        val faixas = linkedMapOf(
            "novo" to 0, "1 dia" to 0, "2–7 dias" to 0,
            "8–21 dias" to 0, "22–60 dias" to 0, "61+ dias" to 0
        )
        for (cartao in ativos) {
            val chave = when {
                cartao.novo -> "novo"
                cartao.intervaloDias <= 1 -> "1 dia"
                cartao.intervaloDias <= 7 -> "2–7 dias"
                cartao.intervaloDias <= 21 -> "8–21 dias"
                cartao.intervaloDias <= 60 -> "22–60 dias"
                else -> "61+ dias"
            }
            faixas[chave] = faixas.getValue(chave) + 1
        }
        return faixas
    }

    /** Dias decorridos desde a última revisão (para projetar retenção). */
    private fun diasDecorridos(cartao: Flashcard, agoraMillis: Long): Double {
        if (cartao.ultimaRevisaoMillis <= 0L) return 0.0
        return (agoraMillis - cartao.ultimaRevisaoMillis).coerceAtLeast(0L)
            .toDouble() / Flashcard.DIA_MILLIS
    }
}
