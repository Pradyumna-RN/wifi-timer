package com.prady.wifitimer.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.prady.wifitimer.core.Radio;
import com.prady.wifitimer.model.RadioEvent;
import com.prady.wifitimer.model.TimeUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Events and preferences, kept as a small JSON blob. */
public class ScheduleStore {

    private static final String PREFS = "radio_scheduler";
    private static final String KEY_EVENTS = "radio_events";
    private static final String KEY_AUTOMATION = "automation";
    private static final String KEY_LAST_RUN = "last_run";
    private static final String KEY_LAST_APPLIED = "last_applied";
    private static final String KEY_THEME = "theme";
    private static final String KEY_TIMER_END = "timer_end";
    private static final String KEY_TIMER_MINUTES = "timer_minutes";
    private static final String KEY_TIMER_RADIOS = "timer_radios";
    private static final String KEY_TIMER_MEDIA = "timer_media";
    private static final String KEY_DIAL_MAX = "dial_max";

    // 2.x storage, read once and converted to events.
    private static final String KEY_LEGACY_TIMERS = "radio_timers";
    private static final String KEY_LEGACY_SCHEDULES = "schedules";

    private static ScheduleStore instance;

    private final SharedPreferences prefs;

    private ScheduleStore(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized ScheduleStore get(Context context) {
        if (instance == null) {
            instance = new ScheduleStore(context);
        }
        return instance;
    }

    /** Shared preferences backing this store (used by the custom colour panel). */
    public static SharedPreferences rawPrefs(Context context) {
        return get(context).prefs;
    }

    // --------------------------------------------------------------- events

    /** Every per-control time event. */
    public List<RadioEvent> events() {
        String raw = prefs.getString(KEY_EVENTS, null);
        if (raw == null) return migrateLegacy();

        List<RadioEvent> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.optJSONObject(i);
                if (json != null) list.add(RadioEvent.fromJson(json));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public List<RadioEvent> events(Radio radio) {
        List<RadioEvent> list = new ArrayList<>();
        for (RadioEvent event : events()) {
            if (event.radio == radio) list.add(event);
        }
        return list;
    }

    public RadioEvent findEvent(String id) {
        if (id == null) return null;
        for (RadioEvent event : events()) {
            if (event.id.equals(id)) return event;
        }
        return null;
    }

    /** True when this control already has an entry with the same time, days and action. */
    public boolean hasEvent(Radio radio, int minuteOfDay, int daysMask, boolean on) {
        for (RadioEvent event : events(radio)) {
            if (event.minuteOfDay == minuteOfDay && event.daysMask == daysMask && event.on == on) {
                return true;
            }
        }
        return false;
    }

    public void saveEvent(RadioEvent event) {
        List<RadioEvent> list = events();
        // One radio cannot hold two different actions at the same minute of day:
        // which one won would depend on list order, so the newest edit replaces
        // the older entry at that minute.
        for (int i = list.size() - 1; i >= 0; i--) {
            RadioEvent other = list.get(i);
            if (other.id.equals(event.id)) continue;
            if (other.radio == event.radio && other.minuteOfDay == event.minuteOfDay) {
                list.remove(i);
            }
        }
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(event.id)) {
                list.set(i, event);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(event);
        persistEvents(list);
    }

    public void deleteEvent(String id) {
        if (id == null) return;
        List<RadioEvent> list = events();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                break;
            }
        }
        persistEvents(list);
    }

    private void persistEvents(List<RadioEvent> list) {
        JSONArray array = new JSONArray();
        for (RadioEvent event : list) {
            try {
                array.put(event.toJson());
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_EVENTS, array.toString()).apply();
    }

    // ----------------------------------------------------------- automation

    public boolean automationEnabled() {
        return prefs.getBoolean(KEY_AUTOMATION, true);
    }

    public void setAutomationEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTOMATION, enabled).apply();
    }

    /**
     * The last moment the scheduler already processed. Events that happened
     * before this are never applied again, which is what stops reopening the
     * app (or saving a rule) from replaying old states.
     */
    public long lastApplied() {
        long at = prefs.getLong(KEY_LAST_APPLIED, 0L);
        if (at <= 0L) {
            // First run: start the boundary now so nothing from the past fires
            // just because the app was opened for the first time.
            at = System.currentTimeMillis();
            prefs.edit().putLong(KEY_LAST_APPLIED, at).apply();
        }
        return at;
    }

    public void setLastApplied(long at) {
        if (at > 0L) {
            prefs.edit().putLong(KEY_LAST_APPLIED, at).apply();
        }
    }

    public String lastRun() {
        return prefs.getString(KEY_LAST_RUN, "");
    }

    public void setLastRun(String text) {
        prefs.edit().putString(KEY_LAST_RUN, text == null ? "" : text).apply();
    }

    // ------------------------------------------------------------ appearance

    public String theme() {
        return prefs.getString(KEY_THEME, "vivid");
    }

    public void setTheme(String theme) {
        prefs.edit().putString(KEY_THEME, theme).apply();
    }

    // ---------------------------------------------------------------- timer

    public long timerEnd() {
        return prefs.getLong(KEY_TIMER_END, 0L);
    }

    public void setTimerEnd(long end) {
        prefs.edit().putLong(KEY_TIMER_END, end).apply();
    }

    public int lastTimerMinutes() {
        return prefs.getInt(KEY_TIMER_MINUTES, 30);
    }

    public void setLastTimerMinutes(int minutes) {
        if (minutes > 0) {
            prefs.edit().putInt(KEY_TIMER_MINUTES, minutes).apply();
        }
    }

    /** Longest duration the home-screen dial can pick. */
    public int dialMaxMinutes() {
        return prefs.getInt(KEY_DIAL_MAX, 180);
    }

    public void setDialMaxMinutes(int minutes) {
        if (minutes > 0) prefs.edit().putInt(KEY_DIAL_MAX, minutes).apply();
    }

    // --------------------------------------------------------- timer targets

    /** False until the user has been asked which radios the timer turns off. */
    public boolean timerTargetsChosen() {
        return prefs.contains(KEY_TIMER_RADIOS);
    }

    /** Radios the countdown switches off; all four until the user picks. */
    public List<Radio> timerTargets() {
        List<Radio> list = new ArrayList<>();
        if (!prefs.contains(KEY_TIMER_RADIOS)) {
            for (Radio radio : Radio.values()) list.add(radio);
            return list;
        }
        int mask = prefs.getInt(KEY_TIMER_RADIOS, 0);
        for (Radio radio : Radio.values()) {
            if ((mask & (1 << radio.ordinal())) != 0) list.add(radio);
        }
        if (list.isEmpty()) {
            for (Radio radio : Radio.values()) list.add(radio);
        }
        return list;
    }

    public void setTimerTargets(List<Radio> radios) {
        int mask = 0;
        for (Radio radio : radios) {
            mask |= 1 << radio.ordinal();
        }
        if (mask == 0) return;
        prefs.edit().putInt(KEY_TIMER_RADIOS, mask).apply();
    }

    /** Also pause music/video and go home when the countdown ends. */
    public boolean timerStopMedia() {
        return prefs.getBoolean(KEY_TIMER_MEDIA, false);
    }

    public void setTimerStopMedia(boolean stop) {
        prefs.edit().putBoolean(KEY_TIMER_MEDIA, stop).apply();
    }

    // ------------------------------------------------------------- migration

    /**
     * 2.x stored one "on" and one "off" timer per control plus a list of named
     * start/end schedules. Both become point events; historical occurrences are
     * ignored so upgrading never flips a radio on its own.
     */
    private List<RadioEvent> migrateLegacy() {
        long now = System.currentTimeMillis();
        List<RadioEvent> converted = new ArrayList<>();

        String timers = prefs.getString(KEY_LEGACY_TIMERS, null);
        if (timers != null) {
            try {
                JSONObject all = new JSONObject(timers);
                for (Radio radio : Radio.values()) {
                    for (boolean on : new boolean[]{false, true}) {
                        JSONObject json = all.optJSONObject(radio.key + (on ? "_on" : "_off"));
                        if (json == null || !json.optBoolean("enabled", false)) continue;
                        RadioEvent event = new RadioEvent();
                        event.radio = radio;
                        event.on = on;
                        event.minuteOfDay = json.optInt("minute", on ? 7 * 60 : 23 * 60);
                        event.daysMask = json.optInt("days", TimeUtil.ALL_DAYS);
                        event.enabled = true;
                        event.since = now;
                        converted.add(event);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        String schedules = prefs.getString(KEY_LEGACY_SCHEDULES, null);
        if (schedules != null) {
            try {
                JSONArray array = new JSONArray(schedules);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject json = array.optJSONObject(i);
                    if (json == null) continue;
                    boolean enabled = json.optBoolean("enabled", true);
                    int minute = json.has("minute")
                            ? json.optInt("minute", 23 * 60)
                            : json.optInt("start", 23 * 60);
                    int days = json.optInt("days", TimeUtil.ALL_DAYS);
                    addMigrated(converted, json, Radio.WIFI, "wifi", minute, days, enabled, now);
                    addMigrated(converted, json, Radio.BLUETOOTH, "bluetooth", minute, days, enabled, now);
                    addMigrated(converted, json, Radio.DATA, "data", minute, days, enabled, now);
                    addMigrated(converted, json, Radio.LOCATION, "location", minute, days, enabled, now);
                }
            } catch (Exception ignored) {
            }
        }

        persistEvents(converted);
        prefs.edit()
                .remove(KEY_LEGACY_TIMERS)
                .remove(KEY_LEGACY_SCHEDULES)
                .apply();
        setLastApplied(now);
        return converted;
    }

    private void addMigrated(List<RadioEvent> target, JSONObject schedule, Radio radio,
                             String key, int minute, int days, boolean enabled, long now) {
        int state = schedule.optInt(key, -1);
        if (state != 0 && state != 1) return;
        RadioEvent event = new RadioEvent();
        event.radio = radio;
        event.on = state == 1;
        event.minuteOfDay = minute;
        event.daysMask = days;
        event.enabled = enabled;
        event.since = now;
        target.add(event);
    }
}
