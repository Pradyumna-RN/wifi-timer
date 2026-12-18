package com.prady.wifitimer;

import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.prady.wifitimer.data.ScheduleStore;
import com.prady.wifitimer.model.TimeUtil;

/**
 * Quick Settings tile for the countdown: tap to start the last used duration,
 * tap again to cancel. The duration itself is changed in the app.
 */
public class TimerTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Context app = getApplicationContext();
        if (TimerManager.isActive(app)) {
            TimerManager.cancel(app);
        } else {
            TimerManager.start(app, ScheduleStore.get(app).lastTimerMinutes());
        }
        updateTile();
        Tiles.refresh(app);
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;

        Context app = getApplicationContext();
        long end = TimerManager.endAt(app);
        tile.setIcon(Icon.createWithResource(app, R.drawable.ic_qs_timer));
        tile.setLabel(app.getString(R.string.tile_timer));
        tile.setState(end > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String subtitle;
            if (end > 0) {
                subtitle = TimeUtil.formatClock(end);
            } else {
                subtitle = app.getResources().getQuantityString(
                        R.plurals.tile_timer_minutes,
                        ScheduleStore.get(app).lastTimerMinutes(),
                        ScheduleStore.get(app).lastTimerMinutes());
            }
            tile.setSubtitle(subtitle);
        }
        tile.updateTile();
    }
}
