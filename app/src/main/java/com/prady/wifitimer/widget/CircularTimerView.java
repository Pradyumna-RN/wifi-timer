package com.prady.wifitimer.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.prady.wifitimer.R;
import com.prady.wifitimer.TimerManager;

/**
 * A round duration dial. Turn around the ring to pick how long the timer
 * should run: slow turns step one minute, quick flicks jump in five-minute
 * steps. The chosen value (or the live countdown) is drawn in the middle.
 *
 * The ring, thumb and numerals are all drawn in the "on primary container"
 * ink so the dial reads as one bold black graphic on the lime timer card.
 */
public class CircularTimerView extends View {

    public interface Listener {
        void onMinutesChanged(int minutes);
    }

    public static final int MIN_MINUTES = 1;
    public static final int DEFAULT_MAX_MINUTES = 180;
    private static final int FINE_STEP = 1;
    private static final int COARSE_STEP = 5;
    /**
     * The dial is a 270-degree gauge open at the bottom (from bottom-left, over
     * the top, to bottom-right). The thumb travels over the first 245 degrees;
     * the rest of the gauge is the short "ghost" tail that trails the thumb.
     */
    private static final float START_ANGLE = 136f;
    private static final float SWEEP_ANGLE = 270f;
    private static final float TRACK_SWEEP = 270f;
    /** Length of the ghost capsule that trails just past the thumb, in degrees. */
    private static final float TAIL_SWEEP = 26f;
    /** Angular speed (degrees per millisecond) above which a drag is "fast". */
    private static final float FAST_DEGREES_PER_MS = 0.28f;
    private static final Interpolator EASE_OUT = PressScale.EASE_OUT;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF mainTextHit = new RectF();
    private final Rect textBounds = new Rect();

    private int trackColor;
    private int arcColor;
    private int thumbCenterColor;
    private int valueColor;
    private int unitColor;
    private final Typeface displayTypeface;
    private final Typeface unitTypeface;

    private int maxMinutes = DEFAULT_MAX_MINUTES;
    private int minutes = 30;
    private float rawMinutes = 30f;
    private boolean running;
    private long remainingMs;
    private long totalMs = 1;
    private Listener listener;
    private Runnable centerTapListener;
    private boolean centerPressed;
    /** Animated sweep position while the ring eases between two states. */
    private float shownFraction = -1f;
    private ValueAnimator fractionAnimator;

    // Drag state
    private boolean dragging;
    private float lastAngle;
    private long lastEventTime;
    private long lastHapticMinute = -1;

    public CircularTimerView(Context context) {
        this(context, null);
    }

    public CircularTimerView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CircularTimerView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        // The dial sits on the primary-container timer card: ink on lime.
        int card = color(com.google.android.material.R.attr.colorPrimaryContainer);
        int ink = color(com.google.android.material.R.attr.colorOnPrimaryContainer);
        // Unfilled part of the gauge and the thumb's trailing capsule: lime darkened ~11% with ink (#BCE147).
        trackColor = ColorUtils.blendARGB(card, ink, 0.114f);
        arcColor = ink;
        thumbCenterColor = card;
        valueColor = ink;
        unitColor = ink;
        Typeface display = ResourcesCompat.getFont(context, R.font.outfit_extrabold);
        Typeface unit = ResourcesCompat.getFont(context, R.font.outfit_bold);
        displayTypeface = display != null ? display : Typeface.create("sans-serif", Typeface.BOLD);
        unitTypeface = unit != null ? unit : Typeface.create("sans-serif-medium", Typeface.BOLD);
        int min = Math.round(200 * getResources().getDisplayMetrics().density);
        setMinimumWidth(min);
        setMinimumHeight(min);
        setClickable(true);
        setFocusable(true);
        updateDescription();
    }

    private int color(int attr) {
        return MaterialColors.getColor(this, attr);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Re-colours the dial for a user-supplied card/ink pair. */
    public void setPalette(int card, int ink) {
        trackColor = ColorUtils.blendARGB(card, ink, 0.114f);
        arcColor = ink;
        thumbCenterColor = card;
        valueColor = ink;
        unitColor = ink;
        invalidate();
    }

    /** Called when the big number in the middle is tapped (opens the custom duration). */
    public void setOnCenterTapListener(@Nullable Runnable listener) {
        this.centerTapListener = listener;
    }

    public int getMinutes() {
        return minutes;
    }

    /** Longest duration the dial can pick (user setting, default 180 minutes). */
    public int getMaxMinutes() {
        return maxMinutes;
    }

    public void setMaxMinutes(int max) {
        int clamped = Math.max(MIN_MINUTES + 1, max);
        if (clamped == maxMinutes) return;
        float from = displayedFraction();
        maxMinutes = clamped;
        if (minutes > maxMinutes) {
            minutes = maxMinutes;
            rawMinutes = maxMinutes;
            if (listener != null) listener.onMinutesChanged(minutes);
        }
        animateFractionTo(targetFraction(), from, 200L);
    }

    public void setMinutes(int minutes) {
        int clamped = Math.max(MIN_MINUTES, Math.min(maxMinutes, minutes));
        rawMinutes = clamped;
        if (clamped == this.minutes && !running) return;
        float from = displayedFraction();
        this.minutes = clamped;
        running = false;
        updateDescription();
        // Gently sweep to the new length instead of teleporting the ring.
        animateFractionTo(clamped / (float) maxMinutes, from, 240L);
        if (listener != null) listener.onMinutesChanged(clamped);
    }

    /** Draws the live countdown; pass remaining <= 0 to go back to the dial. */
    public void setCountdown(long remainingMs, long totalMs) {
        boolean active = remainingMs > 0;
        if (active) {
            float from = displayedFraction();
            boolean wasRunning = running;
            this.remainingMs = remainingMs;
            this.totalMs = Math.max(1000L, totalMs);
            this.running = true;
            updateDescription();
            // Sweep smoothly: a longer glide on start, then a settle for each tick.
            animateFractionTo(targetFraction(), from, wasRunning ? 700L : 420L);
        } else if (running) {
            running = false;
            dragging = false;
            cancelFractionAnimation();
            updateDescription();
            invalidate();
        }
    }

    private float targetFraction() {
        if (running) {
            return Math.max(0f, Math.min(1f, remainingMs / (float) totalMs));
        }
        return minutes / (float) maxMinutes;
    }

    private float displayedFraction() {
        return shownFraction >= 0f ? shownFraction : targetFraction();
    }

    private void animateFractionTo(float target, float from, long duration) {
        cancelFractionAnimation();
        if (!PressScale.animationsEnabled() || Math.abs(target - from) < 0.0005f) {
            shownFraction = -1f;
            invalidate();
            return;
        }
        final ValueAnimator animator = ValueAnimator.ofFloat(from, target);
        animator.setDuration(duration);
        animator.setInterpolator(EASE_OUT);
        animator.addUpdateListener(animation -> {
            if (fractionAnimator != animation) return;
            shownFraction = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (fractionAnimator == animation) {
                    fractionAnimator = null;
                    shownFraction = -1f;
                    invalidate();
                }
            }
        });
        fractionAnimator = animator;
        animator.start();
    }

    private void cancelFractionAnimation() {
        if (fractionAnimator != null) {
            ValueAnimator animator = fractionAnimator;
            fractionAnimator = null;
            animator.cancel();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelFractionAnimation();
        super.onDetachedFromWindow();
    }

    private void updateDescription() {
        if (running) {
            setContentDescription(getContext().getString(
                    R.string.timer_dial_running, TimerManager.format(remainingMs)));
        } else {
            setContentDescription(getContext().getString(
                    R.string.timer_dial_idle, minutes));
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = resolveSize(getSuggestedMinimumWidth(), widthSpec);
        int height = resolveSize(getSuggestedMinimumHeight(), heightSpec);
        int size = Math.min(width, height);
        setMeasuredDimension(
                resolveSize(size, widthSpec),
                resolveSize(size, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float size = Math.min(getWidth(), getHeight());
        // Proportions measured from the mockup: the ring stroke is 17dp of a 222dp dial and
        // the thumb is a disc just as wide as the stroke, with a card-coloured eye at half that.
        float stroke = size * 0.0769f;
        float thumbRadius = stroke * 0.97f;
        float radius = size / 2f - thumbRadius - size * 0.004f;
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius);

        float fraction = Math.max(0f, Math.min(1f, displayedFraction()));

        // Unfilled part of the 270-degree gauge, drawn as a slightly darker lime.
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeWidth(stroke);
        ring.setColor(trackColor);
        canvas.drawArc(oval, START_ANGLE, SWEEP_ANGLE, false, ring);

        // Progress arc: solid ink.
        if (fraction > 0f) {
            ring.setColor(arcColor);
            canvas.drawArc(oval, START_ANGLE,
                    Math.max(0.6f, TRACK_SWEEP * fraction), false, ring);
        }

        // Thumb position at the end of the progress arc.
        double thumbAngle = Math.toRadians(START_ANGLE + TRACK_SWEEP * fraction);
        float thumbX = cx + radius * (float) Math.cos(thumbAngle);
        float thumbY = cy + radius * (float) Math.sin(thumbAngle);

        // Ghost capsule trailing the thumb along the ring itself, like a short handle.
        // It is clipped to the gauge end so a near-full dial never pushes past it.
        float tailSweep = Math.min(TAIL_SWEEP, SWEEP_ANGLE - TRACK_SWEEP * fraction);
        if (tailSweep > 0f) {
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setStrokeWidth(stroke);
            ring.setColor(trackColor);
            canvas.drawArc(oval, START_ANGLE + TRACK_SWEEP * fraction, tailSweep, false, ring);
        }

        // Thumb: ink disc with a card-coloured eye.
        ring.setStyle(Paint.Style.FILL);
        ring.setColor(arcColor);
        canvas.drawCircle(thumbX, thumbY, thumbRadius, ring);
        ring.setColor(thumbCenterColor);
        canvas.drawCircle(thumbX, thumbY, stroke * 0.50f, ring);

        // Centre numerals: giant extra-bold value with a small letter-spaced unit below.
        String main = running
                ? TimerManager.format(remainingMs)
                : String.valueOf(minutes);
        String unit = running
                ? getContext().getString(R.string.timer_unit_left)
                : getContext().getString(R.string.timer_min_unit);

        // Outfit: 80dp ExtraBold value with tight tracking, 14dp Bold MIN below.
        float mainSize = size * (running ? 0.19f : 0.360f);
        float unitSize = size * (14f / 222f);

        text.setTextAlign(Paint.Align.CENTER);

        // The number sits slightly above the ring centre, the unit well below it.
        float mainCenterY = cy - size * 0.060f;
        text.setTypeface(displayTypeface);
        text.setTextSize(mainSize);
        text.setLetterSpacing(-0.03f);
        text.setColor(valueColor);
        text.getTextBounds(main, 0, main.length(), textBounds);
        float mainBaseline = mainCenterY - (textBounds.top + textBounds.bottom) / 2f;
        canvas.drawText(main, cx, mainBaseline, text);
        // Generous hit area around the number: it is the button for a custom duration.
        float slop = size * 0.05f;
        mainTextHit.set(cx + textBounds.left - slop, mainBaseline + textBounds.top - slop,
                cx + textBounds.right + slop, mainBaseline + textBounds.bottom + slop);

        float unitCenterY = cy + size * 0.181f;
        text.setTypeface(unitTypeface);
        text.setTextSize(unitSize);
        text.setLetterSpacing(0.16f);
        text.setColor(unitColor);
        String upper = unit.toUpperCase(java.util.Locale.getDefault());
        text.getTextBounds(upper, 0, upper.length(), textBounds);
        float unitBaseline = unitCenterY - (textBounds.top + textBounds.bottom) / 2f;
        canvas.drawText(upper, cx, unitBaseline, text);
        text.setLetterSpacing(0f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (running) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!insideRing(event.getX(), event.getY())) {
                    // A tap on the big number opens the custom duration.
                    if (!running && centerTapListener != null
                            && mainTextHit.contains(event.getX(), event.getY())) {
                        centerPressed = true;
                        return true;
                    }
                    return false;
                }
                centerPressed = false;
                // Dragging is 1:1 with the finger: drop any easing mid-flight.
                cancelFractionAnimation();
                shownFraction = -1f;
                invalidate();
                dragging = true;
                rawMinutes = minutes;
                lastAngle = angleOf(event.getX(), event.getY());
                lastEventTime = event.getEventTime();
                lastHapticMinute = minutes;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (centerPressed) return true;
                if (!dragging) return false;
                float angle = angleOf(event.getX(), event.getY());
                float delta = normalizeDelta(angle - lastAngle);
                long now = event.getEventTime();
                long dt = Math.max(1L, now - lastEventTime);
                float speed = Math.abs(delta) / (float) dt;

                rawMinutes += delta / TRACK_SWEEP * maxMinutes;
                rawMinutes = Math.max(MIN_MINUTES, Math.min(maxMinutes, rawMinutes));

                // Quick flicks land on 5-minute marks; slow turns land on 1.
                int step = speed >= FAST_DEGREES_PER_MS ? COARSE_STEP : FINE_STEP;
                int snapped = Math.round(rawMinutes / step) * step;
                snapped = Math.max(MIN_MINUTES, Math.min(maxMinutes, snapped));
                if (snapped != minutes) {
                    minutes = snapped;
                    if (snapped != lastHapticMinute) {
                        lastHapticMinute = snapped;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    updateDescription();
                    invalidate();
                    if (listener != null) listener.onMinutesChanged(minutes);
                }
                lastAngle = angle;
                lastEventTime = now;
                return true;
            case MotionEvent.ACTION_UP:
                if (centerPressed) {
                    centerPressed = false;
                    performClick();
                    if (centerTapListener != null) centerTapListener.run();
                    return true;
                }
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    performClick();
                    return true;
                }
                return false;
            case MotionEvent.ACTION_CANCEL:
                centerPressed = false;
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                }
                return false;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    /** Only touches on/near the ring start a drag, so the centre stays inert. */
    private boolean insideRing(float x, float y) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float distance = (float) Math.hypot(x - cx, y - cy);
        float radius = Math.min(getWidth(), getHeight()) / 2f;
        return distance >= radius * 0.48f && distance <= radius * 1.15f;
    }

    /** Clockwise angle in degrees with 0 at the top. */
    private float angleOf(float x, float y) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        double degrees = Math.toDegrees(Math.atan2(y - cy, x - cx)) + 90;
        return (float) ((degrees % 360 + 360) % 360);
    }

    /** Shortest signed turn from one angle to another, in [-180, 180]. */
    private static float normalizeDelta(float delta) {
        while (delta > 180f) delta -= 360f;
        while (delta < -180f) delta += 360f;
        return delta;
    }
}
