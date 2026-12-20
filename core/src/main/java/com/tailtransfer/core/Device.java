package com.tailtransfer.core;

import java.util.UUID;

/** 一台已保存的远端设备。同时用于配置文件和网络请求。 */
public class Device {
    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String host = "";
    public int port = 8123;
    public String token = "";

    public Device() {
    }

    public Device(String name, String host, int port, String token) {
        this.name = name;
        this.host = host;
        this.port = port;
        this.token = token;
    }

    public void normalize() {
        if (id == null || id.trim().isEmpty()) id = UUID.randomUUID().toString();
        if (name == null) name = "";
        if (host == null) host = "";
        if (token == null) token = "";
        if (port <= 0 || port > 65535) port = 8123;
    }

    public String endpoint() {
        return host + ":" + port;
    }

    @Override
    public String toString() {
        return name == null || name.isEmpty() ? host : name;
    }
}
