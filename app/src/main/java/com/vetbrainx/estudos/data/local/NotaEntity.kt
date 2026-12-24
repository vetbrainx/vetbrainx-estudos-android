package com.vetbrainx.estudos.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.vetbrainx.estudos.domain.model.Nota

/**
 * Linha da tabela de notas (v3; tags na v4). Id gerado pelo banco:
 * nota nasce sem id (0 no domínio) e ganha o seu ao ser salva. Índice
 * composto na ordem da lista (fixadas primeiro, mexidas por último no
 * topo). Tags numa coluna só, como nos cartões (ver [CodificadorTags]).
 * Os defaultValue espelham as migrações.
 */
@Entity(
    tableName = "notas",
    indices = [Index("fixada", "atualizadaMillis")]
)
data class NotaEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val titulo: String,
    val corpo: String,
    @ColumnInfo(defaultValue = "''") val tema: String = "",
    @ColumnInfo(defaultValue = "0") val fixada: Boolean = false,
    @ColumnInfo(defaultValue = "0") val criadaMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val atualizadaMillis: Long = 0L,
    @ColumnInfo(defaultValue = "''") val tags: String = ""
)

fun NotaEntity.paraDominio(): Nota = Nota(
    id = id,
    titulo = titulo,
    corpo = corpo,
    tema = tema,
    fixada = fixada,
    criadaMillis = criadaMillis,
    atualizadaMillis = atualizadaMillis,
    tags = CodificadorTags.decodificar(tags)
)

fun Nota.paraEntidade(): NotaEntity = NotaEntity(
    id = id,
    titulo = titulo,
    corpo = corpo,
    tema = tema,
    fixada = fixada,
    criadaMillis = criadaMillis,
    atualizadaMillis = atualizadaMillis,
    tags = CodificadorTags.codificar(tags)
)
