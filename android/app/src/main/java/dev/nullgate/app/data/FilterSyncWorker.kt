package dev.nullgate.app.data

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.nullgate.app.vpn.CompileListEntryDto
import dev.nullgate.app.vpn.CompileResultDto
import dev.nullgate.app.vpn.CompileSpecDto
import dev.nullgate.app.vpn.CustomRuleDto
import dev.nullgate.app.vpn.NativeBridge
import dev.nullgate.app.vpn.NullgateVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Periodic & on-demand WorkManager job that downloads enabled filter lists using
 * ETag / If-Modified-Since caching, compiles them atomically into `rules.ngdb` via
 * [NativeBridge.compileLists], and hot-reloads the live `:vpn` engine via `nativeReloadDb`.
 */
class FilterSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = NullgateDatabase.getInstance(applicationContext)
        val filterDao = db.filterListDao()
        val ruleDao = db.customRuleDao()

        if (filterDao.count() == 0) {
            filterDao.upsertAll(NullgateDatabase.DEFAULT_FILTER_LISTS)
        }

        val listsDir = File(applicationContext.filesDir, "lists").apply { mkdirs() }
        val ngdbFile = File(applicationContext.filesDir, NGDB_FILENAME)
        val enabledLists = filterDao.getEnabled()
        val customRules = ruleDao.getAll()

        val compileEntries = mutableListOf<CompileListEntryDto>()
        val now = System.currentTimeMillis()

        for (list in enabledLists) {
            val outFile = File(listsDir, "list_${list.id}.txt")
            val downloadResult = downloadWithConditionalHeaders(
                urlStr = list.url,
                targetFile = outFile,
                etag = list.etag,
                lastModified = list.lastModified
            )

            if (downloadResult.ok) {
                val updated = list.copy(
                    lastSyncedMs = now,
                    etag = downloadResult.etag ?: list.etag,
                    lastModified = downloadResult.lastModified ?: list.lastModified,
                    ruleCount = downloadResult.lineCount.takeIf { it > 0 } ?: list.ruleCount
                )
                filterDao.update(updated)
            }

            if (outFile.exists()) {
                compileEntries += CompileListEntryDto(
                    id = list.id,
                    name = list.name,
                    path = outFile.absolutePath,
                    action = list.action
                )
            }
        }

        val spec = CompileSpecDto(
            lists = compileEntries,
            customRules = customRules.map {
                CustomRuleDto(
                    domain = it.domain,
                    action = it.action,
                    wildcard = it.wildcard
                )
            }
        )

        val specJson = NativeBridge.json.encodeToString(spec)
        val rawResult = NativeBridge.compileLists(specJson, ngdbFile.absolutePath)
        val compiled = runCatching {
            NativeBridge.json.decodeFromString<CompileResultDto>(rawResult)
        }.getOrElse {
            CompileResultDto(ok = false, error = it.message ?: "decode failed")
        }

        if (!compiled.ok) {
            return@withContext Result.retry()
        }

        // Notify live :vpn process to atomically hot-swap the mmap'd .ngdb via ArcSwap
        val reloadIntent = Intent(applicationContext, NullgateVpnService::class.java).apply {
            action = NullgateVpnService.ACTION_RELOAD_DB
            putExtra(NullgateVpnService.EXTRA_NGDB_PATH, ngdbFile.absolutePath)
        }
        runCatching { applicationContext.startService(reloadIntent) }

        Result.success(
            workDataOf(
                KEY_COMPILED_RULES to compiled.rules,
                KEY_COMPILED_BYTES to compiled.fileBytes,
                KEY_COMPILE_MS to compiled.compileMs
            )
        )
    }

    private data class DownloadOutcome(
        val ok: Boolean,
        val notModified: Boolean = false,
        val etag: String? = null,
        val lastModified: String? = null,
        val lineCount: Int = 0
    )

    private fun downloadWithConditionalHeaders(
        urlStr: String,
        targetFile: File,
        etag: String?,
        lastModified: String?
    ): DownloadOutcome {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Nullgate/0.1.0 (Android; On-Device DNS)")
                if (!etag.isNullOrBlank() && targetFile.exists()) {
                    setRequestProperty("If-None-Match", etag)
                }
                if (!lastModified.isNullOrBlank() && targetFile.exists()) {
                    setRequestProperty("If-Modified-Since", lastModified)
                }
            }
            conn.connect()
            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    conn.disconnect()
                    DownloadOutcome(
                        ok = true,
                        notModified = true,
                        etag = etag,
                        lastModified = lastModified
                    )
                }
                HttpURLConnection.HTTP_OK -> {
                    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
                    var lines = 0
                    conn.inputStream.bufferedReader().use { reader ->
                        tmpFile.bufferedWriter().use { writer ->
                            reader.forEachLine { line ->
                                writer.write(line)
                                writer.newLine()
                                val t = line.trim()
                                if (t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("!")) {
                                    lines++
                                }
                            }
                        }
                    }
                    tmpFile.renameTo(targetFile)
                    val newEtag = conn.getHeaderField("ETag")
                    val newLastMod = conn.getHeaderField("Last-Modified")
                    conn.disconnect()
                    DownloadOutcome(
                        ok = true,
                        notModified = false,
                        etag = newEtag,
                        lastModified = newLastMod,
                        lineCount = lines
                    )
                }
                else -> {
                    conn.disconnect()
                    DownloadOutcome(ok = false)
                }
            }
        } catch (_: Exception) {
            DownloadOutcome(ok = false)
        }
    }

    companion object {
        const val NGDB_FILENAME = "rules.ngdb"
        const val PERIODIC_WORK_NAME = "nullgate_periodic_filter_sync"
        const val IMMEDIATE_WORK_NAME = "nullgate_immediate_filter_sync"
        const val KEY_COMPILED_RULES = "compiled_rules"
        const val KEY_COMPILED_BYTES = "compiled_bytes"
        const val KEY_COMPILE_MS = "compile_ms"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<FilterSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<FilterSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
