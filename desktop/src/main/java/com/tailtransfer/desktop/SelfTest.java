package com.tailtransfer.desktop;

import com.tailtransfer.core.ApiInfo;
import com.tailtransfer.core.AppConfig;
import com.tailtransfer.core.ConfigStore;
import com.tailtransfer.core.Device;
import com.tailtransfer.core.Entry;
import com.tailtransfer.core.FileHttpServer;
import com.tailtransfer.core.FileNames;
import com.tailtransfer.core.ListResponse;
import com.tailtransfer.core.NetUtil;
import com.tailtransfer.core.RemoteClient;
import com.tailtransfer.core.RemoteException;
import com.tailtransfer.core.Root;
import com.tailtransfer.core.RootProvider;
import com.tailtransfer.core.TransferEngine;
import com.tailtransfer.core.TransferTask;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 不显示界面，直接验证 HTTP 服务、鉴权、上传下载和文件夹递归传输。 */
public final class SelfTest {
    private static int passed = 0;

    private SelfTest() {
    }

    public static void main(String[] args) throws Exception {
        // 不依赖 Windows 控制台代码页，保证自测日志始终以 UTF-8 输出。
        try {
            System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"));
            System.setErr(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true, "UTF-8"));
        } catch (Exception ignored) {
        }
        File temp = Files.createTempDirectory("tailtransfer-selftest").toFile();
        File shared = new File(temp, "shared");
        if (!shared.mkdirs()) throw new IOException("无法创建测试共享目录");
        String token = "TEST1234";
        RootProvider provider = () -> Collections.singletonList(new Root("测试共享", shared));
        FileHttpServer server = new FileHttpServer("selftest-device", "TestOS", 0, token, provider);
        TransferEngine engine = new TransferEngine();
        try {
            server.start();
            Device device = new Device("selftest", "127.0.0.1", server.getPort(), token);
            RemoteClient client = new RemoteClient(device);

            ApiInfo info = client.info();
            check("selftest-device".equals(info.name), "info.name");
            check("TestOS".equals(info.os), "info.os");
            check(info.roots.size() == 1, "info.roots 数量");
            check(info.roots.get(0).path.equals(shared.getCanonicalPath()), "info 根目录路径");
            success("info 接口");

            ListResponse rootList = client.list("");
            check(rootList.entries.size() == 1 && rootList.entries.get(0).dir, "根目录列表");
            ListResponse emptyList = client.list(shared.getAbsolutePath());
            check(emptyList.entries.isEmpty(), "初始共享目录为空");
            check(emptyList.path.equals(shared.getCanonicalPath()), "列表返回绝对路径");
            success("list 接口");

            String remoteDir = shared.getAbsolutePath() + File.separator + "上传 目录";
            client.mkdir(remoteDir);
            check(new File(remoteDir).isDirectory(), "mkdir");
            success("mkdir 接口");

            File source = new File(temp, "上传 测试.txt");
            byte[] content = "你好，Tailscale 互传！\nhello\n".getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream output = new FileOutputStream(source)) {
                output.write(content);
            }
            String remoteFile = FileNames.joinRemote(remoteDir, source.getName(), File.separator);
            client.upload(source, remoteFile, null);
            File uploaded = new File(remoteFile);
            check(uploaded.isFile() && Arrays.equals(content, readAll(uploaded)), "upload 内容校验");
            ListResponse uploadedList = client.list(remoteDir);
            check(uploadedList.entries.size() == 1 && uploadedList.entries.get(0).name.equals(source.getName()), "upload 后可见");
            success("upload 接口（中文路径）");

            File downloaded = new File(temp, "下载结果.txt");
            client.download(remoteFile, downloaded, null);
            check(downloaded.isFile() && Arrays.equals(content, readAll(downloaded)), "download 内容校验");
            success("download 接口");

            Device wrong = new Device("wrong", "127.0.0.1", server.getPort(), "WRONG123");
            boolean unauthorized = false;
            try {
                new RemoteClient(wrong).info();
            } catch (RemoteException e) {
                unauthorized = e.getStatus() == 401;
            }
            check(unauthorized, "错误访问码应返回 401");
            success("访问码鉴权");

            boolean traversalDenied = false;
            try {
                client.list(new File(shared, "..").getCanonicalPath());
            } catch (RemoteException e) {
                traversalDenied = e.getStatus() == 403;
            }
            check(traversalDenied, "越界路径应返回 403");
            success("路径越界防护");

            File folder = new File(temp, "folder");
            File sub = new File(folder, "sub");
            if (!sub.mkdirs()) throw new IOException("无法创建测试文件夹");
            write(new File(folder, "a.txt"), "alpha");
            write(new File(sub, "b.txt"), "beta");
            write(new File(sub, "空文件.bin"), "");
            Future<?> uploadFuture = engine.submitUpload(device, Collections.singletonList(folder), remoteDir);
            uploadFuture.get(30, TimeUnit.SECONDS);
            checkAllTasksDone(engine, "文件夹上传");
            check(Arrays.equals("alpha".getBytes(StandardCharsets.UTF_8), readAll(new File(remoteDir + File.separator + "folder" + File.separator + "a.txt"))), "文件夹上传 a.txt");
            check(Arrays.equals("beta".getBytes(StandardCharsets.UTF_8), readAll(new File(remoteDir + File.separator + "folder" + File.separator + "sub" + File.separator + "b.txt"))), "文件夹上传 sub/b.txt");
            success("TransferEngine 文件夹上传");

            File out = new File(temp, "out");
            Entry folderEntry = new Entry("folder", remoteDir + File.separator + "folder", true, 0, 0);
            Future<?> downloadFuture = engine.submitDownload(device, Collections.singletonList(folderEntry), out);
            downloadFuture.get(30, TimeUnit.SECONDS);
            checkAllTasksDone(engine, "文件夹下载");
            check(Arrays.equals("alpha".getBytes(StandardCharsets.UTF_8), readAll(new File(out, "folder/a.txt"))), "文件夹下载 a.txt");
            check(Arrays.equals("beta".getBytes(StandardCharsets.UTF_8), readAll(new File(out, "folder/sub/b.txt"))), "文件夹下载 sub/b.txt");
            success("TransferEngine 文件夹下载");

            // 同名文件不覆盖，自动生成带编号的文件名
            Entry folderEntryAgain = new Entry("folder", remoteDir + File.separator + "folder", true, 0, 0);
            Future<?> secondDownload = engine.submitDownload(device, Collections.singletonList(folderEntryAgain), out);
            secondDownload.get(30, TimeUnit.SECONDS);
            check(new File(out, "folder (1)/sub/b.txt").isFile(), "同名文件夹自动编号");
            success("同名文件保护");

            ConfigStore configStore = new ConfigStore(new File(temp, "config.json"));
            AppConfig config = configStore.load("");
            check(Math.abs(config.uiScale - 1.0) < 0.001, "设置默认页面大小为 100%");
            config.saveDir = new File(temp, "下载 目录").getAbsolutePath();
            config.uiScale = 1.3;
            configStore.save(config);
            AppConfig loaded = configStore.load("");
            check(Math.abs(loaded.uiScale - 1.25) < 0.001, "页面大小按 25% 对齐");
            check(loaded.saveDir.equals(config.saveDir), "默认下载路径持久化");
            loaded.uiScale = 2.5;
            configStore.save(loaded);
            check(Math.abs(configStore.load("").uiScale - 2.0) < 0.001, "页面大小最大 200%");
            loaded.uiScale = 0.5;
            configStore.save(loaded);
            check(Math.abs(configStore.load("").uiScale - 1.0) < 0.001, "页面大小最小 100%");
            success("配置：页面大小与下载路径");

            check("1.0 KB".equals(FileNames.formatBytes(1024)), "大小格式 1024 B = 1.0 KB");
            check("12.0 KB".equals(FileNames.formatBytes(12288)), "大小格式 12288 B = 12.0 KB");
            check("46.3 MB".equals(FileNames.formatBytes(48570040L)), "大小格式 48570040 B = 46.3 MB");
            check("2.0 MB/s".equals(FileNames.formatSpeed(2L * 1024 * 1024)), "速度格式使用 MB/s");
            success("文件大小显示单位");

            boolean windows = NetUtil.isWindows();
            File hiddenFile = new File(shared, windows ? "hidden-flag-test.txt" : ".hidden-flag-test.txt");
            write(hiddenFile, "hidden");
            if (windows) {
                Files.setAttribute(hiddenFile.toPath(), "dos:hidden", true);
                Files.setAttribute(hiddenFile.toPath(), "dos:system", true);
            }
            ListResponse flagged = client.list(shared.getAbsolutePath());
            Entry hiddenEntry = null;
            for (Entry entry : flagged.entries) {
                if (entry.name.equals(hiddenFile.getName())) {
                    hiddenEntry = entry;
                    break;
                }
            }
            check(hiddenEntry != null, "隐藏文件仍然出现在服务端列表（由客户端过滤）");
            check(hiddenEntry != null && hiddenEntry.hidden, "隐藏属性标记");
            if (windows) check(hiddenEntry != null && hiddenEntry.system, "Windows System 属性标记");
            success("隐藏/系统文件标记");

            System.out.println();
            System.out.println("SELFTEST PASS: " + passed + " 项检查全部通过");
        } finally {
            engine.shutdown();
            server.stop();
            deleteRecursively(temp);
            System.out.println("临时测试目录已清理: " + temp);
        }
    }

    private static void checkAllTasksDone(TransferEngine engine, String label) {
        List<TransferTask> tasks = engine.getTasks();
        check(!tasks.isEmpty(), label + " 应产生任务");
        for (TransferTask task : tasks) {
            check(task.status == TransferTask.Status.DONE, label + " 任务状态: " + task.name + " -> " + task.statusText());
        }
        int done = 0;
        for (TransferTask task : tasks) if (task.status == TransferTask.Status.DONE) done++;
        success(label + "（" + done + " 个文件任务全部完成）");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("检查失败: " + message);
        passed++;
        System.out.println("  PASS " + message);
    }

    private static void success(String message) {
        System.out.println("PASS " + message);
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream input = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return output.toByteArray();
        }
    }

    private static void write(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        try (OutputStream output = new FileOutputStream(file)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }
}
