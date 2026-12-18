package com.prady.wifitimer.core;

import com.prady.wifitimer.R;

/** The four phone radios this app can switch. */
public enum Radio {
    WIFI("wifi", R.string.radio_wifi, R.drawable.ic_wifi, R.color.accent_wifi),
    BLUETOOTH("bluetooth", R.string.radio_bluetooth, R.drawable.ic_bluetooth, R.color.accent_bluetooth),
    DATA("data", R.string.radio_data, R.drawable.ic_data, R.color.accent_data),
    LOCATION("location", R.string.radio_location, R.drawable.ic_location, R.color.accent_location);

    public final String key;
    public final int labelRes;
    public final int iconRes;
    public final int tintRes;

    Radio(String key, int labelRes, int iconRes, int tintRes) {
        this.key = key;
        this.labelRes = labelRes;
        this.iconRes = iconRes;
        this.tintRes = tintRes;
    }

    /** Pastel (or deep) container that pairs with the accent colour. */
    public int containerRes() {
        switch (this) {
            case BLUETOOTH: return R.color.accent_bluetooth_container;
            case DATA: return R.color.accent_data_container;
            case LOCATION: return R.color.accent_location_container;
            default: return R.color.accent_wifi_container;
        }
    }

    /** Text/icon colour that stays readable on {@link #containerRes()}. */
    public int onContainerRes() {
        switch (this) {
            case BLUETOOTH: return R.color.accent_bluetooth_on_container;
            case DATA: return R.color.accent_data_on_container;
            case LOCATION: return R.color.accent_location_on_container;
            default: return R.color.accent_wifi_on_container;
        }
    }

    /** Radios that can only be switched with root or Shizuku. */
    public boolean needsShellAccess() {
        return this == DATA || this == LOCATION;
    }

    public static Radio fromKey(String key, Radio fallback) {
        for (Radio r : values()) {
            if (r.key.equals(key)) return r;
        }
        return fallback;
    }
}
