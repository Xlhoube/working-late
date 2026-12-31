package com.xlhoube.workinglate.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xlhoube.workinglate.BuildConfig
import com.xlhoube.workinglate.data.AppUpdateInfo
import com.xlhoube.workinglate.data.ExportImportManager
import com.xlhoube.workinglate.data.OvertimeRepository
import com.xlhoube.workinglate.data.UpdateChecker
import com.xlhoube.workinglate.domain.OvertimeCalculator
import com.xlhoube.workinglate.domain.OvertimeEntry
import com.xlhoube.workinglate.domain.OvertimeType
import com.xlhoube.workinglate.domain.QuickPunchSuggestion
import com.xlhoube.workinglate.domain.WorkSchedule
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class EntryFilter(val labelPt: String) {
  ALL("Todos"),
  BEFORE("Antes"),
  AFTER("Depois"),
  OFF_DAY("Folga"),
  HOLIDAY("Feriado"),
}

enum class SummaryPeriod(val labelPt: String) {
  WEEK("Semana"),
  MONTH("Mês"),
  YEAR("Ano"),
}

data class PeriodSummary(
  val totalMinutes: Int,
  val beforeMinutes: Int,
  val afterMinutes: Int,
  val totalEur: Double,
)

class OvertimeViewModel(application: Application) : AndroidViewModel(application) {
  private val repository = OvertimeRepository(application)

  val hasScheduleConfigured: StateFlow<Boolean> = repository.hasScheduleConfigured
  val schedule: StateFlow<WorkSchedule> = repository.schedule
  val entries: StateFlow<List<OvertimeEntry>> = repository.entries

  private val _selectedFilter = MutableStateFlow(EntryFilter.ALL)
  val selectedFilter: StateFlow<EntryFilter> = _selectedFilter.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
  val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

  private val _isDownloadingUpdate = MutableStateFlow(false)
  val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

  init {
    viewModelScope.launch {
      _availableUpdate.value = UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
    }
  }

  fun checkForUpdatesManually() {
    viewModelScope.launch {
      val update = UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
      if (update != null) {
        _availableUpdate.value = update
      } else {
        _statusMessage.value = "Já tens a versão mais recente (v${BuildConfig.VERSION_NAME})."
      }
    }
  }

  fun dismissUpdate() {
    if (!_isDownloadingUpdate.value) {
      _availableUpdate.value = null
    }
  }

  fun downloadUpdate(
    update: AppUpdateInfo,
    onApkReady: (java.io.File) -> Unit,
    onFallbackUrl: (String) -> Unit,
  ) {
    if (_isDownloadingUpdate.value) return
    viewModelScope.launch {
      _isDownloadingUpdate.value = true
      val apkFile = UpdateChecker.downloadApk(
        context = getApplication(),
        downloadUrl = update.downloadUrl,
        versionTag = update.versionTag,
      )
      _isDownloadingUpdate.value = false
      _availableUpdate.value = null
      if (apkFile != null) {
        onApkReady(apkFile)
      } else {
        onFallbackUrl(update.downloadUrl)
      }
    }
  }

  fun setFilter(filter: EntryFilter) {
    _selectedFilter.value = filter
  }

  fun clearStatusMessage() {
    _statusMessage.value = null
  }

  fun evaluateQuickPunchNow(isHoliday: Boolean = false): QuickPunchSuggestion {
    return OvertimeCalculator.evaluateQuickPunch(
      nowDate = LocalDate.now(),
      nowTime = LocalTime.now(),
      schedule = schedule.value,
      isHoliday = isHoliday,
    )
  }

  fun confirmQuickPunch(
    suggestion: QuickPunchSuggestion.OvertimeDetected,
    note: String = "",
    isHoliday: Boolean = false,
  ) {
    val finalType = if (isHoliday) OvertimeType.HOLIDAY else suggestion.type
    val entry = OvertimeEntry(
      date = suggestion.date.format(OvertimeCalculator.dateFormatter),
      startTime = suggestion.startTime.format(OvertimeCalculator.timeFormatter),
      endTime = suggestion.endTime.format(OvertimeCalculator.timeFormatter),
      durationMinutes = suggestion.durationMinutes,
      type = finalType,
      note = note.trim(),
    )
    repository.addEntries(listOf(entry))
    _statusMessage.value =
      "Registado: ${entry.type.labelPt} (${OvertimeCalculator.formatDuration(entry.durationMinutes)})"
  }

  fun addManualRange(
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    note: String,
    isHoliday: Boolean = false,
  ): Boolean {
    val calculated = OvertimeCalculator.calculateFromRange(
      date = date,
      start = start,
      end = end,
      schedule = schedule.value,
      note = note,
      isHoliday = isHoliday,
    )
    if (calculated.isEmpty()) {
      _statusMessage.value = "Esse intervalo está dentro do horário normal (${schedule.value.formattedRange()})."
      return false
    }
    repository.addEntries(calculated)
    val totalMins = calculated.sumOf { it.durationMinutes }
    val summary = calculated.joinToString(" + ") { it.type.shortLabelPt }
    _statusMessage.value = "Adicionado: $summary (${OvertimeCalculator.formatDuration(totalMins)})"
    return true
  }

  fun deleteEntry(id: String) {
    repository.deleteEntry(id)
    _statusMessage.value = "Registo eliminado."
  }

  fun updateSchedule(newSchedule: WorkSchedule) {
    repository.updateSchedule(newSchedule)
    _statusMessage.value = "Horário atualizado: ${newSchedule.formattedRange()}"
  }

  fun buildCsvExport(): String = ExportImportManager.toCsv(entries.value)

  fun buildJsonExport(): String = ExportImportManager.toJson(entries.value, schedule.value)

  fun buildTextSummary(): String = ExportImportManager.toPlainTextSummary(entries.value, schedule.value)

  fun importFromText(rawContent: String) {
    runCatching {
      val result = ExportImportManager.importContent(rawContent)
      if (result.entries.isEmpty() && result.schedule == null) {
        _statusMessage.value = "Nenhum registo válido encontrado no ficheiro."
      } else {
        repository.replaceOrMergeImported(result.entries, result.schedule)
        _statusMessage.value = "Importados ${result.entries.size} registos com sucesso."
      }
    }.onFailure { err ->
      _statusMessage.value = "Erro ao importar: ${err.message ?: "formato inválido"}"
    }
  }

  fun periodTotals(
    list: List<OvertimeEntry>,
    period: SummaryPeriod,
    currentSchedule: WorkSchedule,
    today: LocalDate = LocalDate.now(),
  ): PeriodSummary {
    val weekStart = today.with(java.time.DayOfWeek.MONDAY)
    val weekEnd = weekStart.plusDays(6)
    val ymPrefix = YearMonth.from(today).toString()
    val yearPrefix = "${today.year}-"

    val filtered = list.filter { entry ->
      when (period) {
        SummaryPeriod.WEEK -> {
          val d = runCatching { LocalDate.parse(entry.date) }.getOrNull()
          d != null && !d.isBefore(weekStart) && !d.isAfter(weekEnd)
        }
        SummaryPeriod.MONTH -> entry.date.startsWith(ymPrefix)
        SummaryPeriod.YEAR -> entry.date.startsWith(yearPrefix)
      }
    }

    val total = filtered.sumOf { it.durationMinutes }
    val before = filtered.filter { it.type == OvertimeType.BEFORE_SHIFT }.sumOf { it.durationMinutes }
    val after = filtered.filter { it.type == OvertimeType.AFTER_SHIFT }.sumOf { it.durationMinutes }
    val over100 = isOver100AnnualHours(list)
    val totalEur = if (currentSchedule.hourlyRateEur > 0.0) {
      filtered.sumOf {
        OvertimeCalculator.calculatePortuguesePay(it, currentSchedule.hourlyRateEur, over100).totalEur
      }
    } else {
      0.0
    }
    return PeriodSummary(total, before, after, totalEur)
  }

  fun isOver100AnnualHours(list: List<OvertimeEntry>): Boolean {
    val yearPrefix = "${LocalDate.now().year}-"
    val annualMinutes = list.filter { it.date.startsWith(yearPrefix) }.sumOf { it.durationMinutes }
    return annualMinutes > 6000
  }
}
