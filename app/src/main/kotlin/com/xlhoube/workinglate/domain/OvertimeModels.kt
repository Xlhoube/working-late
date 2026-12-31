package com.xlhoube.workinglate.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
enum class OvertimeType(val labelPt: String, val shortLabelPt: String) {
  BEFORE_SHIFT("Antes do horário", "Antes"),
  AFTER_SHIFT("Depois do horário", "Depois"),
  OFF_DAY("Dia de folga", "Folga"),
}

@Serializable
data class WorkSchedule(
  val startHour: Int = 8,
  val startMinute: Int = 0,
  val endHour: Int = 18,
  val endMinute: Int = 0,
  /** ISO day of week values: 1 (Monday) .. 7 (Sunday) */
  val workDays: Set<Int> = setOf(1, 2, 3, 4, 5),
) {
  val startTime: LocalTime
    get() = LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59))

  val endTime: LocalTime
    get() = LocalTime.of(endHour.coerceIn(0, 23), endMinute.coerceIn(0, 59))

  fun isWorkDay(date: LocalDate): Boolean = date.dayOfWeek.value in workDays

  fun formattedRange(): String {
    val fmt = DateTimeFormatter.ofPattern("HH:mm")
    return "${startTime.format(fmt)} – ${endTime.format(fmt)}"
  }
}

@Serializable
data class OvertimeEntry(
  val id: String = UUID.randomUUID().toString(),
  val date: String,
  val startTime: String,
  val endTime: String,
  val durationMinutes: Int,
  val type: OvertimeType,
  val note: String = "",
  val createdAtEpochMs: Long = System.currentTimeMillis(),
)

sealed interface QuickPunchSuggestion {
  data class OvertimeDetected(
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val durationMinutes: Int,
    val type: OvertimeType,
    val headline: String,
    val detail: String,
  ) : QuickPunchSuggestion

  data class WithinNormalShift(
    val date: LocalDate,
    val currentTime: LocalTime,
    val schedule: WorkSchedule,
  ) : QuickPunchSuggestion
}

object OvertimeCalculator {
  val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
  val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

  fun formatDuration(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val hours = safe / 60
    val mins = safe % 60
    return when {
      hours > 0 && mins > 0 -> "${hours}h ${mins.toString().padStart(2, '0')}m"
      hours > 0 -> "${hours}h 00m"
      else -> "$mins min"
    }
  }

  /**
   * Splits a worked interval [start, end] on [date] into 0, 1, or 2 overtime entries
   * relative to [schedule].
   *
   * Example (schedule 08:00 - 18:00):
   * - 07:00 to 08:00 -> 1 entry: BEFORE_SHIFT (60 min)
   * - 18:00 to 21:00 -> 1 entry: AFTER_SHIFT (180 min)
   * - 07:00 to 21:00 -> 2 entries: BEFORE_SHIFT (07:00-08:00, 60 min) & AFTER_SHIFT (18:00-21:00, 180 min)
   * - 09:00 to 17:00 -> 0 entries (within normal shift)
   */
  fun calculateFromRange(
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    schedule: WorkSchedule,
    note: String = "",
  ): List<OvertimeEntry> {
    if (!end.isAfter(start)) return emptyList()

    val dateStr = date.format(dateFormatter)

    if (!schedule.isWorkDay(date)) {
      val minutes = ChronoUnit.MINUTES.between(start, end).toInt()
      if (minutes <= 0) return emptyList()
      return listOf(
        OvertimeEntry(
          date = dateStr,
          startTime = start.format(timeFormatter),
          endTime = end.format(timeFormatter),
          durationMinutes = minutes,
          type = OvertimeType.OFF_DAY,
          note = note.trim(),
        )
      )
    }

    val results = mutableListOf<OvertimeEntry>()
    val shiftStart = schedule.startTime
    val shiftEnd = schedule.endTime

    // Overtime before shift
    if (start.isBefore(shiftStart)) {
      val beforeEnd = if (end.isBefore(shiftStart)) end else shiftStart
      val minutes = ChronoUnit.MINUTES.between(start, beforeEnd).toInt()
      if (minutes > 0) {
        results.add(
          OvertimeEntry(
            date = dateStr,
            startTime = start.format(timeFormatter),
            endTime = beforeEnd.format(timeFormatter),
            durationMinutes = minutes,
            type = OvertimeType.BEFORE_SHIFT,
            note = note.trim(),
          )
        )
      }
    }

    // Overtime after shift
    if (end.isAfter(shiftEnd)) {
      val afterStart = if (start.isAfter(shiftEnd)) start else shiftEnd
      val minutes = ChronoUnit.MINUTES.between(afterStart, end).toInt()
      if (minutes > 0) {
        results.add(
          OvertimeEntry(
            date = dateStr,
            startTime = afterStart.format(timeFormatter),
            endTime = end.format(timeFormatter),
            durationMinutes = minutes,
            type = OvertimeType.AFTER_SHIFT,
            note = note.trim(),
          )
        )
      }
    }

    return results
  }

  /**
   * Evaluates the current date/time for the Quick Log ("Registo Rápido") button.
   * Automatically determines whether the current time is BEFORE_SHIFT, AFTER_SHIFT,
   * OFF_DAY, or inside normal working hours.
   */
  fun evaluateQuickPunch(
    nowDate: LocalDate,
    nowTime: LocalTime,
    schedule: WorkSchedule,
  ): QuickPunchSuggestion {
    val cleanNow = nowTime.truncatedTo(ChronoUnit.MINUTES)

    if (!schedule.isWorkDay(nowDate)) {
      val defaultStart = cleanNow.minusHours(1).let { if (it.isAfter(cleanNow)) LocalTime.MIDNIGHT else it }
      val mins = ChronoUnit.MINUTES.between(defaultStart, cleanNow).toInt().coerceAtLeast(15)
      return QuickPunchSuggestion.OvertimeDetected(
        date = nowDate,
        startTime = defaultStart,
        endTime = cleanNow,
        durationMinutes = mins,
        type = OvertimeType.OFF_DAY,
        headline = "Dia de folga detetado",
        detail = "Hoje não faz parte do teu horário normal. Podes registar este período como hora extra de folga.",
      )
    }

    val shiftStart = schedule.startTime
    val shiftEnd = schedule.endTime

    return when {
      cleanNow.isBefore(shiftStart) -> {
        val mins = ChronoUnit.MINUTES.between(cleanNow, shiftStart).toInt()
        QuickPunchSuggestion.OvertimeDetected(
          date = nowDate,
          startTime = cleanNow,
          endTime = shiftStart,
          durationMinutes = mins,
          type = OvertimeType.BEFORE_SHIFT,
          headline = "Hora extra ANTES do horário",
          detail = "São ${cleanNow.format(timeFormatter)} e o teu horário começa às ${shiftStart.format(timeFormatter)} (+${formatDuration(mins)}).",
        )
      }

      cleanNow.isAfter(shiftEnd) -> {
        val mins = ChronoUnit.MINUTES.between(shiftEnd, cleanNow).toInt()
        QuickPunchSuggestion.OvertimeDetected(
          date = nowDate,
          startTime = shiftEnd,
          endTime = cleanNow,
          durationMinutes = mins,
          type = OvertimeType.AFTER_SHIFT,
          headline = "Hora extra DEPOIS do horário",
          detail = "O teu horário terminou às ${shiftEnd.format(timeFormatter)} e são ${cleanNow.format(timeFormatter)} (+${formatDuration(mins)}).",
        )
      }

      else -> {
        QuickPunchSuggestion.WithinNormalShift(
          date = nowDate,
          currentTime = cleanNow,
          schedule = schedule,
        )
      }
    }
  }

  fun dayOfWeekShortPt(isoDay: Int): String = when (DayOfWeek.of(isoDay)) {
    DayOfWeek.MONDAY -> "Seg"
    DayOfWeek.TUESDAY -> "Ter"
    DayOfWeek.WEDNESDAY -> "Qua"
    DayOfWeek.THURSDAY -> "Qui"
    DayOfWeek.FRIDAY -> "Sex"
    DayOfWeek.SATURDAY -> "Sáb"
    DayOfWeek.SUNDAY -> "Dom"
  }
}
