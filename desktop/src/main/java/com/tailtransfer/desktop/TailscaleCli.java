package com.tailtransfer.desktop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 在 Windows 上调用 tailscale.exe 读取本机 Tailnet 设备列表。 */
public final class TailscaleCli {
    private TailscaleCli() {
    }

    public static final class Peer {
        public final String name;
        public final String host;
        public final String os;
        public final boolean online;

        Peer(String name, String host, String os, boolean online) {
            this.name = name;
            this.host = host;
            this.os = os;
            this.online = online;
        }

        @Override
        public String toString() {
            return name + " · " + host + (os == null || os.isEmpty() ? "" : " · " + os) + (online ? " · 在线" : " · 离线");
        }
    }

    public static List<Peer> listPeers() {
        String exe = findTailscale();
        if (exe.isEmpty()) return Collections.emptyList();
        try {
            ProcessBuilder builder = new ProcessBuilder(exe, "status", "--json");
            builder.redirectErrorStream(false);
            Process process = builder.start();
            byte[] output = process.getInputStream().readAllBytes();
            if (!process.waitFor(6, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return Collections.emptyList();
            }
            if (process.exitValue() != 0) return Collections.emptyList();
            String text = new String(output, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            JsonElement peersElement = root.get("Peer");
            if (peersElement == null || !peersElement.isJsonObject()) return Collections.emptyList();
            List<Peer> result = new ArrayList<>();
            for (Map.Entry<String, JsonElement> item : peersElement.getAsJsonObject().entrySet()) {
                if (!item.getValue().isJsonObject()) continue;
                JsonObject peer = item.getValue().getAsJsonObject();
                String host = "";
                JsonElement ips = peer.get("TailscaleIPs");
                if (ips != null && ips.isJsonArray()) {
                    JsonArray array = ips.getAsJsonArray();
                    for (JsonElement ipElement : array) {
                        String ip = ipElement.getAsString();
                        if (ip.startsWith("100.")) {
                            host = ip;
                            break;
                        }
                    }
                    if (host.isEmpty() && array.size() > 0) host = array.get(0).getAsString();
                }
                if (host.isEmpty()) continue;
                String name = string(peer, "HostName");
                if (name.isEmpty()) {
                    name = string(peer, "DNSName");
                    while (name.endsWith(".")) name = name.substring(0, name.length() - 1);
                    int dot = name.indexOf('.');
                    if (dot > 0) name = name.substring(0, dot);
                }
                if (name.isEmpty()) name = host;
                boolean online = peer.has("Online") && !peer.get("Online").isJsonNull() && peer.get("Online").getAsBoolean();
                result.add(new Peer(name, host, string(peer, "OS"), online));
            }
            result.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
            return result;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    private static String findTailscale() {
        String programFiles = System.getenv("ProgramFiles");
        if (programFiles != null) {
            File file = new File(programFiles, "Tailscale" + File.separator + "tailscale.exe");
            if (file.isFile()) return file.getAbsolutePath();
        }
        File fallback = new File("C:\\Program Files\\Tailscale\\tailscale.exe");
        return fallback.isFile() ? fallback.getAbsolutePath() : "tailscale";
    }
}
