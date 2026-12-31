package com.xlhoube.workinglate

import com.xlhoube.workinglate.data.ExportImportManager
import com.xlhoube.workinglate.domain.OvertimeCalculator
import com.xlhoube.workinglate.domain.OvertimeType
import com.xlhoube.workinglate.domain.QuickPunchSuggestion
import com.xlhoube.workinglate.domain.WorkSchedule
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OvertimeLogicTest {

  private val schedule = WorkSchedule(startHour = 8, startMinute = 0, endHour = 18, endMinute = 0)
  private val monday = LocalDate.of(2026, 12, 28) // Monday
  private val saturday = LocalDate.of(2026, 12, 26) // Saturday

  @Test
  fun beforeShiftOvertime_isDetected() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(7, 0),
      end = LocalTime.of(8, 0),
      schedule = schedule,
    )
    assertEquals(1, entries.size)
    assertEquals(OvertimeType.BEFORE_SHIFT, entries[0].type)
    assertEquals(60, entries[0].durationMinutes)
  }

  @Test
  fun afterShiftOvertime_isDetected() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(18, 0),
      end = LocalTime.of(21, 0),
      schedule = schedule,
    )
    assertEquals(1, entries.size)
    assertEquals(OvertimeType.AFTER_SHIFT, entries[0].type)
    assertEquals(180, entries[0].durationMinutes)
  }

  @Test
  fun fullDayWithBeforeAndAfter_splitsIntoTwoEntries() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(7, 0),
      end = LocalTime.of(21, 0),
      schedule = schedule,
    )
    assertEquals(2, entries.size)
    assertEquals(OvertimeType.BEFORE_SHIFT, entries[0].type)
    assertEquals(60, entries[0].durationMinutes)
    assertEquals(OvertimeType.AFTER_SHIFT, entries[1].type)
    assertEquals(180, entries[1].durationMinutes)
  }

  @Test
  fun offDay_isClassifiedAsOffDay() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = saturday,
      start = LocalTime.of(10, 0),
      end = LocalTime.of(13, 0),
      schedule = schedule,
    )
    assertEquals(1, entries.size)
    assertEquals(OvertimeType.OFF_DAY, entries[0].type)
    assertEquals(180, entries[0].durationMinutes)
  }

  @Test
  fun quickPunch_detectsBeforeAfterAndNormalShift() {
    val before = OvertimeCalculator.evaluateQuickPunch(monday, LocalTime.of(7, 15), schedule)
    assertTrue(before is QuickPunchSuggestion.OvertimeDetected)
    before as QuickPunchSuggestion.OvertimeDetected
    assertEquals(OvertimeType.BEFORE_SHIFT, before.type)
    assertEquals(45, before.durationMinutes)

    val after = OvertimeCalculator.evaluateQuickPunch(monday, LocalTime.of(21, 0), schedule)
    assertTrue(after is QuickPunchSuggestion.OvertimeDetected)
    after as QuickPunchSuggestion.OvertimeDetected
    assertEquals(OvertimeType.AFTER_SHIFT, after.type)
    assertEquals(180, after.durationMinutes)

    val normal = OvertimeCalculator.evaluateQuickPunch(monday, LocalTime.of(14, 0), schedule)
    assertTrue(normal is QuickPunchSuggestion.WithinNormalShift)
  }

  @Test
  fun csvAndJsonExportImport_roundTrip() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(7, 0),
      end = LocalTime.of(21, 0),
      schedule = schedule,
      note = "Entrega, urgente",
    )

    val csv = ExportImportManager.toCsv(entries)
    val csvImported = ExportImportManager.importContent(csv)
    assertEquals(2, csvImported.entries.size)
    assertEquals(OvertimeType.BEFORE_SHIFT, csvImported.entries[0].type)
    assertEquals("Entrega, urgente", csvImported.entries[0].note)
    assertEquals(OvertimeType.AFTER_SHIFT, csvImported.entries[1].type)

    val json = ExportImportManager.toJson(entries, schedule)
    val jsonImported = ExportImportManager.importContent(json)
    assertEquals(2, jsonImported.entries.size)
    assertEquals(schedule, jsonImported.schedule)
  }

  @Test
  fun updateChecker_comparesVersionsAndParsesChangelog() {
    assertTrue(com.xlhoube.workinglate.data.UpdateChecker.isNewerVersion("v1.0.2", "1.0.1"))
    assertTrue(com.xlhoube.workinglate.data.UpdateChecker.isNewerVersion("v1.1.0", "1.0.9"))
    assertEquals(false, com.xlhoube.workinglate.data.UpdateChecker.isNewerVersion("v1.0.1", "1.0.1"))
    assertEquals(false, com.xlhoube.workinglate.data.UpdateChecker.isNewerVersion("v1.0.0", "1.0.1"))

    val sampleReleaseJson = """
      {
        "tag_name": "v1.0.2",
        "name": "Working Late v1.0.2",
        "body": "- Pop-up de atualizações com changelog",
        "html_url": "https://github.com/Xlhoube/working-late/releases/tag/v1.0.2",
        "assets": [
          {
            "name": "working-late-v1.0.2.apk",
            "browser_download_url": "https://github.com/Xlhoube/working-late/releases/download/v1.0.2/working-late-v1.0.2.apk"
          }
        ]
      }
    """.trimIndent()

    val info = com.xlhoube.workinglate.data.UpdateChecker.parseUpdateIfNewer(sampleReleaseJson, "1.0.1")
    assertEquals("v1.0.2", info?.versionTag)
    assertEquals("- Pop-up de atualizações com changelog", info?.changelog)
    assertEquals(
      "https://github.com/Xlhoube/working-late/releases/download/v1.0.2/working-late-v1.0.2.apk",
      info?.downloadUrl,
    )
  }

  @Test
  fun holiday_isClassifiedAsHoliday() {
    val entries = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(9, 0),
      end = LocalTime.of(13, 0),
      schedule = schedule,
      isHoliday = true,
    )
    assertEquals(1, entries.size)
    assertEquals(OvertimeType.HOLIDAY, entries[0].type)
    assertEquals(240, entries[0].durationMinutes)

    val quick = OvertimeCalculator.evaluateQuickPunch(monday, LocalTime.of(14, 0), schedule, isHoliday = true)
    assertTrue(quick is QuickPunchSuggestion.OvertimeDetected)
    quick as QuickPunchSuggestion.OvertimeDetected
    assertEquals(OvertimeType.HOLIDAY, quick.type)
  }

  @Test
  fun portugueseOvertimePay_followsArt268() {
    val rate = 10.0

    // 2h on workday (<= 100h/year): 1h * 10 * 1.25 (12.50) + 1h * 10 * 1.375 (13.75) = 26.25
    val workday2h = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(18, 0),
      end = LocalTime.of(20, 0),
      schedule = schedule,
    ).first()
    val payUnder100 = OvertimeCalculator.calculatePortuguesePay(workday2h, rate, over100AnnualHours = false)
    assertEquals(26.25, payUnder100.totalEur, 0.01)
    assertEquals("+25% / +37,5%", payUnder100.percentageLabel)

    // 2h on workday (> 100h/year): 1h * 10 * 1.50 (15.00) + 1h * 10 * 1.75 (17.50) = 32.50
    val payOver100 = OvertimeCalculator.calculatePortuguesePay(workday2h, rate, over100AnnualHours = true)
    assertEquals(32.50, payOver100.totalEur, 0.01)
    assertEquals("+50% / +75%", payOver100.percentageLabel)

    // 2h on holiday (<= 100h/year): 2h * 10 * 1.50 = 30.00 (+50%)
    val holiday2h = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(9, 0),
      end = LocalTime.of(11, 0),
      schedule = schedule,
      isHoliday = true,
    ).first()
    val holUnder100 = OvertimeCalculator.calculatePortuguesePay(holiday2h, rate, over100AnnualHours = false)
    assertEquals(30.0, holUnder100.totalEur, 0.01)
    assertEquals("+50%", holUnder100.percentageLabel)

    // 2h on holiday (> 100h/year): 2h * 10 * 2.00 = 40.00 (+100%)
    val holOver100 = OvertimeCalculator.calculatePortuguesePay(holiday2h, rate, over100AnnualHours = true)
    assertEquals(40.0, holOver100.totalEur, 0.01)
    assertEquals("+100%", holOver100.percentageLabel)
  }

  @Test
  fun customOvertimePercentages_overridePortugueseLaw() {
    val customSchedule = WorkSchedule(
      hourlyRateEur = 10.0,
      usePortugueseLawRates = false,
      customFirstHourPct = 50.0,
      customSubsequentHoursPct = 100.0,
      customOffDayHolidayPct = 150.0,
    )
    val workday2h = OvertimeCalculator.calculateFromRange(
      date = monday,
      start = LocalTime.of(18, 0),
      end = LocalTime.of(20, 0),
      schedule = customSchedule,
    ).first()
    // 1h * 10 * 1.50 (15.0) + 1h * 10 * 2.00 (20.0) = 35.0
    val pay = OvertimeCalculator.calculatePay(workday2h, customSchedule)
    assertEquals(35.0, pay.totalEur, 0.01)
    assertEquals("+50% / +100%", pay.percentageLabel)
  }

  @Test
  fun portugueseHolidays_detectsFixedAndMovableHolidays() {
    // Fixed holidays
    assertEquals("Dia da Liberdade", com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(LocalDate.of(2026, 4, 25)))
    assertEquals("Natal", com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(LocalDate.of(2026, 12, 25)))
    // Movable holidays in 2026 (Easter Sunday = April 5, 2026)
    assertEquals("Sexta-feira Santa", com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(LocalDate.of(2026, 4, 3)))
    assertEquals("Domingo de Páscoa", com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(LocalDate.of(2026, 4, 5)))
    assertEquals("Corpo de Deus", com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(LocalDate.of(2026, 6, 4)))
    // Auto-classified as HOLIDAY even when isHoliday = false
    val corpoDeDeus = OvertimeCalculator.calculateFromRange(
      date = LocalDate.of(2026, 6, 4), // Thursday
      start = LocalTime.of(10, 0),
      end = LocalTime.of(12, 0),
      schedule = schedule,
      isHoliday = false,
    )
    assertEquals(1, corpoDeDeus.size)
    assertEquals(OvertimeType.HOLIDAY, corpoDeDeus[0].type)
  }
}
