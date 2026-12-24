package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Motor de Espaçamento Adaptativo VetBrainX — algoritmo original nosso.
 *
 * Não é o SM-2 nem cópia de outro escalonador: cada cartão carrega uma
 * ESTABILIDADE (força da memória, em dias) e uma DIFICULDADE aprendida
 * para esta pessoa. A retenção estimada decai exponencialmente,
 * R(t) = exp(-t / estabilidade), e a próxima revisão é marcada para
 * quando R cair à meta (88%): perto do esquecimento, não depois dele.
 *
 * A estabilidade cresce em escala logarítmica a cada acerto, com ganho
 * modulado por cinco sinais combinados:
 *  1. desempenho graduado (quase / acertei / dominei);
 *  2. confiança declarada — acerto inseguro consolida menos; erro com
 *     certeza (ilusão de fluência) é tratado como misconcepção;
 *  3. tempo de resposta vs. o esperado para aquele cartão — lembrança
 *     rápida e certa é memória forte; acerto lento e sofrido, nem tanto;
 *  4. dificuldade adaptada do cartão para esta pessoa;
 *  5. histórico — sequência de acertos, lapsos anteriores e o quanto a
 *     memória já tinha decaído quando foi recuperada (recuperar tarde,
 *     ainda lembrando, é o esforço que mais fortalece: dificuldade
 *     desejável; revisar cedo demais rende pouco).
 *
 * No erro, a estabilidade NÃO zera: guarda uma fração parcial (a memória
 * não some, enfraquece) e o cartão volta em minutos para reaprender —
 * mais cedo se houve ilusão de fluência. Intervalos longos recebem um
 * espalhamento determinístico de ±6% para a fila não empilhar num dia só.
 *
 * Garantias (provadas por varredura nos testes): toda decisão é
 * determinística e decomposta em fatores auditáveis; intervalo de
 * acerto sempre em [0,35, 365] dias mesmo após o espalhamento;
 * estabilidade sempre finita e com teto; valores corrompidos
 * (NaN/infinito, tempo não positivo, perfil inválido) e relógio que
 * anda para trás nunca produzem prazo NaN, negativo ou no passado.
 */
object MotorEspacamento {

    /** Retenção alvo no dia da revisão: revisar a ~88% de lembrar. */
    const val RETENCAO_ALVO = 0.88
    const val INTERVALO_MAXIMO_DIAS = 365.0
    const val INTERVALO_MINIMO_ACERTO_DIAS = 0.35

    /**
     * Teto da estabilidade (~10 anos de constante de tempo). Sem teto,
     * anos de acertos multiplicando e^ganho levariam o valor a
     * transbordar para infinito; com teto, o intervalo já está no
     * máximo muito antes e o número persistido continua são.
     */
    const val ESTABILIDADE_MAXIMA_DIAS = 3650.0

    /** Piso da estabilidade após lapso: a memória enfraquece, não some. */
    const val ESTABILIDADE_MINIMA_LAPSO_DIAS = 0.6

    /** Dificuldade inicial (0..1) a partir da dificuldade do conteúdo (1..5). */
    fun dificuldadeInicial(dificuldadeBase: Int): Double =
        0.20 + (dificuldadeBase.coerceIn(1, 5) - 1) * 0.15

    /**
     * Estabilidade efetiva: a medida, ou inferida do intervalo legado
     * (cartões de versões anteriores / persistência antiga só guardam o
     * intervalo — o motor reconstrói a força da memória a partir dele).
     */
    fun estabilidadeEfetiva(cartao: Flashcard): Double = when {
        // Valor corrompido (NaN/infinito de importação ou persistência
        // antiga) não pode contaminar retenção, fila e estatísticas:
        // cai para a reconstrução pelo intervalo, como o legado.
        cartao.estabilidadeDias.isFinite() && cartao.estabilidadeDias > 0.0 ->
            cartao.estabilidadeDias.coerceAtMost(ESTABILIDADE_MAXIMA_DIAS)
        cartao.intervaloDias > 0 -> cartao.intervaloDias / -ln(RETENCAO_ALVO)
        else -> 0.0
    }

    /** Última revisão conhecida ou estimada pelo vencimento (legado). */
    private fun ultimaRevisaoEstimada(cartao: Flashcard): Long = when {
        cartao.ultimaRevisaoMillis > 0L -> cartao.ultimaRevisaoMillis
        // Legado com intervalo: vencimento menos intervalo reconstrói
        // a última revisão. Sem intervalo, "vencimento menos zero"
        // fingiria que a última revisão foi no vencimento — devolve
        // 0 (desconhecida) e quem chama usa o vencimento como fato.
        cartao.intervaloDias > 0 -> cartao.proximaRevisaoMillis -
            cartao.intervaloDias.toLong() * Flashcard.DIA_MILLIS
        else -> 0L
    }

    /**
     * Soma de instantes com saturação: relógio extremo (ou corrompido)
     * nunca faz a próxima revisão transbordar para o passado.
     */
    internal fun somarMillis(base: Long, delta: Long): Long = when {
        delta > 0L && base > Long.MAX_VALUE - delta -> Long.MAX_VALUE
        delta < 0L && base < Long.MIN_VALUE - delta -> Long.MIN_VALUE
        else -> base + delta
    }

    /** Retenção estimada agora: 1 logo após revisar, decaindo com o tempo. */
    fun retencao(cartao: Flashcard, agoraMillis: Long): Double {
        val estabilidade = estabilidadeEfetiva(cartao)
        if (estabilidade <= 0.0) return 0.0
        val ultima = ultimaRevisaoEstimada(cartao)
        if (ultima <= 0L) {
            // Sem última revisão reconstruível (ex.: estabilidade
            // importada com intervalo 0), o vencimento ainda é um fato:
            // nele a retenção era a alvo por construção do agendamento,
            // e depois dele decai. Devolver a alvo para sempre faria um
            // cartão vencido há um ano parecer "a 88%" na fila e nas
            // estatísticas. Vencimento futuro: alvo é o teto honesto.
            if (cartao.proximaRevisaoMillis <= 0L ||
                cartao.proximaRevisaoMillis > agoraMillis
            ) return RETENCAO_ALVO
            val diasAposVencimento =
                (agoraMillis - cartao.proximaRevisaoMillis) /
                    Flashcard.DIA_MILLIS.toDouble()
            return (RETENCAO_ALVO *
                exp(-diasAposVencimento / estabilidade)).coerceIn(0.0, 1.0)
        }
        // Relógio andou para trás (fuso, ajuste manual): a memória não
        // "desesquece" — o tempo decorrido satura em zero, retenção 1.
        val dias = (agoraMillis - ultima).coerceAtLeast(0L) /
            Flashcard.DIA_MILLIS.toDouble()
        return exp(-dias / estabilidade).coerceIn(0.0, 1.0)
    }

    /** Retenção daqui a [dias] se nada for revisado (curva de esquecimento). */
    fun retencaoEm(cartao: Flashcard, dias: Double): Double {
        val estabilidade = estabilidadeEfetiva(cartao)
        if (estabilidade <= 0.0) return 0.0
        // Horizonte inválido não vira NaN na tela: NaN/negativo = agora.
        val horizonte = if (dias.isFinite()) dias.coerceAtLeast(0.0) else {
            if (dias > 0.0) return 0.0 else 0.0
        }
        return exp(-horizonte / estabilidade).coerceIn(0.0, 1.0)
    }

    /** Tempo esperado de resposta (ms) pelo tamanho da pergunta e dificuldade. */
    fun tempoEsperadoMillis(cartao: Flashcard): Long {
        val segundos = 6.0 + cartao.frente.length / 18.0 +
            cartao.dificuldadeBase.coerceIn(1, 5) * 2.0
        return (segundos.coerceIn(8.0, 35.0) * 1000).roundToLong()
    }

    /**
     * Prévia dos prazos dos 4 botões, para a interface mostrar o destino.
     *
     * A prévia passa pelo MESMO caminho do agendamento real — perfil
     * calibrado, tempo já medido até virar e declaração (ou ausência
     * dela) incluídos. Prévia que ignora o perfil promete um prazo e
     * entrega outro: é o tipo de mentira pequena que destrói a
     * confiança no motor inteiro. Sem perfil/tempo, degrada para a
     * prévia neutra de antes.
     */
    fun preverIntervalos(
        cartao: Flashcard,
        confianca: Int = 3,
        agoraMillis: Long,
        perfil: PerfilAprendizagem = PerfilAprendizagem.NEUTRO,
        tempoRespostaMillis: Long? = null,
        confiancaFoiDeclarada: Boolean = true
    ): Map<Desempenho, Double> = Desempenho.entries.associateWith { desempenho ->
        agendarCalibrado(
            cartao,
            AvaliacaoResposta(
                desempenho, confianca, tempoRespostaMillis,
                confiancaFoiDeclarada
            ),
            agoraMillis, perfil
        ).intervaloDias
    }

    /** Agenda a próxima revisão a partir de uma avaliação completa. */
    fun agendar(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long
    ): ResultadoAgendamento {
        val dificuldade = cartao.dificuldadeEfetiva
        val retencaoAgora = retencao(cartao, agoraMillis)
        val novaDificuldade = atualizarDificuldade(cartao, avaliacao, dificuldade)

        if (!avaliacao.desempenho.acertou) {
            return agendarLapso(
                cartao, avaliacao, agoraMillis, dificuldade,
                novaDificuldade, retencaoAgora
            )
        }

        val detalhe = ganhoLogaritmico(cartao, avaliacao, dificuldade, retencaoAgora)
        val estabilidadeAtual = estabilidadeEfetiva(cartao)
        val estreia = estabilidadeAtual <= 0.0
        val novaEstabilidade = if (estreia) {
            estabilidadeInicial(cartao, avaliacao, dificuldade) *
                exp(detalhe.total * 0.35)
        } else {
            estabilidadeAtual * exp(detalhe.total)
        }.coerceIn(0.0, ESTABILIDADE_MAXIMA_DIAS)
        var intervalo = novaEstabilidade * -ln(RETENCAO_ALVO)
        intervalo = intervalo.coerceIn(
            INTERVALO_MINIMO_ACERTO_DIAS, INTERVALO_MAXIMO_DIAS
        )
        val fatorEspalhamento = espalhamento(cartao, intervalo)
        // O teto vale DEPOIS do espalhamento: ±6% desempilha a fila,
        // não fura o máximo de um ano nem o piso do acerto.
        intervalo = (intervalo * fatorEspalhamento).coerceIn(
            INTERVALO_MINIMO_ACERTO_DIAS, INTERVALO_MAXIMO_DIAS
        )
        // Na estreia só 35% do ganho entra (a base já carrega o sinal
        // do primeiro contato); os fatores refletem o que foi aplicado.
        val escala = if (estreia) 0.35 else 1.0
        val fatores = detalhe.fatores.map {
            it.copy(efeitoLog = it.efeitoLog * escala)
        } + listOfNotNull(
            if (fatorEspalhamento != 1.0) FatorDecisao(
                nome = "Espalhamento da fila",
                efeitoLog = ln(fatorEspalhamento),
                detalhe = "Ajuste determinístico de poucos por cento " +
                    "para os vencimentos não empilharem num dia só."
            ) else null
        )

        return ResultadoAgendamento(
            intervaloDias = intervalo,
            proximaRevisaoMillis = somarMillis(
                agoraMillis,
                (intervalo * Flashcard.DIA_MILLIS).roundToLong()
            ),
            estabilidadeDias = novaEstabilidade,
            dificuldadeAdaptada = novaDificuldade,
            retencaoNoMomento = retencaoAgora,
            explicacao = explicarAcerto(cartao, avaliacao, intervalo),
            fatores = fatores.sortedByDescending { kotlin.math.abs(it.efeitoLog) }
        )
    }


    /**
     * Tempo esperado personalizado: mistura a estimativa do conteúdo
     * com o ritmo real da pessoa (perfil). Quem responde devagar por
     * capricho não é punido como se estivesse sofrendo.
     */
    fun tempoEsperadoMillis(
        cartao: Flashcard,
        perfil: PerfilAprendizagem
    ): Long {
        val base = tempoEsperadoMillis(cartao)
        if (perfil.tempoMedioRespostaMillis <= 0L ||
            perfil.respostas < CalibracaoEstudo.AMOSTRA_MINIMA
        ) return base
        val pessoal = perfil.tempoMedioRespostaMillis
            .coerceIn(3_000L, 90_000L)
        return ((base * 0.55) + (pessoal * 0.45)).roundToLong()
    }

    /** Risco de esquecimento agora, 0..1 (1 = praticamente esquecido). */
    fun riscoEsquecimento(cartao: Flashcard, agoraMillis: Long): Double =
        if (cartao.novo) 0.0 else 1.0 - retencao(cartao, agoraMillis)

    /**
     * Em quantos dias a retenção deste cartão cai ao limiar dado
     * (0 se já caiu, null se cartão novo/sem estabilidade).
     */
    fun diasAteRetencao(
        cartao: Flashcard,
        agoraMillis: Long,
        limiar: Double = 0.70
    ): Double? {
        val estabilidade = estabilidadeEfetiva(cartao)
        if (estabilidade <= 0.0) return null
        val alvo = (if (limiar.isFinite()) limiar else 0.70)
            .coerceIn(0.05, 0.99)
        val diasTotais = -estabilidade * ln(alvo)
        val ultima = ultimaRevisaoEstimada(cartao)
        if (ultima <= 0L) {
            // Sem última revisão: no vencimento a retenção era a alvo;
            // o prazo até o limiar conta a partir dele (vencido há
            // muito = já caiu). Sem vencimento, horizonte cheio.
            if (cartao.proximaRevisaoMillis <= 0L) return diasTotais
            val doVencimentoAoLimiar =
                estabilidade * ln(RETENCAO_ALVO / alvo)
            val aposVencimento = (agoraMillis -
                cartao.proximaRevisaoMillis).coerceAtLeast(0L) /
                Flashcard.DIA_MILLIS.toDouble()
            return (doVencimentoAoLimiar - aposVencimento)
                .coerceAtLeast(0.0)
        }
        val decorridos = (agoraMillis - ultima).coerceAtLeast(0L) /
            Flashcard.DIA_MILLIS.toDouble()
        return (diasTotais - decorridos).coerceAtLeast(0.0)
    }

    /**
     * Agenda calibrado pelo perfil da pessoa: o intervalo base do
     * cartão é modulado pelo fator pessoal e pela retenção alvo
     * pessoal. Perfil forte espaça mais; frágil/superconfiante volta
     * mais cedo. No lapso, o retorno em minutos também encurta para
     * perfil frágil — corrigir já, sem exagero.
     */
    fun agendarCalibrado(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long,
        perfil: PerfilAprendizagem
    ): ResultadoAgendamento {
        val base = agendar(cartao, avaliacao, agoraMillis)
        if (perfil.respostas < CalibracaoEstudo.AMOSTRA_MINIMA) return base

        // Perfil montado fora da calibração (ou corrompido) não pode
        // gerar prazo NaN/negativo: cada campo volta ao neutro são.
        val fatorPerfil = if (perfil.fatorIntervalo.isFinite()) {
            perfil.fatorIntervalo.coerceIn(0.5, 1.5)
        } else 1.0
        val alvoPerfil = if (perfil.retencaoAlvo.isFinite()) {
            perfil.retencaoAlvo.coerceIn(0.70, 0.97)
        } else RETENCAO_ALVO

        if (!avaliacao.desempenho.acertou) {
            val minutosBase = base.intervaloDias * 24.0 * 60.0
            val minutos = (minutosBase * fatorPerfil)
                .roundToLong().coerceIn(4L, 30L)
            return base.copy(
                intervaloDias = minutos / (24.0 * 60.0),
                proximaRevisaoMillis = somarMillis(
                    agoraMillis, minutos * 60_000L
                ),
                explicacao = base.explicacao +
                    " Ajustado ao seu histórico recente.",
                fatores = base.fatores + FatorDecisao(
                    nome = "Seu histórico",
                    efeitoLog = ln(fatorPerfil),
                    detalhe = "Perfil recente modula o retorno do lapso."
                )
            )
        }

        // Retenção alvo pessoal: alvo maior = revisar mais cedo. Raiz
        // quadrada amortece: fator e alvo já contam a mesma história,
        // aplicar os dois inteiros puniria a pessoa duas vezes.
        val ajusteAlvo = sqrt(ln(alvoPerfil) / ln(RETENCAO_ALVO))
        val fator = (fatorPerfil * ajusteAlvo).coerceIn(0.65, 1.35)
        val intervalo = (base.intervaloDias * fator)
            .coerceIn(INTERVALO_MINIMO_ACERTO_DIAS, INTERVALO_MAXIMO_DIAS)
        return base.copy(
            intervaloDias = intervalo,
            proximaRevisaoMillis = somarMillis(
                agoraMillis,
                (intervalo * Flashcard.DIA_MILLIS).roundToLong()
            ),
            // A estabilidade NÃO é escalada pelo perfil: ela é a
            // memória medida do cartão; o fator pessoal é política de
            // agendamento. Escalar as duas compunha o ajuste a cada
            // revisão (perfil forte ganharia +20% sobre +20% para
            // sempre, até o teto) — o intervalo já carrega o fator
            // desta vez, e na próxima ele é reaplicado uma vez só.
            estabilidadeDias = base.estabilidadeDias,
            explicacao = base.explicacao + when {
                fator > 1.05 ->
                    " Seu histórico forte permitiu espaçar um pouco mais."
                fator < 0.95 ->
                    " Seu histórico pediu retorno um pouco mais próximo."
                else -> ""
            },
            fatores = base.fatores + FatorDecisao(
                nome = "Seu histórico",
                efeitoLog = ln(fator),
                detalhe = "Fator pessoal e retenção alvo pessoal, " +
                    "amortecidos para não punir duas vezes o mesmo sinal."
            )
        )
    }

    /**
     * Trajetória simulada se a pessoa acertar sempre no prazo:
     * intervalos (dias) das próximas [passos] revisões. Serve para a
     * interface mostrar "este cartão vira memória de meses" com fatos.
     */
    fun simularAcertosSeguidos(
        cartao: Flashcard,
        agoraMillis: Long,
        passos: Int = 5
    ): List<Double> {
        require(passos in 1..24) { "passos fora de 1..24: $passos" }
        val intervalos = mutableListOf<Double>()
        var atual = cartao
        var quando = agoraMillis
        repeat(passos) {
            val (atualizado, resultado) = atual.responderAdaptativo(
                AvaliacaoResposta(Desempenho.ACERTOU, confianca = 3), quando
            )
            intervalos += resultado.intervaloDias
            atual = atualizado
            quando = resultado.proximaRevisaoMillis
        }
        return intervalos
    }

    // ------------------------------------------------------------- internos

    private fun agendarLapso(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long,
        dificuldade: Double,
        novaDificuldade: Double,
        retencaoAgora: Double
    ): ResultadoAgendamento {
        // Memória parcial: o lapso enfraquece, não apaga. Cartão fácil para
        // esta pessoa guarda mais; ilusão de fluência guarda menos, porque
        // o que havia era uma ideia errada bem instalada.
        var fracaoGuardada = 0.30 + 0.25 * (1.0 - dificuldade)
        if (avaliacao.ilusaoDeFluencia) fracaoGuardada -= 0.10
        if (avaliacao.confiancaFoiDeclarada &&
            avaliacao.confiancaLimitada <= 2
        ) fracaoGuardada += 0.06
        fracaoGuardada = fracaoGuardada.coerceIn(0.18, 0.55)

        val estabilidadeAtual = estabilidadeEfetiva(cartao)
        val novaEstabilidade = if (estabilidadeAtual > 0.0) {
            maxOf(
                ESTABILIDADE_MINIMA_LAPSO_DIAS,
                estabilidadeAtual * fracaoGuardada
            )
        } else ESTABILIDADE_MINIMA_LAPSO_DIAS

        val minutos = when {
            avaliacao.ilusaoDeFluencia -> 6L // corrigir a ideia errada já
            avaliacao.confiancaFoiDeclarada &&
                avaliacao.confiancaLimitada <= 2 -> 15L
            else -> 10L
        }
        val fatores = mutableListOf(
            FatorDecisao(
                nome = "Lapso",
                efeitoLog = ln(fracaoGuardada),
                detalhe = "Fração da memória preservada: " +
                    "${(fracaoGuardada * 100).toInt()}% da estabilidade."
            )
        )
        if (avaliacao.ilusaoDeFluencia) {
            fatores += FatorDecisao(
                nome = "Ilusão de fluência",
                efeitoLog = -0.10,
                detalhe = "Certeza com erro guarda menos e volta mais " +
                    "cedo: a ideia errada precisa ser corrigida já."
            )
        }
        if (avaliacao.confiancaFoiDeclarada &&
            avaliacao.confiancaLimitada <= 2
        ) {
            fatores += FatorDecisao(
                nome = "Erro assumido",
                efeitoLog = 0.06,
                detalhe = "Você sabia que não sabia: calibração boa " +
                    "preserva mais memória."
            )
        }
        return ResultadoAgendamento(
            intervaloDias = minutos / (24.0 * 60.0),
            proximaRevisaoMillis = somarMillis(
                agoraMillis, minutos * 60_000L
            ),
            estabilidadeDias = novaEstabilidade,
            dificuldadeAdaptada = novaDificuldade,
            retencaoNoMomento = retencaoAgora,
            explicacao = when {
                avaliacao.ilusaoDeFluencia ->
                    "Você tinha certeza e errou: é o erro que mais ensina. " +
                        "Volta em $minutos min para corrigir a ideia."
                cartao.aprendido ->
                    "Erro aqui é dado, não derrota. A memória enfraqueceu, " +
                        "não sumiu — volta em $minutos min."
                else -> "Primeiro contato: volta em $minutos min para fixar."
            },
            fatores = fatores
        )
    }

    /** Ganho total e sua decomposição auditável, fator a fator. */
    private data class GanhoDetalhado(
        val total: Double,
        val fatores: List<FatorDecisao>
    )

    /**
     * Ganho de estabilidade em escala log (0,12..1,25) num acerto,
     * decomposto: a soma dos [FatorDecisao.efeitoLog] é exatamente o
     * ganho aplicado (o limite de segurança entra como fator próprio
     * quando morde). Sinais inválidos (tempo <= 0, histórico negativo
     * corrompido) são ignorados, nunca premiados.
     */
    private fun ganhoLogaritmico(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        dificuldade: Double,
        retencaoAgora: Double
    ): GanhoDetalhado {
        val fatores = mutableListOf<FatorDecisao>()
        fun registrar(nome: String, efeito: Double, detalhe: String) {
            if (efeito != 0.0) fatores += FatorDecisao(nome, efeito, detalhe)
        }
        registrar(
            "Desempenho",
            when (avaliacao.desempenho) {
                Desempenho.QUASE -> 0.45
                Desempenho.ACERTOU -> 0.80
                Desempenho.DOMINOU -> 1.05
                Desempenho.ERROU -> 0.0
            },
            when (avaliacao.desempenho) {
                Desempenho.QUASE -> "Acerto com esforço consolida, sem exagero."
                Desempenho.DOMINOU -> "Domínio tranquilo espaça mais."
                else -> "Acerto firme é a base do espaçamento."
            }
        )
        // Confiança: acerto seguro consolida mais que acerto no chute.
        registrar(
            "Confiança",
            (avaliacao.confiancaEfetiva - 3) * 0.07,
            when {
                !avaliacao.confiancaFoiDeclarada ->
                    "Sem confiança declarada: espaçamento neutro."
                avaliacao.confiancaLimitada >= 4 ->
                    "Confiança alta confirmada pelo acerto."
                else ->
                    "Confiança baixa: memória ainda frágil, retorno mais perto."
            }
        )
        // Tempo: rápido e certo = forte; lento e sofrido = frágil.
        // Tempo não positivo é medição inválida, não rapidez heroica.
        avaliacao.tempoRespostaMillis?.takeIf { it > 0L }?.let { tempo ->
            val razao = tempo.toDouble() / tempoEsperadoMillis(cartao)
            registrar(
                "Tempo de resposta",
                (-0.18 * ln(razao.coerceIn(0.15, 6.0)))
                    .coerceIn(-0.25, 0.25),
                if (razao < 1.0) {
                    "Lembrança rápida para este cartão."
                } else {
                    "Resposta lenta: recuperação sofrida pede retorno perto."
                }
            )
        }
        // Cartão difícil para esta pessoa espaça mais devagar.
        registrar(
            "Dificuldade para você",
            -0.35 * (dificuldade - 0.5),
            if (dificuldade > 0.5) {
                "Este cartão é difícil para você: espaçamento cauteloso."
            } else {
                "Este cartão é leve para você: pode espaçar mais."
            }
        )
        // Histórico: sequência ajuda um pouco; lapsos pedem cautela.
        registrar(
            "Sequência de acertos",
            0.02 * minOf(cartao.sequenciaAcertos.coerceAtLeast(0), 5),
            "Sequência viva sustenta espaçamento maior."
        )
        registrar(
            "Lapsos anteriores",
            -0.03 * minOf(cartao.lapsos.coerceAtLeast(0), 4),
            "Histórico de lapsos pede cautela."
        )
        // Dificuldade desejável: recuperar com a memória já decaída (mas
        // ainda viva) fortalece mais; revisar cedo demais rende pouco.
        if (estabilidadeEfetiva(cartao) > 0.0) {
            registrar(
                "Momento da recuperação",
                (0.25 * (0.92 - retencaoAgora)).coerceIn(-0.12, 0.20),
                if (retencaoAgora < 0.92) {
                    "Recuperou perto do esquecimento: é o esforço que fixa."
                } else {
                    "Revisão cedo demais rende pouco espaçamento extra."
                }
            )
        }
        val bruto = fatores.sumOf { it.efeitoLog }
        val total = bruto.coerceIn(0.12, 1.25)
        if (total != bruto) {
            fatores += FatorDecisao(
                nome = "Limite de segurança",
                efeitoLog = total - bruto,
                detalhe = "O ganho por revisão tem piso e teto: " +
                    "nenhum acerto isolado dispara nem trava o prazo."
            )
        }
        return GanhoDetalhado(total, fatores)
    }

    /** Estabilidade de estreia: primeiro intervalo ~0,5–2,5 dias conforme o sinal. */
    private fun estabilidadeInicial(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        dificuldade: Double
    ): Double {
        val intervaloBase = when (avaliacao.desempenho) {
            Desempenho.QUASE -> 0.5
            Desempenho.ACERTOU -> 1.0
            Desempenho.DOMINOU -> 2.5
            Desempenho.ERROU -> 0.5
        }
        val ajuste = (1.15 - 0.30 * dificuldade) *
            (1.0 + (avaliacao.confiancaEfetiva - 3) * 0.06)
        val intervalo = (intervaloBase * ajuste)
            .coerceIn(INTERVALO_MINIMO_ACERTO_DIAS, 4.0)
        // Inverte R(intervalo)=alvo para obter a estabilidade equivalente.
        return intervalo / -ln(RETENCAO_ALVO)
    }

    private fun atualizarDificuldade(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        dificuldade: Double
    ): Double {
        var delta = when (avaliacao.desempenho) {
            Desempenho.ERROU -> 0.09 + if (avaliacao.ilusaoDeFluencia) 0.04 else 0.0
            Desempenho.QUASE -> 0.03
            Desempenho.ACERTOU -> -0.025
            Desempenho.DOMINOU -> -0.05
        }
        avaliacao.tempoRespostaMillis?.takeIf { it > 0L }?.let { tempo ->
            val razao = tempo.toDouble() / tempoEsperadoMillis(cartao)
            if (razao > 1.8) delta += 0.02 else if (razao < 0.55) delta -= 0.02
        }
        // Reversão suave à dificuldade do conteúdo: um dia ruim não condena.
        val base = dificuldadeInicial(cartao.dificuldadeBase)
        return (dificuldade + delta + 0.04 * (base - dificuldade))
            .coerceIn(0.05, 0.95)
    }

    /** ±6% determinístico em intervalos longos: desempilha a fila futura. */
    private fun espalhamento(cartao: Flashcard, intervaloDias: Double): Double {
        if (intervaloDias < 4.0) return 1.0
        val semente = (cartao.id * 2654435761L) xor (cartao.revisoes * 40503L)
        val fracao = ((semente ushr 8) % 1000) / 1000.0 // 0..1 estável
        return 0.94 + fracao * 0.12
    }

    private fun explicarAcerto(
        cartao: Flashcard,
        avaliacao: AvaliacaoResposta,
        intervaloDias: Double
    ): String {
        val prazo = when {
            intervaloDias < 1.0 -> "ainda hoje, mais tarde"
            intervaloDias < 1.6 -> "amanhã"
            intervaloDias < 14 -> "em ${intervaloDias.roundToLong()} dias"
            intervaloDias < 60 -> "em ${(intervaloDias / 7).roundToLong()} semanas"
            else -> "em ${(intervaloDias / 30).roundToLong()} meses"
        }
        return when {
            avaliacao.acertoFragil ->
                "Acertou sem confiança: memória frágil, volta $prazo para firmar."
            avaliacao.desempenho == Desempenho.DOMINOU ->
                "Domínio tranquilo. O retorno espaça: volta $prazo."
            avaliacao.desempenho == Desempenho.QUASE ->
                "Acerto com esforço consolida, mas pede retorno $prazo."
            !cartao.aprendido -> "Primeiro acerto registrado. Volta $prazo."
            else -> "Memória fortalecida. Próxima revisão $prazo, " +
                "perto do esquecimento — é lá que fixa."
        }
    }
}
