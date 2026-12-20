package com.tailtransfer.core;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;

public final class NetUtil {
    private NetUtil() {
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    public static boolean isTailscaleIpv4(InetAddress address) {
        if (address == null) return false;
        byte[] bytes = ipv4Bytes(address);
        if (bytes == null || bytes.length != 4) return false;
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        return first == 100 && second >= 64 && second <= 127;
    }

    public static boolean isAllowedRemote(InetAddress address) {
        return address != null && (address.isLoopbackAddress() || isTailscaleIpv4(address));
    }

    private static byte[] ipv4Bytes(InetAddress address) {
        byte[] raw = address.getAddress();
        if (address instanceof Inet4Address || raw.length == 4) return raw;
        if (address instanceof Inet6Address && raw.length == 16) {
            boolean mapped = true;
            for (int i = 0; i < 10; i++) {
                if (raw[i] != 0) {
                    mapped = false;
                    break;
                }
            }
            if (mapped && (raw[10] & 0xff) == 0xff && (raw[11] & 0xff) == 0xff) {
                return new byte[]{raw[12], raw[13], raw[14], raw[15]};
            }
        }
        return null;
    }

    public static List<String> tailscaleIpv4Addresses() {
        List<String> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) return result;
            for (NetworkInterface nif : Collections.list(interfaces)) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (isTailscaleIpv4(address)) {
                        String ip = address.getHostAddress();
                        if (!result.contains(ip)) result.add(ip);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        result.sort(Comparator.naturalOrder());
        return result;
    }

    public static String firstTailscaleIpv4() {
        List<String> list = tailscaleIpv4Addresses();
        return list.isEmpty() ? "" : list.get(0);
    }

    public static List<String> allIpv4Addresses() {
        List<String> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) return result;
            for (NetworkInterface nif : Collections.list(interfaces)) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        String ip = address.getHostAddress();
                        if (!result.contains(ip)) result.add(ip);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static String localHostName() {
        try {
            String name = InetAddress.getLocalHost().getHostName();
            if (name != null && !name.trim().isEmpty()) return name;
        } catch (Exception ignored) {
        }
        String env = System.getenv("COMPUTERNAME");
        if (env == null) env = System.getenv("HOSTNAME");
        return env == null || env.isEmpty() ? "device" : env;
    }
}
