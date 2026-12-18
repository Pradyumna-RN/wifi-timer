package com.prady.wifitimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Fires on alarms, reboots and clock changes. */
public class SchedulerReceiver extends BroadcastReceiver {

    private static final String TAG = "RadioScheduler";

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        final String action = intent.getAction();
        new Thread(() -> {
            try {
                if (TimerManager.ACTION_TIMER.equals(action)
                        || TimerManager.ACTION_TIMER_STOP_NOW.equals(action)) {
                    TimerManager.fire(app);
                    return;
                }
                if (TimerManager.ACTION_TIMER_CANCEL.equals(action)) {
                    TimerManager.cancel(app);
                    return;
                }
                if (TimerManager.ACTION_TIMER_EXTEND.equals(action)) {
                    TimerManager.extend(app, 15);
                    return;
                }
                if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                        || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                        || Intent.ACTION_TIME_CHANGED.equals(action)
                        || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                    TimerManager.restore(app);
                }
                Automation.applyAndReschedule(app);
            } catch (Throwable error) {
                // Never let a failed alarm or a bad shell command kill the app.
                Log.e(TAG, "Scheduler work failed for " + action, error);
            } finally {
                pending.finish();
            }
        }, "scheduler-apply").start();
    }
}
