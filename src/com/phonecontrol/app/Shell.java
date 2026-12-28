package com.phonecontrol.app;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;

final class Shell {
    static final int MAX = 100000;
    private volatile Process proc;

    static final class Result {
        final int code;
        final String out;
        Result(int code, String out) { this.code = code; this.out = out; }
    }

    Result run(String cmd, boolean root) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(root ? "su" : "sh", "-c", cmd).redirectErrorStream(true).start();
        proc = p;
        p.getOutputStream().close();
        StringBuilder sb = new StringBuilder();
        boolean cut = false;
        try (Reader r = new InputStreamReader(p.getInputStream(), "UTF-8")) {
            char[] b = new char[4096];
            int n;
            while ((n = r.read(b)) > 0) {
                int keep = Math.min(n, MAX - sb.length());
                sb.append(b, 0, keep);
                if (keep < n) cut = true;
            }
        } catch (IOException stopped) {
            sb.append("\n[stopped]");
        }
        if (cut) sb.append("\n[output cut]");
        return new Result(p.waitFor(), sb.toString());
    }

    void stop() {
        Process p = proc;
        if (p != null) p.destroy();
    }

    static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
