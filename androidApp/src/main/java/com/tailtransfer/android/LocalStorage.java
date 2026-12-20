package com.tailtransfer.android;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;

import com.tailtransfer.core.Root;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Android 端可共享目录、下载目录与权限判断。 */
public final class LocalStorage {
    private LocalStorage() {
    }

    public static boolean hasBroadAccess(Context context) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static File defaultDownloadDir(Context context) {
        File base;
        if (hasBroadAccess(context)) {
            base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        } else {
            base = context.getExternalFilesDir(null);
        }
        if (base == null) base = context.getFilesDir();
        File directory = new File(base, "Tailscale互传");
        if (!directory.exists()) directory.mkdirs();
        return directory;
    }

    /** 配置的默认下载目录；配置为空时跟随权限自动选择默认位置。 */
    public static File downloadDir(Context context) {
        String configured = "";
        try {
            configured = TailFileApp.get(context).getConfig().saveDir;
        } catch (Exception ignored) {
        }
        File directory = configured != null && !configured.trim().isEmpty()
                ? new File(configured.trim())
                : defaultDownloadDir(context);
        if (!directory.exists()) directory.mkdirs();
        return directory;
    }

    public static List<Root> roots(Context context) {
        List<Root> roots = new ArrayList<>();
        boolean broad = hasBroadAccess(context);
        File primary = Environment.getExternalStorageDirectory();
        if (broad && primary != null && primary.isDirectory() && primary.canRead()) {
            roots.add(new Root("内部存储", primary));
        }
        if (broad) {
            File storage = new File("/storage");
            File[] dirs = storage.listFiles();
            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir == null || !dir.isDirectory() || !dir.canRead()) continue;
                    String name = dir.getName();
                    if ("emulated".equals(name) || "self".equals(name)) continue;
                    if (primary != null && samePath(dir, primary)) continue;
                    if (!containsPath(roots, dir)) roots.add(new Root(name, dir));
                }
            }
        }
        File external = context.getExternalFilesDir(null);
        if (external != null && external.isDirectory() && !containsPath(roots, external)) {
            roots.add(new Root("应用目录", external));
        }
        if (roots.isEmpty()) {
            File internal = context.getFilesDir();
            if (internal != null) roots.add(new Root("应用目录", internal));
        }
        return roots;
    }

    public static String parentWithinRoots(Context context, File dir) {
        File parent = dir.getParentFile();
        if (parent == null) return "";
        try {
            File canonical = parent.getCanonicalFile();
            for (Root root : roots(context)) {
                File rootFile = root.getFile().getCanonicalFile();
                if (within(canonical, rootFile)) return canonical.getAbsolutePath();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    public static boolean within(File child, File root) {
        String c = child.getPath();
        String r = root.getPath();
        if (c.equals(r)) return true;
        if (!r.endsWith(File.separator)) r += File.separator;
        return c.startsWith(r);
    }

    private static boolean samePath(File a, File b) {
        try {
            return a.getCanonicalPath().equals(b.getCanonicalPath());
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean containsPath(List<Root> roots, File path) {
        for (Root root : roots) {
            if (samePath(root.getFile(), path)) return true;
        }
        return false;
    }

    public static String deviceName() {
        String model = Build.MODEL;
        return model == null || model.trim().isEmpty() ? "Android" : model;
    }

    public static String osName() {
        return "Android " + Build.VERSION.RELEASE;
    }
}
