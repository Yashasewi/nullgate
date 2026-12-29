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

        private const val SEED_PREFS = "nullgate_seed_prefs"
        private const val KEY_LISTS_SEEDED = "starter_lists_seeded_v1"

        /**
         * Brand-new installs start with 1 lightweight recommended list (`OISD Big`).
         * Zero blocklists are bundled in the APK — everything is fetched on-device from
         * upstream HTTPS sources, and additional lists live in [SuggestedFilterCatalog].
         */
        val DEFAULT_FILTER_LISTS = listOf(
            SuggestedFilterCatalog.OISD_BIG.toEntity(enabled = true)
        )

        private val LEGACY_URL_UPGRADES = mapOf(
            "https://big.oisd.nl/domainswild2" to "https://big.oisd.nl/domainswild",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/domains/ultimate.txt" to
                "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/ultimate.txt"
        )

        suspend fun seedAndMigrateDefaults(filterDao: FilterListDao, context: Context? = null) {
            val prefs = context?.applicationContext?.getSharedPreferences(SEED_PREFS, Context.MODE_PRIVATE)
            val alreadySeeded = prefs?.getBoolean(KEY_LISTS_SEEDED, false) ?: false

            if (filterDao.count() == 0) {
                if (!alreadySeeded) {
                    filterDao.upsertAll(DEFAULT_FILTER_LISTS)
                    prefs?.edit()?.putBoolean(KEY_LISTS_SEEDED, true)?.apply()
                }
                return
            }

            if (!alreadySeeded) {
                prefs?.edit()?.putBoolean(KEY_LISTS_SEEDED, true)?.apply()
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
