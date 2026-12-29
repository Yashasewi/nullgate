package dev.nullgate.app.data

import android.content.Context
import android.content.Intent
import android.util.Log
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

enum class FilterSyncMode {
    FULL_REFRESH,
    DOWNLOAD_MISSING,
    COMPILE_ONLY
}

@Serializable
data class DbCompileMeta(
    val rules: Long = 0L,
    val fileBytes: Long = 0L,
    val compileMs: Long = 0L,
    val syncedAtMs: Long = 0L
)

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
        syncMutex.withLock {
            runSyncLocked()
        }
    }

    private suspend fun runSyncLocked(): Result {
        val compileOnly = inputData.getBoolean(KEY_COMPILE_ONLY, false)
        val onlyMissing = inputData.getBoolean(KEY_ONLY_MISSING, false)
        val db = NullgateDatabase.getInstance(applicationContext)
        val filterDao = db.filterListDao()
        val ruleDao = db.customRuleDao()

        NullgateDatabase.seedAndMigrateDefaults(filterDao, applicationContext)

        val listsDir = File(applicationContext.filesDir, "lists").apply { mkdirs() }
        // Clean up any abandoned temp files left by previously cancelled attempts
        listsDir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { runCatching { it.delete() } }
        val ngdbFile = File(applicationContext.filesDir, NGDB_FILENAME)
        val enabledLists = filterDao.getEnabled()
        val customRules = ruleDao.getAll()

        val compileEntries = mutableListOf<CompileListEntryDto>()
        val now = System.currentTimeMillis()
        var downloadSuccessCount = 0
        val failedListNames = mutableListOf<String>()
        val failedListIds = mutableListOf<Int>()

        val downloadTargetIds = enabledLists
            .filter { list ->
                val outFile = File(listsDir, "list_${list.id}.txt")
                val missingCache = !outFile.exists() || outFile.length() == 0L
                if (compileOnly || onlyMissing) missingCache else true
            }
            .map { it.id }
            .toSet()
        val totalDownloads = downloadTargetIds.size
        var downloadIndex = 0

        for (list in enabledLists) {
            if (isStopped || !currentCoroutineContext().isActive) {
                throw CancellationException("FilterSyncWorker stopped")
            }
            val outFile = File(listsDir, "list_${list.id}.txt")
            val shouldDownload = list.id in downloadTargetIds
            if (shouldDownload) {
                setProgress(
                    workDataOf(
                        KEY_PROGRESS_STAGE to STAGE_DOWNLOADING,
                        KEY_PROGRESS_LIST_ID to list.id,
                        KEY_PROGRESS_LIST_NAME to list.name,
                        KEY_PROGRESS_COMPLETED to downloadIndex,
                        KEY_PROGRESS_TOTAL to totalDownloads,
                        KEY_PROGRESS_COMPILE_ONLY to false
                    )
                )
                val downloadResult = downloadWithConditionalHeaders(
                    urlStr = list.url,
                    targetFile = outFile,
                    etag = list.etag,
                    lastModified = list.lastModified
                )
                downloadIndex++

                if (downloadResult.ok) {
                    downloadSuccessCount++
                    val updated = list.copy(
                        lastSyncedMs = now,
                        etag = downloadResult.etag ?: list.etag,
                        lastModified = downloadResult.lastModified ?: list.lastModified,
                        ruleCount = downloadResult.lineCount.takeIf { it > 0 } ?: list.ruleCount
                    )
                    filterDao.update(updated)
                } else {
                    failedListNames += list.name
                    failedListIds += list.id
                    Log.w(TAG, "Failed downloading list ${list.name} (${list.url})")
                }
            }

            if (outFile.exists() && outFile.length() > 0L) {
                compileEntries += CompileListEntryDto(
                    id = list.id,
                    name = list.name,
                    path = outFile.absolutePath,
                    action = list.action
                )
            }
        }

        if (isStopped || !currentCoroutineContext().isActive) {
            throw CancellationException("FilterSyncWorker stopped")
        }

        // Never overwrite an existing database with an empty one if all downloads failed offline
        if (enabledLists.isNotEmpty() && compileEntries.isEmpty() && customRules.isEmpty()) {
            Log.w(TAG, "No filter list files available after sync attempt; scheduling retry")
            return Result.retry()
        }

        setProgress(
            workDataOf(
                KEY_PROGRESS_STAGE to STAGE_COMPILING,
                KEY_PROGRESS_LIST_ID to -1,
                KEY_PROGRESS_LIST_NAME to "",
                KEY_PROGRESS_COMPLETED to totalDownloads,
                KEY_PROGRESS_TOTAL to totalDownloads,
                KEY_PROGRESS_COMPILE_ONLY to (totalDownloads == 0)
            )
        )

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
            Log.e(TAG, "Native compileLists failed: ${compiled.error}")
            return Result.retry()
        }

        Log.i(
            TAG,
            "Compiled rules.ngdb: rules=${compiled.rules}, bytes=${compiled.fileBytes}, compileMs=${compiled.compileMs}, downloadsOk=$downloadSuccessCount/$totalDownloads"
        )

        writeDbMeta(
            applicationContext,
            DbCompileMeta(
                rules = compiled.rules.toLong(),
                fileBytes = compiled.fileBytes,
                compileMs = compiled.compileMs,
                syncedAtMs = System.currentTimeMillis()
            )
        )

        // Notify live :vpn process to atomically hot-swap the mmap'd .ngdb via ArcSwap
        // without spawning `:vpn` if protection is currently OFF.
        val runtime = NullgateVpnService.readCrossProcessRuntimeState(applicationContext)
        if (runtime.state != NullgateVpnService.STATE_OFF) {
            setProgress(
                workDataOf(
                    KEY_PROGRESS_STAGE to STAGE_RELOADING,
                    KEY_PROGRESS_LIST_ID to -1,
                    KEY_PROGRESS_LIST_NAME to "",
                    KEY_PROGRESS_COMPLETED to totalDownloads,
                    KEY_PROGRESS_TOTAL to totalDownloads,
                    KEY_PROGRESS_COMPILE_ONLY to (totalDownloads == 0)
                )
            )
            val reloadIntent = Intent(applicationContext, NullgateVpnService::class.java).apply {
                action = NullgateVpnService.ACTION_RELOAD_DB
                putExtra(NullgateVpnService.EXTRA_NGDB_PATH, ngdbFile.absolutePath)
            }
            runCatching { applicationContext.startService(reloadIntent) }
        }

        return Result.success(
            workDataOf(
                KEY_COMPILED_RULES to compiled.rules,
                KEY_COMPILED_BYTES to compiled.fileBytes,
                KEY_COMPILE_MS to compiled.compileMs,
                KEY_DOWNLOAD_FAILURES to failedListNames.size,
                KEY_FAILED_LIST_NAME to (failedListNames.firstOrNull() ?: ""),
                KEY_FAILED_LIST_IDS to failedListIds.toIntArray()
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

    private suspend fun downloadWithConditionalHeaders(
        urlStr: String,
        targetFile: File,
        etag: String?,
        lastModified: String?
    ): DownloadOutcome {
        if (isStopped || !currentCoroutineContext().isActive) {
            throw CancellationException("FilterSyncWorker stopped before download")
        }
        var conn: HttpURLConnection? = null
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { conn?.disconnect() }
            }
        }
        return try {
            val activeConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Nullgate/0.3.0 (Android; On-Device DNS)")
                if (!etag.isNullOrBlank() && targetFile.exists()) {
                    setRequestProperty("If-None-Match", etag)
                }
                if (!lastModified.isNullOrBlank() && targetFile.exists()) {
                    setRequestProperty("If-Modified-Since", lastModified)
                }
            }
            conn = activeConn
            if (isStopped || !currentCoroutineContext().isActive) {
                throw CancellationException("FilterSyncWorker stopped")
            }
            activeConn.connect()
            val code = activeConn.responseCode
            when (code) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    DownloadOutcome(
                        ok = true,
                        notModified = true,
                        etag = etag,
                        lastModified = lastModified
                    )
                }
                HttpURLConnection.HTTP_OK -> {
                    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.${id}.${System.nanoTime()}.tmp")
                    var lines = 0
                    try {
                        activeConn.inputStream.bufferedReader().use { reader ->
                            tmpFile.bufferedWriter().use { writer ->
                                while (true) {
                                    if (isStopped || !currentCoroutineContext().isActive) {
                                        throw CancellationException("FilterSyncWorker stopped during download")
                                    }
                                    val line = reader.readLine() ?: break
                                    writer.write(line)
                                    writer.newLine()
                                    val t = line.trim()
                                    if (t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("!") && !t.startsWith("[")) {
                                        lines++
                                    }
                                }
                            }
                        }
                        if (isStopped || !currentCoroutineContext().isActive) {
                            throw CancellationException("FilterSyncWorker stopped before commit")
                        }
                        if (!tmpFile.renameTo(targetFile)) {
                            tmpFile.copyTo(targetFile, overwrite = true)
                            tmpFile.delete()
                        }
                    } catch (e: Exception) {
                        runCatching { tmpFile.delete() }
                        throw e
                    }
                    val newEtag = activeConn.getHeaderField("ETag")
                    val newLastMod = activeConn.getHeaderField("Last-Modified")
                    DownloadOutcome(
                        ok = true,
                        notModified = false,
                        etag = newEtag,
                        lastModified = newLastMod,
                        lineCount = lines
                    )
                }
                else -> {
                    Log.w(TAG, "HTTP $code downloading $urlStr")
                    DownloadOutcome(ok = false)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (isStopped || !currentCoroutineContext().isActive) {
                throw CancellationException("FilterSyncWorker stopped: ${e.message}")
            }
            Log.w(TAG, "Download error for $urlStr: ${e.message}")
            DownloadOutcome(ok = false)
        } finally {
            cancelHandle.dispose()
            runCatching { conn?.disconnect() }
        }
    }

    companion object {
        private const val TAG = "NullgateSync"
        private val syncMutex = Mutex()
        const val NGDB_FILENAME = "rules.ngdb"
        private const val DB_META_FILENAME = "nullgate_db_meta.json"
        const val PERIODIC_WORK_NAME = "nullgate_periodic_filter_sync"
        const val IMMEDIATE_WORK_NAME = "nullgate_immediate_filter_sync"
        const val KEY_COMPILE_ONLY = "compile_only"
        const val KEY_ONLY_MISSING = "only_missing"
        const val KEY_COMPILED_RULES = "compiled_rules"
        const val KEY_COMPILED_BYTES = "compiled_bytes"
        const val KEY_COMPILE_MS = "compile_ms"
        const val KEY_DOWNLOAD_FAILURES = "download_failures"
        const val KEY_FAILED_LIST_NAME = "failed_list_name"
        const val KEY_FAILED_LIST_IDS = "failed_list_ids"

        const val KEY_PROGRESS_STAGE = "progress_stage"
        const val KEY_PROGRESS_LIST_ID = "progress_list_id"
        const val KEY_PROGRESS_LIST_NAME = "progress_list_name"
        const val KEY_PROGRESS_COMPLETED = "progress_completed"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_PROGRESS_COMPILE_ONLY = "progress_compile_only"

        const val STAGE_DOWNLOADING = "downloading"
        const val STAGE_COMPILING = "compiling"
        const val STAGE_RELOADING = "reloading"

        fun deleteCachedListFile(context: Context, listId: Int) {
            runCatching {
                val appContext = context.applicationContext ?: context
                val listsDir = File(appContext.filesDir, "lists")
                File(listsDir, "list_$listId.txt").delete()
                File(listsDir, "list_$listId.txt.tmp").delete()
            }
        }

        fun writeDbMeta(context: Context, meta: DbCompileMeta) {
            runCatching {
                val appContext = context.applicationContext ?: context
                val target = File(appContext.filesDir, DB_META_FILENAME)
                val tmp = File(appContext.filesDir, "$DB_META_FILENAME.${System.nanoTime()}.tmp")
                val bytes = NativeBridge.json.encodeToString(meta).toByteArray(Charsets.UTF_8)
                try {
                    FileOutputStream(tmp).use { out ->
                        out.write(bytes)
                        out.flush()
                        runCatching { out.fd.sync() }
                    }
                    if (!tmp.renameTo(target)) {
                        target.writeBytes(bytes)
                        tmp.delete()
                    }
                } catch (e: Exception) {
                    runCatching { tmp.delete() }
                    throw e
                }
            }
        }

        fun readDbMeta(context: Context): DbCompileMeta? {
            return runCatching {
                val appContext = context.applicationContext ?: context
                val file = File(appContext.filesDir, DB_META_FILENAME)
                if (!file.exists()) return null
                NativeBridge.json.decodeFromString<DbCompileMeta>(file.readText(Charsets.UTF_8))
            }.getOrNull()
        }

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<FilterSyncWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueue(context: Context, mode: FilterSyncMode) {
            when (mode) {
                FilterSyncMode.FULL_REFRESH -> enqueueImmediate(context, onlyMissing = false)
                FilterSyncMode.DOWNLOAD_MISSING -> enqueueImmediate(context, onlyMissing = true)
                FilterSyncMode.COMPILE_ONLY -> enqueueCompileOnly(context)
            }
        }

        fun enqueueInitialIfMissing(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<FilterSyncWorker>()
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        KEY_COMPILE_ONLY to false,
                        KEY_ONLY_MISSING to true
                    )
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueImmediate(context: Context, onlyMissing: Boolean = false) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<FilterSyncWorker>()
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        KEY_COMPILE_ONLY to false,
                        KEY_ONLY_MISSING to onlyMissing
                    )
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        fun enqueueCompileOnly(context: Context) {
            val req = OneTimeWorkRequestBuilder<FilterSyncWorker>()
                .setInputData(
                    workDataOf(
                        KEY_COMPILE_ONLY to true,
                        KEY_ONLY_MISSING to true
                    )
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
