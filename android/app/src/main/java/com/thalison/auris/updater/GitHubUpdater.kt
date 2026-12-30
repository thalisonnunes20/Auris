package com.thalison.auris.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.thalison.auris.BuildConfig
import com.thalison.auris.data.model.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

sealed class UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class NoReleaseYet(val message: String) : UpdateCheckResult()
}

class GitHubUpdater(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun checkForUpdate(): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl =
                "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Auris-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            val apiOutcome = okHttpClient.newCall(req).execute().use { resp ->
                when (resp.code) {
                    404 -> return@runCatching UpdateCheckResult.NoReleaseYet(
                        "No release published yet in ${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}."
                    )
                    403, 429 -> return@use null // Rate-limited (common on VPN/CGNAT) -> fallback to web
                    !in 200..299 -> throw IOException("GitHub Releases check failed (HTTP ${resp.code})")
                    else -> {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        parseApiRelease(json)
                    }
                }
            }

            apiOutcome ?: checkViaWebFallback()
        }
    }

    private fun parseApiRelease(json: JSONObject): UpdateCheckResult {
        val tagName = json.optString("tag_name", "").trim()
        val remoteVersion = tagName.removePrefix("v").removePrefix("V")
        val localVersion = BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")

        if (remoteVersion.isBlank() || compareSemver(remoteVersion, localVersion) <= 0) {
            return UpdateCheckResult.UpToDate
        }

        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apkUrl = ""
        var apkSize = 0L
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.optString("browser_download_url", "")
                apkSize = asset.optLong("size", 0L)
                break
            }
        }
        if (apkUrl.isBlank()) {
            return UpdateCheckResult.NoReleaseYet(
                "Release $tagName found, but no .apk asset is attached."
            )
        }

        return UpdateCheckResult.Available(
            UpdateInfo(
                tagName = tagName,
                versionName = remoteVersion,
                releaseNotes = json.optString("body", ""),
                apkUrl = apkUrl,
                apkSizeBytes = apkSize,
                htmlUrl = json.optString("html_url", ""),
            )
        )
    }

    /**
     * Web fallback when api.github.com returns 403/429 (common when using a VPN).
     * Avoids API rate limits completely by reading the release redirect and expanded assets HTML.
     */
    private fun checkViaWebFallback(): UpdateCheckResult {
        val webLatestUrl =
            "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
        val req = Request.Builder()
            .url(webLatestUrl)
            .header("User-Agent", "Mozilla/5.0 (Android) Auris/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        val finalUrl = okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) {
                return UpdateCheckResult.NoReleaseYet(
                    "No release published yet in ${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}."
                )
            }
            resp.request.url.toString()
        }

        if (!finalUrl.contains("/releases/tag/")) {
            return UpdateCheckResult.NoReleaseYet(
                "No release published yet in ${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}."
            )
        }

        val tagName = finalUrl.substringAfter("/releases/tag/")
            .substringBefore("?")
            .substringBefore("#")
            .trim()
        val remoteVersion = tagName.removePrefix("v").removePrefix("V")
        val localVersion = BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")

        if (remoteVersion.isBlank() || compareSemver(remoteVersion, localVersion) <= 0) {
            return UpdateCheckResult.UpToDate
        }

        val assetsUrl =
            "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/expanded_assets/$tagName"
        val assetsReq = Request.Builder()
            .url(assetsUrl)
            .header("User-Agent", "Mozilla/5.0 (Android) Auris/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        val apkPath = okHttpClient.newCall(assetsReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Failed to fetch release assets (HTTP ${resp.code})")
            }
            val html = resp.body?.string().orEmpty()
            APK_HREF_REGEX.find(html)?.groupValues?.getOrNull(1)
        }

        if (apkPath.isNullOrBlank()) {
            return UpdateCheckResult.NoReleaseYet(
                "Release $tagName found, but no .apk asset is attached."
            )
        }

        val apkUrl = if (apkPath.startsWith("http")) apkPath else "https://github.com$apkPath"
        return UpdateCheckResult.Available(
            UpdateInfo(
                tagName = tagName,
                versionName = remoteVersion,
                releaseNotes = "",
                apkUrl = apkUrl,
                apkSizeBytes = 0L,
                htmlUrl = finalUrl,
            )
        )
    }

    suspend fun downloadAndPrepareInstall(
        context: Context,
        updateInfo: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
            val apkFile = File(updatesDir, "auris-${updateInfo.versionName}.apk")

            val req = Request.Builder()
                .url(updateInfo.apkUrl)
                .header("User-Agent", "Auris-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Failed to download APK (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IOException("Empty APK response")
                val total = if (body.contentLength() > 0) body.contentLength() else updateInfo.apkSizeBytes
                apkFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        var lastEmit = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            out.write(buf, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 100L && total > 0L) {
                                lastEmit = now
                                onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        out.flush()
                    }
                }
            }
            onProgress(1f)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }
    }

    fun launchInstaller(context: Context, apkUri: Uri): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun compareSemver(a: String, b: String): Int {
        val partsA = a.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = b.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    companion object {
        private val APK_HREF_REGEX = Regex("""href="([^"]+\.apk)"""", RegexOption.IGNORE_CASE)
    }
}
