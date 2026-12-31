package com.autoremind.gateway;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import java.time.ZonedDateTime;

/** Home screen countdown to the soonest send. */
public final class ReminderWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) { refresh(context); }

    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ReminderWidget.class));
        if (ids.length == 0) return;
        ReminderStore store = new ReminderStore(context);
        ZonedDateTime soonest = null;
        String title = "";
        for (Reminder r : store.all()) {
            if (!r.enabled || !r.consent) continue;
            ZonedDateTime due = ReminderScheduler.next(store, r);
            if (due != null && (soonest == null || due.isBefore(soonest))) { soonest = due; title = r.title(); }
        }
        boolean running = soonest != null && !store.paused();
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setTextViewText(R.id.widgetStatus, running ? title
                : context.getString(store.paused() ? R.string.paused : R.string.stopped));
        views.setViewVisibility(R.id.widgetTimer, running ? View.VISIBLE : View.GONE);
        if (running) {
            long base = SystemClock.elapsedRealtime() + soonest.toInstant().toEpochMilli() - System.currentTimeMillis();
            views.setChronometer(R.id.widgetTimer, base, null, true);
            views.setChronometerCountDown(R.id.widgetTimer, true);
        }
        views.setOnClickPendingIntent(R.id.widgetRoot, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(ids, views);
    }
}
