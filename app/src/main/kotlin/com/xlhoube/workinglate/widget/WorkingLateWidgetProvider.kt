package com.xlhoube.workinglate.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.xlhoube.workinglate.MainActivity
import com.xlhoube.workinglate.R
import com.xlhoube.workinglate.data.OvertimeRepository
import com.xlhoube.workinglate.domain.ActivePunch
import com.xlhoube.workinglate.domain.OvertimeCalculator
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

class WorkingLateWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    for (widgetId in appWidgetIds) {
      updateWidget(context, appWidgetManager, widgetId)
    }
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_TOGGLE_PUNCH) {
      val repo = OvertimeRepository(context)
      val current = repo.activePunch.value
      val nowDate = LocalDate.now()
      val nowTime = LocalTime.now().truncatedTo(ChronoUnit.MINUTES)

      if (current == null) {
        repo.setActivePunch(
          ActivePunch(
            date = nowDate.format(OvertimeCalculator.dateFormatter),
            startTime = nowTime.format(OvertimeCalculator.timeFormatter),
          )
        )
      } else {
        val startDate = runCatching { LocalDate.parse(current.date) }.getOrDefault(nowDate)
        val startTime = runCatching {
          LocalTime.parse(current.startTime, OvertimeCalculator.timeFormatter)
        }.getOrDefault(nowTime.minusMinutes(1))
        val endTime = if (nowTime.isAfter(startTime)) nowTime else startTime.plusMinutes(1)
        val entries = OvertimeCalculator.calculateFromRange(
          date = startDate,
          start = startTime,
          end = endTime,
          schedule = repo.schedule.value,
          isHoliday = current.isHoliday,
          tag = current.tag,
        )
        repo.setActivePunch(null)
        repo.addEntries(entries)
      }
      refreshAllWidgets(context)
    }
  }

  companion object {
    const val ACTION_TOGGLE_PUNCH = "com.xlhoube.workinglate.ACTION_TOGGLE_PUNCH"

    fun refreshAllWidgets(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, WorkingLateWidgetProvider::class.java))
      for (id in ids) {
        updateWidget(context, manager, id)
      }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
      val repo = OvertimeRepository(context)
      val active = repo.activePunch.value
      val views = RemoteViews(context.packageName, R.layout.widget_working_late)

      if (active == null) {
        views.setTextViewText(R.id.widget_status, "Pronto")
        views.setTextViewText(R.id.widget_toggle_button, "Iniciar")
      } else {
        views.setTextViewText(R.id.widget_status, "Em curso desde ${active.startTime}")
        views.setTextViewText(R.id.widget_toggle_button, "Terminar")
      }

      val toggleIntent = Intent(context, WorkingLateWidgetProvider::class.java).apply {
        action = ACTION_TOGGLE_PUNCH
      }
      val togglePending = PendingIntent.getBroadcast(
        context,
        0,
        toggleIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      views.setOnClickPendingIntent(R.id.widget_toggle_button, togglePending)

      val openIntent = Intent(context, MainActivity::class.java)
      val openPending = PendingIntent.getActivity(
        context,
        1,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      views.setOnClickPendingIntent(R.id.widget_open_app, openPending)

      manager.updateAppWidget(widgetId, views)
    }
  }
}
