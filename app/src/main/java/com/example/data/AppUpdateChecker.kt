package com.example.data

import android.content.Context
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class AppUpdateCheckState {
    data object Idle : AppUpdateCheckState()
    data object Checking : AppUpdateCheckState()
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestVersionName: String,
        val latestVersionCode: Int,
        val releaseNotes: String,
        val repoWebUrl: String
    ) : AppUpdateCheckState()

    data class UpdateAvailable(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestVersionName: String,
        val latestVersionCode: Int,
        val releaseNotes: String,
        val releasedAt: String,
        val repoWebUrl: String
    ) : AppUpdateCheckState()

    data class Error(val message: String) : AppUpdateCheckState()
}

object AppUpdateChecker {
    private const val PREFS_NAME = "bsquare_update_prefs"
    private const val KEY_GITHUB_REPO_URL = "github_repo_url"

    private val GITHUB_ROOT_REGEX =
        Regex("^https://github\\.com/([^/]+)/([^/]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE)
    private val GITHUB_BRANCH_REGEX =
        Regex("^https://github\\.com/([^/]+)/([^/]+)/tree/([^/]+)/?$", RegexOption.IGNORE_CASE)

    fun getSavedRepoUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_GITHUB_REPO_URL, "").orEmpty().trim()
    }

    fun saveRepoUrl(context: Context, rawUrl: String): String {
        val cleaned = rawUrl.trim()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_GITHUB_REPO_URL, cleaned).apply()
        return cleaned
    }

    /**
     * Converts a GitHub repo URL (e.g. https://github.com/user/repo) into a read-only HTTPS
     * raw manifest URL for app-release.json plus a safe browser URL for viewing releases.
     */
    fun resolveEndpoints(rawInput: String): Pair<String, String>? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://", ignoreCase = true)) return null

        GITHUB_ROOT_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2]
            val rawJson = "https://raw.githubusercontent.com/$owner/$repo/main/app-release.json"
            val webUrl = "https://github.com/$owner/$repo"
            return rawJson to webUrl
        }

        GITHUB_BRANCH_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2]
            val branch = m.groupValues[3]
            val rawJson = "https://raw.githubusercontent.com/$owner/$repo/$branch/app-release.json"
            val webUrl = "https://github.com/$owner/$repo/tree/$branch"
            return rawJson to webUrl
        }

        if (trimmed.startsWith("https://", ignoreCase = true) && trimmed.endsWith(".json", ignoreCase = true)) {
            return trimmed to trimmed
        }

        return null
    }

    suspend fun checkForUpdate(rawRepoUrl: String): AppUpdateCheckState = withContext(Dispatchers.IO) {
        val trimmed = rawRepoUrl.trim()
        if (trimmed.isEmpty()) {
            return@withContext AppUpdateCheckState.Error(
                "Enter your public GitHub repository URL (e.g. https://github.com/user/repo) to check for newer releases."
            )
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            return@withContext AppUpdateCheckState.Error(
                "Insecure HTTP URLs are blocked. Please use an HTTPS GitHub URL."
            )
        }

        val endpoints = resolveEndpoints(trimmed)
            ?: return@withContext AppUpdateCheckState.Error(
                "Enter a valid GitHub repository URL (https://github.com/owner/repo) or HTTPS app-release.json URL."
            )

        val (manifestUrl, repoWebUrl) = endpoints
        var conn: HttpURLConnection? = null
        try {
            val url = URL(manifestUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
            }

            val code = conn.responseCode
            if (code == 404) {
                return@withContext AppUpdateCheckState.Error(
                    "Release file not found (HTTP 404). Make sure your GitHub repository is Public and pushed to the main branch."
                )
            }
            if (code !in 200..299) {
                return@withContext AppUpdateCheckState.Error(
                    "GitHub returned HTTP $code while checking for updates."
                )
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val latestName = json.optString("versionName", "").trim()
            val latestCode = json.optInt("versionCode", 0)
            val releaseNotes = json.optString("releaseNotes", "").trim()
            val releasedAt = json.optString("releasedAt", "").trim()

            if (latestName.isEmpty() || latestCode <= 0) {
                return@withContext AppUpdateCheckState.Error(
                    "Release manifest is missing version details."
                )
            }

            val currentName = BuildConfig.VERSION_NAME
            val currentCode = BuildConfig.VERSION_CODE

            if (latestCode > currentCode) {
                AppUpdateCheckState.UpdateAvailable(
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    latestVersionName = latestName,
                    latestVersionCode = latestCode,
                    releaseNotes = releaseNotes,
                    releasedAt = releasedAt,
                    repoWebUrl = repoWebUrl
                )
            } else {
                AppUpdateCheckState.UpToDate(
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    latestVersionName = latestName,
                    latestVersionCode = latestCode,
                    releaseNotes = releaseNotes,
                    repoWebUrl = repoWebUrl
                )
            }
        } catch (e: Exception) {
            AppUpdateCheckState.Error(
                e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Could not reach GitHub. Check your internet connection and try again."
            )
        } finally {
            conn?.disconnect()
        }
    }
}
