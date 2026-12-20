package com.tailtransfer.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 单线程顺序执行的文件/文件夹传输队列。 */
public class TransferEngine {
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "tailtransfer-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final CopyOnWriteArrayList<TransferTask> tasks = new CopyOnWriteArrayList<>();

    public List<TransferTask> getTasks() {
        return Collections.unmodifiableList(new ArrayList<>(tasks));
    }

    public void clearFinished() {
        tasks.removeIf(task -> task.status == TransferTask.Status.DONE
                || task.status == TransferTask.Status.SKIPPED
                || task.status == TransferTask.Status.FAILED);
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    public Future<?> submitDownload(Device device, List<Entry> entries, File localDir) {
        List<Entry> copy = entries == null ? new ArrayList<>() : new ArrayList<>(entries);
        return executor.submit(() -> runDownload(device, copy, localDir));
    }

    public Future<?> submitUpload(Device device, List<File> localFiles, String remoteDir) {
        List<File> copy = localFiles == null ? new ArrayList<>() : new ArrayList<>(localFiles);
        return executor.submit(() -> runUpload(device, copy, remoteDir));
    }

    private void runDownload(Device device, List<Entry> entries, File localDir) {
        if (localDir == null) {
            addFailed("下载", "", false, "保存目录为空");
            return;
        }
        if (entries.isEmpty()) return;
        RemoteClient client = new RemoteClient(device);
        List<DownloadItem> items = new ArrayList<>();
        try {
            if (!localDir.exists() && !localDir.mkdirs() && !localDir.isDirectory()) {
                throw new IOException("无法创建保存目录 " + localDir);
            }
            if (!localDir.isDirectory()) throw new IOException("保存路径不是文件夹: " + localDir);
            for (Entry entry : entries) {
                expandDownload(client, entry, localDir, "", items);
            }
        } catch (Exception error) {
            addFailed("下载到 " + localDir.getAbsolutePath(), "", false, error);
            return;
        }

        for (DownloadItem item : items) {
            TransferTask task = new TransferTask(item.label, item.remotePath, false, item.size);
            task.localPath = item.localFile.getAbsolutePath();
            tasks.add(task);
            task.status = TransferTask.Status.RUNNING;
            task.startedAtNanos = System.nanoTime();
            File temp = new File(item.localFile.getParentFile(), "." + item.localFile.getName() + "." + UUID.randomUUID() + ".part");
            try {
                client.download(item.remotePath, temp, (done, total) -> {
                    task.updateProgress(done, total);
                });
                if (item.localFile.exists() && !item.localFile.delete()) {
                    throw new IOException("无法覆盖本地文件 " + item.localFile);
                }
                if (!temp.renameTo(item.localFile)) {
                    moveFile(temp, item.localFile);
                }
                task.totalBytes = item.size;
                task.doneBytes = item.size;
                task.message = item.localFile.getAbsolutePath();
                task.status = TransferTask.Status.DONE;
            } catch (Exception error) {
                temp.delete();
                task.message = shortMessage(error);
                task.status = TransferTask.Status.FAILED;
            }
        }
    }

    private void expandDownload(RemoteClient client, Entry entry, File parent, String labelPrefix, List<DownloadItem> out) throws IOException {
        if (entry == null) return;
        if (entry.dir) {
            File directory = FileNames.uniqueDir(parent, entry.name);
            if (!directory.mkdirs() && !directory.isDirectory()) {
                throw new IOException("无法创建本地目录 " + directory);
            }
            String prefix = labelPrefix.isEmpty() ? entry.name : labelPrefix + "/" + entry.name;
            ListResponse response = client.list(entry.path);
            if (response.entries != null) {
                for (Entry child : response.entries) {
                    expandDownload(client, child, directory, prefix, out);
                }
            }
        } else {
            File destination = FileNames.uniqueFile(parent, entry.name);
            String label = labelPrefix.isEmpty() ? entry.name : labelPrefix + "/" + entry.name;
            out.add(new DownloadItem(entry.path, destination, entry.size, label));
        }
    }

    private void runUpload(Device device, List<File> localFiles, String remoteDir) {
        if (localFiles.isEmpty()) return;
        if (remoteDir == null || remoteDir.trim().isEmpty()) {
            addFailed("上传", "", true, "请先进入对方的某个文件夹再上传");
            return;
        }
        RemoteClient client = new RemoteClient(device);
        String separator = "/";
        try {
            ApiInfo info = client.info();
            if (info.separator != null && !info.separator.isEmpty()) separator = info.separator;
        } catch (Exception error) {
            addFailed("连接到 " + device.host, "", true, error);
            return;
        }
        List<UploadItem> items = new ArrayList<>();
        try {
            for (File file : localFiles) {
                if (file == null || !file.exists()) continue;
                String remoteTarget = FileNames.joinRemote(remoteDir, file.getName(), separator);
                if (file.isDirectory()) {
                    expandUpload(client, file, remoteTarget, file.getName(), separator, items);
                } else {
                    items.add(new UploadItem(file, remoteTarget, file.length(), file.getName()));
                }
            }
        } catch (Exception error) {
            addFailed("准备上传到 " + remoteDir, "", true, error);
            return;
        }

        for (UploadItem item : items) {
            TransferTask task = new TransferTask(item.label, item.localFile.getAbsolutePath(), true, item.size);
            task.localPath = item.localFile.getAbsolutePath();
            tasks.add(task);
            task.status = TransferTask.Status.RUNNING;
            task.startedAtNanos = System.nanoTime();
            try {
                client.upload(item.localFile, item.remotePath, (done, total) -> {
                    task.updateProgress(done, total);
                });
                task.totalBytes = item.size;
                task.doneBytes = item.size;
                task.message = item.remotePath;
                task.status = TransferTask.Status.DONE;
            } catch (Exception error) {
                task.message = shortMessage(error);
                task.status = TransferTask.Status.FAILED;
            }
        }
    }

    private void expandUpload(RemoteClient client, File directory, String remoteTarget, String labelPrefix, String separator, List<UploadItem> out) throws IOException {
        client.mkdir(remoteTarget);
        File[] children = directory.listFiles();
        if (children == null) throw new IOException("无法读取本地文件夹 " + directory);
        for (File child : children) {
            if (child == null) continue;
            String childRemote = FileNames.joinRemote(remoteTarget, child.getName(), separator);
            String childLabel = labelPrefix + "/" + child.getName();
            if (child.isDirectory()) {
                expandUpload(client, child, childRemote, childLabel, separator, out);
            } else if (child.isFile()) {
                out.add(new UploadItem(child, childRemote, child.length(), childLabel));
            }
        }
    }

    private void addFailed(String name, String detail, boolean upload, Throwable error) {
        addFailed(name, detail, upload, shortMessage(error));
    }

    private void addFailed(String name, String detail, boolean upload, String message) {
        TransferTask task = new TransferTask(name, detail, upload, 0);
        task.message = message;
        task.status = TransferTask.Status.FAILED;
        tasks.add(task);
    }

    private static String shortMessage(Throwable error) {
        String message = error == null ? "" : error.getMessage();
        if (message == null || message.isEmpty()) message = error == null ? "未知错误" : error.getClass().getSimpleName();
        return message.length() > 300 ? message.substring(0, 300) : message;
    }

    private static void moveFile(File source, File target) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        try (InputStream input = new FileInputStream(source); OutputStream output = new FileOutputStream(target, false)) {
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
        }
        if (!source.delete()) source.deleteOnExit();
    }

    private static class DownloadItem {
        final String remotePath;
        final File localFile;
        final long size;
        final String label;

        DownloadItem(String remotePath, File localFile, long size, String label) {
            this.remotePath = remotePath;
            this.localFile = localFile;
            this.size = size;
            this.label = label;
        }
    }

    private static class UploadItem {
        final File localFile;
        final String remotePath;
        final long size;
        final String label;

        UploadItem(File localFile, String remotePath, long size, String label) {
            this.localFile = localFile;
            this.remotePath = remotePath;
            this.size = size;
            this.label = label;
        }
    }
}
