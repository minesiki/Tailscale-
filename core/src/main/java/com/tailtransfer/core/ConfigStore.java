package com.tailtransfer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;

/** 使用 JSON 文件保存设备、访问码和下载目录。 */
public class ConfigStore {
    private static final String TOKEN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final File file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public ConfigStore(File file) {
        this.file = file;
    }

    public File getFile() {
        return file;
    }

    public AppConfig load(String defaultSaveDir) {
        AppConfig config = null;
        if (file.isFile()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                config = gson.fromJson(reader, AppConfig.class);
            } catch (Exception ignored) {
                config = null;
            }
        }
        if (config == null) config = new AppConfig();
        if (config.token == null || config.token.trim().isEmpty()) {
            config.token = generateToken();
        }
        if (config.devices == null) config.devices = new ArrayList<>();
        for (Device device : config.devices) {
            if (device != null) device.normalize();
        }
        config.devices.removeIf(d -> d == null);
        if (config.saveDir == null || config.saveDir.trim().isEmpty()) {
            config.saveDir = defaultSaveDir == null ? "" : defaultSaveDir;
        }
        config.uiScale = normalizeScale(config.uiScale);
        if (config.autoStartToTray == null) config.autoStartToTray = Boolean.TRUE;
        return config;
    }

    public static double normalizeScale(double value) {
        if (Double.isNaN(value) || value < 1.0) value = 1.0;
        if (value > 2.0) value = 2.0;
        double rounded = Math.round(value * 4.0) / 4.0;
        if (rounded < 1.0) rounded = 1.0;
        if (rounded > 2.0) rounded = 2.0;
        return rounded;
    }

    public void save(AppConfig config) {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        File tmp = new File(parent, file.getName() + ".tmp");
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            gson.toJson(config, writer);
        } catch (Exception e) {
            tmp.delete();
            throw new RuntimeException("保存配置失败: " + e.getMessage(), e);
        }
        if (file.exists() && !file.delete()) {
            tmp.delete();
            throw new RuntimeException("保存配置失败: 无法替换 " + file);
        }
        if (!tmp.renameTo(file)) {
            tmp.delete();
            throw new RuntimeException("保存配置失败: 无法写入 " + file);
        }
    }

    public static String generateToken() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(TOKEN_CHARS.charAt(random.nextInt(TOKEN_CHARS.length())));
        }
        return sb.toString();
    }
}
