package dev.nullgate.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight descriptor of an installed Android package used in the UI process only.
 * Never loaded inside the headless `:vpn` process.
 */
data class InstalledAppRecord(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
)

fun interface InstalledAppsSource {
    suspend fun loadInstalledApps(): List<InstalledAppRecord>
}

/**
 * Queries real installed Android packages via [PackageManager] on [Dispatchers.IO].
 *
 * Pre-installed apps that have a launcher icon (Chrome, YouTube, Gmail, Play Store, etc.) are
 * classified as everyday apps (`isSystemApp = false`) so users find them immediately without
 * wading through background system services (`com.android.providers.*`).
 */
class PackageManagerAppsSource(
    private val context: Context
) : InstalledAppsSource {

    override suspend fun loadInstalledApps(): List<InstalledAppRecord> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPkg = context.packageName

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launcherPackages: Set<String> = runCatching {
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())

        val apps: List<ApplicationInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrDefault(emptyList())

        val recordsByPackage = LinkedHashMap<String, InstalledAppRecord>(apps.size)
        for (app in apps) {
            val pkg = app.packageName
            if (pkg.isNullOrBlank() || pkg == selfPkg) continue
            val label = runCatching { pm.getApplicationLabel(app).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkg
            val isFlagSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val hasLauncher = pkg in launcherPackages
            recordsByPackage[pkg] = InstalledAppRecord(
                packageName = pkg,
                label = label,
                isSystemApp = isFlagSystem && !hasLauncher
            )
        }

        // Graceful fallback if QUERY_ALL_PACKAGES was restricted on a customized ROM
        if (recordsByPackage.isEmpty() && launcherPackages.isNotEmpty()) {
            for (pkg in launcherPackages) {
                if (pkg == selfPkg) continue
                val label = runCatching {
                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                    pm.getApplicationLabel(info).toString().trim()
                }.getOrNull()?.takeIf { it.isNotEmpty() } ?: pkg
                recordsByPackage[pkg] = InstalledAppRecord(
                    packageName = pkg,
                    label = label,
                    isSystemApp = false
                )
            }
        }

        recordsByPackage.values.sortedWith(
            compareBy<InstalledAppRecord> { it.isSystemApp }
                .thenBy { it.label.lowercase() }
                .thenBy { it.packageName }
        )
    }
}

/**
 * Bounded UI-only LRU cache for rasterized app icons (`96x96` max, ~64 entries ≈ < 2.4 MiB worst
 * case). Completely absent from the `:vpn` process.
 */
object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun peek(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun load(
        context: Context,
        packageName: String,
        sizePx: Int = 96
    ): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawableToImageBitmap(drawable, sizePx)
            }.getOrNull()
        }
        if (loaded != null) {
            cache.put(packageName, loaded)
        }
        return loaded
    }

    private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int): ImageBitmap {
        val target = sizePx.coerceIn(48, 128)
        val bitmap = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, target, target)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
