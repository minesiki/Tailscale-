package com.tailtransfer.desktop;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public final class DesktopPaths {
    private DesktopPaths() {
    }

    public static File configFile() {
        String appData = System.getenv("APPDATA");
        File base = appData == null || appData.isEmpty()
                ? new File(System.getProperty("user.home"), ".tailscale-transfer")
                : new File(appData, "TailscaleTransfer");
        return new File(base, "config.json");
    }

    public static String defaultSaveDir() {
        String downloads = queryDownloadsFolder();
        if (downloads != null && !downloads.isEmpty() && new File(downloads).isDirectory()) {
            return new File(downloads, "Tailscale互传").getAbsolutePath();
        }
        return new File(System.getProperty("user.home"), "Downloads" + File.separator + "Tailscale互传").getAbsolutePath();
    }

    /** 通过 Windows 的已知文件夹接口取“下载”目录，失败则返回空字符串。 */
    private static String queryDownloadsFolder() {
        try {
            String script = "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; "
                    + "(New-Object -ComObject Shell.Application).NameSpace('shell:Downloads').Self.Path";
            ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script);
            builder.redirectErrorStream(false);
            Process process = builder.start();
            byte[] output = process.getInputStream().readAllBytes();
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "";
            }
            if (process.exitValue() != 0) return "";
            String text = new String(output, StandardCharsets.UTF_8).trim();
            if (text.startsWith("\uFEFF")) text = text.substring(1).trim();
            int newline = text.indexOf('\n');
            if (newline >= 0) text = text.substring(0, newline).trim();
            return text;
        } catch (Exception ignored) {
            return "";
        }
    }
}
