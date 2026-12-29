package dev.nullgate.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class BlockedDomainAggregate(
    val domain: String,
    val hits: Long,
    val listName: String
)

data class QueryOutcomeCounts(
    val totalCount: Long,
    val blockedCount: Long,
    val cachedCount: Long
)

@Dao
interface QueryLogDao {
    @Query("SELECT * FROM query_log ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<QueryLogEntity>>

    @Query("SELECT * FROM query_log ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 300): List<QueryLogEntity>

    @Query(
        """
        SELECT
            COUNT(*) AS totalCount,
            COALESCE(SUM(CASE WHEN outcome = 'blocked' THEN 1 ELSE 0 END), 0) AS blockedCount,
            COALESCE(SUM(CASE WHEN outcome = 'cached' THEN 1 ELSE 0 END), 0) AS cachedCount
        FROM query_log
        WHERE timestampMs >= :sinceMs
        """
    )
    suspend fun getCountsSince(sinceMs: Long): QueryOutcomeCounts

    @Query(
        """
        SELECT domain, COUNT(*) AS hits, MAX(listName) AS listName
        FROM query_log
        WHERE outcome = 'blocked' AND timestampMs >= :sinceMs
        GROUP BY domain
        ORDER BY hits DESC
        LIMIT :limit
        """
    )
    suspend fun getTopBlockedSince(sinceMs: Long, limit: Int = 5): List<BlockedDomainAggregate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<QueryLogEntity>)

    /**
     * Enforces a capped 25,000-row ring table so SQLite stays tiny on-device.
     */
    @Query(
        """
        DELETE FROM query_log
        WHERE id NOT IN (
            SELECT id FROM query_log ORDER BY timestampMs DESC, id DESC LIMIT :maxRows
        )
        """
    )
    suspend fun trimToCapacity(maxRows: Int = 25_000)

    @Query("DELETE FROM query_log")
    suspend fun clearAll()
}

@Dao
interface HourlyRollupDao {
    @Query("SELECT * FROM hourly_rollup ORDER BY hourEpoch DESC LIMIT :hours")
    fun observeRecentHours(hours: Int = 24): Flow<List<HourlyRollupEntity>>

    @Query("SELECT * FROM hourly_rollup ORDER BY hourEpoch DESC LIMIT :hours")
    suspend fun getRecentHours(hours: Int = 24): List<HourlyRollupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rollups: List<HourlyRollupEntity>)

    @Query("DELETE FROM hourly_rollup WHERE hourEpoch < :cutoffHourEpoch")
    suspend fun trimOlderThan(cutoffHourEpoch: Long)

    @Query("DELETE FROM hourly_rollup")
    suspend fun clearAll()
}

@Dao
interface FilterListDao {
    @Query("SELECT * FROM filter_lists ORDER BY isCustom ASC, id ASC")
    fun observeAll(): Flow<List<FilterListEntity>>

    @Query("SELECT * FROM filter_lists ORDER BY isCustom ASC, id ASC")
    suspend fun getAll(): List<FilterListEntity>

    @Query("SELECT * FROM filter_lists WHERE enabled = 1 ORDER BY id ASC")
    suspend fun getEnabled(): List<FilterListEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(lists: List<FilterListEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(list: FilterListEntity)

    @Update
    suspend fun update(list: FilterListEntity)

    @Query("UPDATE filter_lists SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Int, enabled: Boolean)

    @Query("DELETE FROM filter_lists WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM filter_lists WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustom(id: Int)

    @Query("DELETE FROM filter_lists")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM filter_lists")
    suspend fun count(): Int
}

@Dao
interface CustomRuleDao {
    @Query("SELECT * FROM custom_rules ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<CustomRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: CustomRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<CustomRuleEntity>)

    @Query("DELETE FROM custom_rules WHERE domain = :domain")
    suspend fun deleteByDomain(domain: String)

    @Query("DELETE FROM custom_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM custom_rules")
    suspend fun clearAll()
}
