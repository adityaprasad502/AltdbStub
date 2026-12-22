package app.pu94x.ksuwebuipin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Shared root shell execution helpers. */
final class SuShell {

    private static final long DEFAULT_TIMEOUT_SEC = 15L;

    private SuShell() {}

    static final class Result {
        final int exitCode;
        final byte[] stdout;
        final byte[] stderr;

        Result(int exitCode, byte[] stdout, byte[] stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }

        String stdoutText() {
            return new String(stdout, StandardCharsets.UTF_8);
        }

        String stderrText() {
            return new String(stderr, StandardCharsets.UTF_8);
        }
    }

    static String quote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    static Result run(String command) {
        return run(command, DEFAULT_TIMEOUT_SEC, null);
    }

    /**
     * Runs a command as root. A timeout of 0 or less waits until the command exits.
     * The process is listed in {@code tracker} while running so the owner can destroy it.
     */
    static Result run(String command, long timeoutSec, Set<Process> tracker) {
        Process proc = null;
        try {
            proc = start(command);
            if (tracker != null) tracker.add(proc);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            // Both pipes are drained off-thread so the timeout below can actually fire.
            Thread outReader = drain(proc.getInputStream(), out);
            Thread errReader = drain(proc.getErrorStream(), err);
            if (timeoutSec <= 0) {
                proc.waitFor();
            } else if (!proc.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                return new Result(124, out.toByteArray(),
                        "Command timed out".getBytes(StandardCharsets.UTF_8));
            }
            // Bounded: a background child may keep the pipes open after the shell exits.
            outReader.join(2000L);
            errReader.join(2000L);
            return new Result(proc.exitValue(), out.toByteArray(), err.toByteArray());
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            String msg = e.getMessage() != null ? e.getMessage() : e.toString();
            return new Result(1, new byte[0], msg.getBytes(StandardCharsets.UTF_8));
        } finally {
            if (proc != null) {
                if (tracker != null) tracker.remove(proc);
                proc.destroy();
            }
        }
    }

    /** Starts a root process with stdin closed, so commands that read it cannot hang. */
    static Process start(String command) throws IOException {
        Process proc = new ProcessBuilder("su", "-c", command).start();
        try {
            proc.getOutputStream().close();
        } catch (IOException ignored) {
        }
        return proc;
    }

    private static Thread drain(InputStream in, ByteArrayOutputStream out) {
        Thread reader = new Thread(() -> {
            byte[] buf = new byte[8192];
            int n;
            try {
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            } catch (IOException ignored) {
            }
        });
        reader.start();
        return reader;
    }
}
