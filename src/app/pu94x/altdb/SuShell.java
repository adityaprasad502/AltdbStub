package app.pu94x.altdb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Shared root shell execution helpers. */
final class SuShell {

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
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    static Result run(String command) {
        Process proc = null;
        try {
            proc = new ProcessBuilder("su", "-c", command).start();
            final InputStream outStream = proc.getInputStream();
            final InputStream errStream = proc.getErrorStream();
            final byte[][] errHolder = new byte[1][];
            Thread errReader = new Thread(() -> {
                try {
                    errHolder[0] = readAll(errStream);
                } catch (IOException ignored) {
                    errHolder[0] = new byte[0];
                }
            });
            errReader.start();
            byte[] stdout = readAll(outStream);
            errReader.join();
            int code = proc.waitFor();
            return new Result(code, stdout, errHolder[0] != null ? errHolder[0] : new byte[0]);
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.toString();
            return new Result(1, new byte[0], msg.getBytes(StandardCharsets.UTF_8));
        } finally {
            if (proc != null) {
                proc.destroy();
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
