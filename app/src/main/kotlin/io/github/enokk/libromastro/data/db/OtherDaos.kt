package io.github.enokk.libromastro.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/** Una categoria con quante transazioni e quante sottocategorie ha (RB-CAT-03, RB-CAT-05). */
data class CategoryWithUse(
    @Embedded val category: CategoryEntity,
    @ColumnInfo(name = "movement_count") val movementCount: Int,
    @ColumnInfo(name = "child_count") val childCount: Int,
)

@Dao
interface CategoryDao {
    @Query(
        """
        SELECT c.*,
            (SELECT COUNT(*) FROM movements m WHERE m.category_id = c.id) AS movement_count,
            (SELECT COUNT(*) FROM categories k WHERE k.parent_id = c.id) AS child_count
        FROM categories c
        """,
    )
    fun observeWithUse(): Flow<List<CategoryWithUse>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    /** RB-CAT-01: chi ha già questo nome nello stesso gruppo (stesso tipo e stessa madre, o nessuna madre). */
    @Query(
        """
        SELECT id FROM categories
        WHERE type = :type AND name_key = :nameKey
            AND ((:parentId IS NULL AND parent_id IS NULL) OR parent_id = :parentId)
        LIMIT 1
        """,
    )
    suspend fun findIdByName(type: CategoryType, parentId: Long?, nameKey: String): Long?

    /** RB-CAT-07: i colori delle categorie principali di un tipo. */
    @Query("SELECT color FROM categories WHERE type = :type AND parent_id IS NULL")
    suspend fun mainColors(type: CategoryType): List<Int>

    @Query("SELECT COUNT(*) FROM categories WHERE parent_id = :id")
    suspend fun countChildren(id: Long): Int

    @Query("SELECT COUNT(*) FROM movements WHERE category_id = :id")
    suspend fun countMovements(id: Long): Int

    /** RB-CAT-05: sposta tutte le transazioni di una categoria su un'altra. */
    @Query("UPDATE movements SET category_id = :toId WHERE category_id = :fromId")
    suspend fun moveMovements(fromId: Long, toId: Long)

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

/** Per ora solo inserimento: le altre operazioni arrivano con i movimenti (tappa B4). */
@Dao
interface MovementDao {
    @Insert
    suspend fun insert(movement: MovementEntity): Long
}
