package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Projeção mínima para a deduplicação da importação (título+corpo). */
data class TituloCorpo(val titulo: String, val corpo: String)

@Dao
interface NotaDao {

    /** Notas vivas: fixadas primeiro, depois mexidas mais recentemente. */
    @Query(
        "SELECT * FROM notas ORDER BY fixada DESC, atualizadaMillis DESC, id DESC"
    )
    fun observarTodas(): Flow<List<NotaEntity>>

    /** Fotografia das notas (deduplicação da importação). */
    @Query("SELECT * FROM notas")
    suspend fun listarTodas(): List<NotaEntity>

    @Query("SELECT titulo, corpo FROM notas")
    suspend fun listarTitulosECorpos(): List<TituloCorpo>

    /** Temas em uso nas notas: canonizar grafia contra a existente. */
    @Query("SELECT DISTINCT tema FROM notas WHERE tema != ''")
    suspend fun listarTemas(): List<String>

    /** Tags em uso nas notas (coluna codificada). */
    @Query("SELECT tags FROM notas WHERE tags != ''")
    suspend fun listarTagsCodificadas(): List<String>

    @Query("SELECT * FROM notas WHERE id = :id")
    suspend fun buscarPorId(id: Int): NotaEntity?

    /** Insere e devolve o id gerado. */
    @Insert
    suspend fun inserir(nota: NotaEntity): Long

    /** Inserção em lote da importação (uma ida ao banco, não uma por nota). */
    @Insert
    suspend fun inserirTodas(notas: List<NotaEntity>): List<Long>

    @Update
    suspend fun atualizar(nota: NotaEntity): Int

    @Query("DELETE FROM notas WHERE id = :id")
    suspend fun excluirPorId(id: Int): Int
}
