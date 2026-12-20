package com.tailtransfer.android;

import android.app.Application;
import android.util.Log;

import com.tailtransfer.core.AppConfig;
import com.tailtransfer.core.ConfigStore;
import com.tailtransfer.core.Device;
import com.tailtransfer.core.TransferEngine;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TailFileApp extends Application {
    private AppConfig config;
    private ConfigStore configStore;
    private TransferEngine engine;
    private ExecutorService executor;

    @Override
    public void onCreate() {
        super.onCreate();
        configStore = new ConfigStore(new File(getFilesDir(), "config.json"));
        config = configStore.load("");
        try {
            configStore.save(config);
        } catch (Exception e) {
            Log.e("TailFileApp", "save initial config failed", e);
        }
        engine = new TransferEngine();
        executor = Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "tailtransfer-android");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static TailFileApp get(android.content.Context context) {
        return (TailFileApp) context.getApplicationContext();
    }

    public AppConfig getConfig() {
        return config;
    }

    public ConfigStore getConfigStore() {
        return configStore;
    }

    public TransferEngine getEngine() {
        return engine;
    }

    public ExecutorService getExecutor() {
        return executor;
    }

    public synchronized void saveConfig() {
        try {
            configStore.save(config);
        } catch (Exception e) {
            Log.e("TailFileApp", "save config failed", e);
        }
    }

    public Device findDevice(String id) {
        if (id == null) return null;
        for (Device device : config.devices) {
            if (id.equals(device.id)) return device;
        }
        return null;
    }
}
