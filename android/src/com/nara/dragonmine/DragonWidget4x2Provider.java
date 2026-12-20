package com.nara.dragonmine;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

public class DragonWidget4x2Provider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateWidgets(context, appWidgetManager, appWidgetIds);
    }

    public static void updateWidgets(Context ctx, AppWidgetManager mgr, int[] ids) {
        int today = WidgetState.getTodayCount(ctx);
        int goal = WidgetState.getDailyGoal(ctx);
        int streak = WidgetState.getStreak(ctx);
        int queued = WidgetState.getQueuedCount(ctx);
        String teaser = WidgetState.getTeaserHanzi(ctx);
        String cardId = WidgetState.getTeaserCardId(ctx);
        int pct = Math.min(100, (int) Math.round((today * 100.0) / goal));

        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_4x2);
            rv.setTextViewText(R.id.w4x2_streak, "🐉 " + streak + "d streak");
            rv.setTextViewText(R.id.w4x2_goal, today + " / " + goal + " mined");
            rv.setProgressBar(R.id.w4x2_progress, 100, pct, false);
            rv.setTextViewText(R.id.w4x2_hanzi, teaser);
            rv.setTextViewText(R.id.w4x2_hint, cardId.isEmpty() ? "Tap to mine your first game scene" : "Tap to reveal in DragonMine");
            rv.setTextViewText(R.id.w4x2_queued, queued + " ready for AnkiDroid");

            rv.setOnClickPendingIntent(R.id.w4x2_btn_mine, WidgetState.actionIntent(ctx, "mine", 101, null));
            rv.setOnClickPendingIntent(R.id.w4x2_btn_export, WidgetState.actionIntent(ctx, "export", 102, null));
            rv.setOnClickPendingIntent(R.id.w4x2_teaser_box, WidgetState.actionIntent(ctx, cardId.isEmpty() ? "mine" : "review", 103, cardId));
            mgr.updateAppWidget(id, rv);
        }
    }
}
