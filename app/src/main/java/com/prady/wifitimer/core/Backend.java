package com.prady.wifitimer.core;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.InputStream;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuBinderWrapper;

/**
 * Decides how this app is allowed to talk to the system:
 * root shell, Shizuku shell, or nothing (legacy app-level APIs only).
 */
public final class Backend {

    public enum Mode {ROOT, SHIZUKU, NONE}

    public static final int SHIZUKU_REQUEST_CODE = 4711;
    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    private static final Backend INSTANCE = new Backend();

    private volatile Mode mode = Mode.NONE;
    private volatile boolean detected = false;
    private volatile String lastError = "";
    private Context app;

    private Backend() {
    }

    public static Backend get() {
        return INSTANCE;
    }

    public void init(Context context) {
        app = context.getApplicationContext();
    }

    public Mode mode() {
        return mode;
    }

    public boolean hasShell() {
        // Alarm receivers and the tile can run in a fresh process where nothing
        // has probed for root/Shizuku yet; detect lazily so schedules and the
        // timer never fall back to the app-level APIs by accident. A cached mode
        // is also refreshed when Shizuku comes or goes, because that changes
        // whether non-Wi-Fi radios can be switched at all.
        if (!detected) {
            detect(false);
        } else if (mode == Mode.SHIZUKU && !shizukuGranted()) {
            mode = Mode.NONE;
            detect(true);
        } else if (mode == Mode.NONE && shizukuGranted()) {
            detect(true);
        }
        return mode != Mode.NONE;
    }

    public Mode detect(boolean force) {
        if (detected && !force) {
            if (mode == Mode.SHIZUKU && !shizukuGranted()) {
                mode = Mode.NONE;
            }
            return mode;
        }
        Mode found = Mode.NONE;
        lastError = "";
        Shell.Result rootCheck = Shell.exec(new String[]{"su", "-c", "id"}, 4000);
        if (rootCheck.ok() && rootCheck.out.contains("uid=0")) {
            found = Mode.ROOT;
        } else if (shizukuGranted()) {
            // Permission alone is not enough: prove the binder can spawn a shell
            // before trusting it with the radios.
            Shell.Result id = runThroughShizuku("id");
            if (id.ok() && (id.out.contains("uid=2000") || id.out.contains("uid=0"))) {
                found = Mode.SHIZUKU;
            } else {
                lastError = "Shizuku shell failed: "
                        + (id.message().isEmpty() ? "no output" : id.message());
            }
        } else if (shizukuAlive()) {
            lastError = "Shizuku is running but permission is not granted";
        } else {
            lastError = "No root or Shizuku access";
        }
        mode = found;
        detected = true;
        return mode;
    }

    public String lastError() {
        return lastError;
    }

    /** Runs a shell command with whichever backend is active. */
    public Shell.Result run(String command) {
        Shell.Result result = runWith(mode, command);
        if (result.code == 0 || mode != Mode.SHIZUKU) return result;
        // Some OEM builds restrict the Shizuku shell where root is still allowed,
        // so a failed Shizuku command gets one direct root attempt.
        Shell.Result root = Shell.exec(new String[]{"su", "-c", command}, 12000);
        return root.ok() ? root : result;
    }

    private Shell.Result runWith(Mode mode, String command) {
        switch (mode) {
            case ROOT:
                return Shell.exec(new String[]{"su", "-c", command}, 12000);
            case SHIZUKU:
                return runThroughShizuku(command);
            default:
                return new Shell.Result(-1, "", "No root or Shizuku access");
        }
    }

    private Shell.Result runThroughShizuku(String command) {
        ParcelFileDescriptor stdout = null;
        ParcelFileDescriptor stderr = null;
        try {
            IRemoteProcess process = newProcess(command);
            stdout = process.getInputStream();
            stderr = process.getErrorStream();

            // Both pipes must be drained at once: a command that fills the
            // stderr buffer while we are blocked on stdout would otherwise
            // hang the shell and look like a failed radio toggle.
            final InputStream outStream = new FileInputStream(stdout.getFileDescriptor());
            final InputStream errStream = new FileInputStream(stderr.getFileDescriptor());
            final StringBuilder out = new StringBuilder();
            final StringBuilder err = new StringBuilder();
            Thread outReader = drain(outStream, out);
            Thread errReader = drain(errStream, err);
            outReader.start();
            errReader.start();

            int code = process.waitFor();
            outReader.join(2000);
            errReader.join(2000);
            return new Shell.Result(code, out.toString(), err.toString());
        } catch (Throwable t) {
            return new Shell.Result(-1, "", "Shizuku: " + t.getMessage());
        } finally {
            closeQuietly(stdout);
            closeQuietly(stderr);
        }
    }

    /**
     * Shizuku 13 exposes the service binder directly; wrapping it again changes
     * the interface it is looked up as, which made newProcess fail and left the
     * app on the legacy Wi-Fi/Bluetooth-only path.
     */
    private IRemoteProcess newProcess(String command) throws Exception {
        IBinder binder = Shizuku.getBinder();
        if (binder == null) throw new IllegalStateException("Shizuku is not running");
        String[] args = {"sh", "-c", command};
        IShizukuService service = IShizukuService.Stub.asInterface(binder);
        try {
            return service.newProcess(args, null, null);
        } catch (Throwable direct) {
            // Older Shizuku builds need the wrapper for binder calls.
            IShizukuService wrapped = IShizukuService.Stub.asInterface(
                    new ShizukuBinderWrapper(binder));
            return wrapped.newProcess(args, null, null);
        }
    }

    private static Thread drain(final InputStream in, final StringBuilder sink) {
        Thread thread = new Thread(() -> sink.append(Shell.readStream(in)), "shizuku-pipe");
        thread.setDaemon(true);
        return thread;
    }

    private static void closeQuietly(ParcelFileDescriptor descriptor) {
        if (descriptor == null) return;
        try {
            descriptor.close();
        } catch (Exception ignored) {
        }
    }

    public static boolean shizukuAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shizukuGranted() {
        try {
            return shizukuAlive()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shizukuInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void requestShizukuPermission() {
        try {
            Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
        } catch (Throwable ignored) {
        }
    }
}
