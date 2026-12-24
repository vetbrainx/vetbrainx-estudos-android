package com.vetbrainx.estudos.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.vetbrainx.estudos.domain.Desempenho
import com.vetbrainx.estudos.domain.model.EstadoProgresso
import com.vetbrainx.estudos.domain.model.RegistroRevisao

/**
 * Linha do histórico de revisões (v4): um evento por resposta.
 *
 * Além do evento (quando, cartão, desempenho, confiança, tempo,
 * intervalos), guarda a fotografia do progresso ANTES da resposta
 * (colunas `anterior*`): desfazer a última resposta restaura o estado
 * exato, sem recalcular. [temAnterior] distingue "estado anterior
 * zerado" de "registro importado sem estado anterior" — o segundo
 * conta para o histórico, mas não serve para desfazer.
 *
 * Sem chave estrangeira de propósito: excluir um cartão não apaga a
 * história de estudo da pessoa (dias estudados e sequência são dela,
 * não do cartão). Índices por instante (dias, recentes) e por cartão.
 */
@Entity(
    tableName = "revisoes",
    indices = [Index("instanteMillis"), Index("cartaoId")]
)
data class RevisaoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cartaoId: Int,
    val instanteMillis: Long,
    /** Nome do enum Desempenho (ERROU/QUASE/ACERTOU/DOMINOU). */
    val desempenho: String,
    @ColumnInfo(defaultValue = "0") val confiancaDeclarada: Int = 0,
    @ColumnInfo(defaultValue = "0") val tempoRespostaMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val intervaloAntesDias: Int = 0,
    @ColumnInfo(defaultValue = "0") val intervaloDepoisDias: Int = 0,
    @ColumnInfo(defaultValue = "0") val proximaRevisaoMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val temAnterior: Boolean = false,
    @ColumnInfo(defaultValue = "0") val anteriorIntervaloDias: Int = 0,
    @ColumnInfo(defaultValue = "0") val anteriorProximaRevisaoMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val anteriorAcertos: Int = 0,
    @ColumnInfo(defaultValue = "0") val anteriorErros: Int = 0,
    @ColumnInfo(defaultValue = "0.0") val anteriorEstabilidadeDias: Double = 0.0,
    @ColumnInfo(defaultValue = "-1.0") val anteriorDificuldadeAdaptada: Double = -1.0,
    @ColumnInfo(defaultValue = "0") val anteriorSequenciaAcertos: Int = 0,
    @ColumnInfo(defaultValue = "0") val anteriorLapsos: Int = 0,
    @ColumnInfo(defaultValue = "0") val anteriorUltimaRevisaoMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val anteriorTempoMedioRespostaMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0.0") val anteriorConfiancaMedia: Double = 0.0
)

fun RevisaoEntity.paraDominio(): RegistroRevisao = RegistroRevisao(
    id = id,
    cartaoId = cartaoId,
    instanteMillis = instanteMillis,
    // Desempenho desconhecido (dado de versão futura/corrompido) vira
    // ACERTOU/ERROU pelo sinal mais próximo: nunca derruba a leitura.
    desempenho = Desempenho.entries.firstOrNull { it.name == desempenho }
        ?: Desempenho.ACERTOU,
    confiancaDeclarada = confiancaDeclarada.coerceIn(0, 5),
    tempoRespostaMillis = tempoRespostaMillis.coerceAtLeast(0L),
    intervaloAntesDias = intervaloAntesDias,
    intervaloDepoisDias = intervaloDepoisDias,
    proximaRevisaoMillis = proximaRevisaoMillis,
    estadoAnterior = if (!temAnterior) {
        null
    } else {
        EstadoProgresso(
            intervaloDias = anteriorIntervaloDias,
            proximaRevisaoMillis = anteriorProximaRevisaoMillis,
            acertos = anteriorAcertos,
            erros = anteriorErros,
            estabilidadeDias = anteriorEstabilidadeDias,
            dificuldadeAdaptada = anteriorDificuldadeAdaptada,
            sequenciaAcertos = anteriorSequenciaAcertos,
            lapsos = anteriorLapsos,
            ultimaRevisaoMillis = anteriorUltimaRevisaoMillis,
            tempoMedioRespostaMillis = anteriorTempoMedioRespostaMillis,
            confiancaMedia = anteriorConfiancaMedia
        )
    }
)

fun RegistroRevisao.paraEntidade(): RevisaoEntity {
    val anterior = estadoAnterior
    return RevisaoEntity(
        id = id,
        cartaoId = cartaoId,
        instanteMillis = instanteMillis,
        desempenho = desempenho.name,
        confiancaDeclarada = confiancaDeclarada,
        tempoRespostaMillis = tempoRespostaMillis,
        intervaloAntesDias = intervaloAntesDias,
        intervaloDepoisDias = intervaloDepoisDias,
        proximaRevisaoMillis = proximaRevisaoMillis,
        temAnterior = anterior != null,
        anteriorIntervaloDias = anterior?.intervaloDias ?: 0,
        anteriorProximaRevisaoMillis = anterior?.proximaRevisaoMillis ?: 0L,
        anteriorAcertos = anterior?.acertos ?: 0,
        anteriorErros = anterior?.erros ?: 0,
        anteriorEstabilidadeDias = anterior?.estabilidadeDias ?: 0.0,
        anteriorDificuldadeAdaptada = anterior?.dificuldadeAdaptada ?: -1.0,
        anteriorSequenciaAcertos = anterior?.sequenciaAcertos ?: 0,
        anteriorLapsos = anterior?.lapsos ?: 0,
        anteriorUltimaRevisaoMillis = anterior?.ultimaRevisaoMillis ?: 0L,
        anteriorTempoMedioRespostaMillis =
            anterior?.tempoMedioRespostaMillis ?: 0L,
        anteriorConfiancaMedia = anterior?.confiancaMedia ?: 0.0
    )
}
