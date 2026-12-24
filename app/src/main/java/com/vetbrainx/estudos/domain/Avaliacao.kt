package com.vetbrainx.estudos.domain

/**
 * Vocabulário do motor de estudo VetBrainX (original nosso).
 *
 * A resposta não é só "acertou/errou": ela carrega desempenho graduado,
 * confiança declarada ANTES de virar o cartão e tempo de resposta.
 * É essa combinação que alimenta o espaçamento adaptativo — inclusive
 * para detectar a ilusão de fluência (confiança alta + erro), que é o
 * sinal mais valioso de todos: a pessoa achava que sabia.
 */

/** Desempenho graduado numa revisão, do lapso ao domínio tranquilo. */
enum class Desempenho(val rotulo: String, val acertou: Boolean) {
    ERROU("Errei", false),
    QUASE("Quase — acertei com esforço", true),
    ACERTOU("Acertei", true),
    DOMINOU("Dominei — veio fácil", true)
}

/**
 * Uma avaliação completa de resposta.
 *
 * @param confianca 1 (chute assumido) a 5 (certeza absoluta), declarada
 *   antes de ver a resposta. Fora da faixa é limitada, nunca quebra.
 * @param tempoRespostaMillis tempo entre ver a pergunta e responder;
 *   null quando a interface não mediu (o motor trata como neutro).
 * @param confiancaFoiDeclarada false quando a pessoa respondeu SEM
 *   declarar: o motor usa o neutro (3) para espaçar, mas esse 3 não é
 *   um fato sobre a pessoa — não entra na média de confiança, não
 *   conta como calibração e não dispara ilusão de fluência nem acerto
 *   frágil. Antes desta distinção, "não declarei" era gravado como
 *   "declarei 3" e contaminava perfil, diagnóstico e conquistas.
 */
data class AvaliacaoResposta(
    val desempenho: Desempenho,
    val confianca: Int = 3,
    val tempoRespostaMillis: Long? = null,
    val confiancaFoiDeclarada: Boolean = true
) {
    /** Valor declarado, limitado à escala (só tem sentido se declarada). */
    val confiancaLimitada: Int get() = confianca.coerceIn(1, 5)

    /**
     * Confiança que o motor usa para espaçar: a declarada, ou o neutro
     * 3 quando não houve declaração (ausência de sinal, não sinal 3).
     */
    val confiancaEfetiva: Int
        get() = if (confiancaFoiDeclarada) confiancaLimitada else 3

    /** Confiança alta e erro: misconcepção, não esquecimento simples. */
    val ilusaoDeFluencia: Boolean
        get() = confiancaFoiDeclarada &&
            desempenho == Desempenho.ERROU && confiancaLimitada >= 4

    /** Acerto sem confiança: memória frágil, ainda não consolidou. */
    val acertoFragil: Boolean
        get() = confiancaFoiDeclarada &&
            desempenho.acertou && confiancaLimitada <= 2

    /**
     * Calibração: a confiança combinou com o resultado? Sem declaração
     * não há calibração para julgar — false, nunca um elogio inventado.
     */
    val bemCalibrada: Boolean
        get() = confiancaFoiDeclarada && (
            (desempenho.acertou && confiancaLimitada >= 3) ||
                (!desempenho.acertou && confiancaLimitada <= 2)
            )

    /**
     * Sinal de calibração desta resposta, -1..1: positivo quando a
     * confiança passou do resultado (superconfiança), negativo quando
     * a pessoa sabia mais do que declarou. Zero sem declaração.
     */
    val sinalCalibracao: Double
        get() = if (!confiancaFoiDeclarada) 0.0 else {
            confiancaLimitada / 5.0 - if (desempenho.acertou) 1.0 else 0.0
        }
}

/**
 * Um fator que pesou na decisão do motor, em linguagem de gente.
 *
 * [efeitoLog] é a contribuição do fator ao ganho logarítmico de
 * estabilidade (positivo espaça mais, negativo aproxima o retorno;
 * no lapso, o fator principal é o log da fração de memória
 * preservada). A soma dos fatores de um acerto reproduz o ganho
 * aplicado — a decisão é auditável número a número, não uma caixa
 * preta com uma frase bonita por cima.
 */
data class FatorDecisao(
    /** Nome curto do sinal: "Desempenho", "Confiança", "Tempo", ... */
    val nome: String,
    val efeitoLog: Double,
    /** Leitura honesta do sinal neste cartão, para a interface mostrar. */
    val detalhe: String
)

/** Resultado de um agendamento, com a explicação para a interface mostrar. */
data class ResultadoAgendamento(
    val intervaloDias: Double,
    val proximaRevisaoMillis: Long,
    val estabilidadeDias: Double,
    val dificuldadeAdaptada: Double,
    val retencaoNoMomento: Double,
    /** Frase curta e honesta do porquê deste prazo (o guia explica; a Raposa é só assinatura da marca). */
    val explicacao: String,
    /**
     * Fatores que produziram este prazo, do maior peso ao menor em
     * valor absoluto. Vazio apenas em resultados construídos fora do
     * motor (testes, prévias manuais).
     */
    val fatores: List<FatorDecisao> = emptyList()
)
