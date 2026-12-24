package com.vetbrainx.estudos.data.local

import androidx.room.RoomDatabase
import androidx.room.withTransaction

/**
 * Fronteira de transação do banco local.
 *
 * Operações que escrevem em mais de uma tabela (semeadura, importação,
 * Virada) rodam dentro de [executar]: ou tudo é gravado, ou nada é —
 * queda do app ou falha no meio nunca deixa o baralho pela metade, e os
 * Flows de observação só emitem o estado final, sem piscar estados
 * intermediários. É uma interface (e não o banco direto no repositório)
 * para o repositório continuar testável com DAOs falsos em memória,
 * incluindo simulação de rollback.
 *
 * Contrato: [executar] não deve ser aninhado pelo chamador; se o bloco
 * lançar (inclusive por cancelamento), nada do bloco é confirmado.
 */
interface TransacaoBanco {
    suspend fun <T> executar(bloco: suspend () -> T): T
}

/**
 * Sem transação de verdade: executa o bloco direto. Só para testes com
 * DAOs falsos — produção usa [TransacaoBancoRoom] (ver AppContainer).
 */
object TransacaoDireta : TransacaoBanco {
    override suspend fun <T> executar(bloco: suspend () -> T): T = bloco()
}

/** Transação real do Room (SQLite): confirma só se o bloco terminar. */
class TransacaoBancoRoom(private val banco: RoomDatabase) : TransacaoBanco {
    override suspend fun <T> executar(bloco: suspend () -> T): T =
        banco.withTransaction { bloco() }
}
