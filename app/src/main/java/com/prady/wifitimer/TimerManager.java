package com.prady.wifitimer;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.KeyEvent;

import androidx.core.app.NotificationCompat;

import com.prady.wifitimer.core.Backend;
import com.prady.wifitimer.core.Radio;
import com.prady.wifitimer.core.RadioController;
import com.prady.wifitimer.data.ScheduleStore;
import com.prady.wifitimer.model.TimeUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One-shot countdown. When it ends every radio is switched off — the "sleep
 * timer" case, as opposed to the repeating windows in {@link Automation}.
 */
public final class TimerManager {

    public static final String ACTION_TIMER = "com.prady.wifitimer.ACTION_TIMER";
    public static final String ACTION_TIMER_STOP_NOW = "com.prady.wifitimer.ACTION_TIMER_STOP_NOW";
    public static final String ACTION_TIMER_CANCEL = "com.prady.wifitimer.ACTION_TIMER_CANCEL";
    public static final String ACTION_TIMER_EXTEND = "com.prady.wifitimer.ACTION_TIMER_EXTEND";
    private static final int ALARM_REQUEST_CODE = 2002;
    private static final int NOTIFICATION_ID = 2101;
    private static final String CHANNEL_ID = "sleep_timer";
    private static final int EXTEND_MINUTES = 15;

    private TimerManager() {
    }

    public static void start(Context context, int minutes) {
        if (minutes <= 0) return;
        Context app = context.getApplicationContext();
        long end = System.currentTimeMillis() + minutes * 60_000L;
        ScheduleStore store = ScheduleStore.get(app);
        store.setLastTimerMinutes(minutes);
        store.setTimerEnd(end);
        scheduleAlarm(app, end);
        notifyRunning(app);
        Tiles.refresh(app);
    }

    public static void cancel(Context context) {
        Context app = context.getApplicationContext();
        ScheduleStore.get(app).setTimerEnd(0);
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) {
            alarms.cancel(pendingIntent(app));
        }
        cancelNotification(app);
        Tiles.refresh(app);
    }

    /** Adds minutes to a running countdown and re-arms its alarm. */
    public static void extend(Context context, int minutes) {
        Context app = context.getApplicationContext();
        ScheduleStore store = ScheduleStore.get(app);
        long end = store.timerEnd();
        if (end <= System.currentTimeMillis()) return;
        end += minutes * 60_000L;
        store.setTimerEnd(end);
        scheduleAlarm(app, end);
        notifyRunning(app);
        Tiles.refresh(app);
    }

    public static boolean isActive(Context context) {
        return remaining(context) > 0;
    }

    public static long endAt(Context context) {
        long end = ScheduleStore.get(context).timerEnd();
        return end > System.currentTimeMillis() ? end : 0;
    }

    public static long remaining(Context context) {
        long end = endAt(context);
        return end == 0 ? 0 : end - System.currentTimeMillis();
    }

    public static String format(long millis) {
        long total = Math.max(0, millis) / 1000;
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long seconds = total % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    /** Re-arms a pending timer; fires immediately if it expired while the phone was off. */
    public static void restore(Context context) {
        Context app = context.getApplicationContext();
        long end = ScheduleStore.get(app).timerEnd();
        if (end <= 0) return;
        if (end <= System.currentTimeMillis()) {
            fire(app);
        } else {
            scheduleAlarm(app, end);
            notifyRunning(app);
        }
    }

    /** Turns every radio off and clears the timer. */
    public static void fire(Context context) {
        Context app = context.getApplicationContext();
        ScheduleStore store = ScheduleStore.get(app);
        RadioController controller = new RadioController(app);
        Backend.get().detect(true);

        List<String> changed = new ArrayList<>();
        List<String> blocked = new ArrayList<>();
        List<Radio> targets = new ArrayList<>(store.timerTargets());
        // Wi-Fi is switched off last: Shizuku started over wireless debugging
        // dies with Wi-Fi, and every command after it would lose shell access.
        boolean wifiLast = targets.remove(Radio.WIFI);
        for (Radio radio : targets) {
            applyTarget(app, controller, radio, changed, blocked);
        }

        boolean mediaStopped = store.timerStopMedia();
        if (mediaStopped) {
            stopMediaAndGoHome(app);
        }
        if (wifiLast) {
            applyTarget(app, controller, Radio.WIFI, changed, blocked);
        }

        store.setTimerEnd(0);
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) {
            alarms.cancel(pendingIntent(app));
        }
        cancelNotification(app);

        String stamp = TimeUtil.formatStamp(System.currentTimeMillis());
        StringBuilder summary = new StringBuilder(stamp).append(" · timer ended");
        if (!changed.isEmpty()) {
            summary.append(" · ").append(TextUtils.join(", ", changed));
        }
        if (!blocked.isEmpty()) {
            summary.append(" · ").append(TextUtils.join(", ", blocked)).append(" blocked");
        }
        if (mediaStopped) {
            summary.append(" · media stopped, home");
        }
        store.setLastRun(summary.toString());
        Tiles.refresh(app);
    }

    private static void applyTarget(Context app, RadioController controller, Radio radio,
                                    List<String> changed, List<String> blocked) {
        if (Boolean.FALSE.equals(controller.read(radio))) return;
        RadioController.SetResult result = controller.set(radio, false);
        String label = app.getString(radio.labelRes);
        if (result.ok()) {
            changed.add(label + " " + app.getString(R.string.state_off).toLowerCase(Locale.getDefault()));
        } else {
            blocked.add(label);
        }
    }

    /**
     * Pauses whatever music or video is playing and returns to the home screen.
     * With root or Shizuku the key events go through the shell, which is the only
     * reliable way to pause another app's player on modern Android; without it
     * the app tries the public media-key API and a home intent.
     */
    private static void stopMediaAndGoHome(Context app) {
        Backend backend = Backend.get();
        if (backend.hasShell()) {
            backend.run("input keyevent 127"); // KEYCODE_MEDIA_PAUSE
            backend.run("input keyevent 3");   // KEYCODE_HOME
        } else if (!MediaControl.pause(app)) {
            // No shell and no notification access: last resort, the public key API.
            try {
                AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                if (audio != null) {
                    long now = SystemClock.uptimeMillis();
                    audio.dispatchMediaKeyEvent(new KeyEvent(now, now,
                            KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                    audio.dispatchMediaKeyEvent(new KeyEvent(now, now,
                            KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                }
            } catch (Throwable ignored) {
            }
        }
        // Also ask for home explicitly: the injected key can be swallowed by the
        // keyguard or an OEM shell, while a visible activity may still start it.
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(home);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Ongoing notification with the live countdown and the three controls:
     * stop now, stop the timer, or add 15 minutes.
     */
    public static void notifyRunning(Context context) {
        Context app = context.getApplicationContext();
        ScheduleStore store = ScheduleStore.get(app);
        long end = store.timerEnd();
        if (end <= System.currentTimeMillis()) {
            cancelNotification(app);
            return;
        }
        NotificationManager manager =
                (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    app.getString(R.string.timer_notification_channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(app.getString(R.string.timer_notification_channel_desc));
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }

        Intent open = new Intent(app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(app, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String targets = targetNames(app, store);
        String text = app.getString(R.string.timer_notification_text,
                targets, TimeUtil.formatClock(end));

        NotificationCompat.Builder builder = new NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_timer)
                .setContentTitle(app.getString(R.string.timer_notification_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openIntent)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setColor(app.getColor(R.color.fab_orange))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setWhen(end)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .addAction(0, app.getString(R.string.timer_notification_stop_now),
                        action(app, ACTION_TIMER_STOP_NOW, 1))
                .addAction(0, app.getString(R.string.timer_notification_cancel),
                        action(app, ACTION_TIMER_CANCEL, 2))
                .addAction(0, app.getString(R.string.timer_notification_extend),
                        action(app, ACTION_TIMER_EXTEND, 3));
        manager.notify(NOTIFICATION_ID, builder.build());
    }

    /** "Wi-Fi, Bluetooth" (plus media when that extra action is on). */
    private static String targetNames(Context app, ScheduleStore store) {
        List<String> names = new ArrayList<>();
        for (Radio radio : store.timerTargets()) {
            names.add(app.getString(radio.labelRes));
        }
        if (store.timerStopMedia()) {
            names.add(app.getString(R.string.timer_notification_media));
        }
        return TextUtils.join(", ", names);
    }

    private static PendingIntent action(Context app, String action, int requestCode) {
        Intent intent = new Intent(app, SchedulerReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(app, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void cancelNotification(Context context) {
        NotificationManager manager = (NotificationManager)
                context.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }

    private static void scheduleAlarm(Context app, long at) {
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        PendingIntent pending = pendingIntent(app);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            } else {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            }
        } catch (SecurityException blocked) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, SchedulerReceiver.class).setAction(ACTION_TIMER);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags);
    }
}
