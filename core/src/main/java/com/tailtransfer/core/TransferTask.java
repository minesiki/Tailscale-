package com.tailtransfer.core;

import java.util.concurrent.atomic.AtomicLong;

/** 界面展示用的单个文件传输任务。 */
public class TransferTask {
    public enum Status { QUEUED, RUNNING, DONE, SKIPPED, FAILED }

    private static final AtomicLong IDS = new AtomicLong();

    public final long id = IDS.incrementAndGet();
    public final String name;
    public final String detail;
    public final boolean upload;
    public volatile long totalBytes;
    public volatile long doneBytes;
    public volatile Status status = Status.QUEUED;
    public volatile String message = "";
    /** 该任务涉及的本机文件路径，用于“在文件夹中打开”。 */
    public volatile String localPath = "";
    /** 平均速度（字节/秒），供下载/上传中显示 MB/s。 */
    public volatile long speedBytesPerSecond;
    /** 任务开始时的纳秒时间。 */
    public volatile long startedAtNanos;

    public TransferTask(String name, String detail, boolean upload, long totalBytes) {
        this.name = name == null ? "" : name;
        this.detail = detail == null ? "" : detail;
        this.upload = upload;
        this.totalBytes = totalBytes;
    }

    public int percent() {
        if (status == Status.DONE || status == Status.SKIPPED) return 100;
        if (totalBytes <= 0) return 0;
        long p = doneBytes * 100L / totalBytes;
        if (p < 0) return 0;
        if (p > 100) return 100;
        return (int) p;
    }

    public void updateProgress(long done, long total) {
        this.doneBytes = done;
        if (total >= 0) this.totalBytes = total;
        long start = startedAtNanos;
        if (start > 0 && done > 0) {
            double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
            if (seconds > 0.001) {
                long speed = (long) (done / seconds);
                if (speed > 0) speedBytesPerSecond = speed;
            }
        }
    }

    public String speedText() {
        if (speedBytesPerSecond <= 0) return "";
        if (status != Status.RUNNING && status != Status.DONE) return "";
        return FileNames.formatSpeed(speedBytesPerSecond);
    }

    public String statusText() {
        switch (status) {
            case QUEUED: return "排队中";
            case RUNNING: return "传输中";
            case DONE: return "完成";
            case SKIPPED: return "已存在";
            case FAILED: return message == null || message.isEmpty() ? "失败" : "失败: " + message;
            default: return status.name();
        }
    }
}
