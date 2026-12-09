package dev.margbug.mydouyin.data

import dev.margbug.mydouyin.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

internal const val PROJECT_URL = "https://github.com/catmint163/MyDouyin-Android-Tablet"

internal sealed interface UpdateStatus {
    data object Checking : UpdateStatus
    data object Current : UpdateStatus
    data class Unavailable(val message: String) : UpdateStatus
    data class Available(val tag: String, val releaseUrl: String, val changes: List<String>) : UpdateStatus
}

internal object GitHubUpdates {
    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(): UpdateStatus = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/catmint163/MyDouyin-Android-Tablet/releases?per_page=30")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MyDouyin-Android/${BuildConfig.VERSION_NAME}")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> UpdateStatus.Unavailable("未找到公开的 GitHub 发布")
                    403, 429 -> UpdateStatus.Unavailable("GitHub 暂时限制检查，请稍后重试")
                    200 -> findUpdate(response.body?.string().orEmpty(), BuildConfig.VERSION_NAME, apkName())
                    else -> UpdateStatus.Unavailable("GitHub 暂时无法检查更新")
                }
            }
        } catch (_: IOException) {
            UpdateStatus.Unavailable("无法连接 GitHub，请稍后重试")
        } catch (_: IllegalArgumentException) {
            UpdateStatus.Unavailable("无法读取 GitHub 发布信息")
        }
    }

    internal fun findUpdate(body: String, installedVersion: String, apkName: String): UpdateStatus {
        val installed = Version.parse(installedVersion) ?: return UpdateStatus.Unavailable("无法识别当前版本")
        val latest = json.decodeFromString<List<Release>>(body).asSequence()
            .filter { !it.draft && it.assets.any { asset -> asset.name == apkName && asset.state == "uploaded" } }
            .mapNotNull { release ->
                val version = Version.parse(release.tag) ?: return@mapNotNull null
                version to release
            }
            .maxByOrNull { it.first }
            ?: return UpdateStatus.Unavailable("暂无适用的 APK 发布")

        return if (latest.first > installed) {
            val release = latest.second
            UpdateStatus.Available(release.tag, "$PROJECT_URL/releases/tag/${release.tag}", summarize(release.body.orEmpty()))
        } else {
            UpdateStatus.Current
        }
    }

    private fun summarize(body: String): List<String> =
        body.lineSequence().map(String::trim)
            .filterNot { it.isBlank() || it.startsWith("#") || it.startsWith("<!--") ||
                it.startsWith("**Full Changelog**", ignoreCase = true) || it.startsWith("![") }
            .map { it.replace(Regex("^([-*+] |\\d+\\. )"), "")
                .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .replace("**", "").replace("`", "").trim() }
            .filterNot { it.startsWith("https://") || it.startsWith("http://") }
            .filter { it.any(Char::isLetterOrDigit) }
            .distinct().take(4)
            .map { if (it.length > 110) it.take(109).trimEnd() + "…" else it }.toList()

    private fun apkName(): String = when {
        BuildConfig.APPLICATION_ID.endsWith(".tabletpreview") -> "MyDouyin-Tablet-Preview.apk"
        BuildConfig.DEBUG -> "MyDouyin-Android-arm64-debug.apk"
        else -> "MyDouyin-Android-arm64-release.apk"
    }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean = false,
        val body: String? = null,
        val assets: List<Asset> = emptyList()
    )

    @Serializable
    private data class Asset(val name: String, val state: String)

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

        companion object {
            private val pattern = Regex("v?([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:[-+][0-9A-Za-z.-]+)?")

            fun parse(value: String): Version? {
                val match = pattern.matchEntire(value) ?: return null
                val major = match.groupValues[1].toIntOrNull() ?: return null
                val minor = match.groupValues[2].toIntOrNull() ?: return null
                val patch = match.groupValues[3].toIntOrNull() ?: return null
                return Version(major, minor, patch)
            }
        }
    }
}
