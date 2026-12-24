package com.vetbrainx.estudos.domain

import kotlin.math.roundToInt

/**
 * Sessão adaptativa: o tamanho e o ritmo do bloco respondem ao estado
 * real — fila do dia, perfil da pessoa, tempo disponível e, durante a
 * sessão, ao desempenho que está acontecendo. Sessão boa termina com
 * vontade de voltar amanhã, não com exaustão: encerrar com vitória é
 * uma recomendação legítima do sistema, não desistência.
 */
enum class RitmoSessao(val rotulo: String) {
    LEVE("Leve — manutenção e confiança"),
    EQUILIBRADO("Equilibrado — o ritmo padrão sustentável"),
    INTENSO("Intenso — resgate e avanço"),
    RECUPERACAO("Recuperação — poucos cartões, sem culpa")
}

enum class AcaoSessao(val rotulo: String) {
    CONTINUAR("Continuar"),
    PAUSAR("Pausar"),
    REDUZIR_RITMO("Reduzir o ritmo"),
    ENCERRAR_COM_VITORIA("Encerrar com vitória")
}

data class PlanoSessaoAdaptativa(
    val ritmo: RitmoSessao,
    val cartoesSugeridos: Int,
    val minutosSugeridos: Int,
    /** Pausa curta a cada N cartões (0 = sessão curta, sem pausa). */
    val pausaACadaCartoes: Int,
    val pausaMinutos: Int,
    val maximoNovosNaSessao: Int,
    /** Ordem sugerida (ids) dentro da fila já intercalada do dia. */
    val ordemSugeridaIds: List<Int>,
    val motivo: String,
    val alerta: String?
)

data class RecomendacaoSessao(
    val acao: AcaoSessao,
    val mensagem: String,
    /** Quantos cartões ainda fazem sentido nesta sessão. */
    val cartoesRestantesSugeridos: Int
)

object SessaoAdaptativa {

    fun planejar(
        planoDia: PlanoDoDia,
        perfil: PerfilAprendizagem = PerfilAprendizagem.NEUTRO,
        minutosDisponiveis: Int = 25
    ): PlanoSessaoAdaptativa {
        val minutos = minutosDisponiveis.coerceIn(3, 240)
        if (planoDia.fila.isEmpty()) {
            return PlanoSessaoAdaptativa(
                ritmo = RitmoSessao.LEVE,
                cartoesSugeridos = 0,
                minutosSugeridos = 0,
                pausaACadaCartoes = 0,
                pausaMinutos = 0,
                maximoNovosNaSessao = 0,
                ordemSugeridaIds = emptyList(),
                motivo = "Fila zerada: descansar também consolida memória.",
                alerta = null
            )
        }

        val segundosPorCartao = if (planoDia.tempoEstimadoMinutos > 0) {
            planoDia.tempoEstimadoMinutos * 60.0 / planoDia.fila.size
        } else 30.0
        val cabemNoTempo = (minutos * 60 / segundosPorCartao).toInt()
            .coerceAtLeast(1)

        val ritmo = when {
            perfil.nivel == NivelPerfil.FRAGIL &&
                planoDia.criticos == 0 -> RitmoSessao.RECUPERACAO
            planoDia.criticos >= 5 || planoDia.fila.size >= 35 ->
                RitmoSessao.INTENSO
            planoDia.fila.size <= 10 && planoDia.criticos == 0 ->
                RitmoSessao.LEVE
            else -> RitmoSessao.EQUILIBRADO
        }

        val tetoPorRitmo = when (ritmo) {
            RitmoSessao.RECUPERACAO -> 12
            RitmoSessao.LEVE -> 15
            RitmoSessao.EQUILIBRADO -> 30
            RitmoSessao.INTENSO -> 45
        }
        val sugeridos = minOf(planoDia.fila.size, cabemNoTempo, tetoPorRitmo)
            .coerceAtLeast(1)
        val maximoNovos = when {
            planoDia.criticos >= 5 -> 0
            ritmo == RitmoSessao.RECUPERACAO -> 2
            else -> planoDia.novosNaFila
        }
        // Ordem sugerida respeita o teto de novos da sessão: em dia de
        // resgate, nenhum novo entra mesmo que esteja na fila do dia.
        var novosAceitos = 0
        val ordem = mutableListOf<Int>()
        for (cartao in planoDia.fila) {
            if (ordem.size >= sugeridos) break
            if (cartao.novo) {
                if (novosAceitos >= maximoNovos) continue
                novosAceitos++
            }
            ordem += cartao.id
        }

        return PlanoSessaoAdaptativa(
            ritmo = ritmo,
            cartoesSugeridos = ordem.size,
            minutosSugeridos = (ordem.size * segundosPorCartao / 60.0)
                .roundToInt().coerceAtLeast(if (ordem.isEmpty()) 0 else 1),
            pausaACadaCartoes = when {
                sugeridos <= 10 -> 0
                ritmo == RitmoSessao.INTENSO -> 12
                else -> 10
            },
            pausaMinutos = if (ritmo == RitmoSessao.INTENSO) 8 else 5,
            maximoNovosNaSessao = maximoNovos,
            ordemSugeridaIds = ordem,
            motivo = when (ritmo) {
                RitmoSessao.INTENSO ->
                    "${planoDia.criticos} cartão(ões) em risco pedem resgate " +
                        "hoje; novos esperam para não disputar energia."
                RitmoSessao.RECUPERACAO ->
                    "Seu histórico recente pede bloco curto e gentil: " +
                        "poucos cartões bem feitos valem mais que maratona."
                RitmoSessao.LEVE ->
                    "Fila curta e sem críticos: manutenção leve, " +
                        "confiança em alta."
                RitmoSessao.EQUILIBRADO ->
                    "Bloco equilibrado dentro do tempo que você tem."
            },
            alerta = when {
                sugeridos < planoDia.fila.size ->
                    "A fila tem ${planoDia.fila.size} cartões; o restante " +
                        "fica para o próximo bloco, sem virar dívida."
                planoDia.sanguessugasNaFila > 0 ->
                    "${planoDia.sanguessugasNaFila} cartão(ões) sanguessuga " +
                        "na fila: se travar de novo, reformule em vez de insistir."
                else -> null
            }
        )
    }

    /**
     * Leitura ao vivo da sessão: desempenho e tempo viram recomendação.
     * Erros seguidos pedem pausa (fadiga contamina a codificação);
     * meta atingida pede encerramento com vitória.
     */
    fun recomendarDuranteSessao(
        respostasNaSessao: Int,
        acertosNaSessao: Int,
        errosSeguidos: Int,
        minutosDecorridos: Int,
        metaCartoes: Int
    ): RecomendacaoSessao {
        // Contadores inconsistentes (negativos, acertos > respostas)
        // são saneados: a recomendação nunca nasce de taxa impossível.
        val respostas = respostasNaSessao.coerceAtLeast(0)
        val acertos = acertosNaSessao.coerceIn(0, respostas)
        val errosSeguidosSaneados = errosSeguidos.coerceAtLeast(0)
        val minutos = minutosDecorridos.coerceAtLeast(0)
        val restantesMeta = (metaCartoes - respostas).coerceAtLeast(0)
        val taxa = if (respostas == 0) 1.0
        else acertos.toDouble() / respostas
        return when {
            metaCartoes > 0 && respostas >= metaCartoes ->
                RecomendacaoSessao(
                    AcaoSessao.ENCERRAR_COM_VITORIA,
                    "Meta da sessão atingida. Encerrar agora guarda a " +
                        "vontade de voltar amanhã — isso também é método.",
                    0
                )
            errosSeguidosSaneados >= 3 ->
                RecomendacaoSessao(
                    AcaoSessao.PAUSAR,
                    "Três erros seguidos costumam ser fadiga, não falta " +
                        "de capacidade. Pausa curta, água, janela — e volte.",
                    restantesMeta
                )
            minutos >= 50 ->
                RecomendacaoSessao(
                    AcaoSessao.PAUSAR,
                    "Quase uma hora de foco: pausa longa agora protege " +
                        "o que você acabou de consolidar.",
                    restantesMeta
                )
            respostas >= 10 && taxa < 0.50 ->
                RecomendacaoSessao(
                    AcaoSessao.REDUZIR_RITMO,
                    "Sessão difícil hoje. Reduza para os cartões em risco " +
                        "e encerre cedo: dia ruim não apaga o hábito.",
                    minOf(restantesMeta, 5)
                )
            respostas >= 8 && taxa >= 0.90 ->
                RecomendacaoSessao(
                    AcaoSessao.CONTINUAR,
                    "Ritmo excelente e calibrado. Se houver tempo, este " +
                        "é o momento de avançar nos cartões novos.",
                    restantesMeta
                )
            else ->
                RecomendacaoSessao(
                    AcaoSessao.CONTINUAR,
                    "Ritmo saudável. Só este cartão, um de cada vez.",
                    restantesMeta
                )
        }
    }
}
