package com.tailtransfer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** 通过 Tailscale 地址访问另一台设备上的文件服务。 */
public class RemoteClient {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int BUFFER = 64 * 1024;

    private final Device device;

    public RemoteClient(Device device) {
        this.device = device;
    }

    public Device getDevice() {
        return device;
    }

    private String baseUrl() {
        String host = device.host == null ? "" : device.host.trim();
        if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
        int port = device.port > 0 ? device.port : 8123;
        return "http://" + host + ":" + port;
    }

    private HttpURLConnection open(String method, String api, String query, boolean output, long contentLength) throws IOException {
        String url = baseUrl() + api;
        if (query != null && !query.isEmpty()) url += "?" + query;
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(60000);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("X-Auth-Token", device.token == null ? "" : device.token);
        connection.setRequestProperty("Accept", "application/json");
        if (output) {
            connection.setDoOutput(true);
            if (contentLength >= 0) connection.setFixedLengthStreamingMode(contentLength);
        }
        return connection;
    }

    private IOException connectError(IOException e) {
        String message = e.getMessage();
        return new IOException("无法连接 " + device.host + ":" + device.port + "（" + (message == null ? e.getClass().getSimpleName() : message) + "）", e);
    }

    private <T> T getJson(String api, String query, Class<T> type) throws IOException {
        HttpURLConnection connection = open("GET", api, query, false, -1);
        try {
            int code;
            try {
                code = connection.getResponseCode();
            } catch (IOException e) {
                throw connectError(e);
            }
            if (code >= 400) throw readError(connection, code);
            try (InputStream input = connection.getInputStream();
                 Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                T value = GSON.fromJson(reader, type);
                if (value == null) throw new IOException("服务器返回了空响应");
                return value;
            } catch (JsonSyntaxException e) {
                throw new IOException("服务器响应格式错误: " + e.getMessage(), e);
            }
        } finally {
            connection.disconnect();
        }
    }

    private RemoteException readError(HttpURLConnection connection, int code) {
        String message = "";
        try (InputStream input = connection.getErrorStream()) {
            if (input != null) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    bytes.write(buffer, 0, read);
                    if (bytes.size() > 64 * 1024) break;
                }
                String body = new String(bytes.toByteArray(), StandardCharsets.UTF_8).trim();
                try {
                    ErrorBody error = GSON.fromJson(body, ErrorBody.class);
                    if (error != null && error.error != null && !error.error.isEmpty()) message = error.error;
                } catch (Exception ignored) {
                    message = body;
                }
            }
        } catch (Exception ignored) {
        }
        if (message.isEmpty()) {
            if (code == 401) message = "访问码不正确";
            else if (code == 403) message = "路径不在对方共享范围内";
            else message = "HTTP " + code;
        }
        return new RemoteException(code, message);
    }

    private void ensureSuccess(HttpURLConnection connection) throws IOException {
        int code;
        try {
            code = connection.getResponseCode();
        } catch (IOException e) {
            throw connectError(e);
        }
        if (code >= 400) throw readError(connection, code);
        try (InputStream input = connection.getInputStream()) {
            while (input.read() != -1) {
                // 消费响应体
            }
        }
    }

    public ApiInfo info() throws IOException {
        return getJson("/api/info", null, ApiInfo.class);
    }

    public ListResponse list(String path) throws IOException {
        return getJson("/api/list", "path=" + encode(path == null ? "" : path), ListResponse.class);
    }

    public void mkdir(String path) throws IOException {
        HttpURLConnection connection = open("POST", "/api/mkdir", "path=" + encode(path), false, -1);
        try {
            ensureSuccess(connection);
        } finally {
            connection.disconnect();
        }
    }

    public void download(String remotePath, File destination, ProgressCallback callback) throws IOException {
        HttpURLConnection connection = open("GET", "/api/download", "path=" + encode(remotePath), false, -1);
        boolean success = false;
        try {
            int code;
            try {
                code = connection.getResponseCode();
            } catch (IOException e) {
                throw connectError(e);
            }
            if (code >= 400) throw readError(connection, code);
            long total = connection.getContentLengthLong();
            File parent = destination.getParentFile();
            if (parent != null) parent.mkdirs();
            byte[] buffer = new byte[BUFFER];
            long done = 0;
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(destination, false)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                    done += read;
                    if (callback != null) callback.onProgress(done, total);
                }
                output.flush();
            }
            if (total >= 0 && done != total) {
                throw new IOException("文件不完整：" + done + " / " + total
                        + " 字节（文件可能被系统占用、没有权限或传输中断）");
            }
            if (callback != null) callback.onProgress(done, total);
            success = true;
        } finally {
            connection.disconnect();
            if (!success) destination.delete();
        }
    }

    public void upload(File source, String remotePath, ProgressCallback callback) throws IOException {
        long length = source.length();
        HttpURLConnection connection = open("PUT", "/api/upload", "path=" + encode(remotePath), true, length);
        try {
            try (OutputStream output = connection.getOutputStream()) {
                byte[] buffer = new byte[BUFFER];
                long done = 0;
                try (InputStream input = new java.io.FileInputStream(source)) {
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        output.write(buffer, 0, read);
                        done += read;
                        if (callback != null) callback.onProgress(done, length);
                    }
                }
                output.flush();
                if (callback != null) callback.onProgress(done, length);
            }
            ensureSuccess(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
