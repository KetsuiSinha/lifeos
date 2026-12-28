package com.lifeos

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Entity data class Account(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val opening: Long)
@Entity data class Txn(@PrimaryKey(autoGenerate = true) val id: Long = 0, val accountId: Long, val paise: Long, val category: String, val day: Long)
/** kind: Task, Habit, Note or Birthday */
@Entity data class Item(@PrimaryKey(autoGenerate = true) val id: Long = 0, val kind: String, val title: String, val pinned: Boolean = false)
@Entity(primaryKeys = ["itemId", "day"]) data class Log(val itemId: Long, val day: Long)

@Dao interface LifeDao {
    @Query("SELECT * FROM Account") fun accounts(): Flow<List<Account>>
    @Query("SELECT * FROM Txn ORDER BY id DESC") fun txns(): Flow<List<Txn>>
    @Query("SELECT * FROM Item ORDER BY pinned DESC, id DESC") fun items(): Flow<List<Item>>
    @Query("SELECT * FROM Log") fun logs(): Flow<List<Log>>
    @Insert suspend fun add(a: Account)
    @Insert suspend fun add(t: Txn)
    @Insert suspend fun add(i: Item): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(l: Log)
    @Update suspend fun update(i: Item)
    @Delete suspend fun delete(i: Item)
    @Delete suspend fun delete(t: Txn)
    @Delete suspend fun delete(l: Log)
}

@Database(entities = [Account::class, Txn::class, Item::class, Log::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): LifeDao
    companion object {
        @Volatile private var db: Db? = null
        fun dao(c: Context) = (db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "life.db").build().also { db = it }
        }).dao()
    }
}

fun today() = LocalDate.now().toEpochDay()
fun rupees(p: Long) = "₹%,.2f".format(p / 100.0)
