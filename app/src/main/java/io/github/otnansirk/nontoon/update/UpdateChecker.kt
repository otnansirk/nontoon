package io.github.otnansirk.nontoon.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import io.github.otnansirk.nontoon.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Update check against this repo's GitHub Releases ("latest"). Automatic check (setting, on by default) at most once a
 * day when the app starts; a newer release shows a banner on Home (once per version, "Later" hides it) and a row in
 * Settings. The APK is downloaded with DownloadManager and handed to the system installer.
 */
object UpdateChecker {
    data class Release(val version: String, val apkUrl: String, val notes: String)

    sealed interface Download {
        data object Idle : Download
        data class Running(val percent: Int?) : Download
        data object Failed : Download
    }

    private val _available = MutableStateFlow<Release?>(null)
    val available: StateFlow<Release?> = _available.asStateFlow()
    private val _download = MutableStateFlow<Download>(Download.Idle)
    val download: StateFlow<Download> = _download.asStateFlow()

    private const val PREFS = "update"
    private val _dismissed = MutableStateFlow<String?>(null)
    /** Version whose Home banner the user closed with "Later". */
    val dismissed: StateFlow<String?> = _dismissed.asStateFlow()

    fun autoCheck(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto", true)

    fun setAutoCheck(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto", on).apply()

    /** Hides the Home banner for this version (Settings still shows it). */
    fun dismiss(context: Context, version: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("dismissed", version).apply()
        _dismissed.value = version
    }
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val http by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** Automatic check, at most once a day, when enabled; skipped in debug builds (their package id differs from releases). */
    suspend fun checkDaily(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _dismissed.value = prefs.getString("dismissed", null)
        if (BuildConfig.DEBUG || !autoCheck(context)) return
        val last = prefs.getLong("last_check", 0)
        if (System.currentTimeMillis() - last < DAY_MS) {
            // still show a release found earlier
            prefs.getString("found", null)?.let { parse(JSONObject(it)) }?.takeIf { isNewer(it.version) }?.let { _available.value = it }
            return
        }
        check(context)
    }

    /** Returns the newer release, or null when up to date. Throws on network errors. */
    suspend fun check(context: Context): Release? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val json = http.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext null.also { _available.value = null } // no release yet
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            JSONObject(resp.body.string())
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("last_check", System.currentTimeMillis())
        val release = parse(json)?.takeIf { isNewer(it.version) }
        prefs.putString("found", release?.let { json.toString() }).apply()
        _available.value = release
        release
    }

    fun download(context: Context, release: Release) {
        if (_download.value is Download.Running) return
        val app = context.applicationContext
        val dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
        dir.listFiles()?.filter { it.name.endsWith(".apk") }?.forEach { it.delete() }
        val file = File(dir, "Nontoon-${release.version}.apk")
        val dm = app.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(release.apkUrl))
                .setTitle("Nontoon ${release.version}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(file))
        )
        _download.value = Download.Running(null)
        poll(app, dm, id, file)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun poll(app: Context, dm: DownloadManager, id: Long, file: File) {
        scope.launch {
            while (true) {
                delay(1_000)
                val status = withContext(Dispatchers.IO) {
                    dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                        if (!c.moveToFirst()) return@use null
                        val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        Triple(st, done, total)
                    }
                }
                when (status?.first) {
                    DownloadManager.STATUS_SUCCESSFUL -> { _download.value = Download.Idle; install(app, file); return@launch }
                    DownloadManager.STATUS_FAILED, null -> { _download.value = Download.Failed; return@launch }
                    else -> _download.value = Download.Running(
                        if (status.third > 0) (status.second * 100 / status.third).toInt() else null
                    )
                }
            }
        }
    }

    /** Hands the APK to the system installer (Android asks once to allow installs from Nontoon). */
    private fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun parse(json: JSONObject): Release? {
        val tag = json.optString("tag_name").removePrefix("v").takeIf { it.isNotBlank() } ?: return null
        val assets = json.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }
            ?.optString("browser_download_url")?.takeIf { it.isNotBlank() } ?: return null
        return Release(tag, apk, json.optString("body"))
    }

    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean = compare(remote, local) > 0

    /** Numeric compare of "1.2.3" (anything after '-' is ignored). */
    internal fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }
}
