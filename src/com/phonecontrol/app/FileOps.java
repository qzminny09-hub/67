package com.phonecontrol.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** Plain file operations, with no Android code. */
final class FileOps {
    static final int MAX_TEXT = 1024 * 1024;

    static boolean isLink(File f) {
        return Files.isSymbolicLink(f.toPath());
    }

    static void delete(File f) throws IOException {
        // A link is removed itself; what it points to is left alone.
        if (!isLink(f) && f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids == null) throw new IOException("Can't read " + f);
            for (File k : kids) delete(k);
        }
        if (!f.delete()) throw new IOException("Can't delete " + f);
    }

    static void copy(File from, File to) throws IOException {
        String src = from.getCanonicalPath(), dst = to.getCanonicalPath();
        if (dst.equals(src) || dst.startsWith(src + File.separator))
            throw new IOException("Can't copy a folder into itself");
        if (to.exists()) throw new IOException(to.getName() + " already exists here");
        try {
            copyInto(from, to);
        } catch (IOException e) {
            try { if (to.exists()) delete(to); } catch (IOException ignored) { }
            throw e;
        }
    }

    private static void copyInto(File from, File to) throws IOException {
        if (isLink(from)) throw new IOException("Links can't be copied: " + from);
        if (from.isDirectory()) {
            File[] kids = from.listFiles();
            if (kids == null) throw new IOException("Can't read " + from);
            if (!to.mkdir()) throw new IOException("Can't create " + to);
            for (File k : kids) copyInto(k, new File(to, k.getName()));
            return;
        }
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
    }

    static void move(File from, File to) throws IOException {
        if (to.exists()) throw new IOException(to.getName() + " already exists here");
        String src = from.getCanonicalPath(), dst = to.getCanonicalPath();
        if (dst.startsWith(src + File.separator)) throw new IOException("Can't move a folder into itself");
        if (from.renameTo(to)) return;
        copy(from, to);
        delete(from);
    }

    /** Returns null when the file is not UTF-8 text, so saving can never damage it. */
    static String readText(File f) throws IOException {
        if (f.length() > MAX_TEXT) throw new IOException("Too big for the text editor (limit 1 MB)");
        byte[] b = Files.readAllBytes(f.toPath());
        String s = new String(b, StandardCharsets.UTF_8);
        if (s.indexOf('\0') >= 0 || !Arrays.equals(b, s.getBytes(StandardCharsets.UTF_8))) return null;
        return s;
    }

    static void writeText(File f, String s) throws IOException {
        // Write beside the file first, so a failed save leaves the original intact.
        File tmp = new File(f.getParentFile(), "." + f.getName() + ".saving");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(s.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(f)) throw new IOException("Can't replace " + f.getName());
        } finally {
            tmp.delete();
        }
    }

    static String checkName(String n) throws IOException {
        n = n.trim();
        if (n.isEmpty() || n.equals(".") || n.equals("..") || n.indexOf('/') >= 0)
            throw new IOException("That name isn't allowed");
        return n;
    }

    static String size(long b) {
        if (b < 1024) return b + " B";
        double d = b;
        String[] u = {"KB", "MB", "GB", "TB"};
        int i = -1;
        do { d /= 1024; i++; } while (d >= 1024 && i < 3);
        return String.format(java.util.Locale.ROOT, "%.1f %s", d, u[i]);
    }
}
