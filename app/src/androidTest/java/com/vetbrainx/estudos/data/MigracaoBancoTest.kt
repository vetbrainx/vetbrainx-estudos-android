package com.vetbrainx.estudos.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vetbrainx.estudos.data.local.MIGRATION_1_2
import com.vetbrainx.estudos.data.local.MIGRATION_2_3
import com.vetbrainx.estudos.data.local.MIGRATION_3_4
import com.vetbrainx.estudos.data.local.VetBrainXDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * Migrações contra os esquemas exportados (app/schemas, ligados
 * como assets do androidTest). Progresso existente sobrevive; colunas
 * adaptativas nascem no padrão de cartão nunca revisado.
 *
 * Pré-requisito: os JSON de esquema (1.json, 2.json) gerados e
 * commitados — ver app/schemas/README.md.
 */
@RunWith(AndroidJUnit4::class)
class MigracaoBancoTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        VetBrainXDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    @Throws(IOException::class)
    fun migracao1Para2PreservaProgresso() {
        val nome = "migracao-teste.db"
        helper.createDatabase(nome, 1).apply {
            execSQL(
                "INSERT INTO cartoes (id, frente, verso, tema, intervaloDias, " +
                    "proximaRevisaoMillis, acertos, erros) VALUES " +
                    "(1, 'P?', 'R.', 'Tema', 8, 123456, 4, 1)"
            )
            close()
        }

        val banco = helper.runMigrationsAndValidate(nome, 2, true, MIGRATION_1_2)
        banco.query(
            "SELECT intervaloDias, acertos, explicacao, dificuldadeBase, " +
                "estabilidadeDias, dificuldadeAdaptada, sequenciaAcertos, " +
                "lapsos, ultimaRevisaoMillis, tempoMedioRespostaMillis, " +
                "confiancaMedia FROM cartoes WHERE id = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(8, cursor.getInt(0))          // progresso preservado
            assertEquals(4, cursor.getInt(1))
            assertEquals("", cursor.getString(2))      // explicação nasce vazia
            assertEquals(3, cursor.getInt(3))          // dificuldade média
            assertEquals(0.0, cursor.getDouble(4), 0.0)
            assertEquals(-1.0, cursor.getDouble(5), 0.0) // ainda não medida
            assertEquals(0, cursor.getInt(6))
            assertEquals(0, cursor.getInt(7))
            assertEquals(0L, cursor.getLong(8))
            assertEquals(0L, cursor.getLong(9))
            assertEquals(0.0, cursor.getDouble(10), 0.0)
        }
        banco.close()
    }

    @Test
    @Throws(IOException::class)
    fun migracao2Para3PreservaProgressoECriaTabelasNovas() {
        val nome = "migracao-2-3-teste.db"
        helper.createDatabase(nome, 2).apply {
            execSQL(
                "INSERT INTO cartoes (id, frente, verso, tema, explicacao, " +
                    "dificuldadeBase, intervaloDias, proximaRevisaoMillis, " +
                    "acertos, erros, estabilidadeDias, dificuldadeAdaptada, " +
                    "sequenciaAcertos, lapsos, ultimaRevisaoMillis, " +
                    "tempoMedioRespostaMillis, confiancaMedia) VALUES " +
                    "(1, 'P?', 'R.', 'Tema', 'Porque.', 4, 8, 123456, 4, 1, " +
                    "9.5, 0.4, 3, 1, 999, 3000, 4.0)"
            )
            execSQL(
                "INSERT INTO plano_estudo (id, metaDiariaCartoes, " +
                    "diasSemana, minutosPorSessao) VALUES (1, 7, 'SEGUNDA', 25)"
            )
            close()
        }

        val banco = helper.runMigrationsAndValidate(nome, 3, true, MIGRATION_2_3)
        banco.query(
            "SELECT intervaloDias, acertos, estabilidadeDias, tags, " +
                "favorito, suspenso, criadoPeloUsuario FROM cartoes WHERE id = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(8, cursor.getInt(0))       // progresso preservado
            assertEquals(4, cursor.getInt(1))
            assertEquals(9.5, cursor.getDouble(2), 0.0)
            assertEquals("", cursor.getString(3))   // sem tags ainda
            assertEquals(0, cursor.getInt(4))       // não favorito
            assertEquals(0, cursor.getInt(5))       // ativo
            assertEquals(0, cursor.getInt(6))       // veio do padrão
        }
        // Tabelas novas existem, vazias e utilizáveis.
        banco.execSQL(
            "INSERT INTO notas (titulo, corpo) VALUES ('Nota', 'Corpo.')"
        )
        banco.execSQL(
            "INSERT INTO virada (id, declaracao, declaradaMillis) " +
                "VALUES (1, 'Sou constante.', 100)"
        )
        banco.execSQL(
            "INSERT INTO virada_verificacoes (diaEpoch, fato, " +
                "registradaMillis) VALUES (10, 'Estudei.', 200)"
        )
        banco.execSQL(
            "INSERT INTO metadados (chave, valor) VALUES ('ids_semeados', '1')"
        )
        banco.query("SELECT COUNT(*) FROM notas").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        banco.query(
            "SELECT metaDiariaCartoes FROM plano_estudo WHERE id = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(7, cursor.getInt(0))       // plano preservado
        }
        banco.close()
    }

    @Test
    @Throws(IOException::class)
    fun migracao1Para3EmCadeiaPreservaProgresso() {
        val nome = "migracao-1-3-teste.db"
        helper.createDatabase(nome, 1).apply {
            execSQL(
                "INSERT INTO cartoes (id, frente, verso, tema, intervaloDias, " +
                    "proximaRevisaoMillis, acertos, erros) VALUES " +
                    "(2, 'P2?', 'R2.', 'Tema', 3, 777, 2, 0)"
            )
            close()
        }

        val banco = helper.runMigrationsAndValidate(
            nome, 3, true, MIGRATION_1_2, MIGRATION_2_3
        )
        banco.query(
            "SELECT acertos, explicacao, tags, favorito FROM cartoes WHERE id = 2"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(2, cursor.getInt(0))
            assertEquals("", cursor.getString(1))
            assertEquals("", cursor.getString(2))
            assertEquals(0, cursor.getInt(3))
        }
        banco.close()
    }

    @Test
    @Throws(IOException::class)
    fun migracao3Para4PreservaProgressoECriaHistorico() {
        val nome = "migracao-3-4-teste.db"
        helper.createDatabase(nome, 3).apply {
            execSQL(
                "INSERT INTO cartoes (id, frente, verso, tema, explicacao, " +
                    "dificuldadeBase, intervaloDias, proximaRevisaoMillis, " +
                    "acertos, erros, estabilidadeDias, dificuldadeAdaptada, " +
                    "sequenciaAcertos, lapsos, ultimaRevisaoMillis, " +
                    "tempoMedioRespostaMillis, confiancaMedia, tags, " +
                    "favorito, suspenso, criadoPeloUsuario) VALUES " +
                    "(1, 'P?', 'R.', 'Tema', 'Porque.', 4, 8, 123456, " +
                    "4, 1, 9.5, 0.4, 3, 1, 999, 3000, 4.0, '', 1, 0, 0)"
            )
            execSQL(
                "INSERT INTO notas (titulo, corpo, tema, fixada, " +
                    "criadaMillis, atualizadaMillis) VALUES " +
                    "('Nota', 'Corpo.', 'Tema', 1, 10, 20)"
            )
            close()
        }

        val banco = helper.runMigrationsAndValidate(nome, 4, true, MIGRATION_3_4)
        banco.query(
            "SELECT intervaloDias, acertos, favorito FROM cartoes WHERE id = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(8, cursor.getInt(0))       // progresso preservado
            assertEquals(4, cursor.getInt(1))
            assertEquals(1, cursor.getInt(2))
        }
        // Nota antiga ganha tags vazias, sem perder o resto.
        banco.query("SELECT titulo, tags FROM notas").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Nota", cursor.getString(0))
            assertEquals("", cursor.getString(1))
        }
        // Histórico nasce vazio e utilizável (passado não é inventado).
        banco.execSQL(
            "INSERT INTO revisoes (cartaoId, instanteMillis, desempenho) " +
                "VALUES (1, 86400000, 'ACERTOU')"
        )
        banco.query(
            "SELECT COUNT(*), temAnterior, confiancaDeclarada FROM revisoes"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
        }
        banco.close()
    }

    @Test
    @Throws(IOException::class)
    fun migracao1Para4EmCadeiaPreservaProgresso() {
        val nome = "migracao-1-4-teste.db"
        helper.createDatabase(nome, 1).apply {
            execSQL(
                "INSERT INTO cartoes (id, frente, verso, tema, intervaloDias, " +
                    "proximaRevisaoMillis, acertos, erros) VALUES " +
                    "(2, 'P2?', 'R2.', 'Tema', 3, 777, 2, 0)"
            )
            close()
        }

        val banco = helper.runMigrationsAndValidate(
            nome, 4, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4
        )
        banco.query(
            "SELECT acertos, explicacao, tags, favorito FROM cartoes WHERE id = 2"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(2, cursor.getInt(0))
            assertEquals("", cursor.getString(1))
            assertEquals("", cursor.getString(2))
            assertEquals(0, cursor.getInt(3))
        }
        banco.query("SELECT COUNT(*) FROM revisoes").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        banco.close()
    }
}
