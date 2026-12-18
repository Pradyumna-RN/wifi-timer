package com.prady.wifitimer.core;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.provider.Settings;

/** Reads and switches radios, picking the best available mechanism. */
public final class RadioController {

    public enum Status {OK, UNSUPPORTED, BLOCKED, FAILED}

    public static final class SetResult {
        public final Status status;
        public final String detail;

        SetResult(Status status, String detail) {
            this.status = status;
            this.detail = detail == null ? "" : detail;
        }

        static SetResult success() {
            return new SetResult(Status.OK, "");
        }

        static SetResult unsupported(String detail) {
            return new SetResult(Status.UNSUPPORTED, detail);
        }

        static SetResult blocked(String detail) {
            return new SetResult(Status.BLOCKED, detail);
        }

        static SetResult failed(String detail) {
            return new SetResult(Status.FAILED, detail);
        }

        public boolean ok() {
            return status == Status.OK;
        }
    }

    private interface Reader {
        Boolean read();
    }

    private final Context ctx;

    public RadioController(Context context) {
        this.ctx = context.getApplicationContext();
    }

    /** @return current state, or null when it cannot be determined. */
    public Boolean read(Radio radio) {
        switch (radio) {
            case WIFI:
                return readWifi();
            case BLUETOOTH:
                return readBluetooth();
            case DATA:
                return readMobileData();
            case LOCATION:
                return readLocation();
            default:
                return null;
        }
    }

    public SetResult set(Radio radio, boolean on) {
        switch (radio) {
            case WIFI:
                return setWifi(on);
            case BLUETOOTH:
                return setBluetooth(on);
            case DATA:
                return setMobileData(on);
            case LOCATION:
                return setLocation(on);
            default:
                return SetResult.unsupported("");
        }
    }

    // ---------------------------------------------------------------- Wi-Fi

    private WifiManager wifiManager() {
        return (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
    }

    private Boolean readWifi() {
        WifiManager manager = wifiManager();
        if (manager == null) return null;
        try {
            return manager.isWifiEnabled();
        } catch (Exception e) {
            return null;
        }
    }

    private SetResult setWifi(boolean on) {
        Backend backend = Backend.get();
        if (backend.hasShell()) {
            SetResult shell = runChain(backend, new String[]{
                    "svc wifi " + (on ? "enable" : "disable"),
                    "cmd wifi set-wifi-enabled " + (on ? "enabled" : "disabled")
            }, this::readWifi, on);
            if (shell.ok()) return shell;
        }
        WifiManager manager = wifiManager();
        if (manager == null) return SetResult.failed("Wi-Fi service unavailable");
        try {
            if (!manager.setWifiEnabled(on)) {
                return SetResult.blocked("Android blocked the Wi-Fi toggle");
            }
            return SetResult.success();
        } catch (Exception e) {
            return SetResult.failed(String.valueOf(e.getMessage()));
        }
    }

    // ------------------------------------------------------------ Bluetooth

    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager manager =
                (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        return manager == null ? null : manager.getAdapter();
    }

    private Boolean readBluetooth() {
        BluetoothAdapter adapter = bluetoothAdapter();
        if (adapter == null) return null;
        try {
            return adapter.isEnabled();
        } catch (SecurityException e) {
            return null;
        }
    }

    private SetResult setBluetooth(boolean on) {
        Backend backend = Backend.get();
        if (backend.hasShell()) {
            SetResult shell = runChain(backend, new String[]{
                    "cmd bluetooth_manager " + (on ? "enable" : "disable"),
                    "svc bluetooth " + (on ? "enable" : "disable"),
                    "settings put global bluetooth_on " + (on ? "1" : "0")
            }, this::readBluetooth, on);
            if (shell.ok()) return shell;
        }
        BluetoothAdapter adapter = bluetoothAdapter();
        if (adapter == null) return SetResult.unsupported("No Bluetooth adapter");
        try {
            boolean applied = on ? adapter.enable() : adapter.disable();
            if (!applied) return SetResult.blocked("Android blocked the Bluetooth toggle");
            return SetResult.success();
        } catch (SecurityException e) {
            return SetResult.unsupported("Bluetooth permission denied");
        } catch (Exception e) {
            return SetResult.failed(String.valueOf(e.getMessage()));
        }
    }

    // ---------------------------------------------------------- Mobile data

    private Boolean readMobileData() {
        Backend backend = Backend.get();
        if (backend.hasShell()) {
            Shell.Result result = backend.run("settings get global mobile_data");
            if (result.ok()) {
                String value = result.out.trim();
                if ("1".equals(value) || "true".equalsIgnoreCase(value)) return true;
                if ("0".equals(value) || "false".equalsIgnoreCase(value)) return false;
            }
        }
        try {
            int value = Settings.Global.getInt(ctx.getContentResolver(), "mobile_data", -1);
            if (value >= 0) return value != 0;
        } catch (Exception ignored) {
        }
        return null;
    }

    private SetResult setMobileData(boolean on) {
        Backend backend = Backend.get();
        if (!backend.hasShell()) {
            return SetResult.unsupported("Mobile data cannot be changed without root or Shizuku");
        }
        // Each Android generation accepts a different one of these; the chain
        // tries them in order and verifies the state after each attempt.
        SetResult result = runChain(backend, new String[]{
                "svc data " + (on ? "enable" : "disable"),
                "cmd phone data " + (on ? "enable" : "disable"),
                "settings put global mobile_data " + (on ? "1" : "0"),
                "settings put global mobile_data0 " + (on ? "1" : "0"),
                "settings put global mobile_data1 " + (on ? "1" : "0")
        }, this::readMobileData, on);
        if (result.ok()) return result;

        // The settings write is the last resort: it flips the user toggle even
        // when telephony rejects the shell call.
        Shell.Result fallback = backend.run(
                "settings put global mobile_data " + (on ? "1" : "0"));
        if (fallback.ok()) {
            Boolean now = readMobileData();
            if (now != null && now == on) return SetResult.success();
        }
        return result;
    }

    // -------------------------------------------------------------- Location

    private Boolean readLocation() {
        Backend backend = Backend.get();
        if (backend.hasShell()) {
            Shell.Result result = backend.run("cmd location is-location-enabled");
            if (result.ok()) {
                String value = result.out.toLowerCase();
                if (value.contains("true")) return true;
                if (value.contains("false")) return false;
            }
        }
        try {
            int mode = Settings.Secure.getInt(ctx.getContentResolver(), "location_mode", -1);
            if (mode >= 0) return mode > 0;
        } catch (Exception ignored) {
        }
        return null;
    }

    private SetResult setLocation(boolean on) {
        Backend backend = Backend.get();
        if (!backend.hasShell()) {
            return SetResult.unsupported("Location cannot be changed without root or Shizuku");
        }
        // Modern builds listen to "cmd location", older ones to the secure setting.
        return runChain(backend, new String[]{
                "cmd location set-location-enabled " + on,
                "settings put secure location_mode " + (on ? "3" : "0"),
                "settings put secure location_providers_allowed " + (on ? "+gps" : "-gps")
        }, this::readLocation, on);
    }

    // --------------------------------------------------------------- helpers

    /**
     * Runs candidate commands until the radio actually reads back in the wanted
     * state. A shell that exits 0 but ignores the request is treated as a
     * failure, which is what happens on ROMs that accept "svc data" but drop it.
     *
     * <p>Bluetooth and mobile data take a second or two to settle, so the state
     * is polled for a while before a command is declared ineffective.
     */
    private SetResult runChain(Backend backend, String[] commands, Reader reader, boolean want) {
        StringBuilder log = new StringBuilder();
        for (String command : commands) {
            Shell.Result result = backend.run(command);
            String line = command + " → exit " + result.code;
            String message = result.message();
            if (!message.isEmpty()) {
                line += ": " + message;
            }
            if (log.length() > 0) log.append('\n');
            log.append(line);

            if (await(reader, want, result.ok() ? SETTLE_MS : 600)) {
                return SetResult.success();
            }
        }
        // Last chance: a slow radio may only report the new state now.
        if (await(reader, want, 2500)) {
            return SetResult.success();
        }
        log.append("\nstate did not change");
        return SetResult.failed(log.toString());
    }

    private static final long SETTLE_MS = 4000;

    /** Polls the radio until it matches {@code want} or the window expires. */
    private static boolean await(Reader reader, boolean want, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        do {
            sleep(200);
            Boolean now = reader.read();
            if (now != null && now == want) return true;
        } while (System.currentTimeMillis() < deadline);
        return false;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
