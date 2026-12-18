package com.prady.wifitimer;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.prady.wifitimer.core.Backend;
import com.prady.wifitimer.core.Radio;
import com.prady.wifitimer.core.RadioController;
import com.prady.wifitimer.widget.PressScale;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class SetupActivity extends ThemedActivity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView modeView;
    private TextView detailView;
    private Shizuku.OnRequestPermissionResultListener permissionListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_setup);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(view -> finish());

        modeView = findViewById(R.id.currentMode);
        detailView = findViewById(R.id.currentDetail);

        int[] pressables = {R.id.checkAccess, R.id.testRadios, R.id.grantShizuku,
                R.id.getShizuku, R.id.batteryButton, R.id.notifyButton,
                R.id.exactAlarmButton, R.id.mediaAccess, R.id.tileButton};
        for (int id : pressables) {
            PressScale.attach(findViewById(id), 0.97f);
        }
        findViewById(R.id.checkAccess).setOnClickListener(view -> recheck(true));
        findViewById(R.id.testRadios).setOnClickListener(view -> testRadios());
        findViewById(R.id.grantShizuku).setOnClickListener(view -> requestShizuku());
        findViewById(R.id.getShizuku).setOnClickListener(view -> openShizuku());
        findViewById(R.id.batteryButton).setOnClickListener(view -> requestBatteryExemption());
        findViewById(R.id.notifyButton).setOnClickListener(view -> openNotificationSettings());
        findViewById(R.id.exactAlarmButton).setOnClickListener(view -> requestExactAlarms());
        findViewById(R.id.mediaAccess).setOnClickListener(view -> MediaControl.openAccessSettings(this));
        findViewById(R.id.tileButton).setOnClickListener(view ->
                Toast.makeText(this, R.string.qs_tile_hint, Toast.LENGTH_LONG).show());

        permissionListener = (requestCode, grantResult) -> {
            if (requestCode != Backend.SHIZUKU_REQUEST_CODE) return;
            boolean granted = grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this,
                    granted ? R.string.shizuku_granted : R.string.shizuku_denied,
                    Toast.LENGTH_LONG).show();
            recheck(true);
        };
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        recheck(false);
        updatePermissionRows();
    }

    /** Shows the optional permission buttons only while they are actually missing. */
    private void updatePermissionRows() {
        findViewById(R.id.notifyButton).setVisibility(
                MediaControl.notificationsEnabled(this) ? android.view.View.GONE : android.view.View.VISIBLE);
        boolean exactMissing = false;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            android.app.AlarmManager alarms = (android.app.AlarmManager)
                    getSystemService(ALARM_SERVICE);
            exactMissing = alarms != null && !alarms.canScheduleExactAlarms();
        }
        findViewById(R.id.exactAlarmButton).setVisibility(
                exactMissing ? android.view.View.VISIBLE : android.view.View.GONE);
        ((android.widget.TextView) findViewById(R.id.mediaAccess)).setText(
                MediaControl.hasAccess(this) ? R.string.setup_media_access_on
                        : R.string.setup_media_access);
    }

    private void openNotificationSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (Exception ignored) {
        }
    }

    private void requestExactAlarms() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {
        }
        io.shutdownNow();
        super.onDestroy();
    }

    private void recheck(boolean force) {
        io.execute(() -> {
            Backend.Mode mode = Backend.get().detect(force);
            main.post(() -> show(mode));
        });
    }

    private void show(Backend.Mode mode) {
        switch (mode) {
            case ROOT:
                modeView.setText(R.string.access_label_root);
                detailView.setText(R.string.setup_detail_root);
                break;
            case SHIZUKU:
                modeView.setText(R.string.access_label_shizuku);
                detailView.setText(R.string.setup_detail_shizuku);
                break;
            default:
                modeView.setText(R.string.access_label_none);
                String detail = getString(R.string.setup_detail_none);
                String error = Backend.get().lastError();
                if (!error.isEmpty()) {
                    detail = detail + "\n\n" + error;
                }
                detailView.setText(detail);
                break;
        }
    }

    private void testRadios() {
        Toast.makeText(this, R.string.test_running, Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            Backend.Mode mode = Backend.get().detect(true);
            RadioController controller = new RadioController(this);
            StringBuilder report = new StringBuilder();
            report.append("Access: ").append(mode).append('\n');
            if (!Backend.get().lastError().isEmpty()) {
                report.append(Backend.get().lastError()).append('\n');
            }
            for (Radio radio : Radio.values()) {
                Boolean before = controller.read(radio);
                RadioController.SetResult off = controller.set(radio, false);
                sleepBriefly();
                Boolean afterOff = controller.read(radio);
                if (Boolean.TRUE.equals(before)) {
                    controller.set(radio, true);
                }
                report.append('\n')
                        .append(getString(radio.labelRes)).append(": ")
                        .append(before).append(" → off ").append(off.status);
                if (!off.ok()) {
                    report.append('\n').append(clip(off.detail));
                }
                report.append('\n').append("read back: ").append(afterOff);
            }
            String text = report.toString();
            main.post(() -> new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.test_title)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        });
    }

    private static void sleepBriefly() {
        try {
            Thread.sleep(600);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static String clip(String text) {
        if (text == null) return "";
        int newline = text.indexOf('\n');
        String first = newline >= 0 ? text.substring(0, newline) : text;
        return first.length() > 180 ? first.substring(0, 180) + "…" : first;
    }

    private void requestShizuku() {        if (!Backend.shizukuInstalled(this) || !Backend.shizukuAlive()) {
            Toast.makeText(this, R.string.shizuku_missing, Toast.LENGTH_LONG).show();
            return;
        }
        Backend.requestShizukuPermission();
    }

    private void openShizuku() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + Backend.SHIZUKU_PACKAGE)));
        } catch (ActivityNotFoundException missingStore) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id="
                                + Backend.SHIZUKU_PACKAGE)));
            } catch (Exception ignored) {
            }
        }
    }

    private void requestBatteryExemption() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception first) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }
}
