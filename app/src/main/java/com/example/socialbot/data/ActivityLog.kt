package com.example.socialbot.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.example.socialbot.domain.ResultStatus
import com.example.socialbot.domain.TaskType
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val taskType: String,
    val status: String,
    val message: String
)

@Dao
interface ActivityLogDao {
    @Insert suspend fun insert(log: ActivityLogEntity)
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 100") fun observe(): Flow<List<ActivityLogEntity>>
}

@Database(entities = [ActivityLogEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() { abstract fun activityLogDao(): ActivityLogDao }

@Singleton
class ActivityLogRepository @Inject constructor(private val dao: ActivityLogDao) {
    val logs = dao.observe()
    suspend fun record(type: TaskType, status: ResultStatus, message: String) {
        dao.insert(ActivityLogEntity(timestamp = System.currentTimeMillis(), taskType = type.name,
            status = status.name, message = sanitize(message)))
    }
    private fun sanitize(value: String): String = value
        .replace(Regex("(?i)(password|otp|code|token)\\s*[:=]\\s*\\S+"), "$1=[REDACTED]")
        .take(240)
}
