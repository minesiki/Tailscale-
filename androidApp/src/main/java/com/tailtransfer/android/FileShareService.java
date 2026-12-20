package com.tailtransfer.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.tailtransfer.core.FileHttpServer;
import com.tailtransfer.core.NetUtil;

/** 保持 Android 端文件服务在后台运行。 */
public class FileShareService extends Service {
    public static final int PORT = 8123;
    private static final String CHANNEL_ID = "tail_file_share";
    private static final int NOTIFICATION_ID = 1001;
    private static volatile boolean running = false;
    private static volatile String lastError = null;

    private FileHttpServer server;
    private volatile boolean destroyed = false;
    private final Object lock = new Object();

    @Override
    public void onCreate() {
        super.onCreate();
        destroyed = false;
        running = true;
        lastError = null;
        createChannel();
        startForegroundCompat(buildNotification("正在启动文件服务..."));
        final Context context = this.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                TailFileApp app = TailFileApp.get(context);
                FileHttpServer fileServer = new FileHttpServer(
                        LocalStorage.deviceName(),
                        LocalStorage.osName(),
                        PORT,
                        app.getConfig().token,
                        () -> LocalStorage.roots(context)
                );
                fileServer.start();
                synchronized (lock) {
                    if (destroyed || !running) {
                        fileServer.stop();
                        return;
                    }
                    server = fileServer;
                }
                String ip = NetUtil.firstTailscaleIpv4();
                String message = ip.isEmpty()
                        ? "文件服务运行中 · 等待 Tailscale 连接"
                        : "文件服务运行中 · " + ip + ":" + fileServer.getPort();
                updateNotification(message);
            } catch (Exception error) {
                lastError = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                running = false;
                stopSelf();
            }
        }, "tailtransfer-server-start");
        thread.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        synchronized (lock) {
            destroyed = true;
            running = false;
            if (server != null) {
                server.stop();
                server = null;
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static boolean isRunning() {
        return running;
    }

    public static String getLastError() {
        return lastError;
    }

    private void createChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "文件共享服务", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("保持 Tailscale 互传的文件服务运行");
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle("Tailscale 互传")
                .setContentText(text)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(String text) {
        if (!running) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification(text));
    }
}
