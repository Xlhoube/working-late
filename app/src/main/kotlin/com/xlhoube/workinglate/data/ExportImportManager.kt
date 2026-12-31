package com.xlhoube.workinglate.data

import com.xlhoube.workinglate.domain.OvertimeCalculator
import com.xlhoube.workinglate.domain.OvertimeEntry
import com.xlhoube.workinglate.domain.OvertimeType
import com.xlhoube.workinglate.domain.WorkSchedule
import java.time.Instant
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ExportPayload(
  val schemaVersion: Int = 1,
  val app: String = "Working Late",
  val exportedAt: String = Instant.now().toString(),
  val schedule: WorkSchedule,
  val entries: List<OvertimeEntry>,
)

data class ImportResult(
  val entries: List<OvertimeEntry>,
  val schedule: WorkSchedule? = null,
)

object ExportImportManager {
  private val prettyJson = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  /**
   * Exports entries to UTF-8 CSV (with BOM for Excel compatibility).
   */
  fun toCsv(entries: List<OvertimeEntry>): String {
    val sb = StringBuilder()
    sb.append('\uFEFF') // UTF-8 BOM
    sb.appendLine("id,data,tipo,tipo_codigo,hora_inicio,hora_fim,duracao_minutos,duracao_formatada,nota")
    for (entry in entries) {
      sb.append(escapeCsv(entry.id)).append(',')
      sb.append(escapeCsv(entry.date)).append(',')
      sb.append(escapeCsv(entry.type.labelPt)).append(',')
      sb.append(escapeCsv(entry.type.name)).append(',')
      sb.append(escapeCsv(entry.startTime)).append(',')
      sb.append(escapeCsv(entry.endTime)).append(',')
      sb.append(entry.durationMinutes).append(',')
      sb.append(escapeCsv(OvertimeCalculator.formatDuration(entry.durationMinutes))).append(',')
      sb.appendLine(escapeCsv(entry.note))
    }
    return sb.toString()
  }

  /**
   * Exports schedule + entries to structured JSON for interchange with any other app.
   */
  fun toJson(entries: List<OvertimeEntry>, schedule: WorkSchedule): String {
    val payload = ExportPayload(
      schedule = schedule,
      entries = entries,
    )
    return prettyJson.encodeToString(payload)
  }

  /**
   * Exports a human-readable summary for quick sharing (WhatsApp, Email, Notes, etc.).
   */
  fun toPlainTextSummary(entries: List<OvertimeEntry>, schedule: WorkSchedule): String {
    val totalMins = entries.sumOf { it.durationMinutes }
    val beforeMins = entries.filter { it.type == OvertimeType.BEFORE_SHIFT }.sumOf { it.durationMinutes }
    val afterMins = entries.filter { it.type == OvertimeType.AFTER_SHIFT }.sumOf { it.durationMinutes }
    val offDayMins = entries.filter { it.type == OvertimeType.OFF_DAY }.sumOf { it.durationMinutes }
    val holidayMins = entries.filter { it.type == OvertimeType.HOLIDAY }.sumOf { it.durationMinutes }

    return buildString {
      appendLine("Working Late — Resumo de Horas Extras")
      appendLine("Horário base: ${schedule.formattedRange()}")
      appendLine("Total: ${OvertimeCalculator.formatDuration(totalMins)} (${entries.size} registos)")
      appendLine("• Antes do horário: ${OvertimeCalculator.formatDuration(beforeMins)}")
      appendLine("• Depois do horário: ${OvertimeCalculator.formatDuration(afterMins)}")
      if (offDayMins > 0) {
        appendLine("• Dias de folga: ${OvertimeCalculator.formatDuration(offDayMins)}")
      }
      if (holidayMins > 0) {
        appendLine("• Feriados: ${OvertimeCalculator.formatDuration(holidayMins)}")
      }
      appendLine()
      entries.forEach { e ->
        val notePart = if (e.note.isNotBlank()) " — ${e.note}" else ""
        appendLine(
          "${e.date} | ${e.startTime}-${e.endTime} (${OvertimeCalculator.formatDuration(e.durationMinutes)}) | ${e.type.labelPt}$notePart"
        )
      }
    }.trimEnd()
  }

  /**
   * Auto-detects JSON or CSV and imports entries.
   */
  fun importContent(rawContent: String): ImportResult {
    val cleaned = rawContent.trimStart('\uFEFF').trim()
    if (cleaned.isEmpty()) return ImportResult(emptyList())

    if (cleaned.startsWith("{") || cleaned.startsWith("[")) {
      return importJson(cleaned)
    }
    return importCsv(cleaned)
  }

  private fun importJson(content: String): ImportResult {
    if (content.startsWith("[")) {
      val list = prettyJson.decodeFromString<List<OvertimeEntry>>(content)
      return ImportResult(entries = list)
    }
    val payload = prettyJson.decodeFromString<ExportPayload>(content)
    return ImportResult(entries = payload.entries, schedule = payload.schedule)
  }

  private fun importCsv(content: String): ImportResult {
    val lines = content.lines().filter { it.isNotBlank() }
    if (lines.size <= 1) return ImportResult(emptyList())

    val header = parseCsvLine(lines.first()).map { it.trim().lowercase() }
    val idxId = header.indexOf("id")
    val idxDate = header.indexOfFirst { it in setOf("data", "date") }
    val idxTypeCode = header.indexOfFirst { it in setOf("tipo_codigo", "type_code", "type") }
    val idxTypeLabel = header.indexOfFirst { it in setOf("tipo", "category") }
    val idxStart = header.indexOfFirst { it in setOf("hora_inicio", "start_time", "inicio", "start") }
    val idxEnd = header.indexOfFirst { it in setOf("hora_fim", "end_time", "fim", "end") }
    val idxMins = header.indexOfFirst { it in setOf("duracao_minutos", "duration_minutes", "minutos", "minutes") }
    val idxNote = header.indexOfFirst { it in setOf("nota", "note", "notes", "descricao") }

    if (idxDate == -1 || idxStart == -1 || idxEnd == -1) {
      throw IllegalArgumentException("Cabeçalho CSV inválido. Esperadas colunas: data, hora_inicio, hora_fim.")
    }

    val imported = mutableListOf<OvertimeEntry>()
    for (line in lines.drop(1)) {
      val cols = parseCsvLine(line)
      val date = cols.getOrNull(idxDate)?.trim().orEmpty()
      val start = cols.getOrNull(idxStart)?.trim().orEmpty()
      val end = cols.getOrNull(idxEnd)?.trim().orEmpty()
      if (date.isBlank() || start.isBlank() || end.isBlank()) continue

      val type = parseOvertimeType(
        code = cols.getOrNull(idxTypeCode)?.trim(),
        label = cols.getOrNull(idxTypeLabel)?.trim(),
      )

      val durationMins = cols.getOrNull(idxMins)?.trim()?.toIntOrNull()
        ?: runCatching {
          val s = LocalTime.parse(start, OvertimeCalculator.timeFormatter)
          val e = LocalTime.parse(end, OvertimeCalculator.timeFormatter)
          ChronoUnit.MINUTES.between(s, e).toInt().coerceAtLeast(0)
        }.getOrDefault(0)

      if (durationMins <= 0) continue

      imported.add(
        OvertimeEntry(
          id = cols.getOrNull(idxId)?.trim()?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
          date = date,
          startTime = start,
          endTime = end,
          durationMinutes = durationMins,
          type = type,
          note = cols.getOrNull(idxNote)?.trim().orEmpty(),
        )
      )
    }

    return ImportResult(entries = imported)
  }

  private fun parseOvertimeType(code: String?, label: String?): OvertimeType {
    if (!code.isNullOrBlank()) {
      runCatching { return OvertimeType.valueOf(code.uppercase()) }
    }
    val l = (label ?: code).orEmpty().lowercase()
    return when {
      "antes" in l || "before" in l -> OvertimeType.BEFORE_SHIFT
      "feriado" in l || "holiday" in l -> OvertimeType.HOLIDAY
      "folga" in l || "off" in l -> OvertimeType.OFF_DAY
      else -> OvertimeType.AFTER_SHIFT
    }
  }

  private fun escapeCsv(value: String): String {
    return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
      "\"${value.replace("\"", "\"\"")}\""
    } else {
      value
    }
  }

  internal fun parseCsvLine(line: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
      val c = line[i]
      when {
        c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
          current.append('"')
          i++
        }
        c == '"' -> inQuotes = !inQuotes
        c == ',' && !inQuotes -> {
          result.add(current.toString())
          current.clear()
        }
        else -> current.append(c)
      }
      i++
    }
    result.add(current.toString())
    return result
  }
}
