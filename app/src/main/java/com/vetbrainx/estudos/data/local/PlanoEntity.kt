package com.vetbrainx.estudos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.vetbrainx.estudos.domain.model.DiaSemana
import com.vetbrainx.estudos.domain.model.PlanoEstudo

/** Plano de estudo: linha única (id fixo), dias como nomes separados por vírgula. */
@Entity(tableName = "plano_estudo")
data class PlanoEntity(
    @PrimaryKey val id: Int = ID_UNICO,
    val metaDiariaCartoes: Int,
    val diasSemana: String,
    val minutosPorSessao: Int
) {
    init {
        require(id == ID_UNICO) { "plano é linha única (id=$ID_UNICO): $id" }
    }

    companion object {
        const val ID_UNICO = 1
    }
}

fun PlanoEntity.paraDominio(): PlanoEstudo {
    val dias = diasSemana.split(",")
        .mapNotNull { nome -> DiaSemana.entries.firstOrNull { it.name == nome.trim() } }
        .toSet()
    // Dado corrompido/antigo nunca derruba o app: volta ao padrão.
    return runCatching {
        PlanoEstudo(
            metaDiariaCartoes = metaDiariaCartoes,
            diasSemana = dias.ifEmpty { DiaSemana.entries.toSet() },
            minutosPorSessao = minutosPorSessao
        )
    }.getOrElse { PlanoEstudo.PADRAO }
}

fun PlanoEstudo.paraEntidade(): PlanoEntity = PlanoEntity(
    metaDiariaCartoes = metaDiariaCartoes,
    diasSemana = diasSemana.sortedBy { it.ordinal }.joinToString(",") { it.name },
    minutosPorSessao = minutosPorSessao
)
