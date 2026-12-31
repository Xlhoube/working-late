package com.xlhoube.workinglate.data

import android.content.Context
import android.content.SharedPreferences
import com.xlhoube.workinglate.domain.OvertimeEntry
import com.xlhoube.workinglate.domain.WorkSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OvertimeRepository(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val json = Json {
    ignoreUnknownKeys = true
    prettyPrint = false
  }

  private val _hasScheduleConfigured = MutableStateFlow(prefs.contains(KEY_SCHEDULE))
  val hasScheduleConfigured: StateFlow<Boolean> = _hasScheduleConfigured.asStateFlow()

  private val _schedule = MutableStateFlow(loadSchedule())
  val schedule: StateFlow<WorkSchedule> = _schedule.asStateFlow()

  private val _entries = MutableStateFlow(loadEntries())
  val entries: StateFlow<List<OvertimeEntry>> = _entries.asStateFlow()

  fun updateSchedule(newSchedule: WorkSchedule) {
    _schedule.value = newSchedule
    _hasScheduleConfigured.value = true
    prefs.edit().putString(KEY_SCHEDULE, json.encodeToString(newSchedule)).apply()
  }

  fun addEntries(newEntries: List<OvertimeEntry>) {
    if (newEntries.isEmpty()) return
    val updated = (_entries.value + newEntries)
      .distinctBy { it.id }
      .sortedWith(compareByDescending<OvertimeEntry> { it.date }.thenByDescending { it.startTime })
    saveEntries(updated)
  }

  fun deleteEntry(id: String) {
    val updated = _entries.value.filterNot { it.id == id }
    saveEntries(updated)
  }

  fun replaceOrMergeImported(importedEntries: List<OvertimeEntry>, importedSchedule: WorkSchedule?) {
    if (importedSchedule != null) {
      updateSchedule(importedSchedule)
    }
    if (importedEntries.isNotEmpty()) {
      val existingByKey = _entries.value.associateBy { "${it.date}|${it.startTime}|${it.endTime}|${it.type}" }
      val merged = existingByKey.toMutableMap()
      for (entry in importedEntries) {
        val key = "${entry.date}|${entry.startTime}|${entry.endTime}|${entry.type}"
        merged.putIfAbsent(key, entry)
      }
      val sorted = merged.values.sortedWith(
        compareByDescending<OvertimeEntry> { it.date }.thenByDescending { it.startTime }
      )
      saveEntries(sorted)
    }
  }

  private fun saveEntries(list: List<OvertimeEntry>) {
    _entries.value = list
    prefs.edit().putString(KEY_ENTRIES, json.encodeToString(list)).apply()
  }

  private fun loadSchedule(): WorkSchedule {
    val raw = prefs.getString(KEY_SCHEDULE, null) ?: return WorkSchedule()
    return runCatching { json.decodeFromString<WorkSchedule>(raw) }.getOrDefault(WorkSchedule())
  }

  private fun loadEntries(): List<OvertimeEntry> {
    val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
    return runCatching { json.decodeFromString<List<OvertimeEntry>>(raw) }.getOrDefault(emptyList())
  }

  companion object {
    private const val PREFS_NAME = "working_late_prefs"
    private const val KEY_SCHEDULE = "work_schedule"
    private const val KEY_ENTRIES = "overtime_entries"
  }
}
