package dev.nullgate.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "query_log",
    indices = [
        Index(value = ["timestampMs"]),
        Index(value = ["domain"]),
        Index(value = ["outcome"])
    ]
)
data class QueryLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMs: Long,
    val domain: String,
    val qtype: String,
    val outcome: String, // "blocked", "cached", "allowed"
    val listId: Int = -1,
    val listName: String = "",
    val latencyUs: Long = 0L,
    val uid: Int = 0
)

@Entity(tableName = "hourly_rollup")
data class HourlyRollupEntity(
    @PrimaryKey
    val hourEpoch: Long, // floor(timestampMs / 3_600_000)
    val blockedCount: Long = 0L,
    val cachedCount: Long = 0L,
    val allowedCount: Long = 0L,
    val avgLatencyUs: Long = 0L
)

@Entity(tableName = "filter_lists")
data class FilterListEntity(
    @PrimaryKey
    val id: Int,
    val name: String,
    val description: String,
    val url: String,
    val category: String,
    val enabled: Boolean = true,
    val ruleCount: Int = 0,
    val lastSyncedMs: Long = 0L,
    val etag: String? = null,
    val lastModified: String? = null,
    val isCustom: Boolean = false,
    val action: String = "deny"
)

@Entity(
    tableName = "custom_rules",
    indices = [Index(value = ["domain"], unique = true)]
)
data class CustomRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val domain: String,
    val action: String, // "allow" or "deny"
    val wildcard: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val note: String = ""
)
