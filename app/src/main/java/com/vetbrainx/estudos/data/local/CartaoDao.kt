package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Projeção mínima para a deduplicação da importação (frente+verso). */
data class FrenteVerso(val frente: String, val verso: String)

/** Id + frente + verso: remapear histórico importado sem o baralho todo. */
data class IdFrenteVerso(val id: Int, val frente: String, val verso: String)

@Dao
interface CartaoDao {

    /** Baralho vivo, do vencimento mais próximo para o mais distante. */
    @Query("SELECT * FROM cartoes ORDER BY proximaRevisaoMillis ASC, id ASC")
    fun observarTodos(): Flow<List<CartaoEntity>>

    /**
     * Só frente e verso de todos os cartões: a importação deduplica sem
     * materializar o baralho inteiro (estado adaptativo incluído).
     */
    @Query("SELECT frente, verso FROM cartoes")
    suspend fun listarFrentesEVersos(): List<FrenteVerso>

    @Query("SELECT id, frente, verso FROM cartoes")
    suspend fun listarIdsFrentesEVersos(): List<IdFrenteVerso>

    /** Temas em uso: canonizar grafia nova contra a que já existe. */
    @Query("SELECT DISTINCT tema FROM cartoes")
    suspend fun listarTemas(): List<String>

    /** Tags em uso (coluna codificada): idem, para etiquetas. */
    @Query("SELECT tags FROM cartoes WHERE tags != ''")
    suspend fun listarTagsCodificadas(): List<String>

    @Query("SELECT * FROM cartoes WHERE id = :id")
    suspend fun buscarPorId(id: Int): CartaoEntity?

    /**
     * Baralho inteiro numa leitura só: o perfil calibrado da pessoa
     * (antes da resposta) modula o agendamento — sem isto a
     * calibração era só retrato na tela de análise, nunca política.
     */
    @Query("SELECT * FROM cartoes")
    suspend fun listarTodos(): List<CartaoEntity>

    @Query("SELECT COUNT(*) FROM cartoes")
    suspend fun contar(): Int

    /** Maior id em uso, ou null com o baralho vazio (atribuição de id novo). */
    @Query("SELECT MAX(id) FROM cartoes")
    suspend fun maiorId(): Int?

    /** Semeadura: nunca sobrescreve cartão (e progresso) já existente. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun inserirSeAusentes(cartoes: List<CartaoEntity>): List<Long>

    /** Inserção de cartão novo (criado/importado); conflito é erro. */
    @Insert
    suspend fun inserir(cartao: CartaoEntity): Long

    /** Inserção em lote da importação; conflito é erro (ids já são novos). */
    @Insert
    suspend fun inserirTodos(cartoes: List<CartaoEntity>): List<Long>

    @Update
    suspend fun atualizar(cartao: CartaoEntity): Int

    @Query("DELETE FROM cartoes WHERE id = :id")
    suspend fun excluirPorId(id: Int): Int

    /**
     * Reinício: zera progresso e estado adaptativo; conteúdo e
     * organização pessoal (tags, favorito, suspenso) permanecem.
     */
    @Query(
        "UPDATE cartoes SET intervaloDias = 0, proximaRevisaoMillis = 0, " +
            "acertos = 0, erros = 0, estabilidadeDias = 0.0, " +
            "dificuldadeAdaptada = -1.0, sequenciaAcertos = 0, lapsos = 0, " +
            "ultimaRevisaoMillis = 0, tempoMedioRespostaMillis = 0, " +
            "confiancaMedia = 0.0"
    )
    suspend fun reiniciarProgresso(): Int
}
