package com.prady.wifitimer;

import android.app.Activity;
import android.content.Context;

import com.prady.wifitimer.data.ScheduleStore;

/** Applies the chosen visual theme before an activity inflates anything. */
public final class ThemeManager {

    /** Vivid lime/black/orange palette (default). */
    public static final String VIVID = "vivid";
    /** Warm cream and deep plum palette (#FFF3E6 / #381932). */
    public static final String PLUM = "plum";
    /** Material 3 with dynamic colour on Android 12+. */
    public static final String MATERIAL_YOU = "material_you";
    /** Optional flat iOS-style palette. */
    public static final String IOS = "ios";

    private ThemeManager() {
    }

    public static void apply(Activity activity) {
        String theme = current(activity);
        if (MATERIAL_YOU.equals(theme)) {
            activity.setTheme(R.style.Theme_RadioScheduler_MaterialYou);
        } else if (PLUM.equals(theme)) {
            activity.setTheme(R.style.Theme_RadioScheduler_Plum);
        } else if (IOS.equals(theme)) {
            activity.setTheme(R.style.Theme_RadioScheduler);
        } else {
            activity.setTheme(R.style.Theme_RadioScheduler_Vivid);
        }
    }

    public static String current(Context context) {
        String stored = ScheduleStore.get(context).theme();
        if (MATERIAL_YOU.equals(stored) || IOS.equals(stored) || PLUM.equals(stored)) return stored;
        return VIVID;
    }

    public static boolean isPlum(Context context) {
        return PLUM.equals(current(context));
    }

    public static boolean isMaterialYou(Context context) {
        return MATERIAL_YOU.equals(current(context));
    }

    public static boolean isVivid(Context context) {
        return VIVID.equals(current(context));
    }

    public static void set(Context context, String theme) {
        ScheduleStore.get(context).setTheme(theme);
    }
}
