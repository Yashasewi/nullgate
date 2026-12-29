package dev.nullgate.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class BackupFilterList(
    val id: Int,
    val name: String,
    val description: String = "",
    val url: String,
    val category: String = "Custom",
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val action: String = "deny"
)

@Serializable
data class BackupCustomRule(
    val domain: String,
    val action: String, // "allow" or "deny"
    val wildcard: Boolean = false,
    val note: String = ""
)

@Serializable
data class NullgateBackupBundle(
    val format: String = FORMAT_ID,
    val bundleVersion: Int = CURRENT_VERSION,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val config: NullgateConfig = NullgateConfig(),
    val filterLists: List<BackupFilterList> = emptyList(),
    val customRules: List<BackupCustomRule> = emptyList()
) {
    companion object {
        const val FORMAT_ID = "nullgate-backup"
        const val CURRENT_VERSION = 1
        const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
    }
}

sealed class ParsedNullgateBackup {
    data class FullBundle(
        val config: NullgateConfig,
        val filterLists: List<FilterListEntity>,
        val customRules: List<CustomRuleEntity>
    ) : ParsedNullgateBackup()

    data class LegacyConfigOnly(
        val config: NullgateConfig
    ) : ParsedNullgateBackup()
}

object NullgateBackupCodec {

    private val jsonCodec = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val KNOWN_LEGACY_KEYS = setOf(
        "schemaVersion",
        "upstreamPreset",
        "customProtocol",
        "customAddress",
        "customSni",
        "customDohUrl",
        "blockMode",
        "blockTtlSec",
        "cacheEnabled",
        "cacheCapacity",
        "fastRejectDot853",
        "themeMode",
        "privacyBlur",
        "activityLoggingEnabled",
        "pauseDurationMinutes",
        "appFilterMode",
        "bypassedPackages",
        "allowedPackages",
        "startOnBoot",
        "autoSyncInterval",
        "autoSyncWifiOnly"
    )

    fun encodeFullBackup(
        config: NullgateConfig,
        filterLists: List<FilterListEntity>,
        customRules: List<CustomRuleEntity>,
        exportedAtMs: Long = System.currentTimeMillis()
    ): String {
        val bundle = NullgateBackupBundle(
            format = NullgateBackupBundle.FORMAT_ID,
            bundleVersion = NullgateBackupBundle.CURRENT_VERSION,
            exportedAtMs = exportedAtMs,
            config = config,
            filterLists = filterLists.map { list ->
                BackupFilterList(
                    id = list.id,
                    name = list.name,
                    description = list.description,
                    url = list.url,
                    category = list.category,
                    enabled = list.enabled,
                    isCustom = list.isCustom,
                    action = list.action
                )
            },
            customRules = customRules.map { rule ->
                BackupCustomRule(
                    domain = rule.domain,
                    action = rule.action,
                    wildcard = rule.wildcard,
                    note = rule.note
                )
            }
        )
        return jsonCodec.encodeToString(bundle)
    }

    fun decode(raw: String): Result<ParsedNullgateBackup> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Backup JSON is empty" }
        require(trimmed.toByteArray(Charsets.UTF_8).size <= NullgateBackupBundle.MAX_BACKUP_BYTES) {
            "Backup file exceeds maximum supported size"
        }

        val root = jsonCodec.parseToJsonElement(trimmed) as? JsonObject
            ?: throw IllegalArgumentException("Backup must be a JSON object")

        val formatField = (root["format"] as? JsonPrimitive)?.contentOrNull
        val isBundle = formatField == NullgateBackupBundle.FORMAT_ID ||
            root.containsKey("config") ||
            root.containsKey("filterLists") ||
            root.containsKey("customRules")

        if (isBundle) {
            val parsed = jsonCodec.decodeFromString<NullgateBackupBundle>(trimmed)
            val sanitizedConfig = sanitizeConfig(parsed.config)
            val sanitizedLists = sanitizeFilterLists(parsed.filterLists)
            val sanitizedRules = sanitizeCustomRules(parsed.customRules)
            ParsedNullgateBackup.FullBundle(
                config = sanitizedConfig,
                filterLists = sanitizedLists,
                customRules = sanitizedRules
            )
        } else {
            val hasRecognizedKey = root.keys.any { it in KNOWN_LEGACY_KEYS }
            require(hasRecognizedKey) { "Unrecognized JSON format" }
            val legacy = NullgateConfig.fromJson(trimmed).getOrThrow()
            ParsedNullgateBackup.LegacyConfigOnly(sanitizeConfig(legacy))
        }
    }

    private fun sanitizeConfig(config: NullgateConfig): NullgateConfig = config.copy(
        blockTtlSec = config.blockTtlSec.coerceIn(5, 3600),
        cacheCapacity = config.cacheCapacity.coerceIn(256, 32_768),
        cacheMinTtlSec = config.cacheMinTtlSec.coerceIn(0, 3600),
        cacheMaxTtlSec = config.cacheMaxTtlSec.coerceIn(60, 604_800),
        cacheNegativeTtlSec = config.cacheNegativeTtlSec.coerceIn(0, 3600),
        cacheServeStaleSec = config.cacheServeStaleSec.coerceIn(0, 300),
        pauseDurationMinutes = config.pauseDurationMinutes.coerceIn(1, 480)
    )

    private fun sanitizeFilterLists(rawLists: List<BackupFilterList>): List<FilterListEntity> {
        val seenUrls = mutableSetOf<String>()
        val usedIds = mutableSetOf<Int>()
        var nextCustomId = SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID
        val result = mutableListOf<FilterListEntity>()

        for (entry in rawLists) {
            val cleanUrl = entry.url.trim()
            if (!isValidHttpsUrl(cleanUrl)) continue
            val normalizedUrl = SuggestedFilterCatalog.normalizedUrl(cleanUrl)
            if (!seenUrls.add(normalizedUrl)) continue

            val catalogMatch = SuggestedFilterCatalog.ALL.firstOrNull {
                SuggestedFilterCatalog.normalizedUrl(it.url) == normalizedUrl
            }
            val resolvedId: Int
            val resolvedCustom: Boolean
            if (catalogMatch != null && catalogMatch.id !in usedIds) {
                resolvedId = catalogMatch.id
                resolvedCustom = false
            } else {
                val candidate = entry.id
                resolvedId = if (candidate >= SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID && candidate !in usedIds) {
                    candidate
                } else {
                    while (nextCustomId in usedIds) nextCustomId++
                    nextCustomId++
                }
                resolvedCustom = true
            }
            usedIds.add(resolvedId)

            val cleanAction = when (entry.action.trim().lowercase()) {
                "allow" -> "allow"
                else -> "deny"
            }
            val cleanName = entry.name.trim().ifBlank { catalogMatch?.name ?: "Filter list" }
            val cleanDescription = entry.description.trim().ifBlank {
                catalogMatch?.description ?: cleanUrl
            }
            val cleanCategory = entry.category.trim().ifBlank {
                catalogMatch?.category?.shortLabel ?: "Custom"
            }

            result += FilterListEntity(
                id = resolvedId,
                name = cleanName,
                description = cleanDescription,
                url = cleanUrl,
                category = cleanCategory,
                enabled = entry.enabled,
                ruleCount = 0,
                lastSyncedMs = 0L,
                etag = null,
                lastModified = null,
                isCustom = resolvedCustom,
                action = cleanAction
            )
        }
        return result
    }

    private fun sanitizeCustomRules(rawRules: List<BackupCustomRule>): List<CustomRuleEntity> {
        val seenDomains = mutableSetOf<String>()
        val now = System.currentTimeMillis()
        val result = mutableListOf<CustomRuleEntity>()

        rawRules.forEachIndexed { idx, entry ->
            val trimmed = entry.domain.replace(Regex("\\s+"), "").lowercase()
            val isWildcard = entry.wildcard || trimmed.startsWith("*.")
            val cleanDomain = trimmed.removePrefix("*.")
            if (cleanDomain.isEmpty() || !cleanDomain.contains('.')) return@forEachIndexed
            if (!seenDomains.add(cleanDomain)) return@forEachIndexed

            val cleanAction = when (entry.action.trim().lowercase()) {
                "allow" -> "allow"
                "deny" -> "deny"
                else -> return@forEachIndexed
            }

            result += CustomRuleEntity(
                id = 0L,
                domain = cleanDomain,
                action = cleanAction,
                wildcard = isWildcard,
                createdAtMs = now - idx.toLong(),
                note = entry.note.trim().ifBlank {
                    if (isWildcard) "Wildcard rule" else "Exact rule"
                }
            )
        }
        return result
    }

    private fun isValidHttpsUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        if (url.any { it.isWhitespace() }) return false
        val host = url.substring(8).substringBefore('/').substringBefore(':').trim()
        return host.isNotEmpty() && host.contains('.')
    }
}
