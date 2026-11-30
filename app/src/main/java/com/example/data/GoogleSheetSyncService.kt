package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Internal configuration for automatic Google Sheet live synchronization.
 *
 * How to connect your Google Sheet:
 * 1. In Google Sheets, either click Share -> "Anyone with the link (Viewer)"
 *    OR click File -> Share -> Publish to web -> CSV.
 * 2. Set `GOOGLE_SHEET_URL` in the AI Studio Secrets panel (recommended),
 *    or paste your Google Sheet link into [FALLBACK_SHEET_URL] below.
 *
 * The app automatically checks for changes on launch, when returning to the app,
 * when internet reconnects, and periodically while open — without showing any
 * sheet link or internal data controls to end users.
 */
object GoogleSheetSyncConfig {

    /**
     * Optional fallback Google Sheet URL if not provided via AI Studio Secrets (.env).
     * Accepts standard share links, published web links, or direct CSV export URLs.
     */
    const val FALLBACK_SHEET_URL: String = ""

    /** Periodic background refresh interval while the app is in the foreground (60 seconds). */
    const val AUTO_SYNC_INTERVAL_MS: Long = 60_000L

    /** Minimum gap between non-forced automatic checks (15 seconds). */
    const val MIN_SYNC_COOLDOWN_MS: Long = 15_000L

    fun activeSheetUrl(): String {
        val fromSecrets = BuildConfig.GOOGLE_SHEET_URL.trim()
        if (fromSecrets.isNotEmpty() && !fromSecrets.equals("YOUR_GOOGLE_SHEET_URL", ignoreCase = true)) {
            return fromSecrets
        }
        return FALLBACK_SHEET_URL.trim()
    }

    /**
     * Supports either a single Google Sheet URL or multiple tab URLs separated by commas or newlines
     * (for example, one tab for 2026 and another tab for 2027).
     */
    fun activeSheetUrls(): List<String> {
        return activeSheetUrl()
            .split(",", "\n", ";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
}

/**
 * Fetches live CSV data from any supported Google Sheets URL with automatic
 * redirect handling, cache-busting, and HTML-login-page protection.
 */
object GoogleSheetSyncService {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_CSV_BYTES = 5 * 1024 * 1024 // 5 MB safety ceiling

    private val publishedSheetRegex = Regex(
        """https?://docs\.google\.com/spreadsheets/d/e/([a-zA-Z0-9_-]+)(/[^?#]*)?(\?[^#]*)?(#.*)?""",
        RegexOption.IGNORE_CASE
    )
    private val standardSheetRegex = Regex(
        """https?://docs\.google\.com/spreadsheets/d/([a-zA-Z0-9_-]+)(/[^?#]*)?(\?[^#]*)?(#.*)?""",
        RegexOption.IGNORE_CASE
    )
    private val gidRegex = Regex("""(?:[?&#]|^)gid=(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * Converts any Google Sheets share link, published link, or direct CSV URL
     * into a live CSV download endpoint. Returns null if the URL is blank or invalid.
     */
    fun normalizeToCsvUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null

        val secureUrl = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            else -> return null
        }

        // Case 1: Published-to-web Google Sheet (/spreadsheets/d/e/<PUB_ID>/pub or /pubhtml)
        val publishedMatch = publishedSheetRegex.matchEntire(secureUrl)
        if (publishedMatch != null) {
            val pubId = publishedMatch.groupValues[1]
            val gid = extractGid(secureUrl)
            return buildString {
                append("https://docs.google.com/spreadsheets/d/e/")
                append(pubId)
                append("/pub?output=csv")
                if (gid != null) {
                    append("&gid=").append(gid).append("&single=true")
                }
            }
        }

        // Case 2: Standard Google Sheet link (/spreadsheets/d/<SHEET_ID>/...)
        val standardMatch = standardSheetRegex.matchEntire(secureUrl)
        if (standardMatch != null) {
            val sheetId = standardMatch.groupValues[1]
            // Preserve /gviz/tq CSV endpoint if explicitly provided
            if (secureUrl.contains("/gviz/tq", ignoreCase = true)) {
                return if (secureUrl.contains("out:csv", ignoreCase = true)) {
                    secureUrl
                } else {
                    val separator = if (secureUrl.contains("?")) "&" else "?"
                    "${secureUrl}${separator}tqx=out:csv"
                }
            }
            val gid = extractGid(secureUrl)
            return buildString {
                append("https://docs.google.com/spreadsheets/d/")
                append(sheetId)
                append("/export?format=csv")
                if (gid != null) {
                    append("&gid=").append(gid)
                }
            }
        }

        // Case 3: Any other direct HTTPS CSV endpoint
        return secureUrl
    }

    internal fun extractGid(url: String): String? {
        return gidRegex.find(url)?.groupValues?.getOrNull(1)
    }

    internal fun appendCacheBuster(url: String, timestampMs: Long = System.currentTimeMillis()): String {
        val separator = if (url.contains("?")) "&" else "?"
        return "${url}${separator}_ts=$timestampMs"
    }

    fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    /**
     * Downloads the latest CSV text from the configured Google Sheet URL.
     * Follows HTTPS redirects (required by Google Sheets export endpoints) and
     * bypasses HTTP caches so recent edits appear immediately.
     */
    suspend fun fetchCsv(rawUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = normalizeToCsvUrl(rawUrl)
                ?: throw IllegalArgumentException("Invalid or empty Google Sheet URL")

            var currentUrl = appendCacheBuster(normalizedUrl)
            var redirects = 0

            while (redirects <= MAX_REDIRECTS) {
                val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate")
                    setRequestProperty("Pragma", "no-cache")
                    setRequestProperty("Accept", "text/csv,text/plain;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Charset", "UTF-8")
                }

                try {
                    val code = connection.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val location = connection.getHeaderField("Location")
                            ?: throw IllegalStateException("Redirect without Location header (HTTP $code)")
                        val resolved = URL(URL(currentUrl), location).toString()
                        if (!resolved.startsWith("https://", ignoreCase = true)) {
                            throw SecurityException("Blocked non-HTTPS redirect")
                        }
                        currentUrl = resolved
                        redirects++
                        continue
                    }

                    if (code !in 200..299) {
                        throw IllegalStateException("Google Sheet sync HTTP error $code")
                    }

                    val body = readUtf8WithLimit(connection)
                    val trimmedHead = body.trimStart().take(64).lowercase()
                    if (trimmedHead.startsWith("<!doctype html") || trimmedHead.startsWith("<html")) {
                        throw IllegalStateException(
                            "Google Sheet returned HTML instead of CSV. Ensure sharing is set to 'Anyone with the link can view' or 'Published to web'."
                        )
                    }
                    return@runCatching body
                } finally {
                    connection.disconnect()
                }
            }
            throw IllegalStateException("Too many redirects while fetching Google Sheet")
        }
    }

    private fun readUtf8WithLimit(connection: HttpURLConnection): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        BufferedInputStream(connection.inputStream).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_CSV_BYTES) {
                    throw IllegalStateException("Downloaded Google Sheet exceeds safety size limit")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
