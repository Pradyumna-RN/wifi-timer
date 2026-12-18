package com.prady.wifitimer;

import android.content.Context;
import android.graphics.Color;

import com.prady.wifitimer.data.ScheduleStore;

/**
 * Four user-supplied hex colours that restyle the home screen at runtime:
 * screen background, ink, timer card and accent. Values live in the same
 * SharedPreferences as the rest of the settings, so they survive restarts.
 */
public final class CustomColors {

    public static final String KEY_BG = "hex_bg";
    public static final String KEY_INK = "hex_ink";
    public static final String KEY_CARD = "hex_card";
    public static final String KEY_ACCENT = "hex_accent";

    // Defaults are the mint/ink/orange Vivid palette from the design.
    private static final int DEFAULT_BG = 0xFF0C0C0E;
    private static final int DEFAULT_INK = 0xFFFFFFFF;
    private static final int DEFAULT_CARD = 0xFFD4FF4F;
    private static final int DEFAULT_ACCENT = 0xFFFF5A36;

    private CustomColors() {
    }

    public static String get(Context context, String key, String fallback) {
        String value = ScheduleStore.rawPrefs(context).getString(key, null);
        return value == null || value.isEmpty() ? fallback : value;
    }

    public static boolean enabled(Context context) {
        return parse(context, KEY_BG, 0) != 0
                && parse(context, KEY_INK, 0) != 0
                && parse(context, KEY_CARD, 0) != 0
                && parse(context, KEY_ACCENT, 0) != 0;
    }

    public static int bg(Context context) {
        return parse(context, KEY_BG, DEFAULT_BG);
    }

    public static int ink(Context context) {
        return parse(context, KEY_INK, DEFAULT_INK);
    }

    public static int card(Context context) {
        return parse(context, KEY_CARD, DEFAULT_CARD);
    }

    public static int accent(Context context) {
        return parse(context, KEY_ACCENT, DEFAULT_ACCENT);
    }

    /** Accepts #RRGGBB or RRGGBB; returns false when any field is invalid. */
    public static boolean save(Context context, String bg, String ink,
                               String card, String accent) {
        Integer a = parseHex(bg);
        Integer b = parseHex(ink);
        Integer c = parseHex(card);
        Integer d = parseHex(accent);
        if (a == null || b == null || c == null || d == null) return false;
        ScheduleStore.rawPrefs(context).edit()
                .putString(KEY_BG, normalise(bg))
                .putString(KEY_INK, normalise(ink))
                .putString(KEY_CARD, normalise(card))
                .putString(KEY_ACCENT, normalise(accent))
                .apply();
        return true;
    }

    public static void clear(Context context) {
        ScheduleStore.rawPrefs(context).edit()
                .remove(KEY_BG)
                .remove(KEY_INK)
                .remove(KEY_CARD)
                .remove(KEY_ACCENT)
                .apply();
    }

    /** Blends two ARGB colours; t=0 returns first, t=1 returns second. */
    public static int blend(int first, int second, float t) {
        return Color.rgb(
                (int) (Color.red(first) + (Color.red(second) - Color.red(first)) * t),
                (int) (Color.green(first) + (Color.green(second) - Color.green(first)) * t),
                (int) (Color.blue(first) + (Color.blue(second) - Color.blue(first)) * t));
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int parse(Context context, String key, int fallback) {
        String value = ScheduleStore.rawPrefs(context).getString(key, null);
        Integer parsed = parseHex(value);
        return parsed == null ? fallback : parsed;
    }

    private static Integer parseHex(String value) {
        if (value == null) return null;
        String hex = normalise(value);
        try {
            return Color.parseColor(hex);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String normalise(String value) {
        String hex = value.trim();
        return hex.startsWith("#") ? hex.toUpperCase() : "#" + hex.toUpperCase();
    }
}
