package com.vetbrainx.estudos.domain.model

import com.vetbrainx.estudos.domain.Desempenho

/**
 * Fotografia do progresso de um cartão num instante: tudo o que o motor
 * aprendeu sobre ele até ali. Guardada em cada [RegistroRevisao] como
 * estado anterior — é o que torna "desfazer a última resposta" exato,
 * sem recalcular nada nem adivinhar o que a resposta mudou.
 */
data class EstadoProgresso(
    val intervaloDias: Int = 0,
    val proximaRevisaoMillis: Long = 0L,
    val acertos: Int = 0,
    val erros: Int = 0,
    val estabilidadeDias: Double = 0.0,
    val dificuldadeAdaptada: Double = -1.0,
    val sequenciaAcertos: Int = 0,
    val lapsos: Int = 0,
    val ultimaRevisaoMillis: Long = 0L,
    val tempoMedioRespostaMillis: Long = 0L,
    val confiancaMedia: Double = 0.0,
    /** Denominador da média: desfazer restaura também a contagem. */
    val respostasComConfianca: Int = 0
) {
    companion object {
        /** O progresso atual de um cartão, como fotografia restaurável. */
        fun de(cartao: Flashcard): EstadoProgresso = EstadoProgresso(
            intervaloDias = cartao.intervaloDias,
            proximaRevisaoMillis = cartao.proximaRevisaoMillis,
            acertos = cartao.acertos,
            erros = cartao.erros,
            estabilidadeDias = cartao.estabilidadeDias,
            dificuldadeAdaptada = cartao.dificuldadeAdaptada,
            sequenciaAcertos = cartao.sequenciaAcertos,
            lapsos = cartao.lapsos,
            ultimaRevisaoMillis = cartao.ultimaRevisaoMillis,
            tempoMedioRespostaMillis = cartao.tempoMedioRespostaMillis,
            confiancaMedia = cartao.confiancaMedia,
            respostasComConfianca = cartao.respostasComConfianca
        )
    }
}

/** Devolve o cartão com o progresso desta fotografia (conteúdo intacto). */
fun Flashcard.comProgresso(progresso: EstadoProgresso): Flashcard = copy(
    intervaloDias = progresso.intervaloDias,
    proximaRevisaoMillis = progresso.proximaRevisaoMillis,
    acertos = progresso.acertos,
    erros = progresso.erros,
    estabilidadeDias = progresso.estabilidadeDias,
    dificuldadeAdaptada = progresso.dificuldadeAdaptada,
    sequenciaAcertos = progresso.sequenciaAcertos,
    lapsos = progresso.lapsos,
    ultimaRevisaoMillis = progresso.ultimaRevisaoMillis,
    tempoMedioRespostaMillis = progresso.tempoMedioRespostaMillis,
    confiancaMedia = progresso.confiancaMedia,
    respostasComConfianca = progresso.respostasComConfianca
)

/**
 * Um evento de revisão no histórico da pessoa: quando, em qual cartão,
 * com qual desempenho, confiança declarada antes de virar e tempo de
 * resposta — e o estado do cartão antes e depois do agendamento.
 *
 * É a memória longa do estudo: dias estudados reais (não inferidos da
 * última revisão de cada cartão), sequência, calibração ao longo do
 * tempo e desfazer exato nascem daqui. Mora só no aparelho e sai na
 * exportação livre, como todo o resto (posse vitalícia).
 *
 * [id] 0 = ainda não gravado. [confiancaDeclarada] 0 = não declarou;
 * 1..5 quando declarou. [tempoRespostaMillis] 0 = não medido.
 * [estadoAnterior] pode vir nulo em registro importado de arquivo que
 * não o carregava — nesse caso o evento conta para o histórico, mas
 * não serve para desfazer.
 */
data class RegistroRevisao(
    val id: Long = 0L,
    val cartaoId: Int,
    val instanteMillis: Long,
    val desempenho: Desempenho,
    val confiancaDeclarada: Int = 0,
    val tempoRespostaMillis: Long = 0L,
    val intervaloAntesDias: Int = 0,
    val intervaloDepoisDias: Int = 0,
    val proximaRevisaoMillis: Long = 0L,
    val estadoAnterior: EstadoProgresso? = null
) {
    init {
        require(id >= 0L) { "id do registro não pode ser negativo: $id" }
        require(cartaoId > 0) { "cartaoId deve ser positivo: $cartaoId" }
        require(instanteMillis >= 0L) { "instante negativo: $instanteMillis" }
        require(confiancaDeclarada in 0..5) {
            "confiança declarada fora de 0..5: $confiancaDeclarada"
        }
        require(tempoRespostaMillis >= 0L) {
            "tempo de resposta negativo: $tempoRespostaMillis"
        }
    }

    val acertou: Boolean get() = desempenho.acertou

    /** Dia epoch (UTC) do evento: a unidade dos dias estudados. */
    val diaEpoch: Long
        get() = Math.floorDiv(instanteMillis, Flashcard.DIA_MILLIS)
}
