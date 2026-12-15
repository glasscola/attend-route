package app.attendroute.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * 출석할 곳. [targetPackage]가 있으면 그 앱으로 주소를 연다.
 * [browserPackage]는 공유해 준 브라우저(예: 삼성 인터넷). 기록만 남긴다(사이트는 출석 루트 안 브라우저로 연다).
 */
@Entity(tableName = "place")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val memo: String = "",
    val targetPackage: String? = null,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val browserPackage: String? = null,
)

/** 하루에 한 곳당 한 줄. 기본키가 (날짜, 장소)라 연타해도 두 번 기록되지 않는다. */
@Entity(tableName = "check_record", primaryKeys = ["date", "placeId"])
data class CheckRecord(
    val date: String,
    val placeId: Long,
    val status: String, // DONE 또는 SKIPPED
    val at: Long,
)

/** 출석한 날. 그날 남은 곳이 없고 완료가 1곳 이상일 때 한 줄 남긴다. */
@Entity(tableName = "done_day")
data class DoneDay(
    @PrimaryKey val date: String,
    val doneCount: Int,
)

@Dao
interface AttendDao {
    @Query("SELECT * FROM place ORDER BY sortOrder, id")
    fun placesFlow(): Flow<List<Place>>

    @Query("SELECT * FROM place ORDER BY sortOrder, id")
    suspend fun places(): List<Place>

    @Query("SELECT * FROM place WHERE id = :id")
    suspend fun place(id: Long): Place?

    @Query("SELECT COUNT(*) FROM place WHERE url = :url AND id != :exceptId")
    suspend fun countUrl(url: String, exceptId: Long): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM place")
    suspend fun maxOrder(): Int

    @Insert
    suspend fun insertPlace(place: Place): Long

    @Update
    suspend fun updatePlace(place: Place)

    @Update
    suspend fun updatePlaces(places: List<Place>)

    @Query("DELETE FROM place WHERE id = :id")
    suspend fun deletePlace(id: Long)

    @Query("DELETE FROM check_record WHERE placeId = :id")
    suspend fun deleteRecordsOf(id: Long)

    @Query("SELECT * FROM check_record WHERE date = :date")
    fun recordsFlow(date: String): Flow<List<CheckRecord>>

    @Query("SELECT * FROM check_record WHERE date = :date")
    suspend fun records(date: String): List<CheckRecord>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRecord(record: CheckRecord): Long

    @Query("DELETE FROM check_record WHERE date = :date AND placeId = :placeId")
    suspend fun deleteRecord(date: String, placeId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDoneDay(day: DoneDay)

    @Query("DELETE FROM done_day WHERE date = :date")
    suspend fun deleteDoneDay(date: String)

    @Query("SELECT date FROM done_day")
    suspend fun doneDays(): List<String>

    @Query("SELECT date FROM done_day")
    fun doneDaysFlow(): Flow<List<String>>

    @Transaction
    suspend fun removePlace(id: Long) {
        deleteRecordsOf(id)
        deletePlace(id)
    }
}

@Database(entities = [Place::class, CheckRecord::class, DoneDay::class], version = 2, exportSchema = true)
abstract class AttendDb : RoomDatabase() {
    abstract fun dao(): AttendDao

    companion object {
        @Volatile private var instance: AttendDb? = null

        /** 0.2.0: 공유해 준 브라우저를 기억하는 칸 추가. 기존 장소는 null(기본 브라우저). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE place ADD COLUMN browserPackage TEXT")
            }
        }

        fun get(context: Context): AttendDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AttendDb::class.java, "attend.db")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}
