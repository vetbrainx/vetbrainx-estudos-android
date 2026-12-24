package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import kotlin.math.roundToInt

/**
 * Linha de produção do estudo: pauta → revisão → domínio.
 *
 * A fila não é uma pilha aleatória de vencidos: é uma linha. A PAUTA é o
 * que entra hoje (vencidos por risco de esquecimento + uma cota de novos
 * que não afoga o dia); a REVISÃO intercala temas (intercalação fixa mais
 * que bloco monotemático) sem repetir o mesmo tema em sequência quando
 * há alternativa perto; o DOMÍNIO é a saída medida por tema. Se a pauta
 * estoura o teto do dia, o excedente é adiado com honestidade — nunca
 * vira culpa acumulada.
 *
 * Regras de respeito: cartão SUSPENSO nunca entra (decisão de quem
 * estuda); FAVORITO ganha prioridade leve, sem furar resgate crítico;
 * SANGUESSUGA tem teto diário — insistir em todos os cartões-problema
 * no mesmo dia drena a sessão inteira. A cota de novos ENCOLHE quando
 * a carga de vencidos (hoje ou amanhã) já está pesada: estrear conteúdo
 * em dia de resgate é como a fila vira avalanche.
 */
enum class EtapaLinha(val rotulo: String) {
    PAUTA("Pauta"), REVISAO("Revisão"), DOMINIO("Domínio")
}

data class ConfiguracaoFila(
    /** Teto saudável de cartões por dia (protege a constância). */
    val maximoPorDia: Int = 40,
    /** Cota máxima de cartões novos por dia: novidade sem afogar. */
    val maximoNovosPorDia: Int = 8,
    /** Teto de cartões-problema por dia (protege a sessão). */
    val maximoSanguessugasPorDia: Int = 3,
    /** Encolher a cota de novos quando a carga está pesada. */
    val adaptarNovosACarga: Boolean = true,
    /** Favoritos sobem na prioridade (sem furar críticos). */
    val priorizarFavoritos: Boolean = true
) {
    init {
        require(maximoPorDia >= 1) { "teto diário deve ser positivo" }
        require(maximoNovosPorDia >= 0) { "cota de novos não pode ser negativa" }
        require(maximoSanguessugasPorDia >= 0) {
            "teto de sanguessugas não pode ser negativo"
        }
    }
}

data class PlanoDoDia(
    /** Fila ordenada e intercalada, pronta para a sessão. */
    val fila: List<Flashcard>,
    /** Excedente adiado para amanhã (novos e menos urgentes primeiro). */
    val adiados: List<Flashcard>,
    val vencidos: Int,
    val novosNaFila: Int,
    /** Vencidos cuja retenção já caiu abaixo de 60%: resgate prioritário. */
    val criticos: Int,
    val tempoEstimadoMinutos: Int,
    /** Temas mais fracos presentes na fila — o foco declarado do dia. */
    val temasFoco: List<String>,
    val etapa: EtapaLinha = EtapaLinha.PAUTA,
    /** Suspensos fora da fila por decisão de quem estuda. */
    val suspensos: Int = 0,
    val favoritosNaFila: Int = 0,
    val sanguessugasNaFila: Int = 0,
    /** Sanguessugas adiadas pelo teto diário (reformular/suspender). */
    val sanguessugasAdiadas: Int = 0,
    /** Cota de novos recomendada hoje após ler a carga (<= configurada). */
    val novosRecomendados: Int = 0,
    /** Vencimentos já agendados para a janela de amanhã. */
    val cargaAmanha: Int = 0
) {
    val filaZerada: Boolean get() = fila.isEmpty()
}

object FilaDoDia {

    fun montar(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        configuracao: ConfiguracaoFila = ConfiguracaoFila()
    ): PlanoDoDia {
        val ativos = cartoes.filter { !it.suspenso }
        val dominios = Estatisticas.dominios(ativos, agoraMillis)
            .associateBy { it.tema }
        // Desempate total (vencimento, depois id): a mesma entrada em
        // qualquer ordem produz a mesma fila — determinismo de verdade,
        // não só "a ordenação do Kotlin é estável".
        val vencidosOrdenados = ativos
            .filter { !it.novo && it.vencido(agoraMillis) }
            .sortedWith(
                compareByDescending<Flashcard> {
                    prioridade(it, agoraMillis, dominios, configuracao)
                }.thenBy { it.proximaRevisaoMillis }.thenBy { it.id }
            )
        val cargaAmanha = ativos.count { cartao ->
            !cartao.novo &&
                cartao.proximaRevisaoMillis > agoraMillis &&
                cartao.proximaRevisaoMillis <= agoraMillis + Flashcard.DIA_MILLIS
        }

        // Seleção dos vencidos respeitando teto do dia e teto de
        // sanguessugas: cartão-problema além do teto é adiado com
        // recomendação de reformulação, não empurrado para a sessão.
        val selecionados = mutableListOf<Flashcard>()
        val adiados = mutableListOf<Flashcard>()
        var sanguessugasAceitas = 0
        var sanguessugasAdiadas = 0
        for (cartao in vencidosOrdenados) {
            val sanguessuga = DiagnosticoEstudo.ehSanguessuga(cartao)
            when {
                selecionados.size >= configuracao.maximoPorDia ->
                    adiados += cartao
                sanguessuga &&
                    sanguessugasAceitas >= configuracao.maximoSanguessugasPorDia -> {
                    adiados += cartao
                    sanguessugasAdiadas++
                }
                else -> {
                    selecionados += cartao
                    if (sanguessuga) sanguessugasAceitas++
                }
            }
        }

        // Cota de novos adaptada à carga: dia de resgate não estreia.
        val novosRecomendados = cotaNovosRecomendada(
            configuracao, vencidosOrdenados.size, cargaAmanha
        )
        val vagas = (configuracao.maximoPorDia - selecionados.size)
            .coerceAtLeast(0)
        val novosOrdenados = ordenarNovos(
            ativos.filter { it.novo }, dominios, configuracao
        )
        val novosAceitos = novosOrdenados.take(minOf(novosRecomendados, vagas))
        adiados += novosOrdenados.drop(novosAceitos.size)

        val fila = intercalar(selecionados + novosAceitos)
        val tempoMin = (fila.sumOf {
            MotorEspacamento.tempoEsperadoMillis(it)
        } / 60_000.0).roundToInt().coerceAtLeast(if (fila.isEmpty()) 0 else 1)

        return PlanoDoDia(
            fila = fila,
            adiados = adiados,
            vencidos = vencidosOrdenados.size,
            novosNaFila = fila.count { it.novo },
            criticos = vencidosOrdenados.count {
                it.retencaoEstimada(agoraMillis) < 0.60
            },
            tempoEstimadoMinutos = tempoMin,
            temasFoco = fila.map { it.tema }.distinct()
                .sortedWith(
                    compareBy<String> { dominios[it]?.dominio ?: 0.0 }
                        .thenBy { it }
                )
                .take(2),
            suspensos = cartoes.size - ativos.size,
            favoritosNaFila = fila.count { it.favorito },
            sanguessugasNaFila = fila.count {
                DiagnosticoEstudo.ehSanguessuga(it)
            },
            sanguessugasAdiadas = sanguessugasAdiadas,
            novosRecomendados = novosRecomendados,
            cargaAmanha = cargaAmanha
        )
    }

    /**
     * Cota de novos que o dia comporta: cheia em dia leve, zero em dia
     * de resgate, metade quando amanhã já vem pesado.
     */
    fun cotaNovosRecomendada(
        configuracao: ConfiguracaoFila,
        vencidosHoje: Int,
        cargaAmanha: Int
    ): Int {
        val base = configuracao.maximoNovosPorDia
        if (!configuracao.adaptarNovosACarga) return base
        val teto = configuracao.maximoPorDia
        var cota = when {
            vencidosHoje >= teto -> 0
            vencidosHoje >= teto * 3 / 4 -> minOf(base, 2)
            vencidosHoje >= teto / 2 -> minOf(base, 4)
            else -> base
        }
        if (cargaAmanha >= teto) cota = minOf(cota, 2)
        else if (cargaAmanha >= teto * 3 / 4) cota /= 2
        return cota.coerceAtLeast(0)
    }

    /**
     * Prioridade de resgate: risco de esquecimento manda, atraso relativo
     * ao intervalo pesa, tema fraco e histórico de lapsos empurram para
     * a frente, favorito ganha empurrão leve. Cartão fácil e
     * recém-vencido pode esperar sem prejuízo.
     */
    fun prioridade(
        cartao: Flashcard,
        agoraMillis: Long,
        dominios: Map<String, DominioTema> = emptyMap(),
        configuracao: ConfiguracaoFila = ConfiguracaoFila()
    ): Double {
        if (cartao.suspenso) return Double.NEGATIVE_INFINITY
        val risco = 1.0 - cartao.retencaoEstimada(agoraMillis)
        val atrasoDias = (agoraMillis - cartao.proximaRevisaoMillis)
            .coerceAtLeast(0L) / Flashcard.DIA_MILLIS.toDouble()
        val atrasoRelativo = atrasoDias / (cartao.intervaloDias + 1.0)
        val fraquezaTema = 1.0 - (dominios[cartao.tema]?.dominio ?: 0.5)
        var prioridade = 2.0 * risco + 0.8 * minOf(atrasoRelativo, 2.0) +
            0.5 * fraquezaTema + 0.15 * minOf(cartao.lapsos, 4) +
            0.3 * cartao.dificuldadeEfetiva
        if (configuracao.priorizarFavoritos && cartao.favorito) {
            // Empurrão leve: favorito sobe, mas não fura um crítico
            // (risco alto vale ~2,0; o bônus é uma fração disso).
            prioridade += 0.25
        }
        if (DiagnosticoEstudo.suspeitaIlusaoFluencia(cartao)) {
            // Corrigir misconcepção cedo vale mais que revisão comum.
            prioridade += 0.20
        }
        return prioridade
    }

    /**
     * Novos ordenados para estrear bem: favoritos primeiro, temas mais
     * fracos antes (cobertura), dificuldade crescente dentro do tema —
     * e intercalados por tema para a estreia já nascer misturada.
     */
    fun ordenarNovos(
        novos: List<Flashcard>,
        dominios: Map<String, DominioTema> = emptyMap(),
        configuracao: ConfiguracaoFila = ConfiguracaoFila()
    ): List<Flashcard> {
        val ordenados = novos.filter { !it.suspenso }.sortedWith(
            compareByDescending<Flashcard> {
                if (configuracao.priorizarFavoritos && it.favorito) 1 else 0
            }.thenBy { dominios[it.tema]?.dominio ?: 0.0 }
                .thenBy { it.dificuldadeBase }
                .thenBy { it.id }
        )
        return intercalar(ordenados)
    }

    /**
     * Intercala temas preservando a prioridade: procura, numa janela
     * curta à frente, um cartão de tema diferente do anterior. Janela
     * curta é o equilíbrio — intercala sem enterrar um crítico que
     * estava no topo só porque o vizinho é do mesmo tema. Nunca três
     * do mesmo tema seguidos enquanto houver alternativa na janela.
     */
    fun intercalar(cartoes: List<Flashcard>, janela: Int = 5): List<Flashcard> {
        val janelaEfetiva = janela.coerceAtLeast(1)
        val restantes = cartoes.toMutableList()
        val resultado = mutableListOf<Flashcard>()
        while (restantes.isNotEmpty()) {
            val ultimoTema = resultado.lastOrNull()?.tema
            val penultimoTema = resultado.getOrNull(resultado.size - 2)?.tema
            val limite = minOf(janelaEfetiva, restantes.size)
            var indice = 0
            if (ultimoTema != null) {
                val diferente = (0 until limite).firstOrNull {
                    restantes[it].tema != ultimoTema
                }
                indice = when {
                    diferente != null -> diferente
                    // Sem alternativa na janela: se os dois últimos já são
                    // do mesmo tema, busca em toda a fila para não triplicar.
                    penultimoTema == ultimoTema ->
                        restantes.indexOfFirst { it.tema != ultimoTema }
                            .takeIf { it >= 0 } ?: 0
                    else -> 0
                }
            }
            resultado += restantes.removeAt(indice)
        }
        return resultado
    }
}
