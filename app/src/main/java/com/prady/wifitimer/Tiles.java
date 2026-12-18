package com.prady.wifitimer;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.TileService;

/** Keeps the Quick Settings tile in sync with the app. */
public final class Tiles {

    private Tiles() {
    }

    public static void refresh(Context context) {
        Context app = context.getApplicationContext();
        try {
            TileService.requestListeningState(app,
                    new ComponentName(app, TimerTileService.class));
        } catch (Throwable ignored) {
        }
    }
}
