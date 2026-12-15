package dev.bags156.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Profile { PERSONAL, WORK, PRIVATE }

data class AppEntry(
    val key: String,
    val label: String,
    val pkg: String,
    val cls: String,
    val userSerial: Long,
    val profile: Profile,
) {
    val component: ComponentName get() = ComponentName(pkg, cls)
}

data class ShortcutEntry(
    val id: String,
    val pkg: String,
    val userSerial: Long,
    val label: String,
    val longLabel: String,
)

/**
 * The installed apps, their icons and their app shortcuts, read through LauncherApps.
 *
 * The last app list is kept on disk and loaded first, so the home screen and drawer draw instantly
 * even when the system has killed the launcher in the background (ColorOS does this often).
 */
class AppRepository(context: Context, private val scope: CoroutineScope) {
    private val ctx = context.applicationContext
    private val launcherApps = ctx.getSystemService(LauncherApps::class.java)
    private val userManager = ctx.getSystemService(UserManager::class.java)
    private val cacheFile = File(ctx.filesDir, "apps.json")
    private val iconDir = File(ctx.cacheDir, "icons").apply { mkdirs() }
    private val densityDpi = ctx.resources.displayMetrics.densityDpi
    val iconPx: Int = (ctx.resources.displayMetrics.density * 64).toInt().coerceAtLeast(96)

    private val _apps = MutableStateFlow(loadCache())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _shortcuts = MutableStateFlow<List<ShortcutEntry>>(emptyList())
    val shortcuts: StateFlow<List<ShortcutEntry>> = _shortcuts.asStateFlow()
    private val shortcutInfos = HashMap<String, ShortcutInfo>()

    /** Bumped whenever icons may have changed, so loaded icons reload. */
    private val _iconVersion = MutableStateFlow(0)
    val iconVersion: StateFlow<Int> = _iconVersion.asStateFlow()

    private val memory = object : LruCache<String, ImageBitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4) / 1024
    }

    private var refreshJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach { changed(it) }
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach { changed(it) }
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
            scheduleRefresh(shortcutsOnly = true)
        }
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        scheduleRefresh()
    }

    private fun changed(pkg: String) {
        forgetIcons(pkg)
        scheduleRefresh()
    }

    fun scheduleRefresh(shortcutsOnly: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.Default) {
            delay(150)
            if (!shortcutsOnly) {
                val fresh = query()
                if (fresh.isNotEmpty() || _apps.value.isEmpty()) {
                    if (fresh != _apps.value) {
                        _apps.value = fresh
                        saveCache(fresh)
                    }
                }
            }
            indexShortcuts()
        }
    }

    fun userFor(serial: Long): UserHandle? = runCatching { userManager.getUserForSerialNumber(serial) }.getOrNull()

    private fun profileOf(user: UserHandle): Profile {
        if (user == Process.myUserHandle()) return Profile.PERSONAL
        if (Build.VERSION.SDK_INT >= 35) {
            val type = runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull()
            if (type == UserManager.USER_TYPE_PROFILE_PRIVATE) return Profile.PRIVATE
        }
        return Profile.WORK
    }

    private fun query(): List<AppEntry> {
        val out = ArrayList<AppEntry>()
        val profiles = runCatching { launcherApps.profiles }.getOrElse { listOf(Process.myUserHandle()) }
        for (user in profiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val profile = profileOf(user)
            val list: List<LauncherActivityInfo> = try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                Log.w(TAG, "No apps for profile $serial", e)
                emptyList()
            }
            for (info in list) {
                val cn = info.componentName
                if (cn.packageName == ctx.packageName) continue
                out += AppEntry(
                    key = keyOf(cn.packageName, cn.className, serial),
                    label = info.label?.toString()?.trim().orEmpty().ifBlank { cn.packageName },
                    pkg = cn.packageName,
                    cls = cn.className,
                    userSerial = serial,
                    profile = profile,
                )
            }
        }
        return out.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    private fun loadCache(): List<AppEntry> = try {
        if (!cacheFile.exists()) emptyList() else {
            val a = JSONArray(cacheFile.readText())
            (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let {
                    AppEntry(
                        key = it.getString("key"), label = it.getString("label"), pkg = it.getString("pkg"),
                        cls = it.getString("cls"), userSerial = it.getLong("serial"),
                        profile = Profile.entries.firstOrNull { p -> p.name == it.optString("profile") } ?: Profile.PERSONAL,
                    )
                }
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun saveCache(list: List<AppEntry>) {
        runCatching {
            val a = JSONArray()
            list.forEach {
                a.put(JSONObject().put("key", it.key).put("label", it.label).put("pkg", it.pkg).put("cls", it.cls)
                    .put("serial", it.userSerial).put("profile", it.profile.name))
            }
            val tmp = File(cacheFile.parentFile, "apps.json.tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(cacheFile)
        }
    }

    fun byKey(key: String): AppEntry? = _apps.value.firstOrNull { it.key == key }

    /** Starts an app, animating out of [bounds] when given. Returns false if it couldn't be opened. */
    fun launch(entry: AppEntry, bounds: Rect?, options: Bundle?): Boolean {
        val user = userFor(entry.userSerial) ?: return false
        return try {
            launcherApps.startMainActivity(entry.component, user, bounds, options)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open ${entry.key}", e)
            scheduleRefresh()
            false
        }
    }

    fun openAppInfo(entry: AppEntry) {
        val user = userFor(entry.userSerial) ?: return
        runCatching { launcherApps.startAppDetailsActivity(entry.component, user, null, null) }
    }

    /* ------------------------------------------------------------ Shortcuts ------------------------------------------------------------ */

    fun canUseShortcuts(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    fun shortcutsFor(entry: AppEntry): List<ShortcutInfo> {
        if (!canUseShortcuts()) return emptyList()
        val user = userFor(entry.userSerial) ?: return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(entry.pkg)
            .setActivity(entry.component)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        return runCatching { launcherApps.getShortcuts(q, user).orEmpty() }.getOrDefault(emptyList())
            .filter { it.isEnabled }
            .sortedBy { it.rank }
            .take(6)
    }

    private fun indexShortcuts() {
        if (!canUseShortcuts()) return
        val seen = HashSet<String>()
        val out = ArrayList<ShortcutEntry>()
        val infos = HashMap<String, ShortcutInfo>()
        for (app in _apps.value) {
            if (!seen.add("${app.pkg}#${app.userSerial}")) continue
            val user = userFor(app.userSerial) ?: continue
            val q = LauncherApps.ShortcutQuery().setPackage(app.pkg).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
            val list = runCatching { launcherApps.getShortcuts(q, user).orEmpty() }.getOrDefault(emptyList())
            for (s in list) {
                if (!s.isEnabled) continue
                val label = s.shortLabel?.toString().orEmpty()
                if (label.isBlank()) continue
                val id = "${app.userSerial}:${s.`package`}:${s.id}"
                if (infos.containsKey(id)) continue
                infos[id] = s
                out += ShortcutEntry(id, s.`package`, app.userSerial, label, s.longLabel?.toString().orEmpty())
            }
        }
        synchronized(shortcutInfos) {
            shortcutInfos.clear()
            shortcutInfos.putAll(infos)
        }
        _shortcuts.value = out
    }

    fun shortcutInfo(id: String): ShortcutInfo? = synchronized(shortcutInfos) { shortcutInfos[id] }

    fun startShortcut(info: ShortcutInfo, bounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps.startShortcut(info, bounds, options)
        true
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't start shortcut ${info.id}", e)
        false
    }

    suspend fun shortcutIcon(info: ShortcutInfo): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "sc|${info.`package`}|${info.id}"
        memory.get(key)?.let { return@withContext it }
        val d = runCatching { launcherApps.getShortcutIconDrawable(info, densityDpi) }.getOrNull() ?: return@withContext null
        render(d, iconPx).asImageBitmap().also { memory.put(key, it) }
    }

    /* -------------------------------------------------------------- Icons -------------------------------------------------------------- */

    fun cachedIcon(entry: AppEntry, style: IconStyle, accent: Int): ImageBitmap? = memory.get(iconKey(entry, style, accent))

    private fun iconKey(entry: AppEntry, style: IconStyle, accent: Int) =
        if (style == IconStyle.THEMED) "${style.name}|$accent|${entry.key}" else "${style.name}|${entry.key}"

    private fun diskFile(entry: AppEntry): File =
        File(iconDir, entry.key.replace(Regex("[^A-Za-z0-9._-]"), "_") + "_$iconPx.png")

    suspend fun icon(entry: AppEntry, style: IconStyle, accent: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = iconKey(entry, style, accent)
        memory.get(key)?.let { return@withContext it }
        val bitmap: Bitmap? = when (style) {
            IconStyle.ORIGINAL, IconStyle.LETTERS -> originalBitmap(entry)
            IconStyle.THEMED -> themedBitmap(entry, accent)
        }
        bitmap?.asImageBitmap()?.also { memory.put(key, it) }
    }

    /** Loads icons into memory ahead of time, so the drawer's first frame already has them. */
    suspend fun prewarm(entries: List<AppEntry>, style: IconStyle, accent: Int, limit: Int = 160) {
        entries.take(limit).forEach { e ->
            if (memory.get(iconKey(e, style, accent)) == null) runCatching { icon(e, style, accent) }
        }
    }

    private fun activityInfo(entry: AppEntry): LauncherActivityInfo? {
        val user = userFor(entry.userSerial) ?: return null
        return runCatching {
            launcherApps.getActivityList(entry.pkg, user).firstOrNull { it.componentName.className == entry.cls }
        }.getOrNull()
    }

    private fun originalBitmap(entry: AppEntry): Bitmap? {
        val file = diskFile(entry)
        if (file.exists()) {
            BitmapFactory.decodeFile(file.path)?.let { return it }
        }
        val info = activityInfo(entry) ?: return null
        val d = runCatching { info.getBadgedIcon(densityDpi) }.getOrNull() ?: return null
        val bmp = render(d, iconPx)
        runCatching { file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return bmp
    }

    private fun themedBitmap(entry: AppEntry, accent: Int): Bitmap? {
        val info = activityInfo(entry) ?: return null
        val raw = runCatching { info.getIcon(densityDpi) }.getOrNull() ?: return null
        val size = iconPx
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF161616.toInt() }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg)
        val mono = if (Build.VERSION.SDK_INT >= 33 && raw is AdaptiveIconDrawable) raw.monochrome else null
        if (mono != null) {
            val pad = (size * 0.25f).toInt()
            mono.setBounds(-pad, -pad, size + pad, size + pad)
            mono.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
            mono.draw(canvas)
        } else {
            // No themed layer: a grey, slightly smaller copy of the real icon, so it still sits in the set.
            val inner = render(raw, (size * 0.62f).toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                alpha = 230
            }
            val off = (size - inner.width) / 2f
            canvas.drawBitmap(inner, off, off, paint)
        }
        return out
    }

    private fun render(d: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return bmp
    }

    private fun forgetIcons(pkg: String) {
        val prefix = pkg.replace(Regex("[^A-Za-z0-9._-]"), "_") + "_"
        iconDir.listFiles()?.forEach { if (it.name.startsWith(prefix)) it.delete() }
        memory.snapshot().keys.filter { it.contains("|$pkg/") }.forEach { memory.remove(it) }
        _iconVersion.value = _iconVersion.value + 1
    }

    fun clearIconMemory() {
        memory.evictAll()
        _iconVersion.value = _iconVersion.value + 1
    }

    companion object {
        private const val TAG = "AppRepository"
        fun keyOf(pkg: String, cls: String, serial: Long) = "$pkg/$cls#$serial"
    }
}
