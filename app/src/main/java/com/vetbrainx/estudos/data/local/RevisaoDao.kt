package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Projeção mínima para deduplicar histórico importado. */
data class ChaveRevisao(
    val cartaoId: Int,
    val instanteMillis: Long,
    val desempenho: String
)

@Dao
interface RevisaoDao {

    /** Registra o evento e devolve o id gerado. */
    @Insert
    suspend fun inserir(revisao: RevisaoEntity): Long

    /** Importação em lote: anos de histórico numa ida ao banco. */
    @Insert
    suspend fun inserirTodas(revisoes: List<RevisaoEntity>): List<Long>

    /** Eventos mais recentes primeiro (a tela mostra o topo da história). */
    @Query(
        "SELECT * FROM revisoes ORDER BY instanteMillis DESC, id DESC " +
            "LIMIT :limite"
    )
    fun observarRecentes(limite: Int): Flow<List<RevisaoEntity>>

    /** Histórico inteiro, do mais antigo ao mais recente (exportação). */
    @Query("SELECT * FROM revisoes ORDER BY instanteMillis ASC, id ASC")
    suspend fun listarTodas(): List<RevisaoEntity>

    /**
     * Dias epoch (UTC) com estudo de verdade, derivados dos eventos —
     * não da última revisão de cada cartão, que subconta a história.
     * Divisão inteira no SQLite: instanteMillis / 86400000.
     */
    @Query(
        "SELECT DISTINCT instanteMillis / 86400000 FROM revisoes " +
            "ORDER BY 1 ASC"
    )
    fun observarDiasEstudados(): Flow<List<Long>>

    /** O evento mais recente que pode ser desfeito (tem estado anterior). */
    @Query(
        "SELECT * FROM revisoes WHERE temAnterior = 1 " +
            "ORDER BY instanteMillis DESC, id DESC LIMIT 1"
    )
    suspend fun ultimaDesfazivel(): RevisaoEntity?

    @Query("SELECT cartaoId, instanteMillis, desempenho FROM revisoes")
    suspend fun listarChaves(): List<ChaveRevisao>

    @Query("DELETE FROM revisoes WHERE id = :id")
    suspend fun excluirPorId(id: Long): Int

    /** Reinício declarado: o histórico zera junto com o progresso. */
    @Query("DELETE FROM revisoes")
    suspend fun apagarTodas(): Int

    @Query("SELECT COUNT(*) FROM revisoes")
    suspend fun contar(): Int
}
