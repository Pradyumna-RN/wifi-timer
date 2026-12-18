package com.prady.wifitimer;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.prady.wifitimer.data.ScheduleStore;
import com.prady.wifitimer.widget.PillSwitch;
import com.prady.wifitimer.widget.PressScale;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Automation toggle, appearance and access shortcuts. */
public class SettingsActivity extends ThemedActivity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private ScheduleStore store;
    private PillSwitch automationSwitch;
    private TextView automationSub;
    private TextView lastRun;
    private TextView themeSub;
    private boolean bindingUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        store = ScheduleStore.get(this);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(view -> finish());

        automationSwitch = findViewById(R.id.automationSwitch);
        automationSub = findViewById(R.id.automationSub);
        lastRun = findViewById(R.id.lastRun);
        themeSub = findViewById(R.id.themeSub);

        automationSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (bindingUi) return;
            store.setAutomationEnabled(checked);
            // Pausing or resuming must never replay anything that already happened.
            store.setLastApplied(System.currentTimeMillis());
            updateAutomationLabel();
            io.execute(() -> Automation.reschedule(getApplicationContext()));
        });

        View themeRow = findViewById(R.id.themeRow);
        View accessRow = findViewById(R.id.accessRow);
        themeRow.setOnClickListener(view -> chooseTheme());
        accessRow.setOnClickListener(view ->
                startActivity(new Intent(this, SetupActivity.class)));
        PressScale.attach(themeRow, 0.985f);
        PressScale.attach(accessRow, 0.985f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateAutomationLabel();
        refreshLastRun();
        updateThemeLabel();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void updateAutomationLabel() {
        boolean enabled = store.automationEnabled();
        bindingUi = true;
        automationSwitch.setChecked(enabled);
        bindingUi = false;
        automationSub.setText(enabled ? R.string.automation_on : R.string.automation_off);
    }

    private void refreshLastRun() {
        String text = store.lastRun();
        lastRun.setText(text.isEmpty()
                ? getString(R.string.last_run_none)
                : getString(R.string.last_run, text));
        if (text.isEmpty()) {
            lastRun.setOnClickListener(null);
        } else {
            lastRun.setOnClickListener(view -> new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.last_run_title)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        }
    }

    private void updateThemeLabel() {
        if (ThemeManager.isMaterialYou(this)) {
            themeSub.setText(R.string.settings_theme_you);
        } else if (ThemeManager.isVivid(this)) {
            themeSub.setText(R.string.settings_theme_vivid);
        } else if (ThemeManager.isPlum(this)) {
            themeSub.setText(R.string.settings_theme_plum);
        } else {
            themeSub.setText(R.string.settings_theme_ios);
        }
    }

    /** Vivid lime/black/orange palette (default), Material You (dynamic) or the flat iOS palette. */
    private void chooseTheme() {
        final String[] values = {ThemeManager.VIVID, ThemeManager.MATERIAL_YOU,
                ThemeManager.IOS, ThemeManager.PLUM};
        String current = ThemeManager.current(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) checked = i;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.menu_theme)
                .setSingleChoiceItems(R.array.theme_names, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (values[which].equals(current)) return;
                    ThemeManager.set(this, values[which]);
                    recreate();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
