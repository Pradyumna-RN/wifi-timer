package com.prady.wifitimer;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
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
    private TextView dialSub;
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
        dialSub = findViewById(R.id.dialSub);

        automationSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (bindingUi) return;
            store.setAutomationEnabled(checked);
            // Pausing or resuming must never replay anything that already happened.
            store.setLastApplied(System.currentTimeMillis());
            updateAutomationLabel();
            io.execute(() -> Automation.reschedule(getApplicationContext()));
        });

        View themeRow = findViewById(R.id.themeRow);
        View dialRow = findViewById(R.id.dialRow);
        View accessRow = findViewById(R.id.accessRow);
        themeRow.setOnClickListener(view -> chooseTheme());
        dialRow.setOnClickListener(view -> chooseDialMax());
        accessRow.setOnClickListener(view ->
                startActivity(new Intent(this, SetupActivity.class)));
        PressScale.attach(themeRow, 0.985f);
        PressScale.attach(dialRow, 0.985f);
        PressScale.attach(accessRow, 0.985f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateAutomationLabel();
        refreshLastRun();
        updateThemeLabel();
        updateDialLabel();
    }

    private void updateDialLabel() {
        dialSub.setText(getString(R.string.settings_dial_max_summary, store.dialMaxMinutes()));
    }

    /** Any maximum from 15 minutes to 12 hours; the dial's scale follows it. */
    private void chooseDialMax() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(store.dialMaxMinutes()));
        input.setSelectAllOnFocus(true);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_dial_max)
                .setMessage(R.string.settings_dial_max_hint)
                .setView(input, pad, 0, pad, 0)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    try {
                        int value = Integer.parseInt(input.getText().toString().trim());
                        store.setDialMaxMinutes(Math.max(15, Math.min(720, value)));
                        updateDialLabel();
                    } catch (NumberFormatException ignored) {
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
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
