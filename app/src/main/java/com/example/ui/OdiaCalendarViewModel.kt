package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CalendarDate
import com.example.data.CalendarReminder
import com.example.data.FestivalFilter
import com.example.data.GoogleSheetSyncConfig
import com.example.data.OdiaCalendarRepository
import com.example.data.OdiaDayEntry
import com.example.data.OdiaFormatting
import com.example.data.SheetSyncResult
import com.example.data.SolarCalculator
import com.example.data.SolarTimes
import com.example.ui.theme.OdiaTextSizeOption
import com.example.ui.theme.OdiaThemePalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class ReminderDraft(
    val date: CalendarDate,
    val prefillTitle: String = ""
)

data class OdiaCalendarUiState(
    val isLoading: Boolean = true,
    val allEntries: List<OdiaDayEntry> = emptyList(),
    val entriesByKey: Map<String, OdiaDayEntry> = emptyMap(),
    val currentYear: Int = CalendarDate.today().year,
    val currentMonth: Int = CalendarDate.today().month,
    val selectedDate: CalendarDate = CalendarDate.today(),
    val showDayDetailSheet: Boolean = false,
    val festivalSearchQuery: String = "",
    val selectedFestivalFilter: FestivalFilter = FestivalFilter.ALL,
    val reminders: List<CalendarReminder> = emptyList(),
    val reminderDraft: ReminderDraft? = null,
    val textSizeOption: OdiaTextSizeOption = OdiaTextSizeOption.NORMAL,
    val themePalette: OdiaThemePalette = OdiaThemePalette.VERMILION_HERITAGE
) {
    val selectedEntry: OdiaDayEntry?
        get() = entriesByKey[selectedDate.isoKey]

    val selectedSolarTimes: SolarTimes
        get() = selectedEntry?.let { SolarCalculator.calculateForEntry(it) }
            ?: SolarCalculator.calculateForDate(selectedDate)

    val remindersByDate: Map<String, List<CalendarReminder>>
        get() = reminders.groupBy { it.dateIso }

    val selectedDateReminders: List<CalendarReminder>
        get() = reminders.filter { it.dateIso == selectedDate.isoKey }

    val currentMonthEntries: List<OdiaDayEntry>
        get() = allEntries.filter { it.date.year == currentYear && it.date.month == currentMonth }

    val currentMonthFestivals: List<OdiaDayEntry>
        get() = currentMonthEntries.filter { it.hasFestival }

    val filteredFestivals: List<OdiaDayEntry>
        get() {
            val base = when (selectedFestivalFilter) {
                FestivalFilter.ALL -> allEntries.filter { it.hasFestival || it.isFullMaroonHoliday }
                FestivalFilter.HOLIDAYS -> allEntries.filter { it.isFullMaroonHoliday || (it.isSunday && it.hasFestival) }
                FestivalFilter.PURNIMA -> allEntries.filter { it.isPurnima }
                FestivalFilter.AMAVASYA -> allEntries.filter { it.isAmavasya }
                FestivalFilter.EKADASHI -> allEntries.filter { it.isEkadashi }
                FestivalFilter.SANKRANTI -> allEntries.filter { it.isSankranti }
            }
            val query = festivalSearchQuery.trim()
            if (query.isEmpty()) return base
            return base.filter { entry ->
                entry.festival.contains(query, ignoreCase = true) ||
                    entry.tithi.contains(query, ignoreCase = true) ||
                    entry.nakshatra.contains(query, ignoreCase = true) ||
                    entry.rashi.contains(query, ignoreCase = true) ||
                    entry.rawDateText.contains(query, ignoreCase = true) ||
                    OdiaFormatting.monthNameOdia(entry.date.month).contains(query, ignoreCase = true) ||
                    OdiaFormatting.monthNameEnglish(entry.date.month).contains(query, ignoreCase = true)
            }
        }
}

class OdiaCalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OdiaCalendarRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(OdiaCalendarUiState())
    val uiState: StateFlow<OdiaCalendarUiState> = _uiState.asStateFlow()

    @Volatile
    private var currentContentHash: String? = null

    @Volatile
    private var lastSyncAttemptElapsedMs: Long = 0L

    private val isSyncInFlight = AtomicBoolean(false)
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        loadCalendarData()
        observeReminders()
        observeAppearancePreferences()
        registerNetworkAutoSync(application.applicationContext)
    }

    private fun loadCalendarData() {
        viewModelScope.launch {
            val loaded = repository.loadInitialCalendarData()
            currentContentHash = loaded.contentHash
            val byKey = loaded.entries.associateBy { it.date.isoKey }
            val today = CalendarDate.today()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    allEntries = loaded.entries,
                    entriesByKey = byKey,
                    currentYear = today.year,
                    currentMonth = today.month,
                    selectedDate = today
                )
            }
            // Immediately check Google Sheet for any live updates right after initial load
            syncGoogleSheetIfDue(force = true)
        }
    }

    /**
     * Silently checks the configured Google Sheet for any edits and applies them live
     * without resetting the user's current month, selected date, or open detail sheet.
     */
    fun syncGoogleSheetIfDue(force: Boolean = false) {
        if (GoogleSheetSyncConfig.activeSheetUrls().isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (!force && lastSyncAttemptElapsedMs > 0L && (now - lastSyncAttemptElapsedMs) < GoogleSheetSyncConfig.MIN_SYNC_COOLDOWN_MS) {
            return
        }
        if (!isSyncInFlight.compareAndSet(false, true)) return

        lastSyncAttemptElapsedMs = now
        viewModelScope.launch {
            try {
                when (val result = repository.syncFromGoogleSheet(currentContentHash)) {
                    is SheetSyncResult.Updated -> {
                        currentContentHash = result.contentHash
                        val updatedByKey = result.entries.associateBy { it.date.isoKey }
                        _uiState.update { current ->
                            current.copy(
                                isLoading = false,
                                allEntries = result.entries,
                                entriesByKey = updatedByKey
                            )
                        }
                    }
                    SheetSyncResult.Unchanged,
                    SheetSyncResult.SkippedNoUrl,
                    is SheetSyncResult.Failed -> Unit
                }
            } finally {
                isSyncInFlight.set(false)
            }
        }
    }

    private fun registerNetworkAutoSync(context: Context) {
        if (GoogleSheetSyncConfig.activeSheetUrls().isEmpty()) return
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    syncGoogleSheetIfDue(force = false)
                }
            }
            cm.registerNetworkCallback(request, callback)
            connectivityManager = cm
            networkCallback = callback
        }
    }

    override fun onCleared() {
        super.onCleared()
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        connectivityManager = null
        networkCallback = null
    }

    private fun observeReminders() {
        viewModelScope.launch {
            repository.remindersFlow.collect { list ->
                _uiState.update { it.copy(reminders = list) }
            }
        }
    }

    private fun observeAppearancePreferences() {
        viewModelScope.launch {
            repository.appearanceFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        textSizeOption = prefs.textSizeOption,
                        themePalette = prefs.themePalette
                    )
                }
            }
        }
    }

    fun selectTextSize(option: OdiaTextSizeOption) {
        _uiState.update { it.copy(textSizeOption = option) }
        viewModelScope.launch {
            repository.saveTextSize(option)
        }
    }

    fun selectThemePalette(palette: OdiaThemePalette) {
        _uiState.update { it.copy(themePalette = palette) }
        viewModelScope.launch {
            repository.saveThemePalette(palette)
        }
    }

    fun selectMonth(month: Int, yearOverride: Int? = null) {
        val clamped = month.coerceIn(1, 12)
        val year = yearOverride ?: _uiState.value.currentYear
        val today = CalendarDate.today()
        val targetDate = when {
            today.year == year && today.month == clamped -> today
            else -> _uiState.value.allEntries.firstOrNull {
                it.date.year == year && it.date.month == clamped && it.hasFestival
            }?.date ?: CalendarDate(year, clamped, 1)
        }

        _uiState.update {
            it.copy(
                currentYear = year,
                currentMonth = clamped,
                selectedDate = targetDate
            )
        }
    }

    fun previousMonth() {
        val state = _uiState.value
        if (state.currentMonth > 1) {
            selectMonth(state.currentMonth - 1, state.currentYear)
        } else {
            selectMonth(12, state.currentYear - 1)
        }
    }

    fun nextMonth() {
        val state = _uiState.value
        if (state.currentMonth < 12) {
            selectMonth(state.currentMonth + 1, state.currentYear)
        } else {
            selectMonth(1, state.currentYear + 1)
        }
    }

    fun onDateTapped(date: CalendarDate) {
        _uiState.update {
            it.copy(
                currentYear = date.year,
                currentMonth = date.month,
                selectedDate = date,
                showDayDetailSheet = true
            )
        }
    }

    fun dismissDayDetailSheet() {
        _uiState.update { it.copy(showDayDetailSheet = false) }
    }

    fun navigateDetailDay(deltaDays: Int) {
        val target = _uiState.value.selectedDate.plusDays(deltaDays)
        _uiState.update {
            it.copy(
                currentYear = target.year,
                currentMonth = target.month,
                selectedDate = target
            )
        }
    }

    fun updateFestivalSearch(query: String) {
        _uiState.update { it.copy(festivalSearchQuery = query) }
    }

    fun selectFestivalFilter(filter: FestivalFilter) {
        _uiState.update { it.copy(selectedFestivalFilter = filter) }
    }

    fun openAddReminder(date: CalendarDate, prefillTitle: String = "") {
        val resolvedTitle = prefillTitle.ifBlank {
            _uiState.value.entriesByKey[date.isoKey]?.festival.orEmpty()
        }
        _uiState.update {
            it.copy(reminderDraft = ReminderDraft(date = date, prefillTitle = resolvedTitle))
        }
    }

    fun dismissAddReminder() {
        _uiState.update { it.copy(reminderDraft = null) }
    }

    fun saveReminder(date: CalendarDate, title: String, note: String, hour: Int, minute: Int) {
        val cleanTitle = title.trim().ifBlank { OdiaFormatting.formatDateOdiaFull(date) }
        val reminder = CalendarReminder(
            id = UUID.randomUUID().toString(),
            dateIso = date.isoKey,
            title = cleanTitle,
            note = note.trim(),
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            isEnabled = true
        )
        viewModelScope.launch {
            repository.saveReminder(reminder)
            _uiState.update { it.copy(reminderDraft = null) }
        }
    }

    fun toggleReminder(reminderId: String) {
        viewModelScope.launch {
            repository.toggleReminder(reminderId)
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            repository.deleteReminder(reminderId)
        }
    }
}
