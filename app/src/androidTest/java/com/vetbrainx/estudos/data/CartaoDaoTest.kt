package com.vetbrainx.estudos.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vetbrainx.estudos.data.local.CartaoEntity
import com.vetbrainx.estudos.data.local.MetadadoEntity
import com.vetbrainx.estudos.data.local.NotaEntity
import com.vetbrainx.estudos.data.local.VerificacaoViradaEntity
import com.vetbrainx.estudos.data.local.ViradaEntity
import com.vetbrainx.estudos.data.local.paraDominio
import com.vetbrainx.estudos.data.local.VetBrainXDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Teste instrumentado do DAO contra Room de verdade (em memória).
 * Roda em aparelho/emulador: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class CartaoDaoTest {

    private lateinit var banco: VetBrainXDatabase

    @Before
    fun preparar() {
        banco = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            VetBrainXDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun fechar() = banco.close()

    private fun entidade(id: Int, proxima: Long = 0L) = CartaoEntity(
        id = id, frente = "P$id?", verso = "R$id.", tema = "Tema",
        intervaloDias = 0, proximaRevisaoMillis = proxima, acertos = 0, erros = 0
    )

    @Test
    fun semearNaoSobrescreveEOrdenaPorVencimento() = runBlocking {
        val dao = banco.cartaoDao()
        dao.inserirSeAusentes(listOf(entidade(1, proxima = 200), entidade(2, proxima = 100)))
        // Segunda semeadura com o mesmo id não pode apagar progresso.
        dao.atualizar(entidade(1, proxima = 200).copy(acertos = 5))
        dao.inserirSeAusentes(listOf(entidade(1, proxima = 0)))

        val cartoes = dao.observarTodos().first()
        assertEquals(listOf(2, 1), cartoes.map { it.id })
        assertEquals(5, cartoes.first { it.id == 1 }.acertos)
        assertEquals(2, dao.contar())
    }

    @Test
    fun reiniciarZeraProgressoMantendoConteudo() = runBlocking {
        val dao = banco.cartaoDao()
        dao.inserirSeAusentes(
            listOf(entidade(1).copy(intervaloDias = 8, acertos = 4, erros = 1))
        )
        dao.reiniciarProgresso()
        val cartao = dao.buscarPorId(1)!!
        assertEquals(0, cartao.acertos)
        assertEquals(0, cartao.intervaloDias)
        assertEquals("P1?", cartao.frente)
    }

    @Test
    fun tagsFavoritoSuspensoEOrigemSobrevivemAoBanco() = runBlocking {
        val dao = banco.cartaoDao()
        dao.inserir(
            entidade(10).copy(
                tags = "enem\u001Frevisão", favorito = true,
                suspenso = true, criadoPeloUsuario = true
            )
        )
        val cartao = dao.buscarPorId(10)!!.paraDominio()
        assertEquals(listOf("enem", "revisão"), cartao.tags)
        assertTrue(cartao.favorito)
        assertTrue(cartao.suspenso)
        assertTrue(cartao.criadoPeloUsuario)
        assertEquals(10, dao.maiorId())
        assertEquals(1, dao.excluirPorId(10))
        assertEquals(0, dao.excluirPorId(10))
        assertNull(dao.maiorId())
    }

    @Test
    fun notasOrdenamFixadasPrimeiro() = runBlocking {
        val dao = banco.notaDao()
        val antiga = dao.inserir(
            NotaEntity(titulo = "Antiga", corpo = "a", atualizadaMillis = 100)
        )
        dao.inserir(
            NotaEntity(titulo = "Recente", corpo = "b", atualizadaMillis = 300)
        )
        dao.inserir(
            NotaEntity(
                titulo = "Fixada", corpo = "c", fixada = true,
                atualizadaMillis = 50
            )
        )
        assertEquals(
            listOf("Fixada", "Recente", "Antiga"),
            dao.observarTodas().first().map { it.titulo }
        )
        assertEquals(1, dao.excluirPorId(antiga.toInt()))
        assertEquals(2, dao.listarTodas().size)
    }

    @Test
    fun viradaGuardaDeclaracaoEUmaVerificacaoPorDia() = runBlocking {
        val dao = banco.viradaDao()
        assertNull(dao.buscarVirada())
        dao.salvarVirada(ViradaEntity(declaracao = "Sou constante.", declaradaMillis = 1))
        dao.salvarVerificacao(
            VerificacaoViradaEntity(diaEpoch = 10, fato = "Um.", registradaMillis = 2)
        )
        dao.salvarVerificacao(
            VerificacaoViradaEntity(diaEpoch = 10, fato = "Dois.", registradaMillis = 3)
        )
        // Importação não sobrescreve fato do aparelho.
        assertEquals(
            -1L,
            dao.inserirVerificacaoSeAusente(
                VerificacaoViradaEntity(diaEpoch = 10, fato = "Alheio.", registradaMillis = 4)
            )
        )
        val estado = dao.buscarVirada()!!.paraDominio(dao.listarVerificacoes())
        assertEquals("Sou constante.", estado.declaracao)
        assertEquals(1, estado.verificacoes.size)
        assertEquals("Dois.", estado.verificacoes[0].fato)
    }

    @Test
    fun metadadosGuardamIdsSemeados() = runBlocking {
        val dao = banco.metadadoDao()
        assertNull(dao.buscar(MetadadoEntity.CHAVE_IDS_SEMEADOS))
        dao.salvar(MetadadoEntity(MetadadoEntity.CHAVE_IDS_SEMEADOS, "1,2,3"))
        assertEquals("1,2,3", dao.buscar(MetadadoEntity.CHAVE_IDS_SEMEADOS))
        dao.salvar(MetadadoEntity(MetadadoEntity.CHAVE_IDS_SEMEADOS, "1,2,3,4"))
        assertEquals("1,2,3,4", dao.buscar(MetadadoEntity.CHAVE_IDS_SEMEADOS))
    }
}
