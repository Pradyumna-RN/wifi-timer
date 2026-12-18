package com.prady.wifitimer.widget;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Subtle press feedback: a button shrinks a little under the finger and
 * settles back with a quick ease-out when released. Material ripples show
 * where the press landed; this adds the "it heard me" confirmation.
 */
public final class PressScale {

    /** Strong ease-out: starts fast, feels immediate. */
    public static final Interpolator EASE_OUT = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    /** Slight overshoot so the release feels alive, not robotic. */
    private static final Interpolator RELEASE = new PathInterpolator(0.34f, 1.25f, 0.64f, 1f);

    private static final long PRESS_MS = 110L;
    private static final long RELEASE_MS = 240L;

    private PressScale() {
    }

    public static void attach(View view) {
        attach(view, 0.97f);
    }

    public static void attach(View view, float pressedScale) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (v.isEnabled()) animate(v, pressedScale, PRESS_MS, EASE_OUT);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    animate(v, 1f, RELEASE_MS, RELEASE);
                    break;
                default:
                    break;
            }
            // Never consume the event: clicks, long-presses and scrolling keep working.
            return false;
        });
    }

    /** Respects the system "Remove animations" / animator scale setting. */
    public static boolean animationsEnabled() {
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    private static void animate(View view, float scale, long duration, Interpolator curve) {
        view.animate().cancel();
        if (!animationsEnabled()) {
            view.setScaleX(scale);
            view.setScaleY(scale);
            return;
        }
        view.animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(duration)
                .setInterpolator(curve)
                .start();
    }
}
