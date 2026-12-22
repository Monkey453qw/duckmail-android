package com.monkey453qw.duckmail

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class RemoteVersion(val name: String, val code: Int)

/** Pure helpers for update version/checksum parsing; kept separate so they are unit-testable. */
object UpdateLogic {
    private val VERSION_RE = Regex("^\\d+(\\.\\d+){1,3}$")
    private val CHECKSUM_RE = Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])")
    private val APK_NAME_RE = Regex("^DuckMail-[0-9A-Za-z._-]+\\.apk$")

    fun parseVersionFile(text: String): RemoteVersion? {
        val map = text.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
            .toMap()
        val rawName = map["versionName"]?.removePrefix("v")?.trim().orEmpty()
        if (!rawName.matches(VERSION_RE)) return null
        val code = map["versionCode"]?.toIntOrNull()?.takeIf { it >= 0 } ?: 0
        return RemoteVersion(rawName, code)
    }

    fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun isNewer(remote: RemoteVersion, currentName: String, currentCode: Int): Boolean {
        val cmp = compareVersions(remote.name, currentName)
        return cmp > 0 || (cmp == 0 && remote.code > currentCode)
    }

    fun parseChecksum(text: String): String? =
        CHECKSUM_RE.find(text)?.value?.lowercase(Locale.US)

    fun validApkName(name: String): Boolean = APK_NAME_RE.matches(name)
}

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val currentVersion: String) : UpdateState()
    data class Available(val version: String) : UpdateState()
    data class Downloading(val version: String, val percent: Int) : UpdateState()
    data class Ready(val version: String, val path: String) : UpdateState()
    data class Failed(val message: String, val canRetryDownload: Boolean = false) : UpdateState()
}

sealed class InstallResult {
    data object Started : InstallResult()
    data object NeedsPermission : InstallResult()
    data class Failed(val message: String) : InstallResult()
}

/**
 * App-scoped in-app updater. Checks the rolling GitHub release, downloads the APK to app cache,
 * verifies its published SHA-256 checksum, then hands a content:// URI to Android's installer.
 * No update work ever runs automatically; the user taps "Check for updates".
 */
class Updater(private val graph: AppGraph) {
    private val lock = Any()

    @Volatile
    private var current: UpdateState = UpdateState.Idle
    private var listener: ((UpdateState) -> Unit)? = null
    private var busy = false
    @Volatile
    private var lastAvailable: RemoteVersion? = null

    val state: UpdateState get() = current

    fun attach(l: (UpdateState) -> Unit) {
        val snapshot = synchronized(lock) {
            listener = l
            current
        }
        graph.main.post {
            val stillAttached = synchronized(lock) { listener === l }
            if (stillAttached) l(snapshot)
        }
    }

    fun detach(l: (UpdateState) -> Unit) {
        synchronized(lock) { if (listener === l) listener = null }
    }

    private fun emit(value: UpdateState) {
        current = value
        val l = synchronized(lock) { listener }
        if (l != null) graph.main.post { l(value) }
    }

    fun check() {
        synchronized(lock) {
            if (busy) return
            busy = true
        }
        lastAvailable = null
        emit(UpdateState.Checking)
        graph.updateIo.execute {
            val next = try {
                val remote = fetchRemoteVersion()
                val (curName, curCode) = currentVersion()
                if (UpdateLogic.isNewer(remote, curName, curCode)) {
                    lastAvailable = remote
                    UpdateState.Available(remote.name)
                } else {
                    UpdateState.UpToDate(curName)
                }
            } catch (e: Exception) {
                UpdateState.Failed("Couldn't check for updates. Check your connection and try again.")
            }
            synchronized(lock) { busy = false }
            emit(next)
        }
    }

    fun retry() {
        val st = current
        if (st is UpdateState.Failed && st.canRetryDownload && lastAvailable != null) download()
        else check()
    }

    fun download() {
        val avail = lastAvailable
        if (avail == null) {
            emit(UpdateState.Failed("No update is selected. Check for updates again."))
            return
        }
        synchronized(lock) {
            if (busy) return
            busy = true
        }
        emit(UpdateState.Downloading(avail.name, 0))
        graph.updateIo.execute {
            var next: UpdateState
            var temp: File? = null
            try {
                val shaText = fetchText(AppInfo.SHA_URL)
                val expected = UpdateLogic.parseChecksum(shaText)
                    ?: throw IOException("No checksum published for this release")
                val dir = File(graph.appContext.cacheDir, "updates")
                if (!dir.exists() && !dir.mkdirs()) throw IOException("Couldn't create update folder")
                val safeVersion = avail.name.replace(Regex("[^0-9A-Za-z._-]"), "_")
                val target = File(dir, "DuckMail-$safeVersion.apk")
                val part = File(dir, target.name + ".part")
                temp = part
                if (part.exists()) part.delete()
                val conn = openConnection(AppInfo.APK_URL, 15_000, 30_000)
                try {
                    val code = conn.responseCode
                    if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
                    val total = conn.contentLengthLong
                    val md = MessageDigest.getInstance("SHA-256")
                    var lastPct = -1
                    var lastReported = -1
                    conn.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(16 * 1024)
                            var readTotal = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                md.update(buf, 0, n)
                                readTotal += n
                                if (total > 0) {
                                    val pct = ((readTotal * 100) / total).toInt().coerceIn(0, 99)
                                    if (pct != lastPct && (pct >= lastReported + 2 || lastReported < 0)) {
                                        lastPct = pct
                                        lastReported = pct
                                        emit(UpdateState.Downloading(avail.name, pct))
                                    }
                                }
                            }
                        }
                    }
                    val actual = md.digest().joinToString("") {
                        (it.toInt() and 0xFF).toString(16).padStart(2, '0')
                    }
                    if (!actual.equals(expected, ignoreCase = true)) {
                        part.delete()
                        throw IOException("Checksum mismatch")
                    }
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    temp = null
                    dir.listFiles()?.forEach { f -> if (f.isFile && f != target) f.delete() }
                    next = UpdateState.Ready(avail.name, target.absolutePath)
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                temp?.delete()
                val msg = when {
                    e.message == "Checksum mismatch" ->
                        "The downloaded file failed its SHA-256 checksum, so it was deleted. Try downloading again."
                    e.message?.contains("checksum", ignoreCase = true) == true ->
                        "No SHA-256 checksum was published for this update, so DuckMail won't install it."
                    else -> "Couldn't download the update. Check your connection and try again."
                }
                next = UpdateState.Failed(msg, canRetryDownload = true)
            }
            synchronized(lock) { busy = false }
            emit(next)
        }
    }

    fun install(context: Context): InstallResult {
        val ready = current as? UpdateState.Ready
            ?: return InstallResult.Failed("No downloaded update is ready to install.")
        val file = File(ready.path)
        if (!file.isFile) {
            return InstallResult.Failed("The downloaded update file is missing. Download it again.")
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            return try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                )
                context.startActivity(intent)
                InstallResult.NeedsPermission
            } catch (e: Exception) {
                InstallResult.Failed("Couldn't open the install-permission screen. Allow “Install unknown apps” for DuckMail in Android Settings.")
            }
        }
        val uri = Uri.parse("content://${context.packageName}.apkprovider/${file.name}")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("DuckMail update", uri)
        }
        return try {
            context.startActivity(intent)
            InstallResult.Started
        } catch (e: Exception) {
            InstallResult.Failed("Couldn't open the Android package installer.")
        }
    }

    private fun fetchRemoteVersion(): RemoteVersion {
        val text = fetchText(AppInfo.VERSION_URL)
        return UpdateLogic.parseVersionFile(text)
            ?: throw IOException("Invalid version file from GitHub")
    }

    @Suppress("DEPRECATION")
    private fun currentVersion(): Pair<String, Int> {
        return try {
            val pi = graph.appContext.packageManager.getPackageInfo(graph.appContext.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
            val name = pi.versionName?.takeIf { it.isNotBlank() } ?: AppInfo.VERSION
            name to code
        } catch (e: Exception) {
            AppInfo.VERSION to AppInfo.VERSION_CODE
        }
    }

    private fun fetchText(url: String): String {
        val conn = openConnection(url, 10_000, 15_000)
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val limit = 256 * 1024
            val sb = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(4096)
                var total = 0
                while (true) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > limit) throw IOException("Response too large")
                    sb.append(buf, 0, n)
                }
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(url: String, connectMs: Int, readMs: Int): HttpURLConnection =
        NetProxyConfig.connect(URL(url), NetProxyConfig.active()).apply {
            instanceFollowRedirects = true
            connectTimeout = connectMs
            readTimeout = readMs
            setRequestProperty("User-Agent", "DuckMail/${AppInfo.VERSION} (Android)")
            setRequestProperty("Accept", "*/*")
        }
}

/** Serves verified update APKs from app-private cache to Android's package installer. */
class ApkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment ?: throw FileNotFoundException("Missing update file")
        if (!UpdateLogic.validApkName(name)) throw FileNotFoundException("Invalid update file")
        val ctx = context ?: throw FileNotFoundException("No context")
        val base = File(ctx.cacheDir, "updates").canonicalFile
        val file = File(base, name).canonicalFile
        if (file.parentFile != base || !file.isFile) throw FileNotFoundException("Update file not found")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
