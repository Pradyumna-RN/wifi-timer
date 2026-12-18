package com.prady.wifitimer.model;

import com.prady.wifitimer.core.Radio;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.UUID;

/**
 * One "switch this radio on/off at HH:MM on these days" event.
 *
 * <p>A control can own several of these: the radio keeps the state of whichever
 * enabled event fired most recently, so "off at 23:00, on at 07:00" needs no
 * windows.</p>
 */
public class RadioEvent {

    public String id = UUID.randomUUID().toString();
    public Radio radio = Radio.WIFI;
    /** Desired state when the event fires: true = on, false = off. */
    public boolean on = true;
    public int minuteOfDay = 23 * 60;
    public int daysMask = TimeUtil.ALL_DAYS;
    public boolean enabled = true;
    /**
     * Occurrences before this moment are ignored, so adding or re-enabling an
     * event never re-applies a time that already passed earlier today.
     */
    public long since;

    public boolean isSet() {
        return enabled && daysMask != 0 && radio != null;
    }

    private boolean dayEnabled(Calendar day) {
        return (daysMask & (1 << TimeUtil.dayIndex(day))) != 0;
    }

    private long instant(Calendar day) {
        Calendar at = (Calendar) day.clone();
        at.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        at.set(Calendar.MINUTE, minuteOfDay % 60);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        return at.getTimeInMillis();
    }

    /** Latest occurrence at or before {@code now}, or {@link Long#MIN_VALUE}. */
    public long lastInstant(Calendar now) {
        if (!isSet()) return Long.MIN_VALUE;
        long floor = Math.max(since, Long.MIN_VALUE);
        long best = Long.MIN_VALUE;
        long current = now.getTimeInMillis();
        for (int offset = 0; offset <= 8; offset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, -offset);
            if (!dayEnabled(day)) continue;
            long at = instant(day);
            if (at <= current && at >= floor && at > best) {
                best = at;
            }
        }
        return best;
    }

    /** First occurrence strictly after {@code now}, or {@link Long#MAX_VALUE}. */
    public long nextInstant(Calendar now) {
        if (!isSet()) return Long.MAX_VALUE;
        long current = now.getTimeInMillis();
        long best = Long.MAX_VALUE;
        for (int offset = 0; offset <= 8; offset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, offset);
            if (!dayEnabled(day)) continue;
            long at = instant(day);
            if (at > current && at < best) {
                best = at;
            }
        }
        return best;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("radio", radio == null ? Radio.WIFI.key : radio.key);
        json.put("on", on);
        json.put("minute", minuteOfDay);
        json.put("days", daysMask);
        json.put("enabled", enabled);
        json.put("since", since);
        return json;
    }

    public static RadioEvent fromJson(JSONObject json) {
        RadioEvent event = new RadioEvent();
        event.id = json.optString("id", event.id);
        event.radio = Radio.fromKey(json.optString("radio", ""), Radio.WIFI);
        event.on = json.optBoolean("on", true);
        event.minuteOfDay = json.optInt("minute", 23 * 60);
        event.daysMask = json.optInt("days", TimeUtil.ALL_DAYS);
        event.enabled = json.optBoolean("enabled", true);
        event.since = json.optLong("since", 0L);
        return event;
    }
}
