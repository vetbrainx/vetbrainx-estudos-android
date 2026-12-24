package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ViradaDao {

    @Query("SELECT * FROM virada WHERE id = 1")
    fun observarVirada(): Flow<ViradaEntity?>

    @Query("SELECT * FROM virada WHERE id = 1")
    suspend fun buscarVirada(): ViradaEntity?

    /** Declaração é linha única: salvar substitui a anterior. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun salvarVirada(virada: ViradaEntity)

    @Query("SELECT * FROM virada_verificacoes ORDER BY diaEpoch ASC")
    fun observarVerificacoes(): Flow<List<VerificacaoViradaEntity>>

    @Query("SELECT * FROM virada_verificacoes ORDER BY diaEpoch ASC")
    suspend fun listarVerificacoes(): List<VerificacaoViradaEntity>

    /** Uma verificação por dia: registrar de novo substitui o fato. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun salvarVerificacao(verificacao: VerificacaoViradaEntity)

    /** Importação: fato já registrado no aparelho nunca é sobrescrito. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun inserirVerificacaoSeAusente(
        verificacao: VerificacaoViradaEntity
    ): Long

    /** Idem, em lote: importar anos de verificações é uma ida ao banco. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun inserirVerificacoesSeAusentes(
        verificacoes: List<VerificacaoViradaEntity>
    ): List<Long>
}
