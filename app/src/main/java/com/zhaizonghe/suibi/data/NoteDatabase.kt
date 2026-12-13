package com.zhaizonghe.suibi.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val imageNames: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val pinned: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val placeName: String? = null,
    val weatherText: String? = null,
    val weatherCode: Int? = null,
    val temperatureC: Double? = null,
    val humidity: Int? = null,
    val windSpeed: Double? = null,
) {
    fun isBlankNote() = title.isBlank() && body.isBlank() && imageNames.isEmpty()

    // 为 SQLite 单行读取预留空间，写入和恢复共用同一限制。
    fun fitsRow(): Boolean {
        val textSize = listOfNotNull(title, body, placeName, weatherText).sumOf { it.toByteArray().size.toLong() }
        return textSize + imageNames.size * 48L <= 1_500_000L
    }
}

class ImageNames {
    @TypeConverter
    fun encode(names: List<String>) = JSONArray(names).toString()

    @TypeConverter
    fun decode(raw: String): List<String> {
        val array = JSONArray(raw)
        return List(array.length()) { array.getString(it) }
    }
}

@Dao
abstract class NoteDao {
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC, id DESC")
    abstract fun observe(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY id")
    abstract suspend fun snapshot(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id")
    abstract suspend fun find(id: Long): NoteEntity?

    @Insert
    abstract suspend fun insert(note: NoteEntity): Long

    @Update
    abstract suspend fun update(note: NoteEntity): Int

    @Query("UPDATE notes SET pinned = NOT pinned WHERE id = :id")
    abstract suspend fun togglePin(id: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    abstract suspend fun delete(id: Long): Int

    @Query("DELETE FROM notes")
    protected abstract suspend fun clear()

    @Transaction
    open suspend fun restore(notes: List<NoteEntity>, overwrite: Boolean) {
        if (overwrite) clear()
        notes.forEach { insert(it.copy(id = 0)) }
    }
}

@Database(entities = [NoteEntity::class], version = 1, exportSchema = false)
@TypeConverters(ImageNames::class)
abstract class NoteDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
}
