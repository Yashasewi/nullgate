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
                description = "Zero-breakage daily driver covering ads, trackers, and telemetry",
                url = "https://big.oisd.nl/domainswild2",
                category = "Balanced",
                enabled = true,
                ruleCount = 248_910,
                lastSyncedMs = 1_735_386_400_000L
            ),
            FilterListEntity(
                id = 1,
                name = "HaGeZi Ultimate",
                description = "Comprehensive multi-source tracker, ad, and telemetry shield",
                url = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/domains/ultimate.txt",
                category = "Strict",
                enabled = true,
                ruleCount = 171_420,
                lastSyncedMs = 1_735_386_400_000L
            ),
            FilterListEntity(
                id = 2,
                name = "StevenBlack Hosts",
                description = "Classic unified hosts list for adware and malware domains",
                url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                category = "Core",
                enabled = false,
                ruleCount = 47_864,
                lastSyncedMs = 1_735_386_400_000L
            )
        )
    }
}
