package com.tailtransfer.desktop;

import com.tailtransfer.core.AppConfig;
import com.tailtransfer.core.ConfigStore;
import com.tailtransfer.core.FileHttpServer;
import com.tailtransfer.core.NetUtil;
import com.tailtransfer.core.Root;
import com.tailtransfer.core.RootProvider;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;
import java.awt.Font;
import java.io.File;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args != null && args.length > 0 && "--selftest".equals(args[0])) {
            try {
                SelfTest.main(new String[0]);
                return;
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        Font baseFont = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof Font) {
                UIManager.put(key, new FontUIResource(baseFont.deriveFont(((Font) value).getStyle())));
            }
        }

        ConfigStore store = new ConfigStore(DesktopPaths.configFile());
        AppConfig config = store.load(DesktopPaths.defaultSaveDir());
        boolean startInTray = false;
        if (args != null) {
            for (String arg : args) {
                if ("--tray".equals(arg)) {
                    startInTray = true;
                    break;
                }
            }
        }
        try {
            store.save(config);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "无法写入配置: " + e.getMessage(), "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
        }
        AutoStart.syncFromConfig(config);

        String localName = NetUtil.localHostName();
        String localOs = System.getProperty("os.name", "") + " " + System.getProperty("os.version", "");
        RootProvider roots = () -> {
            List<Root> list = new ArrayList<>();
            File[] files = File.listRoots();
            if (files != null) {
                for (File file : files) {
                    if (file != null && file.isDirectory()) {
                        String name = file.getPath();
                        list.add(new Root(name, file));
                    }
                }
            }
            return list;
        };

        FileHttpServer server = new FileHttpServer(localName, localOs, 8123, config.token, roots);
        String serverError = null;
        try {
            server.start();
        } catch (Exception e) {
            serverError = e.getMessage();
        }
        final String error = serverError;
        final boolean hideOnStart = startInTray;
        SwingUtilities.invokeLater(() -> {
            try {
                MainFrame frame = new MainFrame(store, config, roots, server, localName, localOs, error);
                if (!hideOnStart || !frame.isTrayAvailable()) frame.setVisible(true);
            } catch (Exception e) {
                e.printStackTrace();
                JOptionPane.showMessageDialog(null, "启动失败: " + e.getMessage(), "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
