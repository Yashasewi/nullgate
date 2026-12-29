package dev.nullgate.app

import android.app.Application
import android.os.Build
import dev.nullgate.app.data.FilterSyncWorker
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.vpn.NullgateVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NullgateApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NullgateVpnService.ensureNotificationChannel(this)

        // Keep the headless `:vpn` process ultra-lean: only run UI/WorkManager bootstrap in main process
        if (!isVpnProcess()) {
            appScope.launch {
                val db = NullgateDatabase.getInstance(applicationContext)
                NullgateDatabase.seedAndMigrateDefaults(db.filterListDao(), applicationContext)
                val hasEnabledLists = db.filterListDao().getEnabled().isNotEmpty()
                val ngdbFile = java.io.File(applicationContext.filesDir, FilterSyncWorker.NGDB_FILENAME)
                if (hasEnabledLists && (!ngdbFile.exists() || ngdbFile.length() < 1024L)) {
                    runCatching { FilterSyncWorker.enqueueInitialIfMissing(applicationContext) }
                }
            }
            val savedConfig = PreferencesStore.readCrossProcessSnapshot(applicationContext) ?: NullgateConfig()
            runCatching {
                FilterSyncWorker.schedulePeriodic(
                    context = applicationContext,
                    interval = savedConfig.autoSyncInterval,
                    wifiOnly = savedConfig.autoSyncWifiOnly,
                    replaceExisting = false
                )
            }
        }
    }

    private fun isVpnProcess(): Boolean {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            ""
        }
        return processName.endsWith(":vpn")
    }
}
