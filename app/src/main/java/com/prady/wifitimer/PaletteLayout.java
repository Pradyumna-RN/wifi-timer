package com.prady.wifitimer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

/**
 * Draws its whole content through a colour matrix. Wrapping a screen or a
 * dialog in this view re-tints everything inside it (text, icons, shapes,
 * ripples) with one consistent transform.
 */
public class PaletteLayout extends FrameLayout {

    private final Paint paint = new Paint();

    public PaletteLayout(Context context) {
        this(context, null);
    }

    public PaletteLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    public void setColorMatrix(@Nullable ColorMatrix matrix) {
        paint.setColorFilter(matrix == null ? null : new ColorMatrixColorFilter(matrix));
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (paint.getColorFilter() == null) {
            super.dispatchDraw(canvas);
            return;
        }
        int save = canvas.saveLayer(0, 0, getWidth(), getHeight(), paint);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }
}
