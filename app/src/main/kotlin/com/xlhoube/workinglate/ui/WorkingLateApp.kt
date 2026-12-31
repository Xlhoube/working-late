package com.xlhoube.workinglate.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xlhoube.workinglate.domain.OvertimeCalculator
import com.xlhoube.workinglate.domain.OvertimeEntry
import com.xlhoube.workinglate.domain.OvertimeType
import com.xlhoube.workinglate.domain.QuickPunchSuggestion
import com.xlhoube.workinglate.domain.WorkSchedule
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkingLateApp(vm: OvertimeViewModel = viewModel()) {
  val context = LocalContext.current
  val schedule by vm.schedule.collectAsState()
  val entries by vm.entries.collectAsState()
  val filter by vm.selectedFilter.collectAsState()
  val statusMessage by vm.statusMessage.collectAsState()

  val snackbarHostState = remember { SnackbarHostState() }

  var showScheduleDialog by remember { mutableStateOf(false) }
  var showManualDialog by remember { mutableStateOf(false) }
  var showExportSheet by remember { mutableStateOf(false) }
  var quickSuggestion by remember { mutableStateOf<QuickPunchSuggestion?>(null) }
  var manualPrefillStart by remember { mutableStateOf("18:00") }
  var manualPrefillEnd by remember { mutableStateOf("20:00") }

  LaunchedEffect(statusMessage) {
    statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      vm.clearStatusMessage()
    }
  }

  val saveCsvLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/csv")
  ) { uri ->
    uri?.let {
      context.contentResolver.openOutputStream(it)?.use { out ->
        out.write(vm.buildCsvExport().toByteArray(Charsets.UTF_8))
      }
      snackbarHostState.currentSnackbarData?.dismiss()
    }
  }

  val saveJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json")
  ) { uri ->
    uri?.let {
      context.contentResolver.openOutputStream(it)?.use { out ->
        out.write(vm.buildJsonExport().toByteArray(Charsets.UTF_8))
      }
    }
  }

  val importLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    uri?.let {
      val content = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
      if (content != null) {
        vm.importFromText(content)
      }
    }
  }

  val filteredEntries = remember(entries, filter) {
    when (filter) {
      EntryFilter.ALL -> entries
      EntryFilter.BEFORE -> entries.filter { it.type == OvertimeType.BEFORE_SHIFT }
      EntryFilter.AFTER -> entries.filter { it.type == OvertimeType.AFTER_SHIFT }
      EntryFilter.OFF_DAY -> entries.filter { it.type == OvertimeType.OFF_DAY }
    }
  }

  val (monthTotal, monthBefore, monthAfter) = remember(entries) {
    vm.currentMonthTotals(entries)
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Working Late", fontWeight = FontWeight.Bold)
            Text(
              text = "Horário: ${schedule.formattedRange()}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(onClick = { showScheduleDialog = true }) {
            Icon(Icons.Default.Schedule, contentDescription = "Configurar horário")
          }
          IconButton(onClick = { showExportSheet = true }) {
            Icon(Icons.Default.Share, contentDescription = "Exportar / Importar")
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          manualPrefillStart = schedule.endTime.format(OvertimeCalculator.timeFormatter)
          manualPrefillEnd = schedule.endTime.plusHours(1).format(OvertimeCalculator.timeFormatter)
          showManualDialog = true
        }
      ) {
        Icon(Icons.Default.Add, contentDescription = "Registo manual")
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Quick Punch Hero Card
      item {
        Card(
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
          ),
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Registo Rápido Inteligente",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
            Text(
              text = "Deteta automaticamente se estás a trabalhar antes das ${
                schedule.startTime.format(OvertimeCalculator.timeFormatter)
              } ou depois das ${
                schedule.endTime.format(OvertimeCalculator.timeFormatter)
              }.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
            Button(
              onClick = { quickSuggestion = vm.evaluateQuickPunchNow() },
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Default.Bolt, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text("Registar Hora Extra Agora")
            }
          }
        }
      }

      // Monthly Summary Row
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SummaryMetricCard(
            title = "Este Mês",
            value = OvertimeCalculator.formatDuration(monthTotal),
            modifier = Modifier.weight(1f),
          )
          SummaryMetricCard(
            title = "Antes",
            value = OvertimeCalculator.formatDuration(monthBefore),
            modifier = Modifier.weight(1f),
          )
          SummaryMetricCard(
            title = "Depois",
            value = OvertimeCalculator.formatDuration(monthAfter),
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Filter Chips
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(EntryFilter.entries) { item ->
            FilterChip(
              selected = filter == item,
              onClick = { vm.setFilter(item) },
              label = { Text(item.labelPt) },
            )
          }
        }
      }

      // Empty State or Entries List
      if (filteredEntries.isEmpty()) {
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "Sem registos de horas extras.\nUsa o Registo Rápido ou o botão +.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        items(filteredEntries, key = { it.id }) { entry ->
          OvertimeEntryCard(
            entry = entry,
            onDelete = { vm.deleteEntry(entry.id) },
          )
        }
      }

      item { Spacer(Modifier.height(72.dp)) }
    }
  }

  // Quick Punch Dialog
  quickSuggestion?.let { suggestion ->
    QuickPunchDialog(
      suggestion = suggestion,
      onDismiss = { quickSuggestion = null },
      onConfirmOvertime = { detected, note ->
        vm.confirmQuickPunch(detected, note)
        quickSuggestion = null
      },
      onChooseManualBefore = {
        quickSuggestion = null
        manualPrefillStart = schedule.startTime.minusHours(1).format(OvertimeCalculator.timeFormatter)
        manualPrefillEnd = schedule.startTime.format(OvertimeCalculator.timeFormatter)
        showManualDialog = true
      },
      onChooseManualAfter = {
        quickSuggestion = null
        manualPrefillStart = schedule.endTime.format(OvertimeCalculator.timeFormatter)
        manualPrefillEnd = schedule.endTime.plusHours(1).format(OvertimeCalculator.timeFormatter)
        showManualDialog = true
      },
    )
  }

  // Manual Entry Dialog
  if (showManualDialog) {
    ManualEntryDialog(
      schedule = schedule,
      initialStart = manualPrefillStart,
      initialEnd = manualPrefillEnd,
      onDismiss = { showManualDialog = false },
      onSave = { date, start, end, note ->
        if (vm.addManualRange(date, start, end, note)) {
          showManualDialog = false
        }
      },
    )
  }

  // Schedule Config Dialog
  if (showScheduleDialog) {
    ScheduleDialog(
      current = schedule,
      onDismiss = { showScheduleDialog = false },
      onSave = { updated ->
        vm.updateSchedule(updated)
        showScheduleDialog = false
      },
    )
  }

  // Export / Import Bottom Sheet
  if (showExportSheet) {
    ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Exportar & Importar Dados",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Exporta em CSV ou JSON para abrir em Excel, Google Sheets ou qualquer outra aplicação.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))

        Button(
          onClick = {
            shareFile(
              context = context,
              fileName = "working_late_${LocalDate.now()}.csv",
              mimeType = "text/csv",
              content = vm.buildCsvExport(),
            )
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.Share, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Partilhar CSV (outra app / Excel)")
        }

        FilledTonalButton(
          onClick = {
            saveCsvLauncher.launch("working_late_${LocalDate.now()}.csv")
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.FileDownload, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Guardar ficheiro CSV")
        }

        FilledTonalButton(
          onClick = {
            shareFile(
              context = context,
              fileName = "working_late_${LocalDate.now()}.json",
              mimeType = "application/json",
              content = vm.buildJsonExport(),
            )
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.Share, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Partilhar JSON (backup estruturado)")
        }

        OutlinedButton(
          onClick = {
            saveJsonLauncher.launch("working_late_${LocalDate.now()}.json")
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.FileDownload, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Guardar ficheiro JSON")
        }

        OutlinedButton(
          onClick = {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_SUBJECT, "Working Late — Horas Extras")
              putExtra(Intent.EXTRA_TEXT, vm.buildTextSummary())
            }
            context.startActivity(Intent.createChooser(sendIntent, "Partilhar resumo"))
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.Share, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Partilhar Resumo em Texto")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        OutlinedButton(
          onClick = {
            importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain", "*/*"))
            showExportSheet = false
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Default.FileUpload, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Importar CSV ou JSON")
        }

        Spacer(Modifier.height(20.dp))
      }
    }
  }
}

@Composable
private fun SummaryMetricCard(title: String, value: String, modifier: Modifier = Modifier) {
  Card(
    modifier = modifier,
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun OvertimeEntryCard(entry: OvertimeEntry, onDelete: () -> Unit) {
  val (badgeColor, icon) = overtimeVisuals(entry.type)
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        color = badgeColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(icon, contentDescription = null, tint = badgeColor)
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = entry.type.labelPt,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = badgeColor,
          )
          Text(
            text = "• ${OvertimeCalculator.formatDuration(entry.durationMinutes)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
        Text(
          text = "${entry.date}  |  ${entry.startTime} – ${entry.endTime}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (entry.note.isNotBlank()) {
          Text(
            text = entry.note,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
      }
      IconButton(onClick = onDelete) {
        Icon(
          Icons.Default.Delete,
          contentDescription = "Eliminar",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

private fun overtimeVisuals(type: OvertimeType): Pair<Color, ImageVector> = when (type) {
  OvertimeType.BEFORE_SHIFT -> Color(0xFFD97706) to Icons.Default.WbSunny
  OvertimeType.AFTER_SHIFT -> Color(0xFF4F46E5) to Icons.Default.NightsStay
  OvertimeType.OFF_DAY -> Color(0xFF0D9488) to Icons.Default.Weekend
}

@Composable
private fun QuickPunchDialog(
  suggestion: QuickPunchSuggestion,
  onDismiss: () -> Unit,
  onConfirmOvertime: (QuickPunchSuggestion.OvertimeDetected, String) -> Unit,
  onChooseManualBefore: () -> Unit,
  onChooseManualAfter: () -> Unit,
) {
  when (suggestion) {
    is QuickPunchSuggestion.OvertimeDetected -> {
      var note by remember { mutableStateOf("") }
      AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(suggestion.headline, fontWeight = FontWeight.Bold) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(suggestion.detail)
            Text(
              text = "Período: ${suggestion.startTime.format(OvertimeCalculator.timeFormatter)} – ${
                suggestion.endTime.format(OvertimeCalculator.timeFormatter)
              }",
              fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
              value = note,
              onValueChange = { note = it },
              label = { Text("Nota opcional") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        },
        confirmButton = {
          Button(onClick = { onConfirmOvertime(suggestion, note) }) {
            Text("Confirmar Registo")
          }
        },
        dismissButton = {
          TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
      )
    }

    is QuickPunchSuggestion.WithinNormalShift -> {
      AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dentro do horário normal") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              "Agora são ${suggestion.currentTime.format(OvertimeCalculator.timeFormatter)}, dentro do teu horário (${suggestion.schedule.formattedRange()})."
            )
            Text("Queres registar uma hora extra manualmente?")
          }
        },
        confirmButton = {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onChooseManualBefore) { Text("Antes") }
            Button(onClick = onChooseManualAfter) { Text("Depois") }
          }
        },
        dismissButton = {
          TextButton(onClick = onDismiss) { Text("Fechar") }
        },
      )
    }
  }
}

@Composable
private fun ManualEntryDialog(
  schedule: WorkSchedule,
  initialStart: String,
  initialEnd: String,
  onDismiss: () -> Unit,
  onSave: (LocalDate, LocalTime, LocalTime, String) -> Unit,
) {
  var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
  var startText by remember { mutableStateOf(initialStart) }
  var endText by remember { mutableStateOf(initialEnd) }
  var note by remember { mutableStateOf("") }

  val parsedDate = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
  val parsedStart = runCatching { LocalTime.parse(startText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedEnd = runCatching { LocalTime.parse(endText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()

  val previewEntries = remember(parsedDate, parsedStart, parsedEnd, schedule) {
    if (parsedDate != null && parsedStart != null && parsedEnd != null) {
      OvertimeCalculator.calculateFromRange(parsedDate, parsedStart, parsedEnd, schedule)
    } else {
      emptyList()
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Registo Manual", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = dateText,
          onValueChange = { dateText = it },
          label = { Text("Data (AAAA-MM-DD)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = startText,
            onValueChange = { startText = it },
            label = { Text("Início (HH:mm)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = endText,
            onValueChange = { endText = it },
            label = { Text("Fim (HH:mm)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Nota opcional") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        // Live automatic classification preview
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp)) {
            if (parsedDate == null || parsedStart == null || parsedEnd == null) {
              Text(
                "Usa o formato AAAA-MM-DD e HH:mm.",
                style = MaterialTheme.typography.bodySmall,
              )
            } else if (!parsedEnd.isAfter(parsedStart)) {
              Text(
                "A hora de fim tem de ser posterior à hora de início.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            } else if (previewEntries.isEmpty()) {
              Text(
                "Sem horas extras (dentro do horário ${schedule.formattedRange()}).",
                style = MaterialTheme.typography.bodySmall,
              )
            } else {
              Text(
                "Deteção automática:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
              )
              previewEntries.forEach { e ->
                Text(
                  "• ${e.type.labelPt}: ${e.startTime}–${e.endTime} (${OvertimeCalculator.formatDuration(e.durationMinutes)})",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = parsedDate != null && parsedStart != null && parsedEnd != null && previewEntries.isNotEmpty(),
        onClick = {
          if (parsedDate != null && parsedStart != null && parsedEnd != null) {
            onSave(parsedDate, parsedStart, parsedEnd, note)
          }
        },
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
private fun ScheduleDialog(
  current: WorkSchedule,
  onDismiss: () -> Unit,
  onSave: (WorkSchedule) -> Unit,
) {
  var startText by remember { mutableStateOf(current.startTime.format(OvertimeCalculator.timeFormatter)) }
  var endText by remember { mutableStateOf(current.endTime.format(OvertimeCalculator.timeFormatter)) }
  var selectedDays by remember { mutableStateOf(current.workDays) }

  val parsedStart = runCatching { LocalTime.parse(startText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedEnd = runCatching { LocalTime.parse(endText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val valid = parsedStart != null && parsedEnd != null && parsedEnd.isAfter(parsedStart)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Horário de Trabalho", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          "Define o teu horário normal para a app identificar automaticamente horas extras antes e depois.",
          style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = startText,
            onValueChange = { startText = it },
            label = { Text("Entrada (HH:mm)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = endText,
            onValueChange = { endText = it },
            label = { Text("Saída (HH:mm)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Text("Dias úteis:", style = MaterialTheme.typography.labelMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items((1..7).toList()) { day ->
            val selected = day in selectedDays
            FilterChip(
              selected = selected,
              onClick = {
                selectedDays = if (selected) selectedDays - day else selectedDays + day
              },
              label = { Text(OvertimeCalculator.dayOfWeekShortPt(day)) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = valid,
        onClick = {
          if (parsedStart != null && parsedEnd != null) {
            onSave(
              WorkSchedule(
                startHour = parsedStart.hour,
                startMinute = parsedStart.minute,
                endHour = parsedEnd.hour,
                endMinute = parsedEnd.minute,
                workDays = selectedDays,
              )
            )
          }
        },
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

private fun shareFile(context: Context, fileName: String, mimeType: String, content: String) {
  val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
  val file = File(exportDir, fileName)
  file.writeText(content, Charsets.UTF_8)
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = mimeType
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  context.startActivity(Intent.createChooser(intent, "Exportar horas extras"))
}
