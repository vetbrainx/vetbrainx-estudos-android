package com.vetbrainx.estudos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Metadados internos do app (v3), chave-valor simples. Hoje guarda os
 * ids do baralho padrão já semeados: é o que permite semear cartões
 * novos do padrão sem ressuscitar um cartão padrão que a pessoa
 * excluiu de propósito. Não é dado da pessoa — não sai na exportação.
 */
@Entity(tableName = "metadados")
data class MetadadoEntity(
    @PrimaryKey val chave: String,
    val valor: String
) {
    init {
        require(chave.isNotBlank()) { "chave de metadado não pode ser vazia" }
    }

    companion object {
        /** Ids do baralho padrão já semeados, separados por vírgula. */
        const val CHAVE_IDS_SEMEADOS = "ids_semeados"

        fun codificarIds(ids: Set<Int>): String =
            ids.sorted().joinToString(",")

        /**
         * Decodifica o registro de ids semeados. `null` (registro
         * ausente: primeira abertura ou upgrade de versão sem a tabela)
         * é diferente de conjunto vazio (registro presente, nada
         * semeado): só no primeiro caso o progresso legado pode ser
         * importado. Trechos corrompidos são ignorados, nunca fatais.
         */
        fun decodificarIds(valor: String?): Set<Int>? =
            valor?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.filter { it > 0 }
                ?.toSet()
    }
}
