package com.xlhoube.workinglate.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GitHubReleaseAsset(
  val name: String = "",
  @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

@Serializable
data class GitHubReleaseDto(
  @SerialName("tag_name") val tagName: String = "",
  val name: String = "",
  val body: String = "",
  @SerialName("html_url") val htmlUrl: String = "",
  val assets: List<GitHubReleaseAsset> = emptyList(),
)

data class AppUpdateInfo(
  val versionTag: String,
  val title: String,
  val changelog: String,
  val downloadUrl: String,
)

object UpdateChecker {
  private const val LATEST_RELEASE_API_URL =
    "https://api.github.com/repos/Xlhoube/working-late/releases/latest"
  private const val LATEST_RELEASE_WEB_URL =
    "https://github.com/Xlhoube/working-late/releases/latest"

  private val json = Json { ignoreUnknownKeys = true }

  suspend fun checkForUpdate(currentVersion: String): AppUpdateInfo? = withContext(Dispatchers.IO) {
    checkViaApi(currentVersion) ?: checkViaWebRedirect(currentVersion)
  }

  private fun checkViaApi(currentVersion: String): AppUpdateInfo? = runCatching {
    val conn = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 6000
      readTimeout = 6000
      setRequestProperty("Accept", "application/vnd.github+json")
      setRequestProperty("User-Agent", "WorkingLate-Android")
    }
    try {
      if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
      val body = conn.inputStream.bufferedReader().use { it.readText() }
      parseUpdateIfNewer(body, currentVersion)
    } finally {
      conn.disconnect()
    }
  }.getOrNull()

  private fun checkViaWebRedirect(currentVersion: String): AppUpdateInfo? = runCatching {
    val conn = (URL(LATEST_RELEASE_WEB_URL).openConnection() as HttpURLConnection).apply {
      requestMethod = "HEAD"
      instanceFollowRedirects = false
      connectTimeout = 6000
      readTimeout = 6000
      setRequestProperty("User-Agent", "WorkingLate-Android")
    }
    try {
      val location = conn.getHeaderField("Location") ?: return@runCatching null
      val tag = location.substringAfterLast("/tag/", "").trim()
      if (tag.isBlank() || !isNewerVersion(tag, currentVersion)) return@runCatching null
      AppUpdateInfo(
        versionTag = tag,
        title = tag,
        changelog = "Nova versão $tag disponível no GitHub.",
        downloadUrl = "https://github.com/Xlhoube/working-late/releases/download/$tag/working-late-$tag.apk",
      )
    } finally {
      conn.disconnect()
    }
  }.getOrNull()

  suspend fun downloadApk(
    context: Context,
    downloadUrl: String,
    versionTag: String,
  ): File? = withContext(Dispatchers.IO) {
    if (!downloadUrl.endsWith(".apk", ignoreCase = true)) return@withContext null
    runCatching {
      val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
      val safeTag = versionTag.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val outFile = File(updatesDir, "working-late-$safeTag.apk")

      val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        instanceFollowRedirects = true
        connectTimeout = 10000
        readTimeout = 30000
        setRequestProperty("User-Agent", "WorkingLate-Android")
      }
      try {
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
        conn.inputStream.use { input ->
          outFile.outputStream().use { output ->
            input.copyTo(output)
          }
        }
        outFile
      } finally {
        conn.disconnect()
      }
    }.getOrNull()
  }

  internal fun parseUpdateIfNewer(rawJson: String, currentVersion: String): AppUpdateInfo? {
    val dto = json.decodeFromString<GitHubReleaseDto>(rawJson)
    if (dto.tagName.isBlank()) return null
    if (!isNewerVersion(remoteTag = dto.tagName, currentVersion = currentVersion)) return null

    val apkUrl = dto.assets
      .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank() }
      ?.browserDownloadUrl
      ?: dto.htmlUrl

    val notes = dto.body.trim().ifBlank { "Nova versão disponível." }
    val title = dto.name.trim().ifBlank { dto.tagName }

    return AppUpdateInfo(
      versionTag = dto.tagName,
      title = title,
      changelog = notes,
      downloadUrl = apkUrl,
    )
  }

  internal fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
    val remoteParts = parseVersionParts(remoteTag)
    val currentParts = parseVersionParts(currentVersion)
    val maxLen = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until maxLen) {
      val r = remoteParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (r != c) return r > c
    }
    return false
  }

  private fun parseVersionParts(version: String): List<Int> {
    return version
      .trim()
      .removePrefix("v")
      .removePrefix("V")
      .substringBefore('-')
      .split('.')
      .map { it.toIntOrNull() ?: 0 }
  }
}
