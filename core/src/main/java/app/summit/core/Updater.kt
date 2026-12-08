package app.summit.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates the app from its GitHub releases page: finds the newest release (test builds included) that carries an .apk,
 * downloads it and hands it to Android's installer. Android asks the user to confirm; the app closes while it installs.
 * An update only installs if it is signed with the same key as the installed app and has a higher versionCode.
 */
object Updater {
    private const val REPO = "skiiirt1983/Summit-Android"
    private const val PREFS = "summit_update"
    private const val AUTO_EVERY_MS = 12 * 60 * 60 * 1000L

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val latest: String) : State
        data class Available(val version: String, val url: String, val size: Long, val notes: String) : State
        data class Downloading(val version: String, val progress: Float) : State
        data class Installing(val version: String) : State
        data class NeedsPermission(val update: Available) : State
        data class Failed(val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)

    /** Check automatically when the app starts (on by default). */
    var auto by mutableStateOf(true)
        private set

    /** Developer switch: treat the installed app as version 0.0.0, so the current release shows as an update. */
    var pretendOld by mutableStateOf(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loaded = false

    val updateReady: Boolean get() = state is State.Available || state is State.NeedsPermission

    fun installed(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"

    fun setAuto(ctx: Context, on: Boolean) {
        auto = on
        prefs(ctx).edit().putBoolean("auto", on).apply()
    }

    /** Called once at start: checks GitHub if automatic checks are on and the last check is over 12 hours old. */
    fun autoCheck(ctx: Context) {
        if (!loaded) { auto = prefs(ctx).getBoolean("auto", true); loaded = true }
        if (!auto) return
        val last = prefs(ctx).getLong("last", 0L)
        if (System.currentTimeMillis() - last < AUTO_EVERY_MS) {
            // Still show a dot on the cog if the last check found something newer than what is installed.
            val v = prefs(ctx).getString("found", null) ?: return
            if (newer(v, installed(ctx))) check(ctx)
            return
        }
        check(ctx)
    }

    fun check(ctx: Context) {
        if (state is State.Checking || state is State.Downloading || state is State.Installing) return
        val app = ctx.applicationContext
        state = State.Checking
        scope.launch {
            state = try {
                val best = latestRelease()
                prefs(app).edit().putLong("last", System.currentTimeMillis()).putString("found", best?.version).apply()
                val mine = if (pretendOld) "0.0.0" else installed(app)
                when {
                    best == null -> State.Failed("No releases with an app file on GitHub yet.")
                    newer(best.version, mine) -> best
                    else -> State.UpToDate(best.version)
                }
            } catch (e: NetBusy) {
                State.Failed("GitHub asked us to slow down. Try again after ${GitHubGuard.retryAtText()}.")
            } catch (e: Exception) {
                State.Failed("Can't reach GitHub. Check the connection and try again.")
            }
        }
    }

    /** Downloads [u] and starts the install. If Summit may not install apps yet, opens that Android setting first. */
    fun install(ctx: Context, u: State.Available) {
        val app = ctx.applicationContext
        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
            state = State.NeedsPermission(u)
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        state = State.Downloading(u.version, 0f)
        scope.launch {
            try {
                val file = File(app.cacheDir, "update.apk")
                download(u, file)
                val info = app.packageManager.getPackageArchiveInfo(file.path, 0)
                if (info == null || info.packageName != app.packageName) {
                    state = State.Failed("The downloaded file is not a Summit update."); return@launch
                }
                state = State.Installing(u.version)
                startSession(app, file)
            } catch (e: Exception) {
                state = State.Failed("The download stopped. Try again.")
            }
        }
    }

    /** Called when the user comes back from the "install unknown apps" setting. */
    fun resume(ctx: Context) {
        val s = state as? State.NeedsPermission ?: return
        if (Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()) install(ctx, s.update)
        else state = s.update
    }

    private fun latestRelease(): State.Available? {
        GitHubGuard.check()
        val c = (URL("https://api.github.com/repos/$REPO/releases?per_page=20").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Summit-Android-app")
        }
        try {
            GitHubGuard.answered(c.responseCode, rateLimited = c.responseCode == 403 && c.getHeaderField("X-RateLimit-Remaining") == "0")
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val arr = JSONArray(c.inputStream.bufferedReader().readText())
            var best: State.Available? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft")) continue
                val version = r.optString("tag_name").removePrefix("v").removePrefix("V")
                val assets = r.optJSONArray("assets") ?: continue
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: continue
                if (best == null || newer(version, best.version)) {
                    best = State.Available(
                        version, apk.optString("browser_download_url"), apk.optLong("size"),
                        r.optString("body").trim().take(400),
                    )
                }
            }
            return best
        } finally { c.disconnect() }
    }

    private fun download(u: State.Available, file: File) {
        GitHubGuard.check()
        val c = (URL(u.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Summit-Android-app")
        }
        try {
            GitHubGuard.answered(c.responseCode)
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: u.size
            var done = 0L
            var shown = 0f
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val p = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                        if (p - shown >= 0.02f) { shown = p; state = State.Downloading(u.version, p) }
                    }
                }
            }
        } finally { c.disconnect() }
    }

    private fun startSession(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("summit.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateReceiver::class.java).setPackage(ctx.packageName), flags)
            s.commit(pi.intentSender)
        }
    }

    internal fun onResult(ctx: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> state = State.Idle
            else -> state = State.Failed(
                when (status) {
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Update cancelled."
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "This update can't install over the app you have (different signature or older version). Uninstall Summit, then install it from GitHub."
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage to install the update."
                    else -> "The update didn't install." + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { " ($it)" } ?: "")
                },
            )
        }
    }

    /** True if version [a] is newer than [b] ("0.2.0" > "0.1.10"). */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Receives the installer's answer: shows Android's confirm screen, or reports why the install failed. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onResult(context, intent)
}
