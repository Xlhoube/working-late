package com.xlhoube.workinglate.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkingLateApp(vm: OvertimeViewModel = viewModel()) {
  val context = LocalContext.current
  val hasScheduleConfigured by vm.hasScheduleConfigured.collectAsState()
  val schedule by vm.schedule.collectAsState()
  val entries by vm.entries.collectAsState()
  val activePunch by vm.activePunch.collectAsState()
  val statusMessage by vm.statusMessage.collectAsState()
  val availableUpdate by vm.availableUpdate.collectAsState()
  val isDownloadingUpdate by vm.isDownloadingUpdate.collectAsState()

  val snackbarHostState = remember { SnackbarHostState() }

  var showScheduleDialog by remember { mutableStateOf(false) }
  var showHourlyRateDialog by remember { mutableStateOf(false) }
  var showLawDialog by remember { mutableStateOf(false) }
  var showAgendaPicker by remember { mutableStateOf(false) }
  var selectedDateFilter by remember { mutableStateOf<String?>(null) }
  var pendingQuickPunchAfterSchedule by remember { mutableStateOf(false) }
  var showManualDialog by remember { mutableStateOf(false) }
  var editingEntry by remember { mutableStateOf<OvertimeEntry?>(null) }
  var showExportSheet by remember { mutableStateOf(false) }
  var exportMonth by remember { mutableStateOf<java.time.YearMonth?>(java.time.YearMonth.now()) }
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

  val filteredEntries = remember(entries, selectedDateFilter) {
    val date = selectedDateFilter
    if (date == null) entries else entries.filter { it.date == date }
  }

  var selectedPeriod by remember { mutableStateOf(SummaryPeriod.MONTH) }
  val periodSummary = remember(entries, selectedPeriod, schedule) {
    vm.periodTotals(entries, selectedPeriod, schedule)
  }
  val over100Annual = remember(entries) { vm.isOver100AnnualHours(entries) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("Working Late", fontWeight = FontWeight.SemiBold)
            Text(
              text = if (hasScheduleConfigured) {
                if (schedule.hourlyRateEur > 0.0) {
                  "${schedule.formattedRange()} · ${OvertimeCalculator.formatEur(schedule.hourlyRateEur)}/h"
                } else {
                  schedule.formattedRange()
                }
              } else {
                "Sem horário definido"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          var showMenu by remember { mutableStateOf(false) }
          Box {
            IconButton(onClick = { showMenu = true }) {
              Icon(Icons.Default.Menu, contentDescription = "Menu")
            }
            DropdownMenu(
              expanded = showMenu,
              onDismissRequest = { showMenu = false },
            ) {
              DropdownMenuItem(
                text = {
                  Text(
                    if (hasScheduleConfigured) "Editar horário de trabalho" else "Adicionar horário de trabalho"
                  )
                },
                onClick = {
                  showMenu = false
                  showScheduleDialog = true
                },
              )
              DropdownMenuItem(
                text = {
                  Text(
                    if (schedule.hourlyRateEur > 0.0) "Editar valor da hora" else "Adicionar valor da hora"
                  )
                },
                onClick = {
                  showMenu = false
                  showHourlyRateDialog = true
                },
              )
              DropdownMenuItem(
                text = { Text("Lei do trabalho e percentagens") },
                onClick = {
                  showMenu = false
                  showLawDialog = true
                },
              )
              DropdownMenuItem(
                text = { Text("Exportar / Importar") },
                onClick = {
                  showMenu = false
                  showExportSheet = true
                },
              )
              DropdownMenuItem(
                text = { Text("Procurar atualizações") },
                onClick = {
                  showMenu = false
                  vm.checkForUpdatesManually()
                },
              )
            }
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
        },
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Adicionar")
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
    ) {
      // Quick Punch Action
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Quick Punch & Live Start/Stop Row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              if (!hasScheduleConfigured) {
                pendingQuickPunchAfterSchedule = true
                showScheduleDialog = true
              } else {
                quickSuggestion = vm.evaluateQuickPunchNow()
              }
            },
            modifier = Modifier
              .weight(1f)
              .height(48.dp),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Registo Rápido")
          }
          if (activePunch == null) {
            OutlinedButton(
              onClick = {
                if (!hasScheduleConfigured) {
                  showScheduleDialog = true
                } else {
                  vm.startPunch()
                }
              },
              modifier = Modifier
                .weight(0.75f)
                .height(48.dp),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text("Iniciar")
            }
          } else {
            Button(
              onClick = { vm.stopPunch() },
              modifier = Modifier
                .weight(0.95f)
                .height(48.dp),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text("Terminar (${activePunch?.startTime})")
            }
          }
        }

        // Period Selector (Semana / Mês / Ano)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          SummaryPeriod.entries.forEachIndexed { index, period ->
            SegmentedButton(
              selected = selectedPeriod == period,
              onClick = { selectedPeriod = period },
              shape = SegmentedButtonDefaults.itemShape(
                index = index,
                count = SummaryPeriod.entries.size,
              ),
              label = { Text(period.labelPt) },
            )
          }
        }

        // Plain Period Summary
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          SummaryItem(
            label = selectedPeriod.labelPt,
            value = OvertimeCalculator.formatDuration(periodSummary.totalMinutes),
          )
          SummaryItem(
            label = "Antes",
            value = OvertimeCalculator.formatDuration(periodSummary.beforeMinutes),
          )
          SummaryItem(
            label = "Depois",
            value = OvertimeCalculator.formatDuration(periodSummary.afterMinutes),
          )
          if (schedule.hourlyRateEur > 0.0) {
            SummaryItem(
              label = "Valor",
              value = OvertimeCalculator.formatEur(periodSummary.totalEur),
            )
          }
        }

        // Agenda Date Search
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { showAgendaPicker = true },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.CalendarToday,
              contentDescription = null,
              modifier = Modifier.padding(end = 8.dp),
            )
            Text(selectedDateFilter?.let { "Dia: $it" } ?: "Agenda: Pesquisar dia")
          }
          if (selectedDateFilter != null) {
            TextButton(onClick = { selectedDateFilter = null }) {
              Text("Limpar")
            }
          }
        }
      }

      HorizontalDivider()

      // Flat Entries List
      if (filteredEntries.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = selectedDateFilter?.let { "Sem registos para $it." } ?: "Sem registos.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
          items(filteredEntries, key = { it.id }) { entry ->
            OvertimeEntryRow(
              entry = entry,
              schedule = schedule,
              over100AnnualHours = over100Annual,
              onClick = { editingEntry = entry },
              onDelete = { vm.deleteEntry(entry.id) },
            )
            HorizontalDivider()
          }
          item { Spacer(Modifier.height(80.dp)) }
        }
      }
    }
  }

  // Update Available Pop-up
  availableUpdate?.let { update ->
    AlertDialog(
      onDismissRequest = { vm.dismissUpdate() },
      title = {
        Text(
          text = "Nova atualização (${update.versionTag})",
          fontWeight = FontWeight.SemiBold,
        )
      },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "O que foi atualizado:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = update.changelog,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      },
      confirmButton = {
        Button(
          enabled = !isDownloadingUpdate,
          onClick = {
            if (!context.packageManager.canRequestPackageInstalls()) {
              val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
              )
              context.startActivity(settingsIntent)
            } else {
              vm.downloadUpdate(
                update = update,
                onApkReady = { apkFile -> installApk(context, apkFile) },
                onFallbackUrl = { url ->
                  context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                },
              )
            }
          },
        ) {
          Text(if (isDownloadingUpdate) "A transferir..." else "Atualizar")
        }
      },
      dismissButton = {
        TextButton(
          enabled = !isDownloadingUpdate,
          onClick = { vm.dismissUpdate() },
        ) {
          Text("Mais tarde")
        }
      },
    )
  }

  // Quick Punch Dialog
  quickSuggestion?.let { suggestion ->
    QuickPunchDialog(
      suggestion = suggestion,
      onDismiss = { quickSuggestion = null },
      onConfirmOvertime = { detected, note, isHoliday ->
        vm.confirmQuickPunch(detected, note, isHoliday)
        quickSuggestion = null
      },
      onMarkTodayAsHoliday = {
        quickSuggestion = vm.evaluateQuickPunchNow(isHoliday = true)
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

  // Manual / Edit Entry Dialog
  if (showManualDialog || editingEntry != null) {
    val currentEdit = editingEntry
    ManualEntryDialog(
      schedule = schedule,
      initialDate = currentEdit?.date ?: LocalDate.now().toString(),
      initialStart = currentEdit?.startTime ?: manualPrefillStart,
      initialEnd = currentEdit?.endTime ?: manualPrefillEnd,
      initialNote = currentEdit?.note ?: "",
      initialTag = currentEdit?.tag ?: "",
      initialHoliday = currentEdit?.type == OvertimeType.HOLIDAY,
      title = if (currentEdit != null) "Editar Registo" else "Novo Registo",
      onDismiss = {
        showManualDialog = false
        editingEntry = null
      },
      onSave = { date, start, end, note, isHoliday, tag ->
        val ok = if (currentEdit != null) {
          vm.updateEntry(currentEdit.id, date, start, end, note, isHoliday, tag)
        } else {
          vm.addManualRange(date, start, end, note, isHoliday, tag)
        }
        if (ok) {
          showManualDialog = false
          editingEntry = null
        }
      },
    )
  }

  // Schedule Config Dialog
  if (showScheduleDialog) {
    ScheduleDialog(
      current = schedule,
      promptMessage = if (pendingQuickPunchAfterSchedule) {
        "Define primeiro o teu horário de trabalho para usar o Registo Rápido."
      } else {
        null
      },
      onDismiss = {
        showScheduleDialog = false
        pendingQuickPunchAfterSchedule = false
      },
      onSave = { updated ->
        vm.updateSchedule(updated)
        showScheduleDialog = false
        if (pendingQuickPunchAfterSchedule) {
          pendingQuickPunchAfterSchedule = false
          quickSuggestion = vm.evaluateQuickPunchNow()
        }
      },
    )
  }

  // Hourly Rate Dialog
  if (showHourlyRateDialog) {
    HourlyRateDialog(
      current = schedule,
      onDismiss = { showHourlyRateDialog = false },
      onSave = { updated ->
        vm.updateSchedule(updated)
        showHourlyRateDialog = false
      },
    )
  }

  // Labour Law & Percentages Dialog
  if (showLawDialog) {
    LabourLawDialog(
      current = schedule,
      onDismiss = { showLawDialog = false },
      onSave = { updated ->
        vm.updateSchedule(updated)
        showLawDialog = false
      },
    )
  }

  // Agenda Date Picker Dialog
  if (showAgendaPicker) {
    val initialMillis = remember(selectedDateFilter) {
      val date = selectedDateFilter?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
      date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
      onDismissRequest = { showAgendaPicker = false },
      confirmButton = {
        Button(
          onClick = {
            datePickerState.selectedDateMillis?.let { millis ->
              val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
              selectedDateFilter = picked.format(OvertimeCalculator.dateFormatter)
            }
            showAgendaPicker = false
          }
        ) {
          Text("Pesquisar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showAgendaPicker = false }) {
          Text("Cancelar")
        }
      },
    ) {
      DatePicker(state = datePickerState)
    }
  }

  // Export / Import Sheet
  if (showExportSheet) {
    val monthFilterStr = exportMonth?.toString()
    val suffix = monthFilterStr ?: LocalDate.now().toString()
    ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Exportar / Importar",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )

        // Monthly report filter row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = {
              exportMonth = (exportMonth ?: java.time.YearMonth.now()).minusMonths(1)
            }
          ) {
            Text("<")
          }
          TextButton(
            onClick = {
              exportMonth = if (exportMonth == null) java.time.YearMonth.now() else null
            }
          ) {
            Text(monthFilterStr?.let { "Mês: $it" } ?: "Todos os meses")
          }
          TextButton(
            onClick = {
              exportMonth = (exportMonth ?: java.time.YearMonth.now()).plusMonths(1)
            }
          ) {
            Text(">")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              shareFile(
                context = context,
                fileName = "working_late_$suffix.csv",
                mimeType = "text/csv",
                content = vm.buildCsvExport(monthFilterStr),
              )
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Partilhar CSV")
          }
          OutlinedButton(
            onClick = {
              saveCsvLauncher.launch("working_late_$suffix.csv")
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Guardar CSV")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              shareFile(
                context = context,
                fileName = "working_late_$suffix.json",
                mimeType = "application/json",
                content = vm.buildJsonExport(monthFilterStr),
              )
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Partilhar JSON")
          }
          OutlinedButton(
            onClick = {
              saveJsonLauncher.launch("working_late_$suffix.json")
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Guardar JSON")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Working Late ($suffix)")
                putExtra(Intent.EXTRA_TEXT, vm.buildTextSummary(monthFilterStr))
              }
              context.startActivity(Intent.createChooser(sendIntent, "Partilhar texto"))
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Partilhar Texto")
          }
          OutlinedButton(
            onClick = {
              importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain", "*/*"))
              showExportSheet = false
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Importar")
          }
        }

        Spacer(Modifier.height(12.dp))
      }
    }
  }
}

@Composable
private fun SummaryItem(label: String, value: String) {
  Column {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
private fun OvertimeEntryRow(
  entry: OvertimeEntry,
  schedule: WorkSchedule,
  over100AnnualHours: Boolean,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  val pay = remember(entry, schedule, over100AnnualHours) {
    OvertimeCalculator.calculatePay(entry, schedule, over100AnnualHours)
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = entry.type.labelPt,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = OvertimeCalculator.formatDuration(entry.durationMinutes),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = pay.percentageLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      val tagSuffix = if (entry.tag.isNotBlank()) " · ${entry.tag}" else ""
      val paySuffix = if (schedule.hourlyRateEur > 0.0) " · ${OvertimeCalculator.formatEur(pay.totalEur)}" else ""
      Text(
        text = "${entry.date} · ${entry.startTime}–${entry.endTime}$tagSuffix$paySuffix",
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

@Composable
private fun CleanTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    placeholder = placeholder?.let { { Text(it) } },
    singleLine = true,
    shape = RoundedCornerShape(8.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
      unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
      focusedBorderColor = MaterialTheme.colorScheme.primary,
      unfocusedBorderColor = MaterialTheme.colorScheme.outline,
      focusedLabelColor = MaterialTheme.colorScheme.primary,
      unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    modifier = modifier,
  )
}

@Composable
private fun QuickPunchDialog(
  suggestion: QuickPunchSuggestion,
  onDismiss: () -> Unit,
  onConfirmOvertime: (QuickPunchSuggestion.OvertimeDetected, String, Boolean) -> Unit,
  onMarkTodayAsHoliday: () -> Unit,
  onChooseManualBefore: () -> Unit,
  onChooseManualAfter: () -> Unit,
) {
  when (suggestion) {
    is QuickPunchSuggestion.OvertimeDetected -> {
      var note by remember { mutableStateOf("") }
      var isHoliday by remember(suggestion) { mutableStateOf(suggestion.type == OvertimeType.HOLIDAY) }
      AlertDialog(
        onDismissRequest = onDismiss,
        title = {
          Text(
            text = if (isHoliday) OvertimeType.HOLIDAY.labelPt else suggestion.type.labelPt,
            fontWeight = FontWeight.SemiBold,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "${suggestion.startTime.format(OvertimeCalculator.timeFormatter)} – ${
                suggestion.endTime.format(OvertimeCalculator.timeFormatter)
              } (${OvertimeCalculator.formatDuration(suggestion.durationMinutes)})",
              fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = isHoliday,
                onCheckedChange = { isHoliday = it },
              )
              Text("Dia feriado")
            }
            CleanTextField(
              value = note,
              onValueChange = { note = it },
              label = "Nota (opcional)",
              modifier = Modifier.fillMaxWidth(),
            )
          }
        },
        confirmButton = {
          Button(onClick = { onConfirmOvertime(suggestion, note, isHoliday) }) {
            Text("Registar")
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
        title = {
          Text(
            text = "Erro: Dentro do horário",
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Não é possível registar hora extra às ${suggestion.currentTime.format(OvertimeCalculator.timeFormatter)} porque está dentro do teu horário de trabalho (${suggestion.schedule.formattedRange()}).",
              color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = onMarkTodayAsHoliday,
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text("Hoje é feriado")
            }
          }
        },
        confirmButton = {},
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
  initialDate: String = LocalDate.now().toString(),
  initialStart: String,
  initialEnd: String,
  initialNote: String = "",
  initialTag: String = "",
  initialHoliday: Boolean = false,
  title: String = "Novo Registo",
  onDismiss: () -> Unit,
  onSave: (LocalDate, LocalTime, LocalTime, String, Boolean, String) -> Unit,
) {
  var dateText by remember { mutableStateOf(initialDate) }
  var startText by remember { mutableStateOf(initialStart) }
  var endText by remember { mutableStateOf(initialEnd) }
  var note by remember { mutableStateOf(initialNote) }
  var tag by remember { mutableStateOf(initialTag) }
  var isHoliday by remember { mutableStateOf(initialHoliday) }

  val parsedDate = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
  val parsedStart = runCatching { LocalTime.parse(startText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedEnd = runCatching { LocalTime.parse(endText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val nationalHolidayName = remember(parsedDate) {
    parsedDate?.let { com.xlhoube.workinglate.domain.PortugueseHolidays.holidayName(it) }
  }
  val effectiveHoliday = isHoliday || nationalHolidayName != null

  val previewEntries = remember(parsedDate, parsedStart, parsedEnd, schedule, effectiveHoliday) {
    if (parsedDate != null && parsedStart != null && parsedEnd != null) {
      OvertimeCalculator.calculateFromRange(
        date = parsedDate,
        start = parsedStart,
        end = parsedEnd,
        schedule = schedule,
        isHoliday = effectiveHoliday,
      )
    } else {
      emptyList()
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CleanTextField(
          value = dateText,
          onValueChange = { dateText = it },
          label = "Data (AAAA-MM-DD)",
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          CleanTextField(
            value = startText,
            onValueChange = { startText = it },
            label = "Início",
            modifier = Modifier.weight(1f),
          )
          CleanTextField(
            value = endText,
            onValueChange = { endText = it },
            label = "Fim",
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          CleanTextField(
            value = tag,
            onValueChange = { tag = it },
            label = "Local / Projeto",
            modifier = Modifier.weight(1f),
          )
          CleanTextField(
            value = note,
            onValueChange = { note = it },
            label = "Nota",
            modifier = Modifier.weight(1f),
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(
            checked = effectiveHoliday,
            enabled = nationalHolidayName == null,
            onCheckedChange = { isHoliday = it },
          )
          Text(
            text = nationalHolidayName?.let { "Feriado: $it" } ?: "Dia feriado (ex.: municipal)",
            style = MaterialTheme.typography.bodyMedium,
          )
        }

        if (parsedDate == null || parsedStart == null || parsedEnd == null) {
          Text(
            "Formato: AAAA-MM-DD e HH:mm",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else if (!parsedEnd.isAfter(parsedStart)) {
          Text(
            "Erro: A hora de fim tem de ser posterior ao início.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        } else if (previewEntries.isEmpty()) {
          Text(
            "Erro: Não é possível marcar horas extras dentro do horário de trabalho (${schedule.formattedRange()}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        } else {
          previewEntries.forEach { e ->
            Text(
              "${e.type.labelPt}: ${e.startTime}–${e.endTime} (${OvertimeCalculator.formatDuration(e.durationMinutes)})",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = parsedDate != null && parsedStart != null && parsedEnd != null && previewEntries.isNotEmpty(),
        onClick = {
          if (parsedDate != null && parsedStart != null && parsedEnd != null) {
            onSave(parsedDate, parsedStart, parsedEnd, note, isHoliday, tag)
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
  promptMessage: String? = null,
  onDismiss: () -> Unit,
  onSave: (WorkSchedule) -> Unit,
) {
  var startText by remember { mutableStateOf(current.startTime.format(OvertimeCalculator.timeFormatter)) }
  var endText by remember { mutableStateOf(current.endTime.format(OvertimeCalculator.timeFormatter)) }
  var lunchStartText by remember { mutableStateOf(current.lunchStartTime.format(OvertimeCalculator.timeFormatter)) }
  var lunchEndText by remember { mutableStateOf(current.lunchEndTime.format(OvertimeCalculator.timeFormatter)) }
  var hourlyRateText by remember {
    mutableStateOf(if (current.hourlyRateEur > 0.0) current.hourlyRateEur.toString() else "")
  }
  var selectedDays by remember { mutableStateOf(current.workDays) }

  val parsedStart = runCatching { LocalTime.parse(startText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedEnd = runCatching { LocalTime.parse(endText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedLunchStart = runCatching { LocalTime.parse(lunchStartText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedLunchEnd = runCatching { LocalTime.parse(lunchEndText.trim(), OvertimeCalculator.timeFormatter) }.getOrNull()
  val parsedRate = hourlyRateText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
  val valid = parsedStart != null && parsedEnd != null && parsedEnd.isAfter(parsedStart) &&
    parsedLunchStart != null && parsedLunchEnd != null && parsedLunchEnd.isAfter(parsedLunchStart)

  val dayLabels = listOf(1 to "2ª", 2 to "3ª", 3 to "4ª", 4 to "5ª", 5 to "6ª", 6 to "Sá", 7 to "Do")

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Horário de Trabalho", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (promptMessage != null) {
          Text(
            text = promptMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          CleanTextField(
            value = startText,
            onValueChange = { startText = it },
            label = "Entrada",
            modifier = Modifier.weight(1f),
          )
          CleanTextField(
            value = endText,
            onValueChange = { endText = it },
            label = "Saída",
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          CleanTextField(
            value = lunchStartText,
            onValueChange = { lunchStartText = it },
            label = "Almoço início",
            modifier = Modifier.weight(1f),
          )
          CleanTextField(
            value = lunchEndText,
            onValueChange = { lunchEndText = it },
            label = "Almoço fim",
            modifier = Modifier.weight(1f),
          )
        }
        CleanTextField(
          value = hourlyRateText,
          onValueChange = { hourlyRateText = it },
          label = "Valor/hora normal (€)",
          placeholder = "Ex.: 10.00",
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          dayLabels.forEach { (day, label) ->
            val selected = day in selectedDays
            Surface(
              onClick = {
                selectedDays = if (selected) selectedDays - day else selectedDays + day
              },
              color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(6.dp),
              modifier = Modifier
                .weight(1f)
                .height(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = valid,
        onClick = {
          if (parsedStart != null && parsedEnd != null && parsedLunchStart != null && parsedLunchEnd != null) {
            onSave(
              current.copy(
                startHour = parsedStart.hour,
                startMinute = parsedStart.minute,
                endHour = parsedEnd.hour,
                endMinute = parsedEnd.minute,
                lunchStartHour = parsedLunchStart.hour,
                lunchStartMinute = parsedLunchStart.minute,
                lunchEndHour = parsedLunchEnd.hour,
                lunchEndMinute = parsedLunchEnd.minute,
                workDays = selectedDays,
                hourlyRateEur = parsedRate,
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

@Composable
private fun HourlyRateDialog(
  current: WorkSchedule,
  onDismiss: () -> Unit,
  onSave: (WorkSchedule) -> Unit,
) {
  var rateText by remember {
    mutableStateOf(if (current.hourlyRateEur > 0.0) current.hourlyRateEur.toString() else "")
  }
  val parsedRate = rateText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Valor da Hora", fontWeight = FontWeight.SemiBold) },
    text = {
      CleanTextField(
        value = rateText,
        onValueChange = { rateText = it },
        label = "Valor/hora normal (€)",
        placeholder = "Ex.: 10.00",
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(
        enabled = rateText.isBlank() || parsedRate != null,
        onClick = {
          onSave(current.copy(hourlyRateEur = parsedRate ?: 0.0))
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
private fun LabourLawDialog(
  current: WorkSchedule,
  onDismiss: () -> Unit,
  onSave: (WorkSchedule) -> Unit,
) {
  var useLaw by remember { mutableStateOf(current.usePortugueseLawRates) }
  var firstHourText by remember { mutableStateOf(current.customFirstHourPct.toString()) }
  var subsequentText by remember { mutableStateOf(current.customSubsequentHoursPct.toString()) }
  var offDayText by remember { mutableStateOf(current.customOffDayHolidayPct.toString()) }

  val firstPct = firstHourText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0)
  val subPct = subsequentText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0)
  val offPct = offDayText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0)
  val valid = useLaw || (firstPct != null && subPct != null && offPct != null)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Lei do Trabalho", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Art.º 268.º CT (Lei n.º 7/2009 / Lei n.º 13/2023):\n• ≤100h/ano: +25% / +37,5% (útil) · +50% (folga/feriado)\n• >100h/ano: +50% / +75% (útil) · +100% (folga/feriado)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(
            checked = useLaw,
            onCheckedChange = { useLaw = it },
          )
          Text("Usar percentagens da lei")
        }
        if (!useLaw) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CleanTextField(
              value = firstHourText,
              onValueChange = { firstHourText = it },
              label = "1.ª h (%)",
              modifier = Modifier.weight(1f),
            )
            CleanTextField(
              value = subsequentText,
              onValueChange = { subsequentText = it },
              label = "Seg. (%)",
              modifier = Modifier.weight(1f),
            )
          }
          CleanTextField(
            value = offDayText,
            onValueChange = { offDayText = it },
            label = "Folga / Feriado (%)",
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      Button(
        enabled = valid,
        onClick = {
          onSave(
            current.copy(
              usePortugueseLawRates = useLaw,
              customFirstHourPct = firstPct ?: current.customFirstHourPct,
              customSubsequentHoursPct = subPct ?: current.customSubsequentHoursPct,
              customOffDayHolidayPct = offPct ?: current.customOffDayHolidayPct,
            )
          )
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
  context.startActivity(Intent.createChooser(intent, "Exportar"))
}

private fun installApk(context: Context, apkFile: File) {
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
  val intent = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, "application/vnd.android.package-archive")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  context.startActivity(intent)
}
