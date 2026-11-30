package com.example.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.OdiaTextSizeOption
import com.example.ui.theme.OdiaThemePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private val Context.panjikaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "odia_panjika_reminders_store"
)

data class AppearancePreferences(
    val textSizeOption: OdiaTextSizeOption = OdiaTextSizeOption.NORMAL,
    val themePalette: OdiaThemePalette = OdiaThemePalette.VERMILION_HERITAGE
)

data class LoadedCalendarData(
    val entries: List<OdiaDayEntry>,
    val contentHash: String,
    val isFromSyncedCache: Boolean
)

sealed interface SheetSyncResult {
    data class Updated(val entries: List<OdiaDayEntry>, val contentHash: String) : SheetSyncResult
    data object Unchanged : SheetSyncResult
    data object SkippedNoUrl : SheetSyncResult
    data class Failed(val reason: String) : SheetSyncResult
}

class OdiaCalendarRepository(
    private val context: Context
) {

    private val syncedCacheFile: File
        get() = File(context.filesDir, SYNCED_CSV_CACHE_NAME)

    /**
     * Loads calendar data immediately from the last-synced live Google Sheet cache if present,
     * falling back seamlessly to the bundled 2027 CSV asset so startup is instant and offline-safe.
     */
    suspend fun loadInitialCalendarData(): LoadedCalendarData = withContext(Dispatchers.IO) {
        val cacheFile = syncedCacheFile
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val cachedText = runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!cachedText.isNullOrBlank()) {
                val cachedEntries = CsvCalendarParser.parse(cachedText)
                if (cachedEntries.isNotEmpty()) {
                    return@withContext LoadedCalendarData(
                        entries = cachedEntries,
                        contentHash = GoogleSheetSyncService.sha256(cachedText),
                        isFromSyncedCache = true
                    )
                }
            }
        }

        val bundledText = context.assets.open(BUNDLED_ASSET_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val bundledEntries = CsvCalendarParser.parse(bundledText)
        LoadedCalendarData(
            entries = bundledEntries,
            contentHash = GoogleSheetSyncService.sha256(bundledText),
            isFromSyncedCache = false
        )
    }

    suspend fun loadCalendarEntries(): List<OdiaDayEntry> = loadInitialCalendarData().entries

    /**
     * Automatically fetches live CSV data from one or more configured Google Sheet URLs,
     * merges all valid rows across tabs/years (deduplicated by date), detects any content
     * change via SHA-256 hash, atomically updates the local cache, and returns
     * [SheetSyncResult.Updated] when changes are found.
     */
    suspend fun syncFromGoogleSheet(currentHash: String?): SheetSyncResult = withContext(Dispatchers.IO) {
        val sheetUrls = GoogleSheetSyncConfig.activeSheetUrls()
        if (sheetUrls.isEmpty()) {
            return@withContext SheetSyncResult.SkippedNoUrl
        }

        val fetchedCsvList = mutableListOf<String>()
        var lastError: String? = null
        for (url in sheetUrls) {
            val csvResult = GoogleSheetSyncService.fetchCsv(url)
            csvResult.onSuccess { csv ->
                fetchedCsvList.add(csv)
            }.onFailure { error ->
                lastError = error.message
                Log.w(TAG, "Google Sheet auto-sync failed for tab: ${error.message}")
            }
        }

        if (fetchedCsvList.isEmpty()) {
            return@withContext SheetSyncResult.Failed(lastError ?: "Network error")
        }

        val mergedEntries = fetchedCsvList
            .flatMap { csv -> CsvCalendarParser.parse(csv) }
            .associateBy { it.date.isoKey }
            .values
            .sortedBy { it.date }

        if (mergedEntries.isEmpty()) {
            Log.w(TAG, "Google Sheet returned 0 valid date rows; keeping existing calendar data.")
            return@withContext SheetSyncResult.Failed("No valid calendar rows found in sheet")
        }

        val combinedCsv = mergeCsvTextsForCache(fetchedCsvList)
        val newHash = GoogleSheetSyncService.sha256(combinedCsv)
        val nowMs = System.currentTimeMillis()
        if (newHash == currentHash && syncedCacheFile.exists()) {
            context.panjikaDataStore.edit { prefs ->
                prefs[KEY_LAST_SYNC_EPOCH_MS] = nowMs
            }
            return@withContext SheetSyncResult.Unchanged
        }

        // Atomic write: write to temp file first, then replace cache file safely
        val tempFile = File(context.filesDir, "$SYNCED_CSV_CACHE_NAME.tmp")
        runCatching {
            tempFile.writeText(combinedCsv, Charsets.UTF_8)
            if (!tempFile.renameTo(syncedCacheFile)) {
                syncedCacheFile.writeText(combinedCsv, Charsets.UTF_8)
                tempFile.delete()
            }
        }.onFailure { error ->
            Log.w(TAG, "Failed to persist synced Google Sheet cache: ${error.message}")
            tempFile.delete()
        }

        context.panjikaDataStore.edit { prefs ->
            prefs[KEY_SHEET_CONTENT_HASH] = newHash
            prefs[KEY_LAST_SYNC_EPOCH_MS] = nowMs
        }

        Log.i(TAG, "Google Sheet auto-sync applied ${mergedEntries.size} live entries from ${fetchedCsvList.size} sheet(s).")
        SheetSyncResult.Updated(entries = mergedEntries, contentHash = newHash)
    }

    private fun mergeCsvTextsForCache(csvList: List<String>): String {
        if (csvList.size == 1) return csvList.first()
        val builder = StringBuilder()
        csvList.forEachIndexed { index, raw ->
            val cleaned = raw.removePrefix("\uFEFF").trim()
            if (cleaned.isEmpty()) return@forEachIndexed
            if (index == 0) {
                builder.append(cleaned)
            } else {
                val firstNewline = cleaned.indexOf('\n')
                val bodyWithoutHeader = if (firstNewline >= 0) cleaned.substring(firstNewline + 1) else ""
                if (bodyWithoutHeader.isNotBlank()) {
                    builder.append('\n').append(bodyWithoutHeader.trimStart('\r', '\n'))
                }
            }
        }
        return builder.toString()
    }

    val remindersFlow: Flow<List<CalendarReminder>> = context.panjikaDataStore.data.map { prefs ->
        decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty())
    }

    val appearanceFlow: Flow<AppearancePreferences> = context.panjikaDataStore.data.map { prefs ->
        AppearancePreferences(
            textSizeOption = OdiaTextSizeOption.fromKey(prefs[KEY_TEXT_SIZE]),
            themePalette = OdiaThemePalette.fromKey(prefs[KEY_THEME_PALETTE])
        )
    }

    suspend fun saveTextSize(option: OdiaTextSizeOption) {
        context.panjikaDataStore.edit { prefs ->
            prefs[KEY_TEXT_SIZE] = option.name
        }
    }

    suspend fun saveThemePalette(palette: OdiaThemePalette) {
        context.panjikaDataStore.edit { prefs ->
            prefs[KEY_THEME_PALETTE] = palette.name
        }
    }

    suspend fun saveReminder(reminder: CalendarReminder) {
        context.panjikaDataStore.edit { prefs ->
            val current = decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == reminder.id }
            if (idx >= 0) {
                current[idx] = reminder
            } else {
                current.add(reminder)
            }
            val sorted = current.sortedWith(
                compareBy<CalendarReminder> { it.dateIso }
                    .thenBy { it.hour }
                    .thenBy { it.minute }
            )
            prefs[KEY_REMINDERS_JSON] = encodeReminders(sorted)
        }
        ReminderScheduler.schedule(context, reminder)
    }

    suspend fun toggleReminder(reminderId: String) {
        var updatedReminder: CalendarReminder? = null
        context.panjikaDataStore.edit { prefs ->
            val current = decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty()).map { item ->
                if (item.id == reminderId) {
                    val toggled = item.copy(isEnabled = !item.isEnabled)
                    updatedReminder = toggled
                    toggled
                } else {
                    item
                }
            }
            prefs[KEY_REMINDERS_JSON] = encodeReminders(current)
        }
        updatedReminder?.let { ReminderScheduler.schedule(context, it) }
    }

    suspend fun deleteReminder(reminderId: String) {
        context.panjikaDataStore.edit { prefs ->
            val current = decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty())
                .filterNot { it.id == reminderId }
            prefs[KEY_REMINDERS_JSON] = encodeReminders(current)
        }
        ReminderScheduler.cancel(context, reminderId)
    }

    private fun encodeReminders(list: List<CalendarReminder>): String {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("dateIso", item.dateIso)
                put("title", item.title)
                put("note", item.note)
                put("hour", item.hour)
                put("minute", item.minute)
                put("isEnabled", item.isEnabled)
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodeReminders(raw: String): List<CalendarReminder> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        CalendarReminder(
                            id = obj.optString("id"),
                            dateIso = obj.optString("dateIso"),
                            title = obj.optString("title"),
                            note = obj.optString("note"),
                            hour = obj.optInt("hour", 7),
                            minute = obj.optInt("minute", 0),
                            isEnabled = obj.optBoolean("isEnabled", true)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val TAG = "OdiaCalendarRepo"
        private const val BUNDLED_ASSET_NAME = "odia_calendar_2027.csv"
        private const val SYNCED_CSV_CACHE_NAME = "synced_odia_calendar.csv"
        private val KEY_REMINDERS_JSON = stringPreferencesKey("reminders_json")
        private val KEY_TEXT_SIZE = stringPreferencesKey("odia_text_size")
        private val KEY_THEME_PALETTE = stringPreferencesKey("odia_theme_palette")
        private val KEY_SHEET_CONTENT_HASH = stringPreferencesKey("sheet_content_hash")
        private val KEY_LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
    }
}
