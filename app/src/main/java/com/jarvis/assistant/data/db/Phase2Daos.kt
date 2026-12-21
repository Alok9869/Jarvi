package com.jarvis.assistant.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class ProjectProgress(val projectId: Long, val total: Int, val done: Int)
data class TrackProgress(val track: String, val total: Int, val done: Int)

@Dao
interface DevDao {
    @Query("SELECT * FROM projects ORDER BY CASE status WHEN 'ACTIVE' THEN 0 WHEN 'PAUSED' THEN 1 ELSE 2 END, deadline IS NULL, deadline, createdAt DESC")
    fun projects(): Flow<List<ProjectEntity>>
    @Query("SELECT * FROM projects") suspend fun allProjects(): List<ProjectEntity>
    @Query("SELECT * FROM projects WHERE id = :id") suspend fun project(id: Long): ProjectEntity?
    @Upsert suspend fun upsertProject(p: ProjectEntity): Long
    @Query("DELETE FROM projects WHERE id = :id") suspend fun deleteProject(id: Long)

    @Query("SELECT * FROM milestones WHERE projectId = :projectId ORDER BY done, dueAt IS NULL, dueAt")
    fun milestones(projectId: Long): Flow<List<MilestoneEntity>>
    @Query("SELECT * FROM milestones WHERE done = 0 AND dueAt IS NOT NULL AND dueAt < :before ORDER BY dueAt")
    suspend fun milestonesDueBefore(before: Long): List<MilestoneEntity>
    @Query("SELECT projectId, COUNT(*) AS total, SUM(done) AS done FROM milestones GROUP BY projectId")
    fun projectProgress(): Flow<List<ProjectProgress>>
    @Upsert suspend fun upsertMilestone(m: MilestoneEntity): Long
    @Query("DELETE FROM milestones WHERE id = :id") suspend fun deleteMilestone(id: Long)

    @Query("SELECT * FROM learning_items WHERE track = :track ORDER BY CASE status WHEN 'IN_PROGRESS' THEN 0 WHEN 'REVISE' THEN 1 WHEN 'TODO' THEN 2 ELSE 3 END, sortOrder, id")
    fun learning(track: String): Flow<List<LearningItemEntity>>
    @Query("SELECT track, COUNT(*) AS total, SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done FROM learning_items GROUP BY track")
    fun trackProgress(): Flow<List<TrackProgress>>
    @Query("SELECT * FROM learning_items WHERE status IN ('IN_PROGRESS','REVISE') ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun inProgress(limit: Int): List<LearningItemEntity>
    @Query("SELECT COUNT(*) FROM learning_items WHERE status = 'DONE' AND updatedAt >= :from AND updatedAt < :to")
    suspend fun completedBetween(from: Long, to: Long): Int
    @Query("SELECT COUNT(*) FROM learning_items WHERE track = :track") suspend fun countTrack(track: String): Int
    @Insert suspend fun insertLearning(items: List<LearningItemEntity>)
    @Upsert suspend fun upsertLearning(i: LearningItemEntity): Long
    @Query("DELETE FROM learning_items WHERE id = :id") suspend fun deleteLearning(id: Long)

    @Query("SELECT * FROM snippets WHERE :q = '' OR title LIKE '%' || :q || '%' OR code LIKE '%' || :q || '%' OR tags LIKE '%' || :q || '%' OR language LIKE '%' || :q || '%' ORDER BY updatedAt DESC")
    fun snippets(q: String): Flow<List<SnippetEntity>>
    @Upsert suspend fun upsertSnippet(s: SnippetEntity): Long
    @Query("DELETE FROM snippets WHERE id = :id") suspend fun deleteSnippet(id: Long)

    @Query("SELECT * FROM bookmarks ORDER BY kind, createdAt DESC") fun bookmarks(): Flow<List<BookmarkEntity>>
    @Upsert suspend fun upsertBookmark(b: BookmarkEntity): Long
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM api_requests ORDER BY at DESC LIMIT 50") fun apiHistory(): Flow<List<ApiRequestEntity>>
    @Insert suspend fun insertApi(r: ApiRequestEntity): Long
    @Query("DELETE FROM api_requests WHERE id NOT IN (SELECT id FROM api_requests ORDER BY at DESC LIMIT 50)") suspend fun trimApi()
    @Query("DELETE FROM api_requests") suspend fun clearApi()
}

@Dao
interface LifestyleDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY createdAt") fun habits(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM habits WHERE archived = 0") suspend fun habitsNow(): List<HabitEntity>
    @Upsert suspend fun upsertHabit(h: HabitEntity): Long
    @Query("DELETE FROM habits WHERE id = :id") suspend fun deleteHabit(id: Long)
    @Query("SELECT * FROM habit_logs WHERE epochDay >= :fromDay") fun habitLogs(fromDay: Long): Flow<List<HabitLogEntity>>
    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY epochDay DESC") suspend fun logsFor(habitId: Long): List<HabitLogEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun logHabit(l: HabitLogEntity): Long
    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND epochDay = :day") suspend fun unlogHabit(habitId: Long, day: Long)

    @Query("SELECT * FROM health_logs WHERE type = :type AND at >= :from ORDER BY at DESC")
    fun health(type: String, from: Long): Flow<List<HealthLogEntity>>
    @Query("SELECT * FROM health_logs WHERE type = :type ORDER BY at DESC LIMIT 1") suspend fun latest(type: String): HealthLogEntity?
    @Query("SELECT * FROM health_logs WHERE type = :type AND at >= :from AND at < :to ORDER BY at")
    suspend fun healthBetween(type: String, from: Long, to: Long): List<HealthLogEntity>
    @Insert suspend fun insertHealth(h: HealthLogEntity): Long
    @Query("DELETE FROM health_logs WHERE id = :id") suspend fun deleteHealth(id: Long): Int
}

@Dao
interface AdventureDao {
    @Query("SELECT * FROM trips ORDER BY startDate IS NULL, startDate DESC, createdAt DESC") fun trips(): Flow<List<TripEntity>>
    @Query("SELECT * FROM trips WHERE id = :id") suspend fun trip(id: Long): TripEntity?
    @Upsert suspend fun upsertTrip(t: TripEntity): Long
    @Query("DELETE FROM trips WHERE id = :id") suspend fun deleteTrip(id: Long)

    @Query("SELECT * FROM checklist_items WHERE tripId = :tripId ORDER BY packed, id") fun checklist(tripId: Long): Flow<List<ChecklistItemEntity>>
    @Insert suspend fun insertChecklist(items: List<ChecklistItemEntity>)
    @Upsert suspend fun upsertChecklist(i: ChecklistItemEntity): Long
    @Query("DELETE FROM checklist_items WHERE id = :id") suspend fun deleteChecklist(id: Long)

    @Query("SELECT * FROM trip_journal WHERE tripId = :tripId ORDER BY at DESC") fun journal(tripId: Long): Flow<List<TripJournalEntity>>
    @Upsert suspend fun upsertJournal(j: TripJournalEntity): Long
    @Query("DELETE FROM trip_journal WHERE id = :id") suspend fun deleteJournal(id: Long)

    @Query("SELECT * FROM transactions WHERE tripId = :tripId ORDER BY occurredAt DESC") fun tripExpenses(tripId: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM vehicle_logs ORDER BY at DESC") fun vehicleLogs(): Flow<List<VehicleLogEntity>>
    @Query("SELECT * FROM vehicle_logs ORDER BY at DESC") suspend fun vehicleLogsNow(): List<VehicleLogEntity>
    @Query("SELECT MAX(odometerKm) FROM vehicle_logs") suspend fun maxOdometer(): Double?
    @Insert suspend fun insertVehicle(v: VehicleLogEntity): Long
    @Query("DELETE FROM vehicle_logs WHERE id = :id") suspend fun deleteVehicle(id: Long): Int
}

@Dao
interface AutomationDao {
    @Query("SELECT * FROM automations ORDER BY createdAt") fun automations(): Flow<List<AutomationEntity>>
    @Query("SELECT * FROM automations WHERE enabled = 1") suspend fun enabled(): List<AutomationEntity>
    @Query("SELECT * FROM automations WHERE enabled = 1 AND triggerType = :type") suspend fun enabledByTrigger(type: String): List<AutomationEntity>
    @Upsert suspend fun upsert(a: AutomationEntity): Long
    @Query("UPDATE automations SET lastRunKey = :key WHERE id = :id") suspend fun setLastRunKey(id: Long, key: String)
    @Query("DELETE FROM automations WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM automation_runs ORDER BY at DESC LIMIT 100") fun runs(): Flow<List<AutomationRunEntity>>
    @Insert suspend fun insertRun(r: AutomationRunEntity): Long
    @Query("DELETE FROM automation_runs WHERE id NOT IN (SELECT id FROM automation_runs ORDER BY at DESC LIMIT 300)") suspend fun trimRuns()
}

/** Extra task queries added in schema v2 (subtasks, tags). */
@Dao
interface TaskExtrasDao {
    @Query("SELECT * FROM tasks WHERE parentId = :parentId ORDER BY completed, id") fun subtasks(parentId: Long): Flow<List<TaskEntity>>
    @Query("SELECT * FROM tasks WHERE parentId IS NULL ORDER BY completed ASC, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, priority DESC, createdAt DESC")
    fun topLevel(): Flow<List<TaskEntity>>
    @Query("SELECT parentId, COUNT(*) AS total, SUM(completed) AS done FROM tasks WHERE parentId IS NOT NULL GROUP BY parentId")
    fun subtaskCounts(): Flow<List<SubtaskCount>>
    @Query("SELECT * FROM tasks WHERE completed = 0 AND (',' || tags || ',') LIKE '%,' || :tag || ',%'") suspend fun openWithTag(tag: String): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE dueAt IS NOT NULL AND parentId IS NULL") suspend fun datedTopLevel(): List<TaskEntity>
    @Query("DELETE FROM tasks WHERE parentId = :parentId") suspend fun deleteSubtasks(parentId: Long)
}

data class SubtaskCount(val parentId: Long, val total: Int, val done: Int)
