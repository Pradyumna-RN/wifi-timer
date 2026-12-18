package com.prady.wifitimer.core;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Runs shell commands used by the root and Shizuku backends. */
public final class Shell {

    public static final class Result {
        public final int code;
        public final String out;
        public final String err;

        public Result(int code, String out, String err) {
            this.code = code;
            this.out = out == null ? "" : out.trim();
            this.err = err == null ? "" : err.trim();
        }

        public boolean ok() {
            return code == 0;
        }

        public String message() {
            String text = err.isEmpty() ? out : err;
            if (text.isEmpty()) return "exit " + code;
            return text.length() > 160 ? text.substring(0, 160) : text;
        }
    }

    private Shell() {
    }

    public static Result exec(String[] command, long timeoutMs) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(command);
            final InputStream stdout = process.getInputStream();
            final InputStream stderr = process.getErrorStream();
            final StringBuilder out = new StringBuilder();
            final StringBuilder err = new StringBuilder();
            // Drain both pipes at the same time, otherwise a command that writes
            // to stderr while we block on stdout can deadlock the shell.
            Thread outReader = drain(stdout, out);
            Thread errReader = drain(stderr, err);
            outReader.start();
            errReader.start();
            int code = waitFor(process, timeoutMs);
            outReader.join(1500);
            errReader.join(1500);
            if (code == Integer.MIN_VALUE) {
                return new Result(-1, out.toString(), "timed out");
            }
            return new Result(code, out.toString(), err.toString());
        } catch (Exception e) {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Exception ignored) {
                }
            }
            return new Result(-1, "", String.valueOf(e.getMessage()));
        }
    }

    private static Thread drain(final InputStream in, final StringBuilder sink) {
        Thread thread = new Thread(() -> sink.append(readStream(in)), "shell-pipe");
        thread.setDaemon(true);
        return thread;
    }

    static String readStream(InputStream in) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            readInto(in, buffer);
            return buffer.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static void readInto(InputStream in, ByteArrayOutputStream sink) {
        if (in == null) return;
        byte[] chunk = new byte[4096];
        int read;
        try {
            while ((read = in.read(chunk)) != -1) {
                sink.write(chunk, 0, read);
            }
        } catch (Exception ignored) {
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static int waitFor(Process process, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(500, timeoutMs);
        while (true) {
            try {
                return process.exitValue();
            } catch (IllegalThreadStateException running) {
                if (System.currentTimeMillis() > deadline) {
                    process.destroy();
                    return Integer.MIN_VALUE;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    process.destroy();
                    return Integer.MIN_VALUE;
                }
            }
        }
    }
}
