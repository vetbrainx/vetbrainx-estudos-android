package com.vetbrainx.estudos.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanoDao {

    @Query("SELECT * FROM plano_estudo WHERE id = 1")
    fun observar(): Flow<PlanoEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun salvar(plano: PlanoEntity)
}
