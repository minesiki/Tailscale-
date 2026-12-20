package com.tailtransfer.core;

import java.io.File;

/** 跨平台的隐藏/系统属性判断，供服务端和 Android 本机列表共用。 */
public final class LocalFileFlags {
    private LocalFileFlags() {
    }

    public static boolean isHidden(File file) {
        if (file == null) return false;
        try {
            if (file.isHidden()) return true;
        } catch (Exception ignored) {
        }
        return file.getName().startsWith(".");
    }

    public static boolean isSystem(File file) {
        if (file == null || File.separatorChar != '\\') return false;
        try {
            Object value = java.nio.file.Files.getAttribute(file.toPath(), "dos:system");
            return value instanceof Boolean && (Boolean) value;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void apply(Entry entry, File file) {
        if (entry == null || file == null) return;
        entry.hidden = isHidden(file);
        entry.system = isSystem(file);
    }
}
