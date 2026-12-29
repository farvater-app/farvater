package app.farvater.vpn.data

import app.farvater.vpn.R
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import app.farvater.vpn.BuildConfig
import app.farvater.vpn.core.xray.XrayConfigBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class UpdateAsset(val url: String, val sha256: String, val size: Long = 0)

@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val published: String = "",
    val critical: Boolean = false,
    val notes: List<String> = emptyList(),
    val assets: Map<String, UpdateAsset> = emptyMap(),
    val applicationId: String = "",
) {
    internal fun isForApplication(expectedApplicationId: String): Boolean = applicationId == expectedApplicationId

    fun assetForDevice(): UpdateAsset? =
        Build.SUPPORTED_ABIS.firstNotNullOfOrNull { assets[it] } ?: assets["universal"]
}

internal data class UpdateSizeLimits(
    val manifestBytes: Long = 1024 * 1024,
    val apkBytes: Long = 256L * 1024 * 1024,
) {
    init {
        require(manifestBytes in 1L..(1024L * 1024))
        require(apkBytes in 1L..(256L * 1024 * 1024))
    }
}

class UpdateRepository internal constructor(
    private val context: Context,
    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build(),
    suppliedTunnelClient: OkHttpClient? = null,
    private val sizeLimits: UpdateSizeLimits = UpdateSizeLimits(),
) {
    private val sha256Format = Regex("[0-9a-fA-F]{64}")
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    private val tunnelClient by lazy {
        suppliedTunnelClient ?: baseClient.newBuilder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", XrayConfigBuilder.SOCKS_PORT)))
            .build()
    }

    private val manifestUrls: List<String>
        get() {
            val repo = BuildConfig.UPDATE_REPO
            return listOf(
                "https://github.com/$repo/releases/latest/download/farvater-update.json",
                "https://raw.githubusercontent.com/$repo/updates/farvater-update.json",
                "https://cdn.jsdelivr.net/gh/$repo@updates/farvater-update.json",
            )
        }

    suspend fun check(viaTunnel: Boolean): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        val clients = if (viaTunnel) listOf(tunnelClient, baseClient) else listOf(baseClient)
        var lastError: Throwable? = null
        for (client in clients) for (url in manifestUrls) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", "Farvater/${BuildConfig.VERSION_NAME}").build()
                val call = client.newCall(request)
                call.timeout().timeout(30, TimeUnit.SECONDS)
                call.execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    val body = response.body
                    if (body != null) {
                        checkSize(body.contentLength(), sizeLimits.manifestBytes)
                        if (body.source().request(sizeLimits.manifestBytes + 1)) {
                            throw IllegalStateException(context.localizedString(R.string.error_update_size))
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    val info = json.decodeFromString(UpdateInfo.serializer(), body?.string().orEmpty())
                    require(info.isForApplication(BuildConfig.APPLICATION_ID)) {
                        "Update manifest applicationId does not match this app"
                    }
                    return@withContext Result.success(info.takeIf { it.versionCode > BuildConfig.VERSION_CODE })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException(context.localizedString(R.string.error_no_mirrors)))
    }

    suspend fun download(info: UpdateInfo, viaTunnel: Boolean, onProgress: (Float) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            var target: File? = null
            try {
                if (!info.isForApplication(context.packageName)) error(context.localizedString(R.string.error_wrong_app))
                if (info.versionCode <= BuildConfig.VERSION_CODE) error(context.localizedString(R.string.error_wrong_version))
                val asset = info.assetForDevice() ?: error(context.localizedString(R.string.error_no_apk))
                val url = asset.url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null }
                    ?: error(context.localizedString(R.string.error_apk_https))
                if (!sha256Format.matches(asset.sha256)) error(context.localizedString(R.string.error_checksum))
                if (asset.size < 0) error(context.localizedString(R.string.error_update_size))
                checkSize(asset.size, sizeLimits.apkBytes)
                val file = File(dir, "farvater-${info.versionCode}.apk")
                target = file
                dir.listFiles()?.filter { it != file }?.forEach { it.delete() }
                val clients = if (viaTunnel) listOf(tunnelClient, baseClient) else listOf(baseClient)
                val request = Request.Builder().url(url).header("User-Agent", "Farvater/${BuildConfig.VERSION_NAME}").build()
                for ((index, client) in clients.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    check(!file.exists() || file.delete()) { context.localizedString(R.string.error_update_file) }
                    onProgress(0f)
                    val digest = try {
                        downloadFrom(client, request, file, asset, onProgress)
                    } catch (e: DownloadNetworkException) {
                        currentCoroutineContext().ensureActive()
                        if (index == clients.lastIndex) {
                            throw IllegalStateException(context.localizedString(R.string.error_update_download), e)
                        }
                        continue
                    }
                    val actual = digest.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
                    if (!actual.equals(asset.sha256, ignoreCase = true)) {
                        error(context.localizedString(R.string.error_checksum))
                    }
                    verifyApk(file, info)
                    currentCoroutineContext().ensureActive()
                    return@withContext Result.success(file)
                }
                error(context.localizedString(R.string.error_update_download))
            } catch (e: CancellationException) {
                target?.delete()
                throw e
            } catch (e: Exception) {
                target?.delete()
                Result.failure(e)
            }
        }

    private suspend fun downloadFrom(
        client: OkHttpClient,
        request: Request,
        target: File,
        asset: UpdateAsset,
        onProgress: (Float) -> Unit,
    ): ByteArray = coroutineScope {
        val call = client.newCall(request)
        val cancellation = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            networkRead { call.execute() }.use { response ->
                if (!response.isSuccessful) throw DownloadNetworkException(IOException("HTTP ${response.code}"))
                val body = response.body ?: throw DownloadNetworkException(IOException("Empty response"))
                checkSize(body.contentLength(), sizeLimits.apkBytes)
                val total = body.contentLength().takeIf { it > 0 } ?: asset.size
                var read = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = networkRead { input.read(buffer) }
                            if (n < 0) break
                            checkSize(n.toLong(), sizeLimits.apkBytes - read)
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            read += n
                            if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            digest.digest()
        } finally {
            cancellation.cancel()
        }
    }

    private class DownloadNetworkException(cause: IOException) : IOException(cause)

    private fun checkSize(bytes: Long, limit: Long) {
        check(bytes <= limit) { context.localizedString(R.string.error_update_size) }
    }

    private inline fun <T> networkRead(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw DownloadNetworkException(e)
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(apk: File, info: UpdateInfo) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: error(context.localizedString(R.string.error_not_apk))
        if (archive.packageName != context.packageName) error(context.localizedString(R.string.error_wrong_app))
        if (PackageInfoCompat.getLongVersionCode(archive) != info.versionCode.toLong()) error(context.localizedString(R.string.error_wrong_version))
        val installed = pm.getPackageInfo(context.packageName, flags)
        val expected = signers(installed)
        if (expected.isEmpty() || signers(archive) != expected) error(context.localizedString(R.string.error_wrong_signer))
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: info.signatures
        } else {
            info.signatures
        }
        val sha = MessageDigest.getInstance("SHA-256")
        return signatures.orEmpty().map { sig -> sha.digest(sig.toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) } }.toSet()
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
