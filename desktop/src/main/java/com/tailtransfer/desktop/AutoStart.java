package com.tailtransfer.desktop;

import com.tailtransfer.core.AppConfig;
import com.tailtransfer.core.NetUtil;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** 通过 HKCU Run 注册/取消开机后台托盘启动。 */
public final class AutoStart {
    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String VALUE_NAME = "TailscaleTransfer";

    private AutoStart() {
    }

    public static void syncFromConfig(AppConfig config) {
        sync(config == null || !Boolean.FALSE.equals(config.autoStartToTray));
    }

    public static void sync(boolean enabled) {
        if (!NetUtil.isWindows()) return;
        String executable = currentExecutable();
        log("sync enabled=" + enabled + " exe=" + executable
                + " java.home=" + System.getProperty("java.home")
                + " jpackage=" + System.getProperty("jpackage.app-path"));
        if (executable == null) return;
        String regExe = "reg";
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot != null && !systemRoot.isEmpty()) {
            regExe = systemRoot + "\\System32\\reg.exe";
        }
        if (enabled) {
            File temp = null;
            try {
                temp = Files.createTempFile("tailscaletransfer-autostart-", ".reg").toFile();
                String escaped = executable.replace("\\", "\\\\").replace("\"", "\\\"");
                String value = "\"\\\"" + escaped + "\\\" --tray\"";
                String content = "Windows Registry Editor Version 5.00\r\n\r\n"
                        + "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n"
                        + "\"TailscaleTransfer\"=" + value + "\r\n";
                byte[] data = content.getBytes(StandardCharsets.UTF_16LE);
                byte[] withBom = new byte[data.length + 2];
                withBom[0] = (byte) 0xFF;
                withBom[1] = (byte) 0xFE;
                System.arraycopy(data, 0, withBom, 2, data.length);
                Files.write(temp.toPath(), withBom);
                run(regExe, "import", temp.getAbsolutePath());
            } catch (Exception error) {
                log("write reg file failed: " + error);
            } finally {
                if (temp != null) temp.delete();
            }
        } else {
            run(regExe, "delete", RUN_KEY, "/v", VALUE_NAME, "/f");
        }
    }

    private static String currentExecutable() {
        try {
            String javaHome = System.getProperty("java.home");
            if (javaHome != null && !javaHome.isEmpty()) {
                File runtime = new File(javaHome);
                File appDir = runtime.getParentFile();
                if (appDir != null) {
                    File exe = new File(appDir, "TailscaleTransfer.exe");
                    if (exe.isFile()) return exe.getAbsolutePath();
                }
            }
            String appPath = System.getProperty("jpackage.app-path");
            if (appPath != null && appPath.toLowerCase(Locale.ROOT).endsWith("tailscaletransfer.exe")) {
                return appPath;
            }
            String own = ProcessHandle.current().info().command().orElse("");
            if (own.toLowerCase(Locale.ROOT).endsWith("tailscaletransfer.exe")) return own;
            ProcessHandle parent = ProcessHandle.current().parent().orElse(null);
            if (parent != null) {
                String parentCommand = parent.info().command().orElse("");
                if (parentCommand.toLowerCase(Locale.ROOT).endsWith("tailscaletransfer.exe")) return parentCommand;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void run(String... command) {
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process process = builder.start();
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            log("run " + String.join(" ", command) + " finished=" + finished + " exit=" + (finished ? process.exitValue() : -1));
        } catch (Exception error) {
            log("run failed: " + error);
        }
    }

    private static void log(String text) {
        try {
            String appData = System.getenv("APPDATA");
            File directory = appData == null || appData.isEmpty()
                    ? new File(System.getProperty("user.home"), ".tailscale-transfer")
                    : new File(appData, "TailscaleTransfer");
            directory.mkdirs();
            Files.writeString(new File(directory, "autostart.log").toPath(), text + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }
}
