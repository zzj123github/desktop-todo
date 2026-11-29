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
import androidx.room.Transaction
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
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
)

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
)

@Dao
interface DeskDao {
    @Query("SELECT * FROM tasks")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM projects ORDER BY rowid")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM tags ORDER BY rowid")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun tasks(): List<TaskEntity>

    @Query("SELECT * FROM projects")
    suspend fun projects(): List<ProjectEntity>

    @Query("SELECT * FROM tags")
    suspend fun tags(): List<TagEntity>

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun taskCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun deleteTag(id: String)

    @Query("DELETE FROM tasks")
    suspend fun clearTasks()

    @Query("DELETE FROM projects")
    suspend fun clearProjects()

    @Query("DELETE FROM tags")
    suspend fun clearTags()

    @Transaction
    suspend fun replaceAll(tasks: List<TaskEntity>, projects: List<ProjectEntity>, tags: List<TagEntity>) {
        clearTasks()
        clearProjects()
        clearTags()
        tasks.forEach { upsertTask(it) }
        projects.forEach { upsertProject(it) }
        tags.forEach { upsertTag(it) }
    }
}

@Database(entities = [TaskEntity::class, ProjectEntity::class, TagEntity::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): DeskDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "desk-todo.db")
                .build()
                .also { instance = it }
        }
    }
}
