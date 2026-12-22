package com.arbdevai.svip

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256Digest: String?
)

/**
 * In-app update SVIP dari GitHub Releases Sahalarbani/svip.
 * Unduh streaming ke file .part, verifikasi package/version/signature/
 * digest, lalu install via FileProvider.
 */
object UpdateManager {

    private const val TAG = "SVIPUpdate"

    private const val RELEASES_API =
        "https://api.github.com/repos/Sahalarbani/svip/releases/latest"

    /**
     * Prefix asset versi ini. Gecko memilih ABI dari
     * Build.SUPPORTED_ABIS perangkat (arm64 didahulukan), Lite
     * universal tanpa native lib. Asset versi/ABI lain tidak
     * pernah diambil.
     */
    fun assetPrefix(): String = assetPrefixes().first()

    /**
     * Semua prefix yang dikenali versi ini. Gecko menerima pola baru
     * "SVIPGecko-" DAN pola lama "SVIP-Gecko-" (v1.2.0): nama asset
     * berubah antar rilis pernah membuat popup update tidak pernah
     * muncul karena prefix tidak cocok.
     */
    fun assetPrefixes(): List<String> {
        val base = BuildConfig.UPDATE_ASSET_PREFIX
        if (!base.contains("Gecko")) return listOf(base)
        val abi = Build.SUPPORTED_ABIS.firstOrNull {
            it == "arm64-v8a" || it == "armeabi-v7a"
        } ?: "arm64-v8a"
        return listOf("SVIPGecko-$abi-", "SVIP-Gecko-$abi-")
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun checkLatest(): UpdateInfo? {
        val request = Request.Builder()
            .url(RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "SVIP/" + BuildConfig.VERSION_NAME)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "cek update gagal: HTTP " + response.code)
                return null
            }
            val body = response.body?.string() ?: run {
                Log.w(TAG, "cek update gagal: body kosong")
                return null
            }
            val json = JSONObject(body)
            // Tag bisa "v1.1.2" atau "1.1.2"; ambil bagian numeriknya.
            val tag = json.optString("tag_name").trim()
                .removePrefix("v").removePrefix("V")
                .takeWhile { it.isDigit() || it == '.' }
                .trim('.')
            val assets = json.optJSONArray("assets") ?: run {
                Log.w(TAG, "cek update gagal: tidak ada assets, tag=" + tag)
                return null
            }
            // Hanya asset versi ini (Lite/Gecko terpisah tegas):
            // prefix dari BuildConfig, versi diparse dari nama asset,
            // bukan tag rilis gabungan.
            var best: UpdateInfo? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                val prefix = assetPrefixes().firstOrNull {
                    name.startsWith(it, ignoreCase = true)
                } ?: continue
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = asset.optString("browser_download_url")
                if (url.isBlank()) continue
                val assetVersion = name
                    .substring(prefix.length)
                    .removeSuffix(".apk")
                    .removePrefix("v").removePrefix("V")
                    .takeWhile { it.isDigit() || it == '.' }
                    .trim('.')
                if (assetVersion.isBlank()) continue
                if (!isNewer(assetVersion, BuildConfig.VERSION_NAME)) continue
                if (best != null && !isNewer(assetVersion, best.versionName)) continue
                val digest = asset.optString("digest")
                    .removePrefix("sha256:")
                    .ifBlank { null }
                best = UpdateInfo(
                    versionName = assetVersion,
                    downloadUrl = url,
                    sizeBytes = asset.optLong("size", 0L),
                    sha256Digest = digest
                )
            }
            Log.i(
                TAG,
                "cek update: lokal=" + BuildConfig.VERSION_NAME +
                    " tag=" + tag + " hasil=" +
                    (best?.versionName ?: "tidak ada yang lebih baru")
            )
            return best
        }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val l = local.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    private fun updateDir(context: Context): File {
        return File(context.cacheDir, "updates").apply { mkdirs() }
    }

    fun cleanOldApks(context: Context) {
        updateDir(context).listFiles()?.forEach { file ->
            if (file.name.endsWith(".apk") || file.name.endsWith(".part")) {
                file.delete()
            }
        }
    }

    fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): File? {
        cleanOldApks(context)
        val partFile = File(updateDir(context), "${assetPrefix()}v${info.versionName}.apk.part")
        val apkFile = File(updateDir(context), "${assetPrefix()}v${info.versionName}.apk")
        val request = Request.Builder().url(info.downloadUrl).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                val total = if (info.sizeBytes > 0) info.sizeBytes else body.contentLength()
                var downloaded = 0L
                body.byteStream().use { input ->
                    partFile.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress(((downloaded * 100) / total).toInt())
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            partFile.delete()
            return null
        }
        if (!isApkValid(context, partFile, info)) {
            partFile.delete()
            return null
        }
        if (!partFile.renameTo(apkFile)) {
            partFile.delete()
            return null
        }
        return apkFile
    }

    fun isApkValid(context: Context, apkFile: File, info: UpdateInfo): Boolean {
        if (!apkFile.exists() || apkFile.length() < 500_000L) return false
        if (info.sizeBytes > 0 && apkFile.length() != info.sizeBytes) return false
        if (info.sha256Digest != null) {
            val digest = MessageDigest.getInstance("SHA-256")
            apkFile.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hex.equals(info.sha256Digest, ignoreCase = true)) return false
        }
        return try {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES or
                PackageManager.GET_ACTIVITIES
            val archive = context.packageManager
                .getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
            if (archive.packageName != context.packageName) return false
            if (archive.longVersionCode <= BuildConfig.VERSION_CODE) return false
            val archiveCerts = archive.signingInfo?.apkContentsSigners
                ?.map { it.toCharsString() }?.toSet().orEmpty()
            val installed = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val installedCerts = installed.signingInfo?.apkContentsSigners
                ?.map { it.toCharsString() }?.toSet().orEmpty()
            archiveCerts.isNotEmpty() && archiveCerts == installedCerts
        } catch (e: Exception) {
            false
        }
    }

    fun install(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(settingsIntent)
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        context.startActivity(installIntent)
    }
}
