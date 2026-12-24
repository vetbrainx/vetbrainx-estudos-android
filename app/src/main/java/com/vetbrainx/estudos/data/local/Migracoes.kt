package com.vetbrainx.estudos.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migrações do banco, uma por salto de versão, sempre explícitas e
 * sem perda. Regra da casa: mudou o esquema, sobe a versão, escreve a
 * migração, testa, commita o esquema gerado em app/schemas/.
 * Fallback destrutivo é proibido (ver VetBrainXDatabase).
 */

/**
 * 1 -> 2: estado adaptativo do motor no cartão (explicação, dificuldade
 * do conteúdo e a aprendida, estabilidade, sequência, lapsos, última
 * revisão, tempo e confiança médios). Colunas novas nascem com o mesmo
 * padrão de um cartão nunca revisado; o motor reconstrói a estabilidade
 * a partir do intervalo legado na primeira revisão.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN explicacao TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN dificuldadeBase INTEGER NOT NULL DEFAULT 3"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN estabilidadeDias REAL NOT NULL DEFAULT 0.0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN dificuldadeAdaptada REAL NOT NULL DEFAULT -1.0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN sequenciaAcertos INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN lapsos INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN ultimaRevisaoMillis INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN tempoMedioRespostaMillis INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN confiancaMedia REAL NOT NULL DEFAULT 0.0"
        )
    }
}

/**
 * 2 -> 3: organização pessoal e caderno.
 *  - cartoes ganha tags/favorito/suspenso/criadoPeloUsuario, nascendo
 *    no padrão neutro (cartão antigo é do padrão, sem tag, ativo);
 *  - notas: o caderno de quem estuda, com índice na ordem da lista;
 *  - virada + virada_verificacoes: declaração de identidade e a
 *    verificação de cada dia (uma por dia, chave o próprio dia);
 *  - metadados: ids do padrão já semeados, para semear cartões novos
 *    do baralho sem ressuscitar excluídos.
 * Nada é apagado nem reescrito: progresso existente fica intacto.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN tags TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN favorito INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN suspenso INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE cartoes ADD COLUMN criadoPeloUsuario " +
                "INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `notas` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`titulo` TEXT NOT NULL, " +
                "`corpo` TEXT NOT NULL, " +
                "`tema` TEXT NOT NULL DEFAULT '', " +
                "`fixada` INTEGER NOT NULL DEFAULT 0, " +
                "`criadaMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`atualizadaMillis` INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notas_fixada_atualizadaMillis` " +
                "ON `notas` (`fixada`, `atualizadaMillis`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `virada` (" +
                "`id` INTEGER NOT NULL, " +
                "`declaracao` TEXT NOT NULL, " +
                "`declaradaMillis` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `virada_verificacoes` (" +
                "`diaEpoch` INTEGER NOT NULL, " +
                "`fato` TEXT NOT NULL, " +
                "`registradaMillis` INTEGER NOT NULL, " +
                "PRIMARY KEY(`diaEpoch`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `metadados` (" +
                "`chave` TEXT NOT NULL, " +
                "`valor` TEXT NOT NULL, " +
                "PRIMARY KEY(`chave`))"
        )
    }
}

/**
 * 3 -> 4: memória longa do estudo.
 *  - revisoes: histórico evento a evento (quando, cartão, desempenho,
 *    confiança, tempo, intervalos e a fotografia do progresso antes
 *    da resposta). Nasce vazia: o passado anterior à v4 não é
 *    inventado — dias estudados passam a contar daqui, e o estado
 *    atual de cada cartão continua valendo como sempre valeu.
 *    Índices por instante e por cartão.
 *  - notas ganha tags (mesma codificação dos cartões), nascendo vazia.
 * Nada é apagado nem reescrito: progresso existente fica intacto.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `revisoes` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`cartaoId` INTEGER NOT NULL, " +
                "`instanteMillis` INTEGER NOT NULL, " +
                "`desempenho` TEXT NOT NULL, " +
                "`confiancaDeclarada` INTEGER NOT NULL DEFAULT 0, " +
                "`tempoRespostaMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`intervaloAntesDias` INTEGER NOT NULL DEFAULT 0, " +
                "`intervaloDepoisDias` INTEGER NOT NULL DEFAULT 0, " +
                "`proximaRevisaoMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`temAnterior` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorIntervaloDias` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorProximaRevisaoMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorAcertos` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorErros` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorEstabilidadeDias` REAL NOT NULL DEFAULT 0.0, " +
                "`anteriorDificuldadeAdaptada` REAL NOT NULL DEFAULT -1.0, " +
                "`anteriorSequenciaAcertos` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorLapsos` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorUltimaRevisaoMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorTempoMedioRespostaMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`anteriorConfiancaMedia` REAL NOT NULL DEFAULT 0.0)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_revisoes_instanteMillis` " +
                "ON `revisoes` (`instanteMillis`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_revisoes_cartaoId` " +
                "ON `revisoes` (`cartaoId`)"
        )
        db.execSQL(
            "ALTER TABLE notas ADD COLUMN tags TEXT NOT NULL DEFAULT ''"
        )
    }
}
