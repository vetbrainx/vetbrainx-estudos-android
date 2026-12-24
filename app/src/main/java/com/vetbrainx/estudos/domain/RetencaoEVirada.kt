package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Direção e retenção da sessão + Virada de identidade, em código puro.
 *
 * Gancho de abertura: a sessão começa com uma pergunta que puxa — o
 * cartão em maior risco, um tema fraco ou a sequência em jogo — nunca
 * com uma tela vazia. Micro-recompensa: cada acerto/marco devolve um
 * sinal imediato e específico (o que exatamente fortaleceu). Loop de
 * retorno: ao fechar, a pessoa sabe quando voltar e o que a espera.
 *
 * Virada: identidade verificável. A pessoa declara "sou o tipo de
 * pessoa que estuda mesmo quando..." e o app registra a decisão e
 * verifica todo dia com um fato, não com motivação vazia: estudou ou
 * não estudou. Identidade se prova em dias, não em frases.
 */

// ---------------------------------------------------------- gancho/recompensa

data class GanchoSessao(
    val titulo: String,
    val detalhe: String,
    /** Cartão sugerido para abrir a sessão, se houver. */
    val cartaoAberturaId: Int?
)

data class MicroRecompensa(
    val mensagem: String,
    /** Pontos de constância da sessão (sinal, não moeda). */
    val pontos: Int,
    val marcoAtingido: String?
)

data class ConviteRetorno(
    val quandoMillis: Long,
    val mensagem: String
)

object RetencaoSessao {

    fun ganchoDeAbertura(
        plano: PlanoDoDia,
        sequenciaDias: Int,
        agoraMillis: Long
    ): GanchoSessao {
        val critico = plano.fila.maxByOrNull {
            1.0 - it.retencaoEstimada(agoraMillis)
        }
        return when {
            plano.fila.isEmpty() -> GanchoSessao(
                "Fila zerada. Céu limpo.",
                "Nada vencendo agora. Que tal conhecer cartões novos ou " +
                    "revisar um tema que você quer dominar?",
                null
            )
            plano.criticos > 0 && critico != null -> GanchoSessao(
                "Um cartão está prestes a ser esquecido.",
                "\"${critico.frente}\" — resgatar agora, no limite do " +
                    "esquecimento, é o que mais fortalece a memória.",
                critico.id
            )
            sequenciaDias >= 2 -> GanchoSessao(
                "$sequenciaDias dias seguidos. Hoje mantém o ritmo.",
                "São ${plano.fila.size} cartões, cerca de " +
                    "${plano.tempoEstimadoMinutos} min. Um bloco e pronto.",
                plano.fila.firstOrNull()?.id
            )
            plano.temasFoco.isNotEmpty() -> GanchoSessao(
                "Foco de hoje: ${plano.temasFoco.joinToString(" e ")}.",
                "É onde o domínio mais pode crescer nesta sessão.",
                plano.fila.firstOrNull()?.id
            )
            else -> GanchoSessao(
                "Poucos minutos, todo dia — o ritmo que constrói.",
                "${plano.fila.size} cartões esperando, " +
                    "~${plano.tempoEstimadoMinutos} min no seu ritmo.",
                plano.fila.firstOrNull()?.id
            )
        }
    }

    /** Recompensa imediata e específica a cada resposta. */
    fun microRecompensa(
        avaliacao: AvaliacaoResposta,
        cartaoAtualizado: Flashcard,
        acertosSeguidosNaSessao: Int
    ): MicroRecompensa {
        val marco = when {
            acertosSeguidosNaSessao == 5 -> "Cinco acertos seguidos na sessão"
            acertosSeguidosNaSessao == 10 -> "Dez acertos seguidos na sessão"
            cartaoAtualizado.sequenciaAcertos == 3 &&
                cartaoAtualizado.lapsos > 0 -> "Cartão recuperado após lapso"
            Estatisticas.dominado(cartaoAtualizado) &&
                cartaoAtualizado.sequenciaAcertos == 3 -> "Novo cartão dominado"
            else -> null
        }
        val (mensagem, pontos) = when {
            avaliacao.ilusaoDeFluencia ->
                "Erro valioso: você descobriu uma ideia errada. Isso é ouro." to 3
            avaliacao.desempenho == Desempenho.DOMINOU ->
                "Domínio tranquilo. Essa estrela brilha mais forte." to 3
            avaliacao.desempenho == Desempenho.ACERTOU && avaliacao.bemCalibrada ->
                "Acerto com autoconhecimento: confiança e resultado alinhados." to 2
            avaliacao.desempenho.acertou ->
                "Acerto registrado. A memória acabou de ficar mais forte." to 2
            avaliacao.confiancaLimitada <= 2 ->
                "Você sabia que não sabia — e agora sabe. Calibração perfeita." to 2
            else -> "Erro é dado, não derrota. O cartão volta no prazo certo." to 1
        }
        return MicroRecompensa(
            mensagem = if (marco != null) "$marco. $mensagem" else mensagem,
            pontos = pontos + if (marco != null) 5 else 0,
            marcoAtingido = marco
        )
    }

    /** Fecha o loop: quando voltar e o que espera, sem pressão. */
    fun conviteDeRetorno(
        cartoes: List<Flashcard>,
        agoraMillis: Long
    ): ConviteRetorno {
        val ativos = cartoes.filter { !it.suspenso }
        val proxima = ativos.filter { !it.novo && !it.vencido(agoraMillis) }
            .minByOrNull { it.proximaRevisaoMillis }
        val novos = ativos.count { it.novo }
        return when {
            proxima != null -> ConviteRetorno(
                proxima.proximaRevisaoMillis,
                "Próxima revisão no prazo dela — perto do esquecimento, " +
                    "onde fixa. Até lá, descanse sem culpa."
            )
            novos > 0 -> ConviteRetorno(
                agoraMillis + Flashcard.DIA_MILLIS,
                "Amanhã há $novos cartões novos esperando para nascer " +
                    "na sua constelação."
            )
            else -> ConviteRetorno(
                agoraMillis + Flashcard.DIA_MILLIS,
                "Tudo dominado por agora. Volte amanhã para manter o céu aceso."
            )
        }
    }
}

// ------------------------------------------------------------------- Virada

/**
 * Registro de decisão de identidade: a frase é da pessoa, o app só
 * guarda e verifica. Ex.: "sou o tipo de pessoa que estuda mesmo
 * quando o dia foi cansativo".
 */
data class DecisaoIdentidade(
    val frase: String,
    val registradaEmMillis: Long,
    /** Dias epoch em que a pessoa confirmou a verificação diária. */
    val diasVerificados: Set<Long> = emptySet()
) {
    companion object {
        /** Modelo oferecido, editável — a decisão tem que soar como a pessoa. */
        const val MODELO =
            "Sou o tipo de pessoa que estuda mesmo quando o dia foi cansativo."
    }
}

data class VerificacaoDiaria(
    val estudouHoje: Boolean,
    val verificouHoje: Boolean,
    val sequenciaDias: Int,
    val diasVerificadosTotal: Int,
    /** Fato do dia, sem bronca e sem bajulação. */
    val mensagem: String
)

object Virada {

    fun registrar(frase: String, agoraMillis: Long): DecisaoIdentidade =
        DecisaoIdentidade(
            // Frase curta e da pessoa: teto generoso só para a tela
            // continuar respirando; o sentido é dela, não nosso.
            frase = frase.trim().take(180)
                .ifBlank { DecisaoIdentidade.MODELO },
            registradaEmMillis = agoraMillis
        )

    /** A pessoa confirma o dia; registrar duas vezes no dia não duplica. */
    fun verificar(
        decisao: DecisaoIdentidade,
        agoraMillis: Long
    ): DecisaoIdentidade = decisao.copy(
        diasVerificados = decisao.diasVerificados +
            (agoraMillis / Flashcard.DIA_MILLIS)
    )

    /**
     * Verificação diária por fato: cruzamento entre a decisão declarada
     * e os dias realmente estudados. Identidade verificável é isso.
     */
    fun estadoDoDia(
        decisao: DecisaoIdentidade?,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): VerificacaoDiaria {
        val hoje = agoraMillis / Flashcard.DIA_MILLIS
        val estudou = hoje in diasEstudados
        val verificou = decisao != null && hoje in decisao.diasVerificados
        val sequencia = Estatisticas.sequenciaAtual(diasEstudados, hoje)
        return VerificacaoDiaria(
            estudouHoje = estudou,
            verificouHoje = verificou,
            sequenciaDias = sequencia,
            diasVerificadosTotal = decisao?.diasVerificados?.size ?: 0,
            mensagem = when {
                decisao == null ->
                    "Declare sua decisão: que tipo de pessoa você é quando estuda?"
                estudou && verificou ->
                    "Decisão cumprida e verificada hoje. " +
                        "$sequencia dia(s) seguidos provando quem você é."
                estudou ->
                    "Você já estudou hoje. Verifique o dia para selar a decisão."
                sequencia >= 2 ->
                    "Sequência de $sequencia dias em jogo. " +
                        "Um bloco curto hoje mantém a decisão de pé."
                else ->
                    "\"${decisao.frase}\" — hoje ainda dá tempo de provar, " +
                        "nem que seja um bloco curto."
            }
        )
    }

    /**
     * Análise completa da Virada: adesão desde o registro, sequências
     * verificadas, marcos e força da identidade. Um dia falho não zera
     * nada — a análise reconhece recuperação após falha, porque
     * identidade é o padrão dos dias, não perfeição.
     */
    fun analisar(
        decisao: DecisaoIdentidade,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): AnaliseVirada {
        val hoje = agoraMillis / Flashcard.DIA_MILLIS
        val diaRegistro = decisao.registradaEmMillis / Flashcard.DIA_MILLIS
        // Registro corrompido (negativo, futuro, absurdamente antigo)
        // não pode travar a análise iterando bilhões de dias nem
        // transbordar o Int: conta-se sobre o conjunto de dias
        // estudados, e o denominador é limitado a ~100 anos.
        val diasDesdeLong = (hoje - diaRegistro + 1)
            .coerceIn(1L, 36_500L)
        val diasDesde = diasDesdeLong.toInt()
        val cumpridos = diasEstudados.count { it in diaRegistro..hoje }
        val adesao = (cumpridos.toDouble() / diasDesdeLong)
            .coerceIn(0.0, 1.0)
        val verificados = decisao.diasVerificados
            .filter { it in diaRegistro..hoje }.toSet()
        val sequenciaVerificada = Estatisticas.sequenciaAtual(verificados, hoje)
        val maiorVerificada = Estatisticas.maiorSequencia(verificados)

        // Recuperação: houve falha nos últimos 14 dias e a pessoa voltou
        // a estudar depois dela (o fato que mais prova identidade).
        val janelaInicio = maxOf(diaRegistro, hoje - 13)
        var falhou = false
        var recuperou = false
        for (dia in janelaInicio..hoje) {
            if (dia !in diasEstudados && dia < hoje) falhou = true
            else if (falhou && dia in diasEstudados) recuperou = true
        }

        val marcos = listOf(7, 14, 30, 60, 100, 180, 365)
        val marcosAtingidos = marcos.filter { verificados.size >= it }
        val proximoMarco = marcos.firstOrNull { verificados.size < it }

        // Força da identidade: adesão manda, verificação confirma,
        // sequência sustenta. Amostra curta limita o teto (honestidade).
        val tetoAmostra = (diasDesde / 30.0).coerceIn(0.25, 1.0)
        val forca = ((0.55 * adesao +
            0.30 * (verificados.size.toDouble() / diasDesde) +
            0.15 * minOf(sequenciaVerificada, 14) / 14.0) * tetoAmostra)
            .coerceIn(0.0, 1.0)

        return AnaliseVirada(
            diasDesdeRegistro = diasDesde,
            diasCumpridos = cumpridos,
            adesao = adesao,
            diasVerificados = verificados.size,
            sequenciaVerificadaAtual = sequenciaVerificada,
            maiorSequenciaVerificada = maiorVerificada,
            marcosAtingidos = marcosAtingidos,
            proximoMarcoDias = proximoMarco,
            faltamParaProximoMarco = proximoMarco?.minus(verificados.size),
            recuperouAposFalha = recuperou,
            forcaIdentidade = forca,
            mensagem = when {
                diasDesde <= 1 ->
                    "Decisão registrada hoje. Amanhã ela começa a virar fato."
                recuperou && adesao >= 0.6 ->
                    "Você falhou um dia e voltou. É exatamente isso que a " +
                        "decisão significa: identidade não é perfeição."
                adesao >= 0.85 ->
                    "Adesão de ${(adesao * 100).toInt()}% desde a decisão: " +
                        "a frase virou descrição da realidade."
                adesao >= 0.6 ->
                    "Adesão de ${(adesao * 100).toInt()}%: a decisão está " +
                        "de pé. Blocos curtos nos dias difíceis protegem o padrão."
                else ->
                    "Adesão de ${(adesao * 100).toInt()}% até aqui. Sem " +
                        "culpa e sem recomeço do zero: hoje, um bloco curto " +
                        "já conta como prova."
            }
        )
    }

    /** Converte o estado persistido da Virada para a decisão analisável. */
    fun decisaoDe(estado: EstadoVirada): DecisaoIdentidade = DecisaoIdentidade(
        frase = estado.declaracao,
        registradaEmMillis = estado.declaradaMillis,
        diasVerificados = estado.verificacoes.map { it.diaEpoch }.toSet()
    )

    /** Análise da Virada direto do estado persistido (repository/UI). */
    fun analisarEstado(
        estado: EstadoVirada,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): AnaliseVirada = analisar(decisaoDe(estado), diasEstudados, agoraMillis)
}

/** Retrato da Virada em números verificáveis (lógica pura). */
data class AnaliseVirada(
    val diasDesdeRegistro: Int,
    val diasCumpridos: Int,
    /** 0..1: dias estudados / dias desde a decisão. */
    val adesao: Double,
    val diasVerificados: Int,
    val sequenciaVerificadaAtual: Int,
    val maiorSequenciaVerificada: Int,
    val marcosAtingidos: List<Int>,
    val proximoMarcoDias: Int?,
    val faltamParaProximoMarco: Int?,
    val recuperouAposFalha: Boolean,
    /** 0..1: adesão + verificação + sequência, limitado pela amostra. */
    val forcaIdentidade: Double,
    val mensagem: String
)