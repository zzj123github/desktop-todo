package com.lazasons.desktoptodo.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String,
    val projectId: String?,
    val tagIds: String,
    val priority: String?,
    val dueAt: Long?,
    val linksJson: String,
    val done: Boolean,
    val doneAt: Long?,
    val createdAt: Long,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
    val pendingSync: Int = 0,
    val syncDevice: String = "",
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
    val pendingSync: Int = 0,
    val syncDevice: String = "",
)

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
    val pendingSync: Int = 0,
    val syncDevice: String = "",
)

@Dao
interface DeskDao {
    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM projects WHERE deletedAt IS NULL ORDER BY rowid")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM tags WHERE deletedAt IS NULL ORDER BY rowid")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    suspend fun tasks(): List<TaskEntity>

    @Query("SELECT * FROM projects WHERE deletedAt IS NULL")
    suspend fun projects(): List<ProjectEntity>

    @Query("SELECT * FROM tags WHERE deletedAt IS NULL")
    suspend fun tags(): List<TagEntity>

    @Query("SELECT * FROM tasks WHERE pendingSync = 1")
    suspend fun pendingTasks(): List<TaskEntity>

    @Query("SELECT * FROM projects WHERE pendingSync = 1")
    suspend fun pendingProjects(): List<ProjectEntity>

    @Query("SELECT * FROM tags WHERE pendingSync = 1")
    suspend fun pendingTags(): List<TagEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun taskById(id: String): TaskEntity?

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun projectById(id: String): ProjectEntity?

    @Query("SELECT * FROM tags WHERE id = :id")
    suspend fun tagById(id: String): TagEntity?

    @Query("SELECT COUNT(*) FROM tasks WHERE deletedAt IS NULL")
    suspend fun taskCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Query(
        "UPDATE tasks SET deletedAt = :now, updatedAt = :now, pendingSync = 1, syncDevice = :device WHERE id = :id AND deletedAt IS NULL",
    )
    suspend fun markTaskDeleted(id: String, now: Long, device: String)

    @Query(
        "UPDATE projects SET deletedAt = :now, updatedAt = :now, pendingSync = 1, syncDevice = :device WHERE id = :id AND deletedAt IS NULL",
    )
    suspend fun markProjectDeleted(id: String, now: Long, device: String)

    @Query(
        "UPDATE tags SET deletedAt = :now, updatedAt = :now, pendingSync = 1, syncDevice = :device WHERE id = :id AND deletedAt IS NULL",
    )
    suspend fun markTagDeleted(id: String, now: Long, device: String)

    @Query("UPDATE tasks SET pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun markTasksPending()

    @Query("UPDATE projects SET pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun markProjectsPending()

    @Query("UPDATE tags SET pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun markTagsPending()

    @Query("UPDATE tasks SET pendingSync = 0")
    suspend fun clearTasksPending()

    @Query("UPDATE projects SET pendingSync = 0")
    suspend fun clearProjectsPending()

    @Query("UPDATE tags SET pendingSync = 0")
    suspend fun clearTagsPending()

    @Query("UPDATE tasks SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun tombstoneTasks(now: Long)

    @Query("UPDATE projects SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun tombstoneProjects(now: Long)

    @Query("UPDATE tags SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE deletedAt IS NULL")
    suspend fun tombstoneTags(now: Long)
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tasks ADD COLUMN deletedAt INTEGER")
        db.execSQL("ALTER TABLE tasks ADD COLUMN pendingSync INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tasks ADD COLUMN syncDevice TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE projects ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE projects ADD COLUMN deletedAt INTEGER")
        db.execSQL("ALTER TABLE projects ADD COLUMN pendingSync INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE projects ADD COLUMN syncDevice TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tags ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tags ADD COLUMN deletedAt INTEGER")
        db.execSQL("ALTER TABLE tags ADD COLUMN pendingSync INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tags ADD COLUMN syncDevice TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE tasks SET updatedAt = createdAt WHERE updatedAt = 0")
    }
}

@Database(entities = [TaskEntity::class, ProjectEntity::class, TagEntity::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): DeskDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "desk-todo.db")
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { instance = it }
        }
    }
}
