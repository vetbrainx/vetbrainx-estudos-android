package com.vetbrainx.estudos.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Banco local do app (SQLite via Room). Versão 4
 * (v2: estado adaptativo do motor no cartão; v3: tags/favorito/
 * suspenso/origem no cartão, notas, virada + verificações e
 * metadados de semeadura; v4: histórico de revisões evento a evento
 * e tags nas notas — ver Migracoes.kt).
 *
 * Política de migração (inegociável): toda mudança de esquema sobe a
 * versão, traz uma Migration explícita e um teste; fallback destrutivo
 * é proibido em produção — progresso de estudo não se apaga por upgrade.
 * O esquema exportado vive em app/schemas/ e é versionado.
 */
@Database(
    entities = [
        CartaoEntity::class,
        PlanoEntity::class,
        NotaEntity::class,
        ViradaEntity::class,
        VerificacaoViradaEntity::class,
        MetadadoEntity::class,
        RevisaoEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class VetBrainXDatabase : RoomDatabase() {
    abstract fun cartaoDao(): CartaoDao
    abstract fun planoDao(): PlanoDao
    abstract fun notaDao(): NotaDao
    abstract fun viradaDao(): ViradaDao
    abstract fun metadadoDao(): MetadadoDao
    abstract fun revisaoDao(): RevisaoDao

    companion object {
        const val NOME = "vetbrainx-estudos.db"
    }
}
