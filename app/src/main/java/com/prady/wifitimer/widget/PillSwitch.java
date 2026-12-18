package com.prady.wifitimer.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.prady.wifitimer.R;

/**
 * Bold pill switch. When on, the track fills with the theme's "on" colour and
 * the thumb carries a check mark (in Vivid: black track with a lime check thumb
 * in light mode, lime track with a black check thumb in dark mode). When off,
 * it is a quiet outlined pill with a grey thumb.
 */
public class PillSwitch extends View {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(PillSwitch view, boolean checked);
    }

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final Path checkPath = new Path();

    private int trackOn;
    private int thumbOn;
    private int checkOn;
    private int offThumb;
    private int offOutline;

    private boolean checked;
    private float progress;
    private ValueAnimator animator;
    private OnCheckedChangeListener listener;

    public PillSwitch(Context context) {
        this(context, null);
    }

    public PillSwitch(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PillSwitch(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        trackOn = MaterialColors.getColor(this, R.attr.rsSwitchTrackOn);
        thumbOn = MaterialColors.getColor(this, R.attr.rsSwitchThumbOn);
        checkOn = MaterialColors.getColor(this, R.attr.rsSwitchCheckOn);
        offThumb = MaterialColors.getColor(this, R.attr.rsSwitchOffThumb);
        offOutline = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOutline);
        setClickable(true);
        setFocusable(true);
        checkPaint.setStrokeCap(Paint.Cap.ROUND);
        checkPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public boolean isChecked() {
        return checked;
    }

    /** Re-colours the switch for the custom palette. */
    public void setPalette(int track, int thumb, int check, int off, int outline) {
        trackOn = track;
        thumbOn = thumb;
        checkOn = check;
        offThumb = off;
        offOutline = outline;
        invalidate();
    }

    /** Updates the visual state without firing the listener (used when binding rows). */
    public void setChecked(boolean checked) {
        this.checked = checked;
        cancelAnimator();
        progress = checked ? 1f : 0f;
        invalidate();
    }

    public void setOnCheckedChangeListener(@Nullable OnCheckedChangeListener listener) {
        this.listener = listener;
    }

    private void toggle() {
        checked = !checked;
        animateTo(checked ? 1f : 0f);
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        toggle();
        return true;
    }

    private void animateTo(float target) {
        cancelAnimator();
        if (!PressScale.animationsEnabled()) {
            progress = target;
            invalidate();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(180L);
        animator.setInterpolator(PressScale.EASE_OUT);
        animator.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            invalidate();
        });
        this.animator = animator;
        animator.start();
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = (int) (58f * density);
        int height = (int) (35f * density);
        setMeasuredDimension(resolveSize(width, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float p = Math.max(0f, Math.min(1f, progress));
        float radius = h / 2f;

        // Track: the "on" fill fades in as the outline fades out.
        if (p > 0f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(trackOn);
            paint.setAlpha(Math.round(255f * p));
            track.set(0f, 0f, w, h);
            canvas.drawRoundRect(track, radius, radius, paint);
        }
        if (p < 1f) {
            float inset = dp(0.9f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(offOutline);
            paint.setAlpha(Math.round(255f * (1f - p)));
            track.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(track, radius, radius, paint);
        }

        // Thumb: 24dp disc inset 5.5dp at either end of the 58x35 track.
        float thumbRadius = dp(12f);
        float cx = lerp(dp(17.5f), w - dp(17.5f), p);
        float cy = h / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ColorUtils.blendARGB(offThumb, thumbOn, p));
        paint.setAlpha(255);
        canvas.drawCircle(cx, cy, thumbRadius, paint);

        // Check mark fades in once the thumb has mostly filled in.
        if (p > 0.55f) {
            float alpha = (p - 0.55f) / 0.45f;
            checkPaint.setStrokeWidth(dp(2.5f));
            checkPaint.setColor(checkOn);
            checkPaint.setAlpha(Math.round(255f * alpha));
            checkPath.reset();
            checkPath.moveTo(cx - dp(5.0f), cy - dp(0.2f));
            checkPath.lineTo(cx - dp(1.7f), cy + dp(3.2f));
            checkPath.lineTo(cx + dp(4.9f), cy - dp(3.7f));
            canvas.drawPath(checkPath, checkPaint);
        }
    }

    private float dp(float value) {
        return value * density;
    }

    private static float lerp(float start, float end, float fraction) {
        return start + (end - start) * fraction;
    }
}
