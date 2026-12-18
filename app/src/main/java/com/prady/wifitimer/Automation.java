package com.prady.wifitimer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.text.TextUtils;

import com.prady.wifitimer.core.Backend;
import com.prady.wifitimer.core.Radio;
import com.prady.wifitimer.core.RadioController;
import com.prady.wifitimer.data.ScheduleStore;
import com.prady.wifitimer.model.RadioEvent;
import com.prady.wifitimer.model.TimeUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Computes the desired state for every radio and drives the alarm clock.
 *
 * <p>Every rule is a point event: the radio keeps the state of the newest
 * event that has already fired. Only events newer than the last processed
 * moment are applied, so opening the app or editing a rule never replays an
 * old state.</p>
 */
public final class Automation {

    public static final String ACTION_TICK = "com.prady.wifitimer.ACTION_TICK";
    private static final int ALARM_REQUEST_CODE = 1001;

    private Automation() {
    }

    /**
     * An occurrence is pending only when it is strictly newer than the last
     * applied moment. An event exactly at the boundary is never replayed.
     */
    static boolean pending(long instant, long boundary) {
        return instant > boundary && instant != Long.MIN_VALUE;
    }

    private static final class Latest {
        final long instant;
        final int state;

        Latest(long instant, int state) {
            this.instant = instant;
            this.state = state;
        }
    }

    /** Applies pending events, records a summary and queues the next event. */
    public static void applyAndReschedule(Context context) {
        Context app = context.getApplicationContext();
        ScheduleStore store = ScheduleStore.get(app);

        // Always re-probe before applying: an event can fire in a process that
        // started minutes or days after launch, and Shizuku may have been
        // restarted (or stopped) in the meantime.
        Backend.get().detect(true);

        if (!store.automationEnabled()) {
            store.setLastApplied(System.currentTimeMillis());
            reschedule(app);
            return;
        }

        long boundary = store.lastApplied();
        Calendar now = Calendar.getInstance();
        RadioController controller = new RadioController(app);

        List<String> changed = new ArrayList<>();
        List<String> blocked = new ArrayList<>();

        for (Radio radio : Radio.values()) {
            Latest latest = latestEvent(store, radio, now);
            if (latest == null || !pending(latest.instant, boundary)) {
                // Nothing new for this control; do not touch it just because a
                // different control's alarm fired.
                continue;
            }
            boolean want = latest.state == 1;
            Boolean current = controller.read(radio);
            if (current != null && current == want) continue;

            RadioController.SetResult result = controller.set(radio, want);
            String label = app.getString(radio.labelRes);
            if (result.ok()) {
                changed.add(label + " " + app.getString(
                        want ? R.string.state_on : R.string.state_off).toLowerCase(Locale.getDefault()));
            } else {
                String detail = firstLine(result.detail);
                blocked.add(detail.isEmpty() ? label : label + " — " + detail);
            }
        }

        store.setLastApplied(System.currentTimeMillis());

        String stamp = TimeUtil.formatStamp(System.currentTimeMillis());
        StringBuilder summary = new StringBuilder(stamp);
        if (changed.isEmpty()) {
            summary.append(" · ").append(app.getString(R.string.nothing_to_do));
        } else {
            summary.append(" · ").append(TextUtils.join(", ", changed));
        }
        if (!blocked.isEmpty()) {
            summary.append(" · ").append(TextUtils.join(", ", blocked)).append(" blocked");
        }
        store.setLastRun(summary.toString());

        reschedule(app);
    }

    /**
     * The newest event for this radio, regardless of whether it was applied.
     * Ties (same minute) resolve to the most recently edited event, so the
     * outcome never depends on JSON ordering.
     */
    private static Latest latestEvent(ScheduleStore store, Radio radio, Calendar now) {
        long best = Long.MIN_VALUE;
        long bestSince = Long.MIN_VALUE;
        String bestId = "";
        int state = -1;
        for (RadioEvent event : store.events(radio)) {
            long at = event.lastInstant(now);
            if (at == Long.MIN_VALUE) continue;
            boolean wins = at > best
                    || (at == best && (event.since > bestSince
                    || (event.since == bestSince && event.id.compareTo(bestId) > 0)));
            if (!wins) continue;
            best = at;
            bestSince = event.since;
            bestId = event.id;
            state = event.on ? 1 : 0;
        }
        return best == Long.MIN_VALUE ? null : new Latest(best, state);
    }

    private static String firstLine(String text) {
        if (text == null) return "";
        int newline = text.indexOf('\n');
        String line = newline >= 0 ? text.substring(0, newline) : text;
        return line.length() > 90 ? line.substring(0, 90) + "…" : line;
    }

    /** Next moment any event fires, or Long.MAX_VALUE. */
    public static long nextBoundary(Context context) {
        ScheduleStore store = ScheduleStore.get(context);
        long best = Long.MAX_VALUE;
        Calendar base = Calendar.getInstance();
        for (RadioEvent event : store.events()) {
            long at = event.nextInstant(base);
            if (at < best) best = at;
        }
        return best;
    }

    public static void reschedule(Context context) {
        Context app = context.getApplicationContext();
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;

        PendingIntent pending = pendingIntent(app);
        alarms.cancel(pending);

        if (!ScheduleStore.get(app).automationEnabled()) return;

        long at = nextBoundary(app);
        if (at == Long.MAX_VALUE) return;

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
        Intent intent = new Intent(context, SchedulerReceiver.class).setAction(ACTION_TICK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags);
    }
}
