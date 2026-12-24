package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Planejamento do dia e da semana (espírito NeuroStudyX): a pessoa vê
 * a carga que vem, escolhe uma meta honesta e o plano distribui sem
 * empilhar. Progresso é mostrado como avanço da linha de produção —
 * pauta do dia, revisão feita, domínio acumulado — nunca como dívida.
 */
data class DiaPlanejado(
    /** 0 = hoje, 1 = amanhã, ... */
    val deslocamentoDias: Int,
    val vencendo: Int,
    val criticos: Int,
    val tempoEstimadoMinutos: Int,
    /** Carga acima do teto saudável: sugerir antecipar ou adiar novos. */
    val sobrecarregado: Boolean
)

data class PlanoSemana(
    val dias: List<DiaPlanejado>,
    val totalSemana: Int,
    val diaMaisPesado: Int,
    val sugestao: String
)

data class MetaDiaria(
    val cartoesMeta: Int,
    val minutosMeta: Int,
    /** Frase de compromisso do dia, gerada do plano real. */
    val compromisso: String
)

object Planejamento {

    fun semana(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        configuracao: ConfiguracaoFila = ConfiguracaoFila()
    ): PlanoSemana {
        val dias = (0 until 7).map { deslocamento ->
            val inicio = agoraMillis + deslocamento * Flashcard.DIA_MILLIS
            val fim = inicio + Flashcard.DIA_MILLIS
            val doDia = cartoes.filter { cartao ->
                // Dia 0 é a janela de 24h a partir de agora (como na
                // previsão de carga): vencido OU vencendo hoje. Antes,
                // quem vencia em 12h não aparecia em dia nenhum.
                !cartao.novo && !cartao.suspenso && if (deslocamento == 0) {
                    cartao.proximaRevisaoMillis < fim
                } else {
                    cartao.proximaRevisaoMillis in inicio until fim
                }
            }
            DiaPlanejado(
                deslocamentoDias = deslocamento,
                vencendo = doDia.size,
                // Crítico é no dia dele, não hoje: retenção de hoje
                // subestima o risco de quem vence daqui a 5 dias.
                criticos = doDia.count {
                    it.retencaoEstimada(maxOf(inicio, agoraMillis)) < 0.60
                },
                tempoEstimadoMinutos = (doDia.sumOf {
                    MotorEspacamento.tempoEsperadoMillis(it)
                } / 60_000).toInt(),
                sobrecarregado = doDia.size > configuracao.maximoPorDia
            )
        }
        val maisPesado = dias.maxByOrNull { it.vencendo }
        return PlanoSemana(
            dias = dias,
            totalSemana = dias.sumOf { it.vencendo },
            diaMaisPesado = maisPesado?.deslocamentoDias ?: 0,
            sugestao = when {
                dias.all { it.vencendo == 0 } ->
                    "Semana leve: bom momento para avançar nos cartões novos."
                dias.any { it.sobrecarregado } ->
                    "Há um dia pesado à frente. Antecipar parte da revisão " +
                        "em dias leves mantém o ritmo sem maratona."
                (maisPesado?.vencendo ?: 0) >= 20 ->
                    "Carga concentrada num dia só. Poucos minutos diários " +
                        "espalham melhor que um mutirão."
                else -> "Carga equilibrada. Constância vence intensidade."
            }
        )
    }

    /**
     * Meta do dia derivada da fila real e do tempo que a pessoa tem:
     * nunca promete mais do que cabe, nunca pede menos que o resgate.
     */
    fun metaDoDia(plano: PlanoDoDia, minutosDisponiveis: Int): MetaDiaria {
        val minutos = minutosDisponiveis.coerceAtLeast(0)
        val porTempo = if (plano.tempoEstimadoMinutos <= 0) plano.fila.size
        else (plano.fila.size.toDouble() * minutos /
            plano.tempoEstimadoMinutos).toInt()
        val meta = minOf(plano.fila.size, maxOf(porTempo, minOf(plano.criticos, plano.fila.size)))
            .coerceAtLeast(if (plano.fila.isEmpty()) 0 else 1)
        return MetaDiaria(
            cartoesMeta = meta,
            minutosMeta = minutos,
            compromisso = when {
                plano.fila.isEmpty() ->
                    "Hoje a fila está zerada. Descansar também é estudar."
                meta >= plano.fila.size ->
                    "Hoje: fechar a fila de ${plano.fila.size} cartões " +
                        "em cerca de ${plano.tempoEstimadoMinutos} min."
                else ->
                    "Hoje: $meta cartões em $minutos min, " +
                        "começando pelos que mais correm risco de esquecer."
            }
        )
    }

    /**
     * Plano até uma data-alvo (prova, apresentação, concurso): distribui
     * os cartões novos restantes pelos dias que faltam, reserva a reta
     * final só para revisão (estrear conteúdo na véspera não consolida)
     * e diz com honestidade se cabe no tempo — e, se não cabe, o que
     * priorizar em vez de prometer milagre.
     */
    fun planoAteDataAlvo(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        dataAlvoMillis: Long,
        minutosPorDia: Int = 30,
        configuracao: ConfiguracaoFila = ConfiguracaoFila()
    ): PlanoAteProva {
        require(minutosPorDia in 1..480) {
            "minutos por dia fora do intervalo: $minutosPorDia"
        }
        val ativos = cartoes.filter { !it.suspenso }
        val diasRestantes = ((dataAlvoMillis - agoraMillis) /
            Flashcard.DIA_MILLIS).toInt().coerceAtLeast(0)
        val novosRestantes = ativos.count { it.novo }
        // Reta final: últimos 2 dias (ou 15% do prazo) sem estreia.
        val diasRetaFinal = when {
            diasRestantes <= 2 -> diasRestantes
            diasRestantes <= 10 -> 2
            else -> maxOf(2, diasRestantes * 15 / 100)
        }
        val diasParaNovos = (diasRestantes - diasRetaFinal).coerceAtLeast(0)
        val novosPorDiaNecessarios = when {
            novosRestantes == 0 -> 0
            diasParaNovos == 0 -> novosRestantes
            else -> (novosRestantes + diasParaNovos - 1) / diasParaNovos
        }

        val horizonte = diasRestantes.coerceIn(1, PrevisorCarga.HORIZONTE_MAXIMO_DIAS)
        val previsao = PrevisorCarga.prever(
            cartoes, agoraMillis,
            horizonteDias = horizonte,
            tetoDiario = configuracao.maximoPorDia,
            novosPorDia = novosPorDiaNecessarios
                .coerceAtMost(configuracao.maximoNovosPorDia)
        )
        val cargaMedia = previsao.mediaDiaria
        val minutosNecessarios = previsao.dias
            .map { it.tempoEstimadoMinutos }.average()
            .let { if (it.isNaN()) 0 else kotlin.math.ceil(it).toInt() }

        val dominios = Estatisticas.dominios(ativos, agoraMillis)
        val temasPrioritarios = dominios
            .sortedWith(
                compareBy<DominioTema> { it.dominio }.thenBy { it.tema }
            )
            .take(3)
            .map { it.tema }
        val distribuicaoNovos = ativos.filter { it.novo }
            .groupingBy { it.tema }.eachCount()
            .entries.sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key }
            )
            .associate { it.key to it.value }

        val viavel = diasRestantes > 0 &&
            novosPorDiaNecessarios <= configuracao.maximoNovosPorDia &&
            minutosNecessarios <= minutosPorDia &&
            cargaMedia <= configuracao.maximoPorDia

        return PlanoAteProva(
            diasRestantes = diasRestantes,
            novosRestantes = novosRestantes,
            diasParaNovos = diasParaNovos,
            diasRetaFinal = diasRetaFinal,
            novosPorDiaNecessarios = novosPorDiaNecessarios,
            revisoesPrevistasTotal = previsao.totalPrevisto,
            cargaMediaDiaria = cargaMedia,
            minutosNecessariosPorDia = minutosNecessarios,
            viavel = viavel,
            temasPrioritarios = temasPrioritarios,
            distribuicaoNovosPorTema = distribuicaoNovos,
            recomendacao = when {
                diasRestantes == 0 ->
                    "É hoje. Nada de conteúdo novo: revise só os críticos " +
                        "e confie no que foi construído."
                novosRestantes == 0 ->
                    "Sem cartões novos pendentes: o plano é manter as " +
                        "revisões em dia até a data, com reta final leve."
                diasParaNovos == 0 ->
                    "Reta final: não estreia mais conteúdo. Priorize os " +
                        "temas fracos e os cartões em risco."
                !viavel && novosPorDiaNecessarios >
                    configuracao.maximoNovosPorDia ->
                    "Não cabe estrear tudo com qualidade: seriam " +
                        "$novosPorDiaNecessarios novos/dia. Priorize " +
                        temasPrioritarios.joinToString(", ") +
                        " e suspenda o que não cai nesta prova."
                !viavel ->
                    "A carga pede ~$minutosNecessarios min/dia e você tem " +
                        "$minutosPorDia. Aumente o bloco ou reduza a cota " +
                        "de novos: constância possível vence plano perfeito."
                else ->
                    "Plano viável: $novosPorDiaNecessarios novos/dia por " +
                        "$diasParaNovos dias e $diasRetaFinal dia(s) de " +
                        "reta final só revisando."
            }
        )
    }
}

/** Plano até a prova/data-alvo: números e recomendação honesta. */
data class PlanoAteProva(
    val diasRestantes: Int,
    val novosRestantes: Int,
    /** Dias em que ainda estreia conteúdo novo. */
    val diasParaNovos: Int,
    /** Dias finais reservados só para revisão. */
    val diasRetaFinal: Int,
    val novosPorDiaNecessarios: Int,
    /** Revisões previstas no horizonte simulado (máx. 90 dias). */
    val revisoesPrevistasTotal: Int,
    val cargaMediaDiaria: Double,
    val minutosNecessariosPorDia: Int,
    val viavel: Boolean,
    /** Temas mais fracos: onde o tempo rende mais. */
    val temasPrioritarios: List<String>,
    val distribuicaoNovosPorTema: Map<String, Int>,
    val recomendacao: String
)
