package com.tailtransfer.core;

import java.io.File;

public final class FileNames {
    private FileNames() {
    }

    public static String safeLocalName(String name) {
        if (name == null) return "unnamed";
        String s = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) return "unnamed";
        return s;
    }

    public static File uniqueFile(File parent, String name) {
        String base = safeLocalName(name);
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        String ext = dot > 0 ? base.substring(dot) : "";
        File candidate = new File(parent, base);
        int i = 1;
        while (candidate.exists()) {
            candidate = new File(parent, stem + " (" + i + ")" + ext);
            i++;
        }
        return candidate;
    }

    public static File uniqueDir(File parent, String name) {
        String base = safeLocalName(name);
        File candidate = new File(parent, base);
        int i = 1;
        while (candidate.exists()) {
            candidate = new File(parent, base + " (" + i + ")");
            i++;
        }
        return candidate;
    }

    public static String joinRemote(String dir, String name, String separator) {
        String sep = separator == null || separator.isEmpty() ? "/" : separator;
        if (dir == null || dir.isEmpty()) return name;
        if (dir.endsWith("/") || dir.endsWith("\\")) return dir + name;
        return dir + sep + name;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 0) return "-";
        if (bytes < 1024) return bytes + " B";
        double value = bytes / 1024.0;
        String[] units = {"KB", "MB", "GB", "TB"};
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        return String.format(java.util.Locale.US, value >= 100 ? "%.0f %s" : "%.1f %s", value, units[unit]);
    }

    public static String formatSpeed(long bytesPerSecond) {
        double mb = Math.max(0L, bytesPerSecond) / (1024.0 * 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB/s", mb);
    }
}
