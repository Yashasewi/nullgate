package dev.nullgate.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        QueryLogEntity::class,
        HourlyRollupEntity::class,
        FilterListEntity::class,
        CustomRuleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NullgateDatabase : RoomDatabase() {
    abstract fun queryLogDao(): QueryLogDao
    abstract fun hourlyRollupDao(): HourlyRollupDao
    abstract fun filterListDao(): FilterListDao
    abstract fun customRuleDao(): CustomRuleDao

    companion object {
        private const val DB_NAME = "nullgate.db"

        @Volatile
        private var INSTANCE: NullgateDatabase? = null

        fun getInstance(context: Context): NullgateDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NullgateDatabase::class.java,
                    DB_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }

        val DEFAULT_FILTER_LISTS = listOf(
            FilterListEntity(
                id = 0,
                name = "OISD Big",
                description = "Everyday ads and trackers without breaking sites",
                url = "https://big.oisd.nl/domainswild",
                category = "Standard",
                enabled = true,
                ruleCount = 219_794,
                lastSyncedMs = 0L
            ),
            FilterListEntity(
                id = 1,
                name = "HaGeZi Ultimate",
                description = "Stronger tracker and telemetry blocking",
                url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/ultimate.txt",
                category = "Strict",
                enabled = true,
                ruleCount = 307_863,
                lastSyncedMs = 0L
            ),
            FilterListEntity(
                id = 2,
                name = "StevenBlack",
                description = "Classic blocklist for adware and malware",
                url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                category = "Core",
                enabled = false,
                ruleCount = 85_523,
                lastSyncedMs = 0L
            )
        )

        private val LEGACY_URL_UPGRADES = mapOf(
            "https://big.oisd.nl/domainswild2" to "https://big.oisd.nl/domainswild",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/domains/ultimate.txt" to
                "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/ultimate.txt"
        )

        suspend fun seedAndMigrateDefaults(filterDao: FilterListDao) {
            if (filterDao.count() == 0) {
                filterDao.upsertAll(DEFAULT_FILTER_LISTS)
                return
            }
            val existing = filterDao.getAll()
            existing.forEach { list ->
                val upgraded = LEGACY_URL_UPGRADES[list.url]
                if (upgraded != null) {
                    filterDao.update(
                        list.copy(
                            url = upgraded,
                            etag = null,
                            lastModified = null
                        )
                    )
                }
            }
        }
    }
}
