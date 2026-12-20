package com.nara.dragonmine;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class WidgetState {
    private static final String PREFS = "dragonmine_state";

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String todayStr() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static void updateFromJson(Context ctx, String jsonStr) {
        try {
            JSONObject obj = new JSONObject(jsonStr);
            SharedPreferences.Editor ed = prefs(ctx).edit();
            ed.putInt("streak", obj.optInt("streak", 0));
            ed.putInt("todayCount", obj.optInt("todayCount", 0));
            ed.putInt("dailyGoal", obj.optInt("dailyGoal", 5));
            ed.putInt("queuedCount", obj.optInt("queuedCount", 0));
            ed.putString("teaserHanzi", obj.optString("teaserHanzi", "先别 [ ___ ] ！"));
            ed.putString("teaserCardId", obj.optString("teaserCardId", ""));
            ed.putString("lastDate", todayStr());
            ed.apply();
            refreshAllWidgets(ctx);
        } catch (Exception ignored) {
        }
    }

    public static void saveReminder(Context ctx, int hour, int minute, boolean enabled) {
        prefs(ctx).edit()
            .putInt("remHour", hour)
            .putInt("remMinute", minute)
            .putBoolean("remEnabled", enabled)
            .apply();
        refreshAllWidgets(ctx);
    }

    public static int getTodayCount(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String last = p.getString("lastDate", "");
        if (!todayStr().equals(last)) return 0;
        return p.getInt("todayCount", 0);
    }

    public static int getDailyGoal(Context ctx) {
        return Math.max(1, prefs(ctx).getInt("dailyGoal", 5));
    }

    public static int getStreak(Context ctx) {
        return prefs(ctx).getInt("streak", 0);
    }

    public static int getQueuedCount(Context ctx) {
        return prefs(ctx).getInt("queuedCount", 0);
    }

    public static String getTeaserHanzi(Context ctx) {
        String t = prefs(ctx).getString("teaserHanzi", "");
        return t.isEmpty() ? "先别 [ ___ ] ！" : t;
    }

    public static String getTeaserCardId(Context ctx) {
        return prefs(ctx).getString("teaserCardId", "");
    }

    public static String getReminderLabel(Context ctx) {
        SharedPreferences p = prefs(ctx);
        boolean en = p.getBoolean("remEnabled", true);
        if (!en) return "Reminder: Off";
        int h = p.getInt("remHour", 20);
        int m = p.getInt("remMinute", 0);
        return String.format(Locale.US, "Reminder: %02d:%02d WIB", h, m);
    }

    public static PendingIntent actionIntent(Context ctx, String tab, int reqCode, String cardId) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("open_tab", tab);
        if (cardId != null && !cardId.isEmpty()) {
            i.putExtra("card_id", cardId);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
        return PendingIntent.getActivity(ctx, reqCode, i, flags);
    }

    public static void refreshAllWidgets(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids4x2 = mgr.getAppWidgetIds(new ComponentName(ctx, DragonWidget4x2Provider.class));
        if (ids4x2 != null && ids4x2.length > 0) {
            DragonWidget4x2Provider.updateWidgets(ctx, mgr, ids4x2);
        }
        int[] ids4x1 = mgr.getAppWidgetIds(new ComponentName(ctx, DragonWidget4x1Provider.class));
        if (ids4x1 != null && ids4x1.length > 0) {
            DragonWidget4x1Provider.updateWidgets(ctx, mgr, ids4x1);
        }
    }
}
