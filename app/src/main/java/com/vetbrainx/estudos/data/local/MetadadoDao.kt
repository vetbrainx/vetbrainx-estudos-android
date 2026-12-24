package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MetadadoDao {

    @Query("SELECT valor FROM metadados WHERE chave = :chave")
    suspend fun buscar(chave: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun salvar(metadado: MetadadoEntity)
}
