package com.prady.wifitimer;

import android.service.notification.NotificationListenerService;

/**
 * Empty notification listener. Its only job is to hold notification access,
 * which is what lets the app read media sessions and pause music without a
 * shell when Shizuku/root is not available.
 */
public class MediaListenerService extends NotificationListenerService {
}
