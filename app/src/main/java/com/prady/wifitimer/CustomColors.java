package com.prady.wifitimer;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.core.content.ContextCompat;

import com.google.android.material.shape.MaterialShapeDrawable;

import com.prady.wifitimer.data.ScheduleStore;

/**
 * Four user-supplied hex colours that re-tint the whole app at runtime:
 * screen background, ink, timer card and accent. They live in the same
 * SharedPreferences as the rest of the settings, and are applied as one
 * colour matrix over each window's content, so every screen and dialog
 * follows them consistently.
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
        if (parseHex(bg) == null || parseHex(ink) == null
                || parseHex(card) == null || parseHex(accent) == null) {
            return false;
        }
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

    /**
     * The colour matrix that maps the current theme's background, ink, timer
     * card and accent onto the user's four colours. Everything else follows by
     * the same affine transform, so blends stay blends. Null when unset.
     */
    public static ColorMatrix matrix(Context context) {
        if (!enabled(context)) return null;
        int[] from = {
                themeColor(context, android.R.attr.colorBackground),
                themeColor(context, com.google.android.material.R.attr.colorOnSurface),
                themeColor(context, com.google.android.material.R.attr.colorPrimaryContainer),
                themeColor(context, com.google.android.material.R.attr.colorSecondary),
        };
        int[] to = {bg(context), ink(context), card(context), accent(context)};

        // Solve for a 3x4 affine map M with M * [r,g,b,1] = target.
        double[][] a = new double[4][4];
        double[][] t = new double[4][3];
        for (int i = 0; i < 4; i++) {
            a[0][i] = Color.red(from[i]) / 255.0;
            a[1][i] = Color.green(from[i]) / 255.0;
            a[2][i] = Color.blue(from[i]) / 255.0;
            a[3][i] = 1.0;
            t[i][0] = Color.red(to[i]) / 255.0;
            t[i][1] = Color.green(to[i]) / 255.0;
            t[i][2] = Color.blue(to[i]) / 255.0;
        }
        double[][] x = leastSquares(a, t);
        if (x == null) return null;

        ColorMatrix matrix = new ColorMatrix();
        float[] m = matrix.getArray();
        m[0] = (float) x[0][0];
        m[1] = (float) x[1][0];
        m[2] = (float) x[2][0];
        m[3] = (float) x[3][0];
        m[5] = (float) x[0][1];
        m[6] = (float) x[1][1];
        m[7] = (float) x[2][1];
        m[8] = (float) x[3][1];
        m[10] = (float) x[0][2];
        m[11] = (float) x[1][2];
        m[12] = (float) x[2][2];
        m[13] = (float) x[3][2];
        return matrix;
    }

    /** Wraps a shown dialog's content in the same palette transform as the screens. */
    public static void wrapDialog(Dialog dialog) {
        if (dialog == null || !enabled(dialog.getContext())) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        View content = window.findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) content;
        if (group.getChildCount() != 1) return;
        View child = group.getChildAt(0);
        if (child instanceof PaletteLayout) return;
        ColorMatrix matrix = matrix(dialog.getContext());
        if (matrix == null) return;
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        group.removeViewAt(0);
        PaletteLayout wrapper = new PaletteLayout(dialog.getContext());
        wrapper.setColorMatrix(matrix);
        wrapper.addView(child, lp);
        group.addView(wrapper, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The dialog panel itself sits outside the content, so tint its shape too.
        Drawable background = window.getDecorView().getBackground();
        if (background instanceof MaterialShapeDrawable) {
            MaterialShapeDrawable shape = (MaterialShapeDrawable) background;
            ColorStateList fill = shape.getFillColor();
            if (fill != null) {
                shape.setFillColor(ColorStateList.valueOf(
                        mapColor(dialog.getContext(), fill.getDefaultColor())));
            }
        }
    }

    /** Applies the same transform to a single colour. */
    public static int mapColor(Context context, int color) {
        ColorMatrix matrix = matrix(context);
        if (matrix == null) return color;
        float[] m = matrix.getArray();
        float r = Color.red(color) / 255f;
        float g = Color.green(color) / 255f;
        float b = Color.blue(color) / 255f;
        int outR = clamp(m[0] * r + m[1] * g + m[2] * b + m[3]);
        int outG = clamp(m[5] * r + m[6] * g + m[7] * b + m[8]);
        int outB = clamp(m[10] * r + m[11] * g + m[12] * b + m[13]);
        return Color.argb(Color.alpha(color), outR, outG, outB);
    }

    private static int clamp(float value) {
        return Math.max(0, Math.min(255, Math.round(value * 255)));
    }

    /** Changes whenever the palette changes, so screens know when to recreate. */
    public static String signature(Context context) {
        if (!enabled(context)) return "";
        return bg(context) + ":" + ink(context) + ":" + card(context) + ":" + accent(context);
    }

    /** Brightness of a colour, 0-255. */
    public static double luminance(int color) {
        return 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
    }

    // --------------------------------------------------------------- helpers

    /** Solves (A^T A + lambda I) X = A^T T, which is stable even for duplicate anchors. */
    private static double[][] leastSquares(double[][] a, double[][] t) {
        int n = 4;
        double[][] ata = new double[n][n];
        double[][] att = new double[n][3];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double sum = 0;
                for (int k = 0; k < n; k++) sum += a[i][k] * a[j][k];
                ata[i][j] = sum;
            }
            for (int c = 0; c < 3; c++) {
                double sum = 0;
                for (int k = 0; k < n; k++) sum += a[i][k] * t[k][c];
                att[i][c] = sum;
            }
            // A touch of regularisation keeps equal anchors solvable.
            ata[i][i] += 1e-6;
        }

        // Gauss-Jordan with partial pivoting on the augmented 4x7 system.
        double[][] aug = new double[n][n + 3];
        for (int i = 0; i < n; i++) {
            System.arraycopy(ata[i], 0, aug[i], 0, n);
            System.arraycopy(att[i], 0, aug[i], n, 3);
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int row = col + 1; row < n; row++) {
                if (Math.abs(aug[row][col]) > Math.abs(aug[pivot][col])) pivot = row;
            }
            if (Math.abs(aug[pivot][col]) < 1e-12) return null;
            double[] swap = aug[col];
            aug[col] = aug[pivot];
            aug[pivot] = swap;
            double div = aug[col][col];
            for (int k = col; k < n + 3; k++) aug[col][k] /= div;
            for (int row = 0; row < n; row++) {
                if (row == col) continue;
                double factor = aug[row][col];
                for (int k = col; k < n + 3; k++) aug[row][k] -= factor * aug[col][k];
            }
        }
        double[][] x = new double[n][3];
        for (int i = 0; i < n; i++) {
            System.arraycopy(aug[i], n, x[i], 0, 3);
        }
        return x;
    }

    private static int themeColor(Context context, int attr) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attr, value, true)) return 0;
        if (value.resourceId != 0) {
            return ContextCompat.getColor(context, value.resourceId);
        }
        return value.data;
    }

    private static int parse(Context context, String key, int fallback) {
        String value = ScheduleStore.rawPrefs(context).getString(key, null);
        Integer parsed = parseHex(value);
        return parsed == null ? fallback : parsed;
    }

    public static Integer parseHex(String value) {
        if (value == null) return null;
        String hex = normalise(value);
        if (!hex.matches("#[0-9A-F]{6}")) return null;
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
