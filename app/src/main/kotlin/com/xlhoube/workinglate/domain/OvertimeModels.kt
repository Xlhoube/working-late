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
  HOLIDAY("Feriado", "Feriado"),
}

@Serializable
data class WorkSchedule(
  val startHour: Int = 8,
  val startMinute: Int = 0,
  val endHour: Int = 18,
  val endMinute: Int = 0,
  val lunchStartHour: Int = 13,
  val lunchStartMinute: Int = 0,
  val lunchEndHour: Int = 14,
  val lunchEndMinute: Int = 0,
  /** ISO day of week values: 1 (Monday) .. 7 (Sunday) */
  val workDays: Set<Int> = setOf(1, 2, 3, 4, 5),
  /** Base hourly rate in EUR for overtime pay calculation (0.0 = not set) */
  val hourlyRateEur: Double = 0.0,
  /** When true, uses Portuguese Labour Code (Art. 268 CT); when false, uses custom percentages below */
  val usePortugueseLawRates: Boolean = true,
  val customFirstHourPct: Double = 25.0,
  val customSubsequentHoursPct: Double = 37.5,
  val customOffDayHolidayPct: Double = 50.0,
) {
  val startTime: LocalTime
    get() = LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59))

  val endTime: LocalTime
    get() = LocalTime.of(endHour.coerceIn(0, 23), endMinute.coerceIn(0, 59))

  val lunchStartTime: LocalTime
    get() = LocalTime.of(lunchStartHour.coerceIn(0, 23), lunchStartMinute.coerceIn(0, 59))

  val lunchEndTime: LocalTime
    get() = LocalTime.of(lunchEndHour.coerceIn(0, 23), lunchEndMinute.coerceIn(0, 59))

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
  val tag: String = "",
  val createdAtEpochMs: Long = System.currentTimeMillis(),
)

@Serializable
data class ActivePunch(
  val date: String,
  val startTime: String,
  val isHoliday: Boolean = false,
  val tag: String = "",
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
   * relative to [schedule]. If [isHoliday] is true, the entire interval is classified as HOLIDAY.
   */
  fun calculateFromRange(
    date: LocalDate,
    start: LocalTime,
    end: LocalTime,
    schedule: WorkSchedule,
    note: String = "",
    isHoliday: Boolean = false,
    tag: String = "",
  ): List<OvertimeEntry> {
    if (!end.isAfter(start)) return emptyList()

    val dateStr = date.format(dateFormatter)
    val effectiveHoliday = isHoliday || PortugueseHolidays.isNationalHoliday(date)

    if (effectiveHoliday || !schedule.isWorkDay(date)) {
      val minutes = ChronoUnit.MINUTES.between(start, end).toInt()
      if (minutes <= 0) return emptyList()
      return listOf(
        OvertimeEntry(
          date = dateStr,
          startTime = start.format(timeFormatter),
          endTime = end.format(timeFormatter),
          durationMinutes = minutes,
          type = if (effectiveHoliday) OvertimeType.HOLIDAY else OvertimeType.OFF_DAY,
          note = note.trim(),
          tag = tag.trim(),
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
            tag = tag.trim(),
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
            tag = tag.trim(),
          )
        )
      }
    }

    return results
  }

  /**
   * Evaluates the current date/time for the Quick Log ("Registo Rápido") button.
   */
  fun evaluateQuickPunch(
    nowDate: LocalDate,
    nowTime: LocalTime,
    schedule: WorkSchedule,
    isHoliday: Boolean = false,
  ): QuickPunchSuggestion {
    val cleanNow = nowTime.truncatedTo(ChronoUnit.MINUTES)
    val nationalHolidayName = PortugueseHolidays.holidayName(nowDate)
    val effectiveHoliday = isHoliday || nationalHolidayName != null

    if (effectiveHoliday || !schedule.isWorkDay(nowDate)) {
      val defaultStart = cleanNow.minusHours(1).let { if (it.isAfter(cleanNow)) LocalTime.MIDNIGHT else it }
      val mins = ChronoUnit.MINUTES.between(defaultStart, cleanNow).toInt().coerceAtLeast(15)
      val type = if (effectiveHoliday) OvertimeType.HOLIDAY else OvertimeType.OFF_DAY
      return QuickPunchSuggestion.OvertimeDetected(
        date = nowDate,
        startTime = defaultStart,
        endTime = cleanNow,
        durationMinutes = mins,
        type = type,
        headline = if (effectiveHoliday) "Feriado" else "Dia de folga",
        detail = when {
          nationalHolidayName != null -> "Feriado nacional: $nationalHolidayName."
          effectiveHoliday -> "Registo em dia de feriado."
          else -> "Hoje não faz parte do teu horário normal."
        },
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

  /**
   * Calculates overtime pay and legal percentage under Portuguese Labour Code
   * (Código do Trabalho, Art.º 268.º, atualizado pela Lei n.º 13/2023):
   * - Up to 100h/year:
   *   - Workday: 1st hour +25% (x1.25), subsequent hours +37.5% (x1.375)
   *   - Off-day / Holiday: +50% (x1.50)
   * - Above 100h/year:
   *   - Workday: 1st hour +50% (x1.50), subsequent hours +75% (x1.75)
   *   - Off-day / Holiday: +100% (x2.00)
   */
  fun calculatePortuguesePay(
    entry: OvertimeEntry,
    hourlyRateEur: Double,
    over100AnnualHours: Boolean = false,
  ): OvertimePayBreakdown {
    val safeRate = hourlyRateEur.coerceAtLeast(0.0)
    val mins = entry.durationMinutes.coerceAtLeast(0)

    return when (entry.type) {
      OvertimeType.OFF_DAY, OvertimeType.HOLIDAY -> {
        val multiplier = if (over100AnnualHours) 2.0 else 1.5
        val pctLabel = if (over100AnnualHours) "+100%" else "+50%"
        val total = (mins / 60.0) * safeRate * multiplier
        OvertimePayBreakdown(totalEur = total, percentageLabel = pctLabel)
      }

      OvertimeType.BEFORE_SHIFT, OvertimeType.AFTER_SHIFT -> {
        val firstHourMins = mins.coerceAtMost(60)
        val extraMins = (mins - 60).coerceAtLeast(0)
        val firstMult = if (over100AnnualHours) 1.5 else 1.25
        val extraMult = if (over100AnnualHours) 1.75 else 1.375

        val total = ((firstHourMins / 60.0) * safeRate * firstMult) +
          ((extraMins / 60.0) * safeRate * extraMult)

        val pctLabel = when {
          extraMins > 0 && over100AnnualHours -> "+50% / +75%"
          extraMins > 0 -> "+25% / +37,5%"
          over100AnnualHours -> "+50%"
          else -> "+25%"
        }
        OvertimePayBreakdown(totalEur = total, percentageLabel = pctLabel)
      }
    }
  }

  fun calculatePay(
    entry: OvertimeEntry,
    schedule: WorkSchedule,
    over100AnnualHours: Boolean = false,
  ): OvertimePayBreakdown {
    if (schedule.usePortugueseLawRates) {
      return calculatePortuguesePay(entry, schedule.hourlyRateEur, over100AnnualHours)
    }

    val safeRate = schedule.hourlyRateEur.coerceAtLeast(0.0)
    val mins = entry.durationMinutes.coerceAtLeast(0)

    return when (entry.type) {
      OvertimeType.OFF_DAY, OvertimeType.HOLIDAY -> {
        val pct = schedule.customOffDayHolidayPct.coerceAtLeast(0.0)
        val total = (mins / 60.0) * safeRate * (1.0 + pct / 100.0)
        OvertimePayBreakdown(totalEur = total, percentageLabel = "+${formatPct(pct)}%")
      }

      OvertimeType.BEFORE_SHIFT, OvertimeType.AFTER_SHIFT -> {
        val firstHourMins = mins.coerceAtMost(60)
        val extraMins = (mins - 60).coerceAtLeast(0)
        val firstPct = schedule.customFirstHourPct.coerceAtLeast(0.0)
        val extraPct = schedule.customSubsequentHoursPct.coerceAtLeast(0.0)

        val total = ((firstHourMins / 60.0) * safeRate * (1.0 + firstPct / 100.0)) +
          ((extraMins / 60.0) * safeRate * (1.0 + extraPct / 100.0))

        val pctLabel = if (extraMins > 0 && extraPct != firstPct) {
          "+${formatPct(firstPct)}% / +${formatPct(extraPct)}%"
        } else {
          "+${formatPct(firstPct)}%"
        }
        OvertimePayBreakdown(totalEur = total, percentageLabel = pctLabel)
      }
    }
  }

  private fun formatPct(value: Double): String {
    return if (value % 1.0 == 0.0) value.toInt().toString() else value.toString().replace('.', ',')
  }

  fun formatEur(amount: Double): String = String.format(java.util.Locale.forLanguageTag("pt-PT"), "%.2f €", amount)
}

data class OvertimePayBreakdown(
  val totalEur: Double,
  val percentageLabel: String,
)

/**
 * Mandatory national public holidays in Portugal (Art. 234.º do Código do Trabalho),
 * including fixed dates and movable Easter-based holidays for any year.
 */
object PortugueseHolidays {
  fun isNationalHoliday(date: LocalDate): Boolean = holidayName(date) != null

  fun holidayName(date: LocalDate): String? {
    val fixed = when (date.monthValue to date.dayOfMonth) {
      1 to 1 -> "Ano Novo"
      4 to 25 -> "Dia da Liberdade"
      5 to 1 -> "Dia do Trabalhador"
      6 to 10 -> "Dia de Portugal"
      8 to 15 -> "Assunção de Nossa Senhora"
      10 to 5 -> "Implantação da República"
      11 to 1 -> "Dia de Todos os Santos"
      12 to 1 -> "Restauração da Independência"
      12 to 8 -> "Imaculada Conceição"
      12 to 25 -> "Natal"
      else -> null
    }
    if (fixed != null) return fixed

    val easter = easterSunday(date.year)
    return when (date) {
      easter.minusDays(2) -> "Sexta-feira Santa"
      easter -> "Domingo de Páscoa"
      easter.plusDays(60) -> "Corpo de Deus"
      else -> null
    }
  }

  /** Anonymous Gregorian algorithm (Computus) for Easter Sunday. */
  internal fun easterSunday(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val d = b / 4
    val e = b % 4
    val f = (b + 8) / 25
    val g = (b - f + 1) / 3
    val h = (19 * a + b - d - g + 15) % 30
    val i = c / 4
    val k = c % 4
    val l = (32 + 2 * e + 2 * i - h - k) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val month = (h + l - 7 * m + 114) / 31
    val day = ((h + l - 7 * m + 114) % 31) + 1
    return LocalDate.of(year, month, day)
  }
}
