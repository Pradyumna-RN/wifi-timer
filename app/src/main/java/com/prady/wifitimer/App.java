package com.prady.wifitimer;

import android.app.Application;
import android.os.Looper;
import android.util.Log;

import com.prady.wifitimer.core.Backend;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Date;

public class App extends Application {

    private static final String TAG = "RadioScheduler";

    @Override
    public void onCreate() {
        super.onCreate();
        Backend.get().init(this);
        installCrashLogger();
    }

    /**
     * Writes every crash to a shareable log file and keeps a failure on a
     * background thread from taking the whole process down with it. The main
     * thread still goes through the system handler so a broken UI is not
     * silently left running.
     */
    private void installCrashLogger() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            Log.e(TAG, "Uncaught exception on " + thread.getName(), error);
            writeCrash(thread, error);
            if (Looper.getMainLooper().getThread() == thread && previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    private void writeCrash(Thread thread, Throwable error) {
        File dir = getExternalFilesDir(null);
        if (dir == null) dir = getFilesDir();
        File log = new File(dir, "crash.log");
        try (FileWriter writer = new FileWriter(log, true)) {
            writer.write(new Date().toString() + "  " + thread.getName() + "\n");
            PrintWriter print = new PrintWriter(writer);
            error.printStackTrace(print);
            print.flush();
            writer.write("\n");
        } catch (IOException ignored) {
            // Nothing else we can do while crashing.
        }
    }
}
