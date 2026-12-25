package com.obsidian.control;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public final class RootShell {

    public static final class Result {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public Result(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }

        public boolean ok() {
            return exitCode == 0;
        }
    }

    private RootShell() {}

    public static Result exec(String script) {
        Process proc = null;
        try {
            proc = new ProcessBuilder("su", "-c", "sh")
                    .redirectErrorStream(false)
                    .start();

            try (OutputStream os = proc.getOutputStream()) {
                os.write(script.getBytes(StandardCharsets.UTF_8));
                os.write('\n');
                os.write("exit\n".getBytes(StandardCharsets.UTF_8));
                os.flush();
            }

            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            try (BufferedReader brOut = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
                 BufferedReader brErr = new BufferedReader(
                    new InputStreamReader(proc.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = brOut.readLine()) != null) {
                    if (out.length() > 0) out.append('\n');
                    out.append(line);
                }
                while ((line = brErr.readLine()) != null) {
                    if (err.length() > 0) err.append('\n');
                    err.append(line);
                }
            }

            if (!proc.waitFor(8, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                return new Result(-1, out.toString(), "timeout");
            }
            return new Result(proc.exitValue(), out.toString(), err.toString());
        } catch (Exception e) {
            if (proc != null) proc.destroyForcibly();
            return new Result(-1, "", e.getMessage() != null ? e.getMessage() : "exec error");
        }
    }

    public static boolean hasRoot() {
        Result r = exec("id -u");
        return r.ok() && "0".equals(r.stdout.trim());
    }
}
