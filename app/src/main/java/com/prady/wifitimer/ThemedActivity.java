package com.prady.wifitimer;

import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;

/** Base activity: resolves the theme, then matches the system bars to the surface. */
public abstract class ThemedActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.apply(this);
        super.onCreate(savedInstanceState);

        // Android 12+: let the wallpaper set the palette for the Material You theme.
        if (ThemeManager.isMaterialYou(this)) {
            try {
                DynamicColors.applyToActivityIfAvailable(this);
            } catch (Throwable ignored) {
            }
        }

        styleSystemBars();
    }

    private void styleSystemBars() {
        int surface = 0;
        try {
            // The app's own background, not a card colour: bars must blend with the screen.
            surface = MaterialColors.getColor(this, android.R.attr.colorBackground, 0);
            if (surface == 0) {
                surface = MaterialColors.getColor(this,
                        com.google.android.material.R.attr.colorSurface, 0);
            }
        } catch (Throwable t) {
            return;
        }
        if (surface == 0) return;

        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(surface));
        window.setStatusBarColor(surface);

        boolean lightSurface = ColorUtils.calculateLuminance(surface) > 0.5;
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        flags = lightSurface
                ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.setNavigationBarColor(surface);
            flags = lightSurface
                    ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                    : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }

        decor.setSystemUiVisibility(flags);
    }
}
