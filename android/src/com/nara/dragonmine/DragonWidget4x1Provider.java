package com.nara.dragonmine;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

public class DragonWidget4x1Provider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateWidgets(context, appWidgetManager, appWidgetIds);
    }

    public static void updateWidgets(Context ctx, AppWidgetManager mgr, int[] ids) {
        int today = WidgetState.getTodayCount(ctx);
        int goal = WidgetState.getDailyGoal(ctx);
        int streak = WidgetState.getStreak(ctx);
        String rem = WidgetState.getReminderLabel(ctx);

        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_4x1);
            rv.setTextViewText(R.id.w4x1_title, today + " / " + goal + " mined • " + streak + "d streak");
            rv.setTextViewText(R.id.w4x1_sub, rem);

            rv.setOnClickPendingIntent(R.id.w4x1_btn_mine, WidgetState.actionIntent(ctx, "mine", 201, null));
            rv.setOnClickPendingIntent(R.id.w4x1_btn_export, WidgetState.actionIntent(ctx, "export", 202, null));
            rv.setOnClickPendingIntent(R.id.widget_root_4x1, WidgetState.actionIntent(ctx, "mine", 203, null));
            mgr.updateAppWidget(id, rv);
        }
    }
}
