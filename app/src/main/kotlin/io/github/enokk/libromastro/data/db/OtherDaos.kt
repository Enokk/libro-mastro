package io.github.enokk.libromastro.data.db

import androidx.room3.Dao
import androidx.room3.Insert

/** Per ora solo inserimento: le altre operazioni arrivano con le categorie (tappa B3). */
@Dao
interface CategoryDao {
    @Insert
    suspend fun insert(category: CategoryEntity): Long
}

/** Per ora solo inserimento: le altre operazioni arrivano con i movimenti (tappa B4). */
@Dao
interface MovementDao {
    @Insert
    suspend fun insert(movement: MovementEntity): Long
}
