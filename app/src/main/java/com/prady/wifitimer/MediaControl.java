package com.prady.wifitimer;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.provider.Settings;

import androidx.core.app.NotificationManagerCompat;

import java.util.List;

/**
 * Pauses whatever is playing through the media-session API. This needs
 * notification access, granted once in system settings; it is the no-root
 * fallback when Shizuku is not running.
 */
public final class MediaControl {

    private MediaControl() {
    }

    public static boolean hasAccess(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) return false;
        ComponentName me = new ComponentName(context, MediaListenerService.class);
        return enabled.contains(me.flattenToString());
    }

    public static void openAccessSettings(Context context) {
        try {
            context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) {
        }
    }

    /** Pauses every playing session. Returns true when at least one was paused. */
    public static boolean pause(Context context) {
        if (!hasAccess(context)) return false;
        MediaSessionManager manager = (MediaSessionManager)
                context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (manager == null) return false;
        try {
            List<MediaController> sessions = manager.getActiveSessions(
                    new ComponentName(context, MediaListenerService.class));
            boolean paused = false;
            for (MediaController controller : sessions) {
                PlaybackState state = controller.getPlaybackState();
                if (state == null || state.getState() != PlaybackState.STATE_PLAYING) continue;
                controller.getTransportControls().pause();
                paused = true;
            }
            return paused;
        } catch (Throwable blocked) {
            return false;
        }
    }

    public static boolean notificationsEnabled(Context context) {
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }
}
