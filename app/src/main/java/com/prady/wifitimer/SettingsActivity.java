package com.prady.wifitimer;

import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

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
    private TextView colorsSub;
    private TextView dialSub;
    private boolean bindingUi;
    private String currentPalette;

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
        colorsSub = findViewById(R.id.colorsSub);
        dialSub = findViewById(R.id.dialSub);

        automationSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (bindingUi) return;
            store.setAutomationEnabled(checked);
            // Pausing or resuming must never replay anything that already happened.
            store.setLastApplied(System.currentTimeMillis());
            updateAutomationLabel();
            io.execute(() -> Automation.reschedule(getApplicationContext()));
        });

        View colorsRow = findViewById(R.id.colorsRow);
        View dialRow = findViewById(R.id.dialRow);
        View accessRow = findViewById(R.id.accessRow);
        colorsRow.setOnClickListener(view -> showColorPanel());
        dialRow.setOnClickListener(view -> chooseDialMax());
        accessRow.setOnClickListener(view ->
                startActivity(new Intent(this, SetupActivity.class)));
        PressScale.attach(colorsRow, 0.985f);
        PressScale.attach(dialRow, 0.985f);
        PressScale.attach(accessRow, 0.985f);
        currentPalette = CustomColors.signature(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!currentPalette.equals(CustomColors.signature(this))) {
            recreate();
            return;
        }
        updateAutomationLabel();
        refreshLastRun();
        updateColorsLabel();
        updateDialLabel();
    }

    private void updateColorsLabel() {
        colorsSub.setText(getString(R.string.settings_custom_colors_summary,
                CustomColors.get(this, CustomColors.KEY_BG, "#0C0C0E"),
                CustomColors.get(this, CustomColors.KEY_INK, "#FFFFFF"),
                CustomColors.get(this, CustomColors.KEY_CARD, "#D4FF4F"),
                CustomColors.get(this, CustomColors.KEY_ACCENT, "#FF5A36")));
    }

    /** Four hex fields; applied to the home screen as soon as they are saved. */
    private void showColorPanel() {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (24 * density);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(pad, 0, pad, 0);

        String[] keys = {CustomColors.KEY_BG, CustomColors.KEY_INK,
                CustomColors.KEY_CARD, CustomColors.KEY_ACCENT};
        String[] defaults = {"#0C0C0E", "#FFFFFF", "#D4FF4F", "#FF5A36"};
        int[] labels = {R.string.custom_color_bg, R.string.custom_color_ink,
                R.string.custom_color_card, R.string.custom_color_accent};
        final EditText[] inputs = new EditText[keys.length];

        // Saved combinations: the permanent ones first, then the user's (up to 10 total).
        LinearLayout paletteRow = new LinearLayout(this);
        paletteRow.setOrientation(LinearLayout.HORIZONTAL);
        paletteRow.setPadding(0, (int) (6 * density), 0, (int) (2 * density));
        HorizontalScrollView paletteScroll = new HorizontalScrollView(this);
        paletteScroll.setHorizontalScrollBarEnabled(false);
        paletteScroll.addView(paletteRow);
        list.addView(paletteScroll);

        final Runnable[] rebuildPalettes = new Runnable[1];
        rebuildPalettes[0] = () -> {
            paletteRow.removeAllViews();
            for (CustomColors.Palette palette : CustomColors.palettes(this)) {
                paletteRow.addView(paletteChip(palette, inputs, rebuildPalettes[0]));
            }
        };
        rebuildPalettes[0].run();

        for (int i = 0; i < keys.length; i++) {
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextAppearance(R.style.Text_RadioScheduler_Section);
            label.setPadding(0, (int) (10 * density), 0, 0);
            list.addView(label);

            EditText input = new EditText(this);
            input.setText(CustomColors.get(this, keys[i], defaults[i]));
            input.setHint("#RRGGBB");
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            inputs[i] = input;

            // Live colour preview next to the hex field.
            final View swatch = new View(this);
            final GradientDrawable swatchBg = new GradientDrawable();
            swatchBg.setCornerRadius(8 * density);
            swatch.setBackground(swatchBg);
            updateSwatch(swatchBg, input.getText().toString());
            input.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    updateSwatch(swatchBg, s.toString());
                }
            });

            LinearLayout fieldRow = new LinearLayout(this);
            fieldRow.setOrientation(LinearLayout.HORIZONTAL);
            fieldRow.setGravity(Gravity.CENTER_VERTICAL);
            fieldRow.addView(input, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(
                    (int) (32 * density), (int) (32 * density));
            swatchParams.setMarginStart((int) (10 * density));
            fieldRow.addView(swatch, swatchParams);
            list.addView(fieldRow);
        }

        com.google.android.material.button.MaterialButton savePalette =
                new com.google.android.material.button.MaterialButton(this);
        savePalette.setText(R.string.palette_save);
        savePalette.setOnClickListener(view -> {
            if (!CustomColors.savePalette(this,
                    inputs[0].getText().toString(), inputs[1].getText().toString(),
                    inputs[2].getText().toString(), inputs[3].getText().toString())) {
                Toast.makeText(this, R.string.palette_full, Toast.LENGTH_SHORT).show();
                return;
            }
            rebuildPalettes[0].run();
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = (int) (8 * density);
        list.addView(savePalette, saveParams);

        final androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_custom_colors)
                .setView(list)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.reset, (reset, which) -> {
                    CustomColors.clear(this);
                    for (int i = 0; i < inputs.length; i++) {
                        inputs[i].setText(defaults[i]);
                    }
                    rebuildPalettes[0].run();
                    updateColorsLabel();
                })
                .create();
        dialog.setOnShowListener(shown ->
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
                    if (!CustomColors.save(this,
                            inputs[0].getText().toString(), inputs[1].getText().toString(),
                            inputs[2].getText().toString(), inputs[3].getText().toString())) {
                        Toast.makeText(this, R.string.custom_color_invalid, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    updateColorsLabel();
                    dialog.dismiss();
                }));
        dialog.show();
        CustomColors.wrapDialog(dialog);
    }

    /** One saved combination: its background with ink / card / accent dots. */
    private View paletteChip(CustomColors.Palette palette, EditText[] inputs, Runnable refresh) {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (44 * density));
        chipParams.setMarginEnd((int) (8 * density));
        chip.setLayoutParams(chipParams);
        chip.setPadding((int) (12 * density), 0, (int) (12 * density), 0);

        int bg = CustomColors.parseHex(palette.bg);
        GradientDrawable bgShape = new GradientDrawable();
        bgShape.setCornerRadius(14 * density);
        bgShape.setColor(bg);
        if (CustomColors.isActive(this, palette)) {
            bgShape.setStroke((int) (2 * density),
                    CustomColors.luminance(bg) > 140 ? 0xFF0C0C0E : 0xFFFFFFFF);
        }
        chip.setBackground(bgShape);

        for (String hex : new String[]{palette.ink, palette.card, palette.accent}) {
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(CustomColors.parseHex(hex));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                    (int) (10 * density), (int) (10 * density));
            dotParams.setMarginStart((int) (4 * density));
            chip.addView(dot, dotParams);
        }

        chip.setOnClickListener(view -> {
            if ("Vivid".equals(palette.name)) {
                CustomColors.clear(this);
            } else {
                CustomColors.save(this, palette.bg, palette.ink, palette.card, palette.accent);
            }
            String[] values = {palette.bg, palette.ink, palette.card, palette.accent};
            for (int i = 0; i < inputs.length && i < values.length; i++) {
                if (inputs[i] != null) inputs[i].setText(values[i]);
            }
            refresh.run();
            updateColorsLabel();
        });
        chip.setOnLongClickListener(view -> {
            if (palette.permanent) {
                Toast.makeText(this, R.string.palette_builtin, Toast.LENGTH_SHORT).show();
                return true;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.palette_delete)
                    .setPositiveButton(R.string.delete, (dialog, which) -> {
                        CustomColors.deletePalette(this, palette);
                        refresh.run();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        return chip;
    }

    private void updateSwatch(GradientDrawable swatch, String hex) {
        Integer color = CustomColors.parseHex(hex);
        float density = getResources().getDisplayMetrics().density;
        if (color == null) {
            swatch.setColor(0x22FFFFFF);
            swatch.setStroke((int) (1.5f * density), 0xFF8A8A94);
        } else {
            swatch.setColor(color);
            swatch.setStroke(0, 0);
        }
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
        AlertDialog maxDialog = new MaterialAlertDialogBuilder(this)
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
        CustomColors.wrapDialog(maxDialog);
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
            lastRun.setOnClickListener(view -> {
                AlertDialog runDialog = new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.last_run_title)
                        .setMessage(text)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                CustomColors.wrapDialog(runDialog);
            });
        }
    }

}
