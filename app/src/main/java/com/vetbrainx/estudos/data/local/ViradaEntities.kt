package com.vetbrainx.estudos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.VerificacaoVirada

/**
 * Declaração da Virada (v3): linha única, como o plano de estudo.
 * As verificações diárias moram em [VerificacaoViradaEntity] — uma
 * por dia, chave primária o próprio dia.
 */
@Entity(tableName = "virada")
data class ViradaEntity(
    @PrimaryKey val id: Int = ID_UNICO,
    val declaracao: String,
    val declaradaMillis: Long
) {
    init {
        require(id == ID_UNICO) { "virada é linha única (id=$ID_UNICO): $id" }
    }

    companion object {
        const val ID_UNICO = 1
    }
}

@Entity(tableName = "virada_verificacoes")
data class VerificacaoViradaEntity(
    @PrimaryKey val diaEpoch: Long,
    val fato: String,
    val registradaMillis: Long
)

fun VerificacaoViradaEntity.paraDominio(): VerificacaoVirada = VerificacaoVirada(
    diaEpoch = diaEpoch,
    fato = fato,
    registradaMillis = registradaMillis
)

fun VerificacaoVirada.paraEntidade(): VerificacaoViradaEntity =
    VerificacaoViradaEntity(
        diaEpoch = diaEpoch,
        fato = fato,
        registradaMillis = registradaMillis
    )

fun ViradaEntity.paraDominio(
    verificacoes: List<VerificacaoViradaEntity>
): EstadoVirada = EstadoVirada(
    declaracao = declaracao,
    declaradaMillis = declaradaMillis,
    verificacoes = verificacoes
        .sortedBy { it.diaEpoch }
        .map { it.paraDominio() }
)
