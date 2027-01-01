package com.bravetv.companion.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.bravetv.companion.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class InstalledBraveInfo(
    val isInstalled: Boolean,
    val versionName: String?,
    val coreVersion: String?,
    val versionCode: Long?
)

data class BraveReleaseInfo(
    val tagName: String,
    val coreVersion: String,
    val releaseName: String,
    val publishedAt: String,
    val releaseNotesUrl: String,
    val selectedAsset: ReleaseAsset,
    val detectedAbis: List<String>
)

data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val percent: Int
)

object BraveUpdaterRepository {
    const val BRAVE_PACKAGE = "com.brave.browser"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/brave/brave-browser/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/brave/brave-browser/releases?per_page=30"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getDeviceAbis(): List<String> = Build.SUPPORTED_ABIS.toList()

    fun getInstalledBraveInfo(context: Context): InstalledBraveInfo {
        val pm = context.packageManager
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(BRAVE_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(BRAVE_PACKAGE, 0)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledBraveInfo(
                isInstalled = true,
                versionName = info.versionName,
                coreVersion = VersionComparator.extractCoreVersion(info.versionName),
                versionCode = versionCode
            )
        } catch (_: PackageManager.NameNotFoundException) {
            InstalledBraveInfo(
                isInstalled = false,
                versionName = null,
                coreVersion = null,
                versionCode = null
            )
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    /**
     * Fetches the latest official Brave Stable release from GitHub Releases and selects
     * the exact APK matching this device's CPU ABI.
     */
    suspend fun fetchLatestStableRelease(
        supportedAbis: List<String> = getDeviceAbis()
    ): BraveReleaseInfo = withContext(Dispatchers.IO) {
        // 1. Try /releases/latest first (GitHub pins this to the newest official Stable Release)
        val latestObj = fetchJsonObject(LATEST_RELEASE_API)
        parseReleaseObject(latestObj, supportedAbis)?.let { return@withContext it }

        // 2. Fallback: scan recent releases for the newest official "Release v..." with Android APKs
        val listArr = fetchJsonArray(RELEASES_LIST_API)
        for (i in 0 until listArr.length()) {
            val obj = listArr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "")
            val isDraft = obj.optBoolean("draft", false)
            val isPre = obj.optBoolean("prerelease", false)
            if (!isDraft && !isPre && name.startsWith("Release ", ignoreCase = true)) {
                parseReleaseObject(obj, supportedAbis)?.let { return@withContext it }
            }
        }
        throw IOException("在 Brave 官方 GitHub 找不到適用於此裝置 (${supportedAbis.joinToString()}) 的 APK 檔案")
    }

    suspend fun downloadApk(
        context: Context,
        release: BraveReleaseInfo,
        onProgress: (DownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean old APKs to save TV storage space
        updatesDir.listFiles()?.forEach { oldFile ->
            if (oldFile.isFile) oldFile.delete()
        }

        val safeTag = release.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(updatesDir, "brave_${safeTag}_${release.selectedAsset.name}")
        val partFile = File(updatesDir, "${targetFile.name}.part")

        val request = Request.Builder()
            .url(release.selectedAsset.downloadUrl)
            .header("User-Agent", "BraveTV-Companion/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("下載失敗 (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("伺服器未回傳檔案內容")
            val totalBytes = body.contentLength().takeIf { it > 0 } ?: release.selectedAsset.sizeBytes
            var downloadedBytes = 0L
            var lastReportedPercent = -1

            try {
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            val percent = if (totalBytes > 0) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (percent != lastReportedPercent || downloadedBytes == totalBytes) {
                                lastReportedPercent = percent
                                onProgress(DownloadProgress(downloadedBytes, totalBytes, percent))
                            }
                        }
                        output.flush()
                    }
                }
                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                targetFile
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                throw e
            }
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun launchBrave(context: Context, url: String? = null): Boolean {
        val pm = context.packageManager
        return try {
            val intent = if (!url.isNullOrBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(BRAVE_PACKAGE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                pm.getLaunchIntentForPackage(BRAVE_PACKAGE)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (intent != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun fetchJsonObject(url: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "BraveTV-Companion/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val hint = if (resp.code == 403) "（GitHub API 暫時限流，請稍後再試）" else ""
                throw IOException("檢查更新失敗 HTTP ${resp.code}$hint")
            }
            val text = resp.body?.string() ?: throw IOException("GitHub 回傳空白內容")
            return JSONObject(text)
        }
    }

    private fun fetchJsonArray(url: String): JSONArray {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "BraveTV-Companion/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("無法讀取 Brave 發布清單 HTTP ${resp.code}")
            }
            val text = resp.body?.string() ?: throw IOException("GitHub 回傳空白清單")
            return JSONArray(text)
        }
    }

    private fun parseReleaseObject(
        obj: JSONObject,
        supportedAbis: List<String>
    ): BraveReleaseInfo? {
        val tagName = obj.optString("tag_name", "")
        val releaseName = obj.optString("name", tagName).trim()
        val publishedAt = obj.optString("published_at", "")
        val htmlUrl = obj.optString("html_url", "https://github.com/brave/brave-browser/releases/latest")
        val assetsArr = obj.optJSONArray("assets") ?: return null

        val assets = buildList {
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val dlUrl = a.optString("browser_download_url", "")
                val size = a.optLong("size", 0L)
                if (name.isNotBlank() && dlUrl.isNotBlank()) {
                    add(ReleaseAsset(name = name, downloadUrl = dlUrl, sizeBytes = size))
                }
            }
        }

        val bestAsset = VersionComparator.selectBestApkAsset(supportedAbis, assets) ?: return null
        val coreVersion = VersionComparator.extractCoreVersion(tagName)
            ?: VersionComparator.extractCoreVersion(releaseName)
            ?: tagName.removePrefix("v")

        return BraveReleaseInfo(
            tagName = tagName,
            coreVersion = coreVersion,
            releaseName = releaseName,
            publishedAt = publishedAt,
            releaseNotesUrl = htmlUrl,
            selectedAsset = bestAsset,
            detectedAbis = supportedAbis
        )
    }
}
