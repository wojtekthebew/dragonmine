package com.nara.dragonmine;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Calendar;

public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "dragonmine_daily";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            SharedPreferences p = WidgetState.prefs(context);
            schedule(context, p.getInt("remHour", 20), p.getInt("remMinute", 0), p.getBoolean("remEnabled", true));
            return;
        }

        int today = WidgetState.getTodayCount(context);
        int goal = WidgetState.getDailyGoal(context);
        if (today >= goal) return;

        showNotification(context, today, goal);
    }

    public static void schedule(Context ctx, int hour, int minute, boolean enabled) {
        WidgetState.saveReminder(ctx, hour, minute, enabled);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(ctx, ReminderReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 301, i, flags);
        am.cancel(pi);

        if (!enabled) return;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }

    private static void showNotification(Context ctx, int today, int goal) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> chClass = Class.forName("android.app.NotificationChannel");
                Constructor<?> ctor = chClass.getConstructor(String.class, CharSequence.class, int.class);
                Object ch = ctor.newInstance(CHANNEL_ID, "DragonMine Daily Reminder", 3);
                Method createCh = nm.getClass().getMethod("createNotificationChannel", chClass);
                createCh.invoke(nm, ch);
            } catch (Exception ignored) {
            }
        }

        PendingIntent pi = WidgetState.actionIntent(ctx, "mine", 302, null);
        Notification.Builder b = new Notification.Builder(ctx)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("🐉 DragonMine: " + today + "/" + goal + " mined today")
            .setContentText("Got a Chinese game screenshot? Drop 1–2 sentences before bed!")
            .setAutoCancel(true)
            .setContentIntent(pi);

        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Method setCh = b.getClass().getMethod("setChannelId", String.class);
                setCh.invoke(b, CHANNEL_ID);
            } catch (Exception ignored) {
            }
        }
        nm.notify(301, b.build());
    }
}
