package com.vetbrainx.estudos.domain.model

import com.vetbrainx.estudos.domain.AvaliacaoResposta
import com.vetbrainx.estudos.domain.Desempenho
import com.vetbrainx.estudos.domain.MotorEspacamento
import com.vetbrainx.estudos.domain.PerfilAprendizagem
import com.vetbrainx.estudos.domain.ResultadoAgendamento
import kotlin.math.roundToInt

/**
 * Um cartão de estudo e o estado da sua memória — modelo de domínio puro
 * (sem Android, sem Room), para qualquer estudante e qualquer tema.
 *
 * Além da frente/verso, o cartão guarda o que o motor adaptativo aprendeu
 * sobre ELE com ESTA pessoa: [estabilidadeDias] (força da memória),
 * [dificuldadeAdaptada] (0..1, começa na [dificuldadeBase] do conteúdo e
 * se ajusta ao histórico), sequência, lapsos, tempo e confiança médios.
 * Tudo fica no aparelho (posse vitalícia): nenhum campo exige conta/nuvem.
 */
data class Flashcard(
    val id: Int,
    val frente: String,
    val verso: String,
    val tema: String,
    /** Por que a resposta é essa — lido depois de responder, fixa o porquê. */
    val explicacao: String = "",
    /** Dificuldade do conteúdo em si, 1 (fácil) a 5 (muito difícil). */
    val dificuldadeBase: Int = 3,
    val intervaloDias: Int = 0,
    val proximaRevisaoMillis: Long = 0L,
    val acertos: Int = 0,
    val erros: Int = 0,
    /** Força da memória em dias (constante de tempo do esquecimento). */
    val estabilidadeDias: Double = 0.0,
    /** Dificuldade aprendida para esta pessoa, 0..1; -1 = ainda não medida. */
    val dificuldadeAdaptada: Double = -1.0,
    val sequenciaAcertos: Int = 0,
    val lapsos: Int = 0,
    val ultimaRevisaoMillis: Long = 0L,
    val tempoMedioRespostaMillis: Long = 0L,
    /** Confiança média declarada (1..5); 0 = nunca declarada. */
    val confiancaMedia: Double = 0.0,
    /**
     * Quantas respostas de fato declararam confiança (denominador
     * honesto de [confiancaMedia]). 0 com média positiva = registro
     * legado/importado sem contagem: quem lê trata a amostra como
     * "todas as revisões" (aproximação antiga), nunca como zero.
     * Persistência Room ainda não guarda este campo (ver estudo do
     * motor): após reabrir o app ele volta a 0 e a média segue viva
     * pelo caminho legado — degrada, não corrompe.
     */
    val respostasComConfianca: Int = 0,
    /** Etiquetas livres de quem estuda (busca e organização pessoal). */
    val tags: List<String> = emptyList(),
    /** Marcado como favorito: destaque pessoal, não afeta o agendamento. */
    val favorito: Boolean = false,
    /**
     * Suspenso: fora das filas de revisão até ser reativado, sem apagar
     * conteúdo nem progresso. Quem monta a fila deve excluí-lo.
     */
    val suspenso: Boolean = false,
    /**
     * true quando o cartão nasceu das mãos de quem estuda (criado ou
     * importado), false quando veio do baralho padrão do app.
     */
    val criadoPeloUsuario: Boolean = false
) {
    init {
        require(id > 0) { "id do cartão deve ser positivo: $id" }
        require(frente.isNotBlank()) { "frente do cartão $id não pode ser vazia" }
        require(verso.isNotBlank()) { "verso do cartão $id não pode ser vazio" }
        require(tema.isNotBlank()) { "tema do cartão $id não pode ser vazio" }
        require(intervaloDias in 0..INTERVALO_MAXIMO_DIAS) {
            "intervalo fora do intervalo válido: $intervaloDias"
        }
        require(acertos >= 0 && erros >= 0) { "acertos/erros não podem ser negativos" }
        require(dificuldadeBase in 1..5) {
            "dificuldadeBase fora de 1..5: $dificuldadeBase"
        }
    }

    val revisoes: Int get() = acertos + erros
    val novo: Boolean get() = revisoes == 0
    val aprendido: Boolean
        get() = (estabilidadeDias.isFinite() && estabilidadeDias > 0.0) ||
            intervaloDias > 0

    /** Intervalo maduro: já virou memória de longo prazo. */
    val dominado: Boolean get() = intervaloDias >= DIAS_PARA_DOMINAR

    val estado: EstadoCartao
        get() = when {
            dominado -> EstadoCartao.DOMINADO
            novo -> EstadoCartao.NOVO
            else -> EstadoCartao.EM_APRENDIZADO
        }

    /**
     * Dificuldade efetiva: a aprendida, ou a do conteúdo se nunca
     * revisado. Valor fora de 0..1 (importação/persistência corrompida)
     * é limitado à faixa; NaN volta à dificuldade do conteúdo — o
     * motor nunca recebe dificuldade impossível.
     */
    val dificuldadeEfetiva: Double
        get() = if (dificuldadeAdaptada.isFinite() &&
            dificuldadeAdaptada >= 0.0
        ) {
            dificuldadeAdaptada.coerceIn(0.0, 1.0)
        } else {
            MotorEspacamento.dificuldadeInicial(dificuldadeBase)
        }

    fun vencido(agoraMillis: Long): Boolean = proximaRevisaoMillis <= agoraMillis

    /** Probabilidade estimada de ainda lembrar agora (0..1). */
    fun retencaoEstimada(agoraMillis: Long): Double =
        MotorEspacamento.retencao(this, agoraMillis)

    /** Sem relógio à mão: estima a partir da última revisão conhecida. */
    fun proximoIntervaloSeAcertar(): Int =
        proximoIntervaloSeAcertar(ultimaRevisaoMillis)

    /** Intervalo (dias) que um acerto agora produziria, para rotular o botão. */
    fun proximoIntervaloSeAcertar(agoraMillis: Long): Int =
        MotorEspacamento.agendar(
            this, AvaliacaoResposta(Desempenho.ACERTOU), agoraMillis
        ).intervaloDias.roundToInt().coerceIn(1, INTERVALO_MAXIMO_DIAS)

    /**
     * Intervalo (dias, fracionário) de cada desempenho graduado se
     * respondido agora — o contrato que a tela usa para rotular os
     * quatro botões (Errei/Quase/Acertei/Dominei) com o prazo real,
     * já calibrado pelo perfil e pelo tempo medido.
     */
    fun intervalosPorDesempenho(
        agoraMillis: Long,
        confiancaDeclarada: Int? = null,
        perfil: PerfilAprendizagem = PerfilAprendizagem.NEUTRO,
        tempoRespostaMillis: Long? = null
    ): Map<Desempenho, Double> = MotorEspacamento.preverIntervalos(
        this,
        confianca = confiancaDeclarada ?: 3,
        agoraMillis = agoraMillis,
        perfil = perfil,
        tempoRespostaMillis = tempoRespostaMillis,
        confiancaFoiDeclarada = confiancaDeclarada != null
    )

    /**
     * Registra uma avaliação completa e devolve o cartão reagendado pelo
     * motor adaptativo, junto da explicação do prazo escolhido.
     */
    fun responderAdaptativo(
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long
    ): Pair<Flashcard, ResultadoAgendamento> =
        responderAdaptativo(avaliacao, agoraMillis, PerfilAprendizagem.NEUTRO)

    /**
     * Como [responderAdaptativo], mas o prazo é modulado pelo perfil
     * calibrado da pessoa ([MotorEspacamento.agendarCalibrado]): quem
     * comprovadamente retém espaça mais; quem erra com certeza volta
     * mais cedo. Perfil neutro/sem amostra = agendamento base exato.
     * O perfil deve ser o de ANTES desta resposta (a resposta atual
     * não pode calibrar o próprio prazo).
     */
    fun responderAdaptativo(
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long,
        perfil: PerfilAprendizagem
    ): Pair<Flashcard, ResultadoAgendamento> {
        require(agoraMillis >= 0) { "agoraMillis não pode ser negativo" }
        val resultado = MotorEspacamento.agendarCalibrado(
            this, avaliacao, agoraMillis, perfil
        )
        val n = revisoes + 1
        // Média incremental em Double: tempoMedio * revisoes em Long
        // transbordaria num histórico extremo; tempo não positivo é
        // medição inválida e não entra na média.
        val tempoMedio = when {
            avaliacao.tempoRespostaMillis == null ||
                avaliacao.tempoRespostaMillis <= 0L ->
                tempoMedioRespostaMillis.coerceAtLeast(0L)
            tempoMedioRespostaMillis <= 0L -> avaliacao.tempoRespostaMillis
            else -> (tempoMedioRespostaMillis +
                (avaliacao.tempoRespostaMillis - tempoMedioRespostaMillis)
                    .toDouble() / n).toLong()
        }
        val confiancaAnterior = if (confiancaMedia.isFinite()) {
            confiancaMedia.coerceIn(0.0, 5.0)
        } else 0.0
        // Denominador da média de confiança: só respostas declaradas.
        // Legado (média sem contagem) aproxima pelo total de revisões.
        val declaradasAntes = when {
            respostasComConfianca > 0 -> respostasComConfianca
            confiancaAnterior > 0.0 -> revisoes
            else -> 0
        }
        val declaradasDepois = declaradasAntes +
            if (avaliacao.confiancaFoiDeclarada) 1 else 0
        val novaConfiancaMedia = when {
            !avaliacao.confiancaFoiDeclarada -> confiancaAnterior
            declaradasAntes == 0 -> avaliacao.confiancaLimitada.toDouble()
            else -> (confiancaAnterior * declaradasAntes +
                avaliacao.confiancaLimitada) / declaradasDepois
        }
        val atualizado = copy(
            intervaloDias = if (avaliacao.desempenho.acertou) {
                resultado.intervaloDias.roundToInt().coerceIn(1, INTERVALO_MAXIMO_DIAS)
            } else 0,
            proximaRevisaoMillis = resultado.proximaRevisaoMillis,
            acertos = acertos + if (avaliacao.desempenho.acertou) 1 else 0,
            erros = erros + if (avaliacao.desempenho.acertou) 0 else 1,
            estabilidadeDias = resultado.estabilidadeDias,
            dificuldadeAdaptada = resultado.dificuldadeAdaptada,
            sequenciaAcertos = if (avaliacao.desempenho.acertou) {
                sequenciaAcertos.coerceAtLeast(0) + 1
            } else 0,
            lapsos = lapsos.coerceAtLeast(0) +
                if (!avaliacao.desempenho.acertou && aprendido) 1 else 0,
            ultimaRevisaoMillis = agoraMillis,
            tempoMedioRespostaMillis = tempoMedio,
            confiancaMedia = novaConfiancaMedia,
            respostasComConfianca = declaradasDepois
        )
        return atualizado to resultado
    }

    /**
     * Atalho binário (interface simples): confiança neutra, sem tempo.
     * O primeiro acerto agenda ~1 dia; acertos seguintes espaçam de forma
     * adaptativa (não é mais "dobrar sempre"); o erro volta em ~10 minutos
     * sem zerar a memória construída.
     */
    fun responder(acertou: Boolean, agoraMillis: Long): Flashcard =
        responderAdaptativo(
            AvaliacaoResposta(
                desempenho = if (acertou) Desempenho.ACERTOU else Desempenho.ERROU
            ),
            agoraMillis
        ).first

    companion object {
        const val DIA_MILLIS: Long = 24L * 60L * 60L * 1000L
        const val DEZ_MINUTOS_MILLIS: Long = 10L * 60L * 1000L
        const val DIAS_PARA_DOMINAR: Int = 8

        /** Teto do intervalo (1 ano): dominado volta ao menos 1x/ano. */
        const val INTERVALO_MAXIMO_DIAS: Int = 365
    }
}

enum class EstadoCartao { NOVO, EM_APRENDIZADO, DOMINADO }
