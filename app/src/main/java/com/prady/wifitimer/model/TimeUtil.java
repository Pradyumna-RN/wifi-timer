package com.prady.wifitimer.model;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Day masks and 12-hour clock formatting shared by events and the UI. */
public final class TimeUtil {

    public static final int ALL_DAYS = 0x7F;
    public static final int WEEKDAYS = 0x1F;
    public static final int WEEKENDS = 0x60;

    private static final String[] SHORT_DAYS =
            {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String CLOCK = "h:mm a";

    private TimeUtil() {
    }

    /** Calendar: Sunday = 1 ... Saturday = 7. We use Monday = bit 0 ... Sunday = bit 6. */
    public static int dayIndex(Calendar when) {
        return (when.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** "23:00" becomes "11:00 PM". */
    public static String formatTime(int minuteOfDay) {
        Calendar at = Calendar.getInstance();
        at.set(Calendar.HOUR_OF_DAY, (minuteOfDay / 60) % 24);
        at.set(Calendar.MINUTE, minuteOfDay % 60);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        return new SimpleDateFormat(CLOCK, Locale.getDefault()).format(at.getTime());
    }

    public static String formatClock(long millis) {
        return new SimpleDateFormat(CLOCK, Locale.getDefault()).format(new Date(millis));
    }

    /** "Mon 11:00 PM" style stamp used in run summaries. */
    public static String formatStamp(long millis) {
        return new SimpleDateFormat("EEE " + CLOCK, Locale.getDefault()).format(new Date(millis));
    }

    public static String daysSummary(int mask) {
        if (mask == ALL_DAYS) return "Every day";
        if (mask == WEEKDAYS) return "Weekdays";
        if (mask == WEEKENDS) return "Weekends";
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) {
                if (text.length() > 0) text.append(", ");
                text.append(SHORT_DAYS[i]);
            }
        }
        return text.length() == 0 ? "No days" : text.toString();
    }
}
