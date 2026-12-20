package com.tailtransfer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 一个极简的 HTTP/1.1 文件服务：
 *   GET  /api/info
 *   GET  /api/list?path=
 *   GET  /api/download?path=
 *   POST /api/mkdir?path=
 *   PUT  /api/upload?path=
 * 只接受来自本机回环或 Tailscale 100.64.0.0/10 的连接，并要求访问码。
 */
public class FileHttpServer {
    public static final String VERSION = "1.3.3";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String SEP = File.separator;
    private static final boolean WINDOWS = File.separatorChar == '\\';

    private final String deviceName;
    private final String osName;
    private final int requestedPort;
    private final String token;
    private final RootProvider rootProvider;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile ServerSocket serverSocket;
    private volatile ExecutorService workers;
    private Thread acceptThread;

    public FileHttpServer(String deviceName, String osName, int port, String token, RootProvider rootProvider) {
        this.deviceName = deviceName == null ? "device" : deviceName;
        this.osName = osName == null ? "" : osName;
        this.requestedPort = port;
        this.token = token == null ? "" : token;
        this.rootProvider = rootProvider;
    }

    public synchronized void start() throws IOException {
        if (running.get()) return;
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress("0.0.0.0", requestedPort), 50);
        serverSocket = socket;
        workers = Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "file-http-worker");
            thread.setDaemon(true);
            return thread;
        });
        running.set(true);
        acceptThread = new Thread(this::acceptLoop, "file-http-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public synchronized void stop() {
        if (!running.getAndSet(false)) return;
        ServerSocket socket = serverSocket;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        ExecutorService pool = workers;
        if (pool != null) pool.shutdownNow();
        serverSocket = null;
        workers = null;
    }

    public boolean isRunning() {
        return running.get();
    }

    public int getPort() {
        ServerSocket socket = serverSocket;
        return socket != null && socket.isBound() ? socket.getLocalPort() : requestedPort;
    }

    public String getToken() {
        return token;
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket socket = serverSocket.accept();
                socket.setSoTimeout(30000);
                ExecutorService pool = workers;
                if (pool != null) pool.submit(() -> handle(socket));
            } catch (SocketException e) {
                break;
            } catch (IOException e) {
                if (!running.get()) break;
            }
        }
    }

    private void handle(Socket socket) {
        try (Socket s = socket) {
            if (!NetUtil.isAllowedRemote(s.getInetAddress())) return;
            BufferedInputStream input = new BufferedInputStream(s.getInputStream(), 64 * 1024);
            OutputStream output = new BufferedOutputStream(s.getOutputStream(), 64 * 1024);
            try {
                process(input, output);
            } catch (HttpError error) {
                sendError(output, error.status, error.getMessage());
            } catch (Exception error) {
                try {
                    sendError(output, 500, "服务器内部错误: " + safeMessage(error));
                } catch (Exception ignored) {
                }
            }
            output.flush();
        } catch (IOException ignored) {
        }
    }

    private void process(BufferedInputStream input, OutputStream output) throws Exception {
        String requestLine = readLine(input);
        if (requestLine == null || requestLine.isEmpty()) throw new HttpError(400, "请求为空");
        String[] parts = requestLine.split(" ", 3);
        if (parts.length < 2) throw new HttpError(400, "请求格式错误");
        String method = parts[0].toUpperCase(Locale.ROOT);
        String target = parts[1];
        Map<String, String> headers = new HashMap<>();
        int headerCount = 0;
        while (true) {
            String line = readLine(input);
            if (line == null) throw new HttpError(400, "请求头不完整");
            if (line.isEmpty()) break;
            if (++headerCount > 100) throw new HttpError(431, "请求头过多");
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
            }
        }

        String pathPart = target;
        String queryPart = "";
        int question = target.indexOf('?');
        if (question >= 0) {
            pathPart = target.substring(0, question);
            queryPart = target.substring(question + 1);
        }
        Map<String, String> query = parseQuery(queryPart);

        String givenToken = headers.get("x-auth-token");
        if (!secureEquals(token, givenToken == null ? "" : givenToken)) {
            throw new HttpError(401, "访问码不正确");
        }

        if ("GET".equals(method) && "/api/info".equals(pathPart)) {
            ApiInfo info = new ApiInfo();
            info.name = deviceName;
            info.os = osName;
            info.version = VERSION;
            info.port = getPort();
            info.separator = SEP;
            info.roots = rootEntries();
            sendJson(output, 200, info);
        } else if ("GET".equals(method) && "/api/list".equals(pathPart)) {
            handleList(output, query);
        } else if ("GET".equals(method) && "/api/download".equals(pathPart)) {
            handleDownload(output, headers, query);
        } else if ("POST".equals(method) && "/api/mkdir".equals(pathPart)) {
            handleMkdir(output, query);
        } else if ("PUT".equals(method) && "/api/upload".equals(pathPart)) {
            handleUpload(input, output, headers, query);
        } else {
            throw new HttpError(404, "接口不存在");
        }
    }

    private void handleList(OutputStream output, Map<String, String> query) throws Exception {
        String rawPath = query.getOrDefault("path", "");
        ListResponse response = new ListResponse();
        response.separator = SEP;
        if (rawPath.isEmpty()) {
            response.path = "";
            response.parent = "";
            response.entries = rootEntries();
            sendJson(output, 200, response);
            return;
        }
        File dir = resolve(rawPath);
        if (!dir.exists()) throw new HttpError(404, "目录不存在");
        if (!dir.isDirectory()) throw new HttpError(400, "路径不是文件夹");
        if (!dir.canRead()) throw new HttpError(403, "没有读取该目录的权限");
        File[] files = dir.listFiles();
        if (files == null) throw new HttpError(500, "无法读取目录");
        List<Entry> entries = new ArrayList<>(files.length);
        for (File file : files) {
            if (file == null) continue;
            Entry entry = new Entry(file.getName(), file.getAbsolutePath(), file.isDirectory(),
                    file.isDirectory() ? 0 : file.length(), file.lastModified());
            LocalFileFlags.apply(entry, file);
            entries.add(entry);
        }
        entries.sort((a, b) -> {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            return a.name.compareToIgnoreCase(b.name);
        });
        response.path = dir.getAbsolutePath();
        response.parent = parentWithinRoots(dir);
        response.entries = entries;
        sendJson(output, 200, response);
    }

    private void handleDownload(OutputStream output, Map<String, String> headers, Map<String, String> query) throws Exception {
        String rawPath = query.get("path");
        if (rawPath == null || rawPath.isEmpty()) throw new HttpError(400, "缺少 path");
        File file = resolve(rawPath);
        if (!file.exists()) throw new HttpError(404, "文件不存在");
        if (!file.isFile()) throw new HttpError(400, "路径不是文件");
        RandomAccessFile raf;
        try {
            raf = new RandomAccessFile(file, "r");
        } catch (FileNotFoundException | SecurityException e) {
            throw new HttpError(403, "无法读取文件（可能被系统占用或没有读取权限）");
        }
        boolean headersWritten = false;
        try {
            long size = raf.length();
            long start = 0;
            long end = size - 1;
            int status = 200;
            String range = headers.get("range");
            if (range != null && range.startsWith("bytes=")) {
                String spec = range.substring(6).trim();
                int dash = spec.indexOf('-');
                if (dash < 0 || spec.contains(",")) throw new HttpError(416, "Range 无效");
                try {
                    String first = spec.substring(0, dash).trim();
                    String last = spec.substring(dash + 1).trim();
                    if (first.isEmpty()) {
                        long suffix = Long.parseLong(last);
                        if (suffix <= 0 || size <= 0) throw new HttpError(416, "Range 无效");
                        start = Math.max(0, size - suffix);
                        end = size - 1;
                    } else {
                        start = Long.parseLong(first);
                        if (!last.isEmpty()) end = Long.parseLong(last);
                    }
                } catch (NumberFormatException e) {
                    throw new HttpError(416, "Range 无效");
                }
                if (start < 0) start = 0;
                if (end >= size) end = size - 1;
                if (start > end || start >= size) throw new HttpError(416, "Range 无效");
                status = 206;
            }
            long length = size == 0 ? 0 : end - start + 1;
            StringBuilder head = new StringBuilder();
            head.append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n");
            head.append("Content-Type: application/octet-stream\r\n");
            head.append("Content-Length: ").append(length).append("\r\n");
            head.append("Accept-Ranges: bytes\r\n");
            head.append("Cache-Control: no-store\r\n");
            head.append("Connection: close\r\n");
            if (status == 206) head.append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(size).append("\r\n");
            head.append("\r\n");
            output.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
            headersWritten = true;
            if (length > 0) {
                raf.seek(start);
                byte[] buffer = new byte[64 * 1024];
                long remaining = length;
                while (remaining > 0) {
                    int want = (int) Math.min(buffer.length, remaining);
                    int read = raf.read(buffer, 0, want);
                    if (read <= 0) break;
                    output.write(buffer, 0, read);
                    remaining -= read;
                }
            }
            output.flush();
        } catch (HttpError error) {
            throw error;
        } catch (IOException error) {
            if (!headersWritten) {
                throw new HttpError(500, "读取文件失败: " + safeMessage(error));
            }
            // 响应头已经发出，不能再追加 JSON 错误（会被客户端当成文件内容）。
            // 直接断开连接，由客户端校验 Content-Length 后发现文件不完整。
        } finally {
            try {
                raf.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void handleMkdir(OutputStream output, Map<String, String> query) throws Exception {
        String rawPath = query.get("path");
        if (rawPath == null || rawPath.isEmpty()) throw new HttpError(400, "缺少 path");
        File dir = resolve(rawPath);
        if (dir.exists() && !dir.isDirectory()) throw new HttpError(400, "目标已存在且不是文件夹");
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) throw new HttpError(500, "无法创建文件夹");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("path", dir.getAbsolutePath());
        sendJson(output, 200, body);
    }

    private void handleUpload(BufferedInputStream input, OutputStream output, Map<String, String> headers, Map<String, String> query) throws Exception {
        String rawPath = query.get("path");
        if (rawPath == null || rawPath.isEmpty()) throw new HttpError(400, "缺少 path");
        String lengthHeader = headers.get("content-length");
        if (lengthHeader == null) throw new HttpError(411, "缺少 Content-Length");
        long contentLength;
        try {
            contentLength = Long.parseLong(lengthHeader.trim());
        } catch (NumberFormatException e) {
            throw new HttpError(400, "Content-Length 无效");
        }
        if (contentLength < 0) throw new HttpError(400, "Content-Length 无效");
        File target = resolve(rawPath);
        if (target.isDirectory()) throw new HttpError(400, "目标路径是文件夹");
        File parent = target.getParentFile();
        if (parent == null) throw new HttpError(400, "目标路径无效");
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory()) throw new HttpError(500, "无法创建目标目录");
        File temporary = new File(parent, ".upload-" + UUID.randomUUID() + ".part");
        boolean written = false;
        try {
            try (FileOutputStream fileOutput = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[64 * 1024];
                long remaining = contentLength;
                while (remaining > 0) {
                    int want = (int) Math.min(buffer.length, remaining);
                    int read = input.read(buffer, 0, want);
                    if (read < 0) throw new HttpError(400, "上传数据提前结束");
                    fileOutput.write(buffer, 0, read);
                    remaining -= read;
                }
                fileOutput.flush();
            }
            written = true;
        } finally {
            if (!written) temporary.delete();
        }
        if (target.exists()) {
            if (!target.isFile() || !target.delete()) {
                temporary.delete();
                throw new HttpError(500, "无法覆盖目标文件");
            }
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new HttpError(500, "无法写入目标文件");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("path", target.getAbsolutePath());
        body.put("size", contentLength);
        sendJson(output, 200, body);
    }

    private List<Entry> rootEntries() {
        List<Entry> entries = new ArrayList<>();
        List<Root> roots;
        try {
            roots = rootProvider == null ? null : rootProvider.roots();
        } catch (Exception e) {
            roots = null;
        }
        if (roots == null) return entries;
        for (Root root : roots) {
            if (root == null || root.getFile() == null) continue;
            try {
                File file = root.getFile().getCanonicalFile();
                if (file.isDirectory() && file.canRead()) {
                    String name = root.getName() == null || root.getName().isEmpty() ? file.getAbsolutePath() : root.getName();
                    entries.add(new Entry(name, file.getAbsolutePath(), true, 0, file.lastModified()));
                }
            } catch (Exception ignored) {
            }
        }
        return entries;
    }

    private File resolve(String rawPath) throws HttpError {
        File file = new File(rawPath);
        if (!file.isAbsolute()) throw new HttpError(400, "路径必须是绝对路径");
        File canonical;
        try {
            canonical = file.getCanonicalFile();
        } catch (IOException e) {
            throw new HttpError(400, "路径无效");
        }
        if (!isWithinRoots(canonical)) throw new HttpError(403, "路径不在共享范围内");
        return canonical;
    }

    private List<File> canonicalRoots() {
        List<File> result = new ArrayList<>();
        List<Root> roots;
        try {
            roots = rootProvider == null ? null : rootProvider.roots();
        } catch (Exception e) {
            roots = null;
        }
        if (roots == null) return result;
        for (Root root : roots) {
            if (root == null || root.getFile() == null) continue;
            try {
                result.add(root.getFile().getCanonicalFile());
            } catch (Exception ignored) {
            }
        }
        return result;
    }

    private boolean isWithinRoots(File file) {
        for (File root : canonicalRoots()) {
            if (within(file, root)) return true;
        }
        return false;
    }

    private static boolean within(File file, File root) {
        String f = file.getPath();
        String r = root.getPath();
        if (WINDOWS) {
            f = f.toLowerCase(Locale.ROOT);
            r = r.toLowerCase(Locale.ROOT);
        }
        if (f.equals(r)) return true;
        if (!r.endsWith(SEP)) r += SEP;
        return f.startsWith(r);
    }

    private String parentWithinRoots(File dir) {
        File parent = dir.getParentFile();
        if (parent == null) return "";
        try {
            File canonical = parent.getCanonicalFile();
            return isWithinRoots(canonical) ? canonical.getAbsolutePath() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static Map<String, String> parseQuery(String query) throws HttpError {
        Map<String, String> result = new HashMap<>();
        if (query == null || query.isEmpty()) return result;
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) continue;
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            try {
                result.put(URLDecoder.decode(key, "UTF-8"), URLDecoder.decode(value, "UTF-8"));
            } catch (Exception e) {
                throw new HttpError(400, "查询参数编码错误");
            }
        }
        return result;
    }

    private static String readLine(InputStream input) throws IOException, HttpError {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        while (true) {
            int b = input.read();
            if (b == -1) {
                if (buffer.size() == 0) return null;
                break;
            }
            if (b == '\n') break;
            if (b != '\r') buffer.write(b);
            if (buffer.size() > 8192) throw new HttpError(431, "请求头过长");
        }
        return buffer.toString(StandardCharsets.ISO_8859_1.name());
    }

    private static boolean secureEquals(String expected, String given) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendJson(OutputStream output, int status, Object body) throws IOException {
        byte[] bytes = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + " " + reason(status) + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        output.write(head.getBytes(StandardCharsets.ISO_8859_1));
        output.write(bytes);
        output.flush();
    }

    private static void sendError(OutputStream output, int status, String message) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message == null || message.isEmpty() ? "错误" : message);
        sendJson(output, status, body);
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 206: return "Partial Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 411: return "Length Required";
            case 416: return "Range Not Satisfiable";
            case 431: return "Request Header Fields Too Large";
            default: return status >= 500 ? "Internal Server Error" : "Error";
        }
    }

    private static class HttpError extends Exception {
        final int status;

        HttpError(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
