package com.tailtransfer.desktop;

import com.tailtransfer.core.AppConfig;
import com.tailtransfer.core.ConfigStore;
import com.tailtransfer.core.Device;
import com.tailtransfer.core.Entry;
import com.tailtransfer.core.FileHttpServer;
import com.tailtransfer.core.FileNames;
import com.tailtransfer.core.ListResponse;
import com.tailtransfer.core.NetUtil;
import com.tailtransfer.core.RemoteClient;
import com.tailtransfer.core.RootProvider;
import com.tailtransfer.core.TransferEngine;
import com.tailtransfer.core.TransferTask;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Windows 桌面端主窗口。 */
public class MainFrame extends JFrame {
    private static final Color BG = new Color(0xF5, 0xF6, 0xF8);
    private static final Color CARD = Color.WHITE;
    private static final Color BORDER = new Color(0xE5, 0xE7, 0xEB);
    private static final Color PRIMARY = new Color(0x2F, 0x6F, 0xED);
    private static final Color TEXT = new Color(0x1F, 0x29, 0x37);
    private static final Color MUTED = new Color(0x6B, 0x72, 0x80);
    private static final Color GREEN = new Color(0x16, 0xA3, 0x4A);
    private static final Color RED = new Color(0xDC, 0x26, 0x26);
    private static final String APP_FONT = "Microsoft YaHei UI";

    private final ConfigStore configStore;
    private final AppConfig config;
    private final RootProvider rootProvider;
    private final FileHttpServer server;
    private final String localName;
    private final String localOs;
    private final TransferEngine engine = new TransferEngine();
    private final ExecutorService uiExecutor = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "tailtransfer-ui-network");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, String> deviceStatus = new HashMap<>();
    private final DefaultListModel<Device> deviceModel = new DefaultListModel<>();
    private final List<Entry> currentEntries = new ArrayList<>();
    private final List<Entry> currentAllEntries = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private final DefaultTableModel fileModel = new DefaultTableModel(new Object[]{"名称", "类型", "大小", "修改时间"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final TransferTableModel transferModel = new TransferTableModel(engine);

    private JList<Device> deviceList;
    private JTable fileTable;
    private JTable transferTable;
    private JLabel remoteTitle;
    private JLabel remoteStatus;
    private JLabel pathLabel;
    private JLabel hintLabel;
    private JLabel localStatus;
    private JLabel localAddress;
    private JLabel localToken;
    private JLabel devicesHint;
    private JLabel transferTitle;
    private JTextField saveDirField;
    private JButton serverToggleButton;
    private JButton uploadButton;
    private JButton downloadButton;
    private JButton upButton;
    private JButton rootButton;
    private JButton refreshButton;
    private JButton specialFilterButton;
    private Icon folderIcon;
    private Icon fileIcon;
    private TrayIcon trayIcon;
    private boolean trayHintShown = false;
    private JWindow trayPopupWindow;
    private JPopupMenu trayPopupMenu;
    private Device currentDevice;
    private String currentPath = "";
    private String currentParent = "";
    private long listSequence = 0;
    private String localAddressText = "";
    private double uiScale = 1.0;
    private boolean suppressDeviceSelection = false;

    public MainFrame(ConfigStore configStore, AppConfig config, RootProvider rootProvider,
                     FileHttpServer server, String localName, String localOs, String serverError) {
        super("Tailscale 互传");
        this.configStore = configStore;
        this.config = config;
        this.rootProvider = rootProvider;
        this.server = server;
        this.localName = localName;
        this.localOs = localOs;
        this.uiScale = ConfigStore.normalizeScale(config.uiScale);
        config.uiScale = this.uiScale;
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setIconImage(loadIcon());
        buildUi();
        updateScaledMetrics();
        setLocationRelativeTo(null);
        migrateDeviceList();
        refreshLocalAddress();
        updateServerStatus();
        updateDevicesHint();
        clearRemoteInfo("未选择设备");
        setJMenuBar(buildMenuBar());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                hideToTray();
            }
        });
        initializeTray();
        Timer timer = new Timer(300, e -> {
            transferModel.refresh();
            updateTransferTitle();
        });
        timer.start();
        if (serverError != null && !serverError.isEmpty()) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "本机文件服务启动失败（端口可能已被占用）:\n" + serverError,
                    "Tailscale 互传", JOptionPane.WARNING_MESSAGE));
        }
        refreshStatuses();
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(scaleInt(14), scaleInt(14), scaleInt(14), scaleInt(14)));
        root.add(buildLeftPanel(), BorderLayout.WEST);
        root.add(buildCenterPanel(), BorderLayout.CENTER);
        setContentPane(root);
    }

    private JPanel buildLeftPanel() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setPreferredSize(new Dimension(scaleInt(345), 100));
        left.setOpaque(false);
        left.add(buildLocalCard(), BorderLayout.NORTH);
        left.add(buildDevicesCard(), BorderLayout.CENTER);
        return left;
    }

    private JPanel buildLocalCard() {
        JPanel card = cardPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        JLabel title = titleLabel("本机文件服务");
        addBox(card, title);

        localStatus = new JLabel("● 已停止");
        localStatus.setFont(font(Font.PLAIN, 12));
        localStatus.setForeground(MUTED);
        addBox(card, localStatus);

        JLabel addressCaption = mutedLabel("Tailscale 地址");
        addBox(card, addressCaption);
        localAddress = monoLabel("");
        addBox(card, localAddress);

        JLabel tokenCaption = mutedLabel("访问码（对方添加本机时需要填写）");
        addBox(card, tokenCaption);
        localToken = monoLabel(config.token);
        addBox(card, localToken);

        JButton copyAddress = secondaryButton("复制地址");
        copyAddress.addActionListener(e -> copyText(localAddressText));
        JButton copyToken = secondaryButton("复制访问码");
        copyToken.addActionListener(e -> copyText(config.token));
        Box row1 = Box.createHorizontalBox();
        row1.add(copyAddress);
        row1.add(Box.createHorizontalStrut(8));
        row1.add(copyToken);
        row1.add(Box.createHorizontalGlue());
        addBox(card, row1);

        JButton refreshAddress = secondaryButton("刷新地址");
        refreshAddress.addActionListener(e -> refreshLocalAddress());
        serverToggleButton = secondaryButton("停止共享");
        serverToggleButton.addActionListener(e -> toggleServer());
        Box row2 = Box.createHorizontalBox();
        row2.add(refreshAddress);
        row2.add(Box.createHorizontalStrut(8));
        row2.add(serverToggleButton);
        row2.add(Box.createHorizontalGlue());
        addBox(card, row2);
        return card;
    }

    private JPanel buildDevicesCard() {
        JPanel card = cardPanel();
        card.setLayout(new BorderLayout(0, 8));
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(titleLabel("设备"), BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton add = primaryButton("添加设备");
        add.addActionListener(e -> showDeviceDialog(null));
        JButton refresh = secondaryButton("刷新状态");
        refresh.addActionListener(e -> refreshStatuses());
        buttons.add(add);
        buttons.add(refresh);
        header.add(buttons, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        deviceList = new JList<>(deviceModel);
        deviceList.setCellRenderer(new DeviceRenderer());
        deviceList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        deviceList.setFixedCellHeight(scaleInt(58));
        deviceList.setBackground(Color.WHITE);
        deviceList.setBorder(new EmptyBorder(0, 0, 0, 0));
        deviceList.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || suppressDeviceSelection) return;
            Device selected = deviceList.getSelectedValue();
            if (selected == null) {
                clearRemoteInfo("未选择设备");
            } else if (currentDevice == null || !currentDevice.id.equals(selected.id)) {
                openDevice(selected);
            }
        });
        deviceList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowDevicePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowDevicePopup(e);
            }
        });
        JScrollPane scroll = new JScrollPane(deviceList);
        scroll.setBorder(new LineBorder(BORDER));
        scroll.getViewport().setBackground(Color.WHITE);
        card.add(scroll, BorderLayout.CENTER);

        devicesHint = mutedLabel("还没有设备。点击“添加设备”，填入另一台设备首页显示的 Tailscale 地址和访问码。");
        devicesHint.setVerticalAlignment(JLabel.TOP);
        card.add(devicesHint, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildCenterPanel() {
        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(0, 14, 0, 0));

        JPanel browserCard = cardPanel();
        browserCard.setLayout(new BorderLayout(0, 8));
        browserCard.add(buildBrowserTop(), BorderLayout.NORTH);

        folderIcon = new FileShapeIcon(true, scaleInt(18));
        fileIcon = new FileShapeIcon(false, scaleInt(18));
        fileTable = new JTable(fileModel);
        fileTable.setRowHeight(scaleInt(27));
        fileTable.setFont(font(Font.PLAIN, 13));
        fileTable.getTableHeader().setFont(font(Font.BOLD, 12));
        fileTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        fileTable.setFillsViewportHeight(true);
        fileTable.setShowVerticalLines(false);
        fileTable.setGridColor(new Color(0xF1, 0xF3, 0xF5));
        fileTable.getTableHeader().setReorderingAllowed(false);
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(420);
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(80);
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(100);
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(150);
        fileTable.getColumnModel().getColumn(0).setCellRenderer(new FileNameRenderer());
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowFilePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowFilePopup(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int row = fileTable.rowAtPoint(e.getPoint());
                    if (row >= 0 && row < currentEntries.size()) {
                        Entry entry = currentEntries.get(row);
                        if (entry.dir) {
                            loadRemote(currentDevice, entry.path);
                        } else {
                            downloadEntries(Collections.singletonList(entry));
                        }
                    }
                }
            }
        });
        JScrollPane fileScroll = new JScrollPane(fileTable);
        fileScroll.setBorder(new LineBorder(BORDER));
        fileScroll.getViewport().setBackground(Color.WHITE);
        browserCard.add(fileScroll, BorderLayout.CENTER);

        JPanel saveRow = new JPanel(new BorderLayout(8, 0));
        saveRow.setOpaque(false);
        saveRow.add(mutedLabel("保存到"), BorderLayout.WEST);
        saveDirField = new JTextField(config.saveDir);
        saveDirField.setFont(font(Font.PLAIN, 12));
        saveRow.add(saveDirField, BorderLayout.CENTER);
        JButton browseSave = secondaryButton("浏览...");
        browseSave.addActionListener(e -> chooseSaveDir());
        saveRow.add(browseSave, BorderLayout.EAST);
        browserCard.add(saveRow, BorderLayout.SOUTH);

        JPanel transferCard = cardPanel();
        transferCard.setLayout(new BorderLayout(0, 8));
        JPanel transferHeader = new JPanel(new BorderLayout());
        transferHeader.setOpaque(false);
        transferTitle = titleLabel("传输队列");
        transferHeader.add(transferTitle, BorderLayout.WEST);
        JButton clearFinished = secondaryButton("清空已完成");
        clearFinished.addActionListener(e -> {
            engine.clearFinished();
            transferModel.refresh();
            updateTransferTitle();
        });
        transferHeader.add(clearFinished, BorderLayout.EAST);
        transferCard.add(transferHeader, BorderLayout.NORTH);

        transferTable = new JTable(transferModel);
        transferTable.setRowHeight(scaleInt(28));
        transferTable.setFont(font(Font.PLAIN, 12));
        transferTable.getTableHeader().setFont(font(Font.BOLD, 12));
        transferTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        transferTable.setShowVerticalLines(false);
        transferTable.setGridColor(new Color(0xF1, 0xF3, 0xF5));
        transferTable.getColumnModel().getColumn(0).setPreferredWidth(360);
        transferTable.getColumnModel().getColumn(1).setPreferredWidth(70);
        transferTable.getColumnModel().getColumn(2).setPreferredWidth(120);
        transferTable.getColumnModel().getColumn(3).setPreferredWidth(100);
        transferTable.getColumnModel().getColumn(4).setPreferredWidth(230);
        transferTable.getColumnModel().getColumn(2).setCellRenderer(new ProgressRenderer());
        transferTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowTransferPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowTransferPopup(e);
            }
        });
        JScrollPane transferScroll = new JScrollPane(transferTable);
        transferScroll.setBorder(new LineBorder(BORDER));
        transferScroll.getViewport().setBackground(Color.WHITE);
        transferCard.add(transferScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, browserCard, transferCard);
        split.setBorder(null);
        split.setResizeWeight(0.72);
        split.setDividerSize(8);
        split.setContinuousLayout(true);
        center.add(split, BorderLayout.CENTER);
        SwingUtilities.invokeLater(() -> split.setDividerLocation(0.70));
        return center;
    }

    private JPanel buildBrowserTop() {
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new BorderLayout(10, 0));
        titleRow.setOpaque(false);
        remoteTitle = titleLabel("未选择设备");
        titleRow.add(remoteTitle, BorderLayout.WEST);
        remoteStatus = new JLabel("");
        remoteStatus.setFont(font(Font.BOLD, 12));
        titleRow.add(remoteStatus, BorderLayout.EAST);
        addBox(top, titleRow);

        JPanel pathRow = new JPanel(new BorderLayout(8, 0));
        pathRow.setOpaque(false);
        pathRow.add(mutedLabel("远端目录"), BorderLayout.WEST);
        pathLabel = new JLabel("—");
        pathLabel.setFont(font(Font.BOLD, 13));
        pathLabel.setForeground(TEXT);
        pathRow.add(pathLabel, BorderLayout.CENTER);
        addBox(top, pathRow);

        upButton = secondaryButton("上一级");
        upButton.addActionListener(e -> goUp());
        rootButton = secondaryButton("根目录");
        rootButton.addActionListener(e -> {
            if (currentDevice != null) loadRemote(currentDevice, "");
        });
        refreshButton = secondaryButton("刷新");
        refreshButton.addActionListener(e -> {
            if (currentDevice != null) loadRemote(currentDevice, currentPath);
        });
        downloadButton = primaryButton("下载所选");
        downloadButton.addActionListener(e -> downloadSelected());
        uploadButton = primaryButton("上传到此处");
        uploadButton.addActionListener(e -> uploadToCurrent());
        specialFilterButton = secondaryButton(specialFilterLabel());
        specialFilterButton.addActionListener(e -> toggleSpecialFilter());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.add(upButton);
        actions.add(rootButton);
        actions.add(refreshButton);
        actions.add(specialFilterButton);
        actions.add(downloadButton);
        actions.add(uploadButton);
        addBox(top, actions);

        hintLabel = mutedLabel("双击文件夹进入，双击文件下载；支持多选后下载；右键可选择下载或上传到文件夹；上传时会保留文件夹结构。");
        addBox(top, hintLabel);
        return top;
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();
        JMenu settings = new JMenu("设置");
        JMenuItem settingsItem = new JMenuItem("页面大小与默认下载路径...");
        settingsItem.addActionListener(e -> showSettingsDialog());
        settings.add(settingsItem);
        bar.add(settings);
        JMenu help = new JMenu("帮助");
        JMenuItem guide = new JMenuItem("使用说明");
        guide.addActionListener(e -> showGuide());
        JMenuItem about = new JMenuItem("关于");
        about.addActionListener(e -> JOptionPane.showMessageDialog(this,
                "Tailscale 互传 " + FileHttpServer.VERSION + "\n\n"
                        + "本机设备名: " + localName + "\n"
                        + "本机系统: " + localOs + "\n"
                        + "配置文件: " + configStore.getFile().getAbsolutePath() + "\n\n"
                        + "依赖已安装并登录的 Tailscale 提供网络连接。",
                "关于", JOptionPane.INFORMATION_MESSAGE));
        JMenuItem exit = new JMenuItem("退出");
        exit.addActionListener(e -> closeApp());
        help.add(guide);
        help.add(about);
        help.add(exit);
        bar.add(help);
        return bar;
    }

    private void showGuide() {
        String text = "<html><div style='width:560px;line-height:1.6'>"
                + "<b>1. 准备网络</b><br>Windows 和 Android 都安装并登录 Tailscale，保持连接。两台设备需要在同一个 Tailnet 中。"
                + "<br><br><b>2. 配对设备</b><br>分别打开两端的“Tailscale 互传”，记下首页显示的 Tailscale 地址和访问码。"
                + "在当前设备点击“添加设备”，填入对方的地址、端口 8123 和访问码。"
                + "<br><br><b>3. 浏览和传输</b><br>在左侧点选设备后，右侧会列出对方的共享根目录。"
                + "双击文件夹进入，双击文件下载；选中多个文件或文件夹后点击“下载所选”。"
                + "进入对方某个文件夹后，点击“上传到此处”选择本机文件或文件夹。"
                + "<br><br><b>4. 保存位置</b><br>下载文件默认保存到下方“保存到”显示的目录，可点“浏览...”修改。"
                + "<br><br><b>5. 右键和过滤</b><br>文件列表右键可下载或上传到当前/所选文件夹；传输队列右键可打开所在文件夹。"
                + "工具栏的“隐藏系统/隐藏文件”可过滤系统文件和以点开头的文件。"
                + "<br><br><b>6. 注意事项</b><br>Windows 端默认共享所有磁盘根目录；Android 端需要授予“所有文件访问权限”才能共享内部存储。"
                + "访问码请只告诉自己的其他设备。关闭主窗口会隐藏到系统托盘，托盘右键可退出；"
                + "可在“设置”中调整页面大小、默认下载路径和开机后台托盘启动。"
                + "端口 TCP 8123 被防火墙拦截时，需要在 Windows 防火墙中允许本程序。"
                + "</div></html>";
        JOptionPane.showMessageDialog(this, text, "使用说明", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showSettingsDialog() {
        String[] scaleLabels = {"100%（默认）", "125%", "150%", "175%", "200%"};
        JComboBox<String> scaleCombo = new JComboBox<>(scaleLabels);
        int selectedScale = (int) Math.round((uiScale - 1.0) / 0.25);
        selectedScale = Math.max(0, Math.min(scaleLabels.length - 1, selectedScale));
        scaleCombo.setSelectedIndex(selectedScale);

        JTextField dirField = new JTextField(config.saveDir == null ? "" : config.saveDir, 32);
        dirField.setFont(font(Font.PLAIN, 12));
        JButton browse = secondaryButton("浏览...");
        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("选择默认下载目录");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            File current = new File(dirField.getText().trim());
            if (current.isDirectory()) chooser.setCurrentDirectory(current);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) dirField.setText(selected.getAbsolutePath());
            }
        });
        JPanel fieldRow = new JPanel(new BorderLayout(8, 0));
        fieldRow.setOpaque(false);
        fieldRow.add(dirField, BorderLayout.CENTER);
        fieldRow.add(browse, BorderLayout.EAST);
        JButton reset = secondaryButton("恢复默认");
        reset.addActionListener(e -> dirField.setText(DesktopPaths.defaultSaveDir()));
        JPanel resetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        resetRow.setOpaque(false);
        resetRow.add(reset);
        JCheckBox autoStart = new JCheckBox("开机后在后台以托盘状态启动", !Boolean.FALSE.equals(config.autoStartToTray));
        autoStart.setFont(font(Font.PLAIN, 12));
        autoStart.setOpaque(false);
        autoStart.setForeground(TEXT);

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 4, 6, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        addDialogRow(panel, c, 0, "页面大小", scaleCombo);
        addDialogRow(panel, c, 1, "默认下载路径", fieldRow);
        c.gridx = 1;
        c.gridy = 2;
        c.weightx = 1;
        panel.add(resetRow, c);
        addDialogRow(panel, c, 3, "启动", autoStart);
        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 2;
        c.weightx = 1;
        JLabel note = new JLabel("<html><div style='width:460px;color:#6B7280'>"
                + "页面大小以当前界面为 100%，每次增加 25%，最大 200%；保存后立即生效并重新布局窗口。"
                + "默认下载路径会在下一次下载时使用。关闭主窗口会隐藏到系统托盘，可从托盘菜单退出。</div></html>");
        panel.add(note, c);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, panel, "设置",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return;
            String pathText = dirField.getText() == null ? "" : dirField.getText().trim();
            if (pathText.isEmpty()) pathText = DesktopPaths.defaultSaveDir();
            File directory = new File(pathText);
            if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory()) {
                JOptionPane.showMessageDialog(this, "无法创建默认下载目录: " + pathText,
                        "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (!directory.isDirectory()) {
                JOptionPane.showMessageDialog(this, "默认下载路径不是文件夹: " + pathText,
                        "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            double newScale = 1.0 + scaleCombo.getSelectedIndex() * 0.25;
            boolean scaleChanged = Math.abs(newScale - uiScale) > 0.001;
            config.uiScale = ConfigStore.normalizeScale(newScale);
            config.saveDir = directory.getAbsolutePath();
            config.autoStartToTray = autoStart.isSelected();
            try {
                configStore.save(config);
            } catch (Exception error) {
                JOptionPane.showMessageDialog(this, "保存设置失败: " + error.getMessage(),
                        "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
                continue;
            }
            AutoStart.sync(config.autoStartToTray);
            if (scaleChanged) {
                rebuildForScale(config.uiScale);
            } else {
                saveDirField.setText(config.saveDir);
            }
            return;
        }
    }

    private void rebuildForScale(double newScale) {
        Device previous = currentDevice;
        String previousPath = currentPath;
        uiScale = ConfigStore.normalizeScale(newScale);
        config.uiScale = uiScale;
        buildUi();
        updateScaledMetrics();
        refreshLocalAddress();
        updateServerStatus();
        updateDevicesHint();
        clearRemoteInfo("未选择设备");
        setJMenuBar(buildMenuBar());
        if (previous != null) {
            Device restored = null;
            for (Device device : config.devices) {
                if (previous.id.equals(device.id)) {
                    restored = device;
                    break;
                }
            }
            if (restored != null) {
                suppressDeviceSelection = true;
                deviceList.setSelectedValue(restored, true);
                suppressDeviceSelection = false;
                openDevice(restored);
                if (previousPath != null && !previousPath.isEmpty()) {
                    loadRemote(restored, previousPath);
                }
            }
        }
        setLocationRelativeTo(null);
        revalidate();
        repaint();
    }

    private void maybeShowDevicePopup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int row = deviceList.locationToIndex(e.getPoint());
        if (row < 0) return;
        deviceList.setSelectedIndex(row);
        Device device = deviceModel.get(row);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem("打开文件浏览");
        open.addActionListener(a -> openDevice(device));
        JMenuItem test = new JMenuItem("测试连接");
        test.addActionListener(a -> testDevice(device));
        JMenuItem edit = new JMenuItem("编辑");
        edit.addActionListener(a -> showDeviceDialog(device));
        JMenuItem delete = new JMenuItem("删除");
        delete.addActionListener(a -> deleteDevice(device));
        menu.add(open);
        menu.add(test);
        menu.add(edit);
        menu.addSeparator();
        menu.add(delete);
        menu.show(deviceList, e.getX(), e.getY());
    }

    private void maybeShowFilePopup(MouseEvent e) {
        if (!e.isPopupTrigger() || currentDevice == null) return;
        int row = fileTable.rowAtPoint(e.getPoint());
        if (row < 0) return;
        if (!fileTable.isRowSelected(row)) fileTable.setRowSelectionInterval(row, row);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem download = new JMenuItem("下载所选");
        download.addActionListener(a -> downloadSelected());
        JMenuItem upload = new JMenuItem("上传到此处");
        upload.addActionListener(a -> uploadToContextTarget());
        menu.add(download);
        menu.add(upload);
        menu.show(fileTable, e.getX(), e.getY());
    }

    private void maybeShowTransferPopup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int row = transferTable.rowAtPoint(e.getPoint());
        if (row < 0) return;
        transferTable.setRowSelectionInterval(row, row);
        TransferTask task = transferModel.taskAt(row);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem("在文件夹中打开");
        open.setEnabled(task != null);
        open.addActionListener(a -> openInFolder(task));
        menu.add(open);
        menu.show(transferTable, e.getX(), e.getY());
    }

    private void openInFolder(TransferTask task) {
        if (task == null) return;
        String path = task.localPath;
        if (path == null || path.trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "这个任务没有可打开的本机文件路径。",
                    "Tailscale 互传", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        File target = new File(path);
        try {
            File directory = target.isDirectory() ? target : target.getParentFile();
            while (directory != null && !directory.exists()) directory = directory.getParentFile();
            if (directory != null && directory.isDirectory()) {
                try {
                    String windir = System.getenv("SystemRoot");
                    String explorer = windir == null ? "explorer.exe" : new File(windir, "explorer.exe").getAbsolutePath();
                    new ProcessBuilder(explorer, directory.getAbsolutePath()).start();
                } catch (Exception explorerError) {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                        Desktop.getDesktop().open(directory);
                    } else {
                        throw explorerError;
                    }
                }
            } else {
                JOptionPane.showMessageDialog(this, "找不到文件夹: " + path,
                        "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
            }
        } catch (Exception error) {
            JOptionPane.showMessageDialog(this, "无法打开文件夹: " + rootMessage(error),
                    "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void migrateDeviceList() {
        deviceModel.clear();
        for (Device device : config.devices) deviceModel.addElement(device);
    }

    private void showDeviceDialog(Device existing) {
        List<TailscaleCli.Peer> peers = TailscaleCli.listPeers();
        JComboBox<String> importCombo = new JComboBox<>();
        importCombo.addItem("手动输入");
        for (TailscaleCli.Peer peer : peers) importCombo.addItem(peer.toString());
        if (peers.isEmpty()) {
            importCombo.setEnabled(false);
            importCombo.setToolTipText("未能在本机找到可用的 Tailscale 设备列表");
        }

        JTextField nameField = new JTextField(existing == null ? "" : existing.name, 18);
        JTextField hostField = new JTextField(existing == null ? "" : existing.host, 18);
        JTextField portField = new JTextField(existing == null ? "8123" : String.valueOf(existing.port), 6);
        JTextField tokenField = new JTextField(existing == null ? "" : existing.token, 18);
        importCombo.addActionListener(e -> {
            int index = importCombo.getSelectedIndex();
            if (index <= 0 || index > peers.size()) return;
            TailscaleCli.Peer peer = peers.get(index - 1);
            nameField.setText(peer.name);
            hostField.setText(peer.host);
            if (portField.getText().trim().isEmpty()) portField.setText("8123");
        });

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 4, 5, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        int y = 0;
        addDialogRow(panel, c, y++, "Tailscale 设备", importCombo);
        addDialogRow(panel, c, y++, "名称", nameField);
        addDialogRow(panel, c, y++, "地址（Tailscale IP 或 MagicDNS）", hostField);
        addDialogRow(panel, c, y++, "端口", portField);
        addDialogRow(panel, c, y++, "访问码", tokenField);
        c.gridx = 0;
        c.gridy = y;
        c.gridwidth = 2;
        c.weightx = 1;
        JLabel note = new JLabel("<html><div style='width:430px;color:#6B7280'>"
                + "在另一台设备打开 Tailscale 互传，首页会显示它的 Tailscale 地址和访问码。"
                + "两台设备必须登录同一个 Tailnet 并保持 Tailscale 连接。</div></html>");
        panel.add(note, c);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, panel,
                    existing == null ? "添加设备" : "编辑设备",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return;
            String name = nameField.getText().trim();
            String host = hostField.getText().trim();
            String token = tokenField.getText().trim();
            if (host.isEmpty()) {
                JOptionPane.showMessageDialog(this, "请填写对方的 Tailscale 地址。", "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            int port;
            try {
                String portText = portField.getText().trim();
                port = portText.isEmpty() ? 8123 : Integer.parseInt(portText);
        } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "端口必须是 1 到 65535 的数字。", "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (port < 1 || port > 65535) {
                JOptionPane.showMessageDialog(this, "端口必须是 1 到 65535 的数字。", "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (token.isEmpty()) {
                JOptionPane.showMessageDialog(this, "请填写对方应用首页显示的访问码。", "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (name.isEmpty()) name = host;
            Device device;
            if (existing == null) {
                device = new Device(name, host, port, token);
                config.devices.add(device);
                deviceModel.addElement(device);
                deviceStatus.put(device.id, "未检测");
            } else {
                device = existing;
                device.name = name;
                device.host = host;
                device.port = port;
                device.token = token;
                deviceStatus.put(device.id, "未检测");
                deviceList.repaint();
            }
            try {
                configStore.save(config);
            } catch (Exception error) {
                JOptionPane.showMessageDialog(this, "保存配置失败: " + error.getMessage(), "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
            }
            updateDevicesHint();
            if (existing == null) {
                deviceList.setSelectedValue(device, true);
            } else if (currentDevice != null && currentDevice.id.equals(device.id)) {
                openDevice(device);
            }
            return;
        }
    }

    private static void addDialogRow(JPanel panel, GridBagConstraints c, int y, String label, java.awt.Component field) {
        c.gridy = y;
        c.gridwidth = 1;
        c.gridx = 0;
        c.weightx = 0;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        panel.add(field, c);
    }

    private void deleteDevice(Device device) {
        int answer = JOptionPane.showConfirmDialog(this, "删除设备“" + device.name + "”？", "Tailscale 互传",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;
        config.devices.remove(device);
        deviceModel.removeElement(device);
        deviceStatus.remove(device.id);
        try {
            configStore.save(config);
        } catch (Exception error) {
            JOptionPane.showMessageDialog(this, "保存配置失败: " + error.getMessage(), "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
        }
        updateDevicesHint();
        if (currentDevice != null && currentDevice.id.equals(device.id)) {
            currentDevice = null;
            deviceList.clearSelection();
            clearRemoteInfo("未选择设备");
        }
    }

    private void testDevice(Device device) {
        new SwingWorker<com.tailtransfer.core.ApiInfo, Void>() {
            @Override
            protected com.tailtransfer.core.ApiInfo doInBackground() throws Exception {
                return new RemoteClient(device).info();
            }

            @Override
            protected void done() {
                try {
                    com.tailtransfer.core.ApiInfo info = get();
                    deviceStatus.put(device.id, "在线");
                    deviceList.repaint();
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "连接成功。\n对方名称: " + info.name + "\n对方系统: " + info.os,
                            "测试连接", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception error) {
                    deviceStatus.put(device.id, "离线");
                    deviceList.repaint();
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "连接失败: " + rootMessage(error),
                            "测试连接", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void refreshStatuses() {
        for (Device device : new ArrayList<>(config.devices)) {
            deviceStatus.put(device.id, "检测中");
            uiExecutor.submit(() -> {
                try {
                    new RemoteClient(device).info();
                    SwingUtilities.invokeLater(() -> {
                        deviceStatus.put(device.id, "在线");
                        deviceList.repaint();
                    });
                } catch (Exception error) {
                    SwingUtilities.invokeLater(() -> {
                        deviceStatus.put(device.id, "离线");
                        deviceList.repaint();
                    });
                }
            });
        }
        deviceList.repaint();
    }

    private void openDevice(Device device) {
        currentDevice = device;
        listSequence++;
        currentPath = "";
        currentParent = "";
        currentEntries.clear();
        currentAllEntries.clear();
        fileModel.setRowCount(0);
        remoteTitle.setText(device.name + "  ·  " + device.host + ":" + device.port);
        remoteStatus.setText("● 连接中...");
        remoteStatus.setForeground(PRIMARY);
        pathLabel.setText("正在读取设备根目录...");
        hintLabel.setText("正在连接对方设备...");
        setBrowserButtons(false, false, false, false);
        loadRemote(device, "");
    }

    private void loadRemote(Device device, String path) {
        if (device == null) return;
        long sequence = ++listSequence;
        remoteStatus.setText("● 连接中...");
        remoteStatus.setForeground(PRIMARY);
        pathLabel.setText("正在读取...");
        setBrowserButtons(false, false, false, false);
        uiExecutor.submit(() -> {
            try {
                ListResponse response = new RemoteClient(device).list(path);
                SwingUtilities.invokeLater(() -> {
                    if (sequence != listSequence || currentDevice == null || !currentDevice.id.equals(device.id)) return;
                    applyListResponse(device, response);
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    if (sequence != listSequence || currentDevice == null || !currentDevice.id.equals(device.id)) return;
                    applyListError(device, error);
                });
            }
        });
    }

    private void applyListResponse(Device device, ListResponse response) {
        deviceStatus.put(device.id, "在线");
        deviceList.repaint();
        currentPath = response.path == null ? "" : response.path;
        currentParent = response.parent == null ? "" : response.parent;
        currentAllEntries.clear();
        if (response.entries != null) currentAllEntries.addAll(response.entries);
        renderFileEntries();
        remoteTitle.setText(device.name + "  ·  " + device.host + ":" + device.port);
        remoteStatus.setText("● 在线");
        remoteStatus.setForeground(GREEN);
        pathLabel.setText(currentPath.isEmpty() ? "设备根目录（请选择共享位置）" : currentPath);
        pathLabel.setToolTipText(currentPath.isEmpty() ? null : currentPath);
        hintLabel.setText(currentPath.isEmpty()
                ? "双击下方根目录进入；右键可下载或上传到文件夹；先选择一项或多项，再点“下载所选”。"
                : "双击文件夹进入，双击文件下载；支持多选后下载；右键可选择下载或上传到文件夹；上传时会保留文件夹结构。");
        boolean hasEntries = !currentEntries.isEmpty();
        downloadButton.setEnabled(hasEntries);
        uploadButton.setEnabled(true);
        upButton.setEnabled(!currentPath.isEmpty());
        rootButton.setEnabled(!currentPath.isEmpty());
        refreshButton.setEnabled(true);
    }

    private String specialFilterLabel() {
        return config.hideSpecialFiles ? "显示系统/隐藏文件" : "隐藏系统/隐藏文件";
    }

    private void toggleSpecialFilter() {
        config.hideSpecialFiles = !config.hideSpecialFiles;
        try {
            configStore.save(config);
        } catch (Exception ignored) {
        }
        specialFilterButton.setText(specialFilterLabel());
        renderFileEntries();
        downloadButton.setEnabled(!currentEntries.isEmpty());
    }

    private void renderFileEntries() {
        currentEntries.clear();
        fileModel.setRowCount(0);
        boolean hide = config.hideSpecialFiles;
        for (Entry entry : currentAllEntries) {
            if (hide && (entry.hidden || entry.system)) continue;
            currentEntries.add(entry);
            fileModel.addRow(new Object[]{
                    entry.name,
                    entry.dir ? "文件夹" : "文件",
                    entry.dir ? "" : FileNames.formatBytes(entry.size),
                    dateFormat.format(new Date(entry.modified))
            });
        }
    }

    private void applyListError(Device device, Exception error) {
        deviceStatus.put(device.id, "离线");
        deviceList.repaint();
        currentEntries.clear();
        currentAllEntries.clear();
        currentPath = "";
        currentParent = "";
        fileModel.setRowCount(0);
        remoteStatus.setText("● 无法连接");
        remoteStatus.setForeground(RED);
        pathLabel.setText("加载失败: " + rootMessage(error));
        pathLabel.setToolTipText(rootMessage(error));
        hintLabel.setText("请确认对方设备在线、Tailscale 已连接，且已填写正确的地址和访问码。");
        setBrowserButtons(false, false, false, false);
    }

    private void setBrowserButtons(boolean download, boolean upload, boolean up, boolean root) {
        downloadButton.setEnabled(download);
        uploadButton.setEnabled(upload);
        upButton.setEnabled(up);
        rootButton.setEnabled(root);
        refreshButton.setEnabled(currentDevice != null);
    }

    private void clearRemoteInfo(String message) {
        listSequence++;
        currentDevice = null;
        currentEntries.clear();
        currentAllEntries.clear();
        currentPath = "";
        currentParent = "";
        fileModel.setRowCount(0);
        remoteTitle.setText(message);
        remoteStatus.setText("");
        pathLabel.setText("—");
        pathLabel.setToolTipText(null);
        hintLabel.setText("在左侧选择设备开始浏览。");
        setBrowserButtons(false, false, false, false);
        refreshButton.setEnabled(false);
    }

    private void goUp() {
        if (currentDevice == null || currentPath.isEmpty()) return;
        if (currentParent.isEmpty()) loadRemote(currentDevice, "");
        else loadRemote(currentDevice, currentParent);
    }

    private void downloadSelected() {
        if (currentDevice == null) {
            JOptionPane.showMessageDialog(this, "请先选择一台设备。", "Tailscale 互传", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int[] rows = fileTable.getSelectedRows();
        List<Entry> selected = new ArrayList<>();
        for (int row : rows) {
            if (row >= 0 && row < currentEntries.size()) selected.add(currentEntries.get(row));
        }
        downloadEntries(selected);
    }

    private void downloadEntries(List<Entry> entries) {
        if (currentDevice == null) return;
        if (entries == null || entries.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先选中要下载的文件或文件夹。", "Tailscale 互传", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        File saveDir = resolveSaveDir();
        if (saveDir == null) return;
        engine.submitDownload(currentDevice, entries, saveDir);
        hintLabel.setText("已加入下载队列（" + entries.size() + " 项），保存到 " + saveDir.getAbsolutePath());
    }

    private File resolveSaveDir() {
        String text = saveDirField.getText() == null ? "" : saveDirField.getText().trim();
        if (text.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先设置保存目录。", "Tailscale 互传", JOptionPane.WARNING_MESSAGE);
            return null;
        }
        File dir = new File(text);
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) {
            JOptionPane.showMessageDialog(this, "无法创建保存目录: " + text, "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
            return null;
        }
        if (!dir.isDirectory()) {
            JOptionPane.showMessageDialog(this, "保存路径不是文件夹: " + text, "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
            return null;
        }
        if (!text.equals(config.saveDir)) {
            config.saveDir = text;
            try {
                configStore.save(config);
            } catch (Exception ignored) {
            }
        }
        return dir;
    }

    private void chooseSaveDir() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("选择下载保存目录");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        File current = new File(saveDirField.getText().trim());
        if (current.isDirectory()) chooser.setCurrentDirectory(current);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            if (selected != null) {
                saveDirField.setText(selected.getAbsolutePath());
                config.saveDir = selected.getAbsolutePath();
                try {
                    configStore.save(config);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void uploadToCurrent() {
        uploadToPath(currentPath);
    }

    private void uploadToContextTarget() {
        String target = currentPath;
        int[] rows = fileTable.getSelectedRows();
        if (rows.length == 1 && rows[0] >= 0 && rows[0] < currentEntries.size()) {
            Entry entry = currentEntries.get(rows[0]);
            if (entry.dir) target = entry.path;
        }
        uploadToPath(target);
    }

    private void uploadToPath(String remoteDir) {
        if (currentDevice == null || remoteDir == null || remoteDir.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先进入对方的某个文件夹，再上传文件或文件夹。", "Tailscale 互传", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("选择要上传的文件或文件夹");
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        File current = new File(saveDirField.getText().trim());
        if (current.isDirectory()) chooser.setCurrentDirectory(current);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File[] selected = chooser.getSelectedFiles();
        if (selected == null || selected.length == 0) {
            File single = chooser.getSelectedFile();
            if (single != null) selected = new File[]{single};
        }
        if (selected == null || selected.length == 0) return;
        engine.submitUpload(currentDevice, Arrays.asList(selected), remoteDir);
        hintLabel.setText("已加入上传队列（" + selected.length + " 项），发送到 " + remoteDir);
    }

    private void refreshLocalAddress() {
        String ip = NetUtil.firstTailscaleIpv4();
        int port = server.getPort();
        if (ip.isEmpty()) {
            localAddressText = "";
            localAddress.setText("未检测到 100.x 地址（请确认 Tailscale 已连接）");
            localAddress.setForeground(RED);
        } else {
            localAddressText = ip + ":" + port;
            localAddress.setText(localAddressText);
            localAddress.setForeground(TEXT);
        }
        localToken.setText(config.token);
    }

    private void toggleServer() {
        if (server.isRunning()) {
            server.stop();
        } else {
            try {
                server.start();
            } catch (Exception error) {
                JOptionPane.showMessageDialog(this, "启动本机文件服务失败（端口 8123 可能已被占用）:\n" + rootMessage(error),
                        "Tailscale 互传", JOptionPane.ERROR_MESSAGE);
            }
        }
        updateServerStatus();
        refreshLocalAddress();
    }

    private void updateServerStatus() {
        if (server.isRunning()) {
            localStatus.setText("● 服务运行中（端口 " + server.getPort() + "）");
            localStatus.setForeground(GREEN);
            if (serverToggleButton != null) serverToggleButton.setText("停止共享");
        } else {
            localStatus.setText("● 服务已停止");
            localStatus.setForeground(RED);
            if (serverToggleButton != null) serverToggleButton.setText("启动共享");
        }
    }

    private void updateDevicesHint() {
        if (devicesHint != null) devicesHint.setVisible(deviceModel.isEmpty());
    }

    private void updateTransferTitle() {
        if (transferTitle == null) return;
        int running = 0;
        int done = 0;
        int failed = 0;
        for (TransferTask task : engine.getTasks()) {
            if (task.status == TransferTask.Status.RUNNING || task.status == TransferTask.Status.QUEUED) running++;
            else if (task.status == TransferTask.Status.DONE || task.status == TransferTask.Status.SKIPPED) done++;
            else if (task.status == TransferTask.Status.FAILED) failed++;
        }
        transferTitle.setText("传输队列  ·  进行中 " + running + "  ·  完成 " + done + "  ·  失败 " + failed);
    }

    private void closeApp() {
        String text = saveDirField == null ? "" : saveDirField.getText().trim();
        if (!text.isEmpty() && !text.equals(config.saveDir)) {
            config.saveDir = text;
            try {
                configStore.save(config);
            } catch (Exception ignored) {
            }
        }
        server.stop();
        engine.shutdown();
        uiExecutor.shutdownNow();
        if (trayPopupMenu != null) trayPopupMenu.setVisible(false);
        if (trayPopupWindow != null) {
            trayPopupWindow.dispose();
            trayPopupWindow = null;
        }
        if (trayIcon != null) {
            try {
                SystemTray.getSystemTray().remove(trayIcon);
            } catch (Exception ignored) {
            }
            trayIcon = null;
        }
        dispose();
        System.exit(0);
    }

    public boolean isTrayAvailable() {
        return trayIcon != null;
    }

    private void initializeTray() {
        if (!SystemTray.isSupported()) return;
        try {
            BufferedImage image = loadIcon();
            if (image == null) return;
            TrayIcon icon = new TrayIcon(image, "Tailscale 互传");
            icon.setImageAutoSize(true);
            icon.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger() || e.getButton() == MouseEvent.BUTTON3) showTrayPopup();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) {
                        SwingUtilities.invokeLater(MainFrame.this::showMainWindow);
                    }
                }
            });
            SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
        } catch (Exception ignored) {
        }
    }

    private void showTrayPopup() {
        SwingUtilities.invokeLater(() -> {
            if (trayPopupMenu == null) {
                trayPopupMenu = new JPopupMenu();
                // Windows 的 AWT 原生托盘菜单无法渲染中文；改用 Swing 菜单并强制为独立重弹出窗口。
                trayPopupMenu.setLightWeightPopupEnabled(false);
                JMenuItem open = new JMenuItem("打开主界面");
                open.addActionListener(e -> {
                    trayPopupMenu.setVisible(false);
                    hideTrayAnchor();
                    showMainWindow();
                });
                JMenuItem exit = new JMenuItem("退出");
                exit.addActionListener(e -> {
                    trayPopupMenu.setVisible(false);
                    hideTrayAnchor();
                    closeApp();
                });
                trayPopupMenu.add(open);
                trayPopupMenu.addSeparator();
                trayPopupMenu.add(exit);
                trayPopupMenu.addPopupMenuListener(new PopupMenuListener() {
                    @Override
                    public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                    }

                    @Override
                    public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                        hideTrayAnchor();
                    }

                    @Override
                    public void popupMenuCanceled(PopupMenuEvent e) {
                        hideTrayAnchor();
                    }
                });
            }
            if (trayPopupMenu.isVisible()) {
                trayPopupMenu.setVisible(false);
                hideTrayAnchor();
                return;
            }
            Font menuFont = font(Font.PLAIN, 13);
            trayPopupMenu.setFont(menuFont);
            for (Component component : trayPopupMenu.getComponents()) {
                if (component instanceof javax.swing.JComponent) {
                    ((javax.swing.JComponent) component).setFont(menuFont);
                }
            }
            if (trayPopupWindow == null) {
                trayPopupWindow = new JWindow();
                trayPopupWindow.setAlwaysOnTop(true);
                try {
                    trayPopupWindow.setBackground(new Color(0, 0, 0, 0));
                } catch (Exception ignored) {
                }
            }
            Point pointer = MouseInfo.getPointerInfo() == null ? null : MouseInfo.getPointerInfo().getLocation();
            if (pointer == null) {
                pointer = new Point(getX() + getWidth() - 220, getY() + getHeight());
            }
            trayPopupWindow.setLocation(pointer.x, pointer.y);
            trayPopupWindow.setSize(1, 1);
            trayPopupWindow.setVisible(true);
            trayPopupWindow.toFront();
            trayPopupMenu.show(trayPopupWindow, 0, 0);
        });
    }

    private void hideTrayAnchor() {
        if (trayPopupWindow != null) trayPopupWindow.setVisible(false);
    }

    private void showMainWindow() {
        setState(JFrame.NORMAL);
        setVisible(true);
        toFront();
        requestFocus();
    }

    private void hideToTray() {
        if (trayIcon == null) {
            closeApp();
            return;
        }
        setVisible(false);
        if (!trayHintShown) {
            try {
                trayIcon.displayMessage("Tailscale 互传", "已隐藏到系统托盘，单击或双击托盘图标可重新打开。",
                        TrayIcon.MessageType.INFO);
            } catch (Exception ignored) {
            }
            trayHintShown = true;
        }
    }

    private void copyText(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        } catch (Exception ignored) {
        }
    }

    private BufferedImage loadIcon() {
        try {
            java.io.InputStream stream = MainFrame.class.getResourceAsStream("/icon.png");
            if (stream != null) {
                BufferedImage image = ImageIO.read(stream);
                if (image != null) return image;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null || message.isEmpty() ? current.getClass().getSimpleName() : message;
    }

    private static JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(CARD);
        panel.setBorder(BorderFactory.createCompoundBorder(new LineBorder(BORDER), new EmptyBorder(14, 14, 14, 14)));
        return panel;
    }

    private static void addBox(JPanel panel, java.awt.Component component) {
        if (component instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) component).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        panel.add(component);
        panel.add(Box.createVerticalStrut(7));
    }

    private Font font(int style, int baseSize) {
        return new Font(APP_FONT, style, Math.max(9, (int) Math.round(baseSize * uiScale)));
    }

    private Font monoFont(int style, int baseSize) {
        return new Font("Consolas", style, Math.max(9, (int) Math.round(baseSize * uiScale)));
    }

    private int scaleInt(int value) {
        return (int) Math.round(value * uiScale);
    }

    private void updateScaledMetrics() {
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        int width = (int) Math.min(screen.width * 0.95, 1220 * uiScale);
        int height = (int) Math.min(screen.height * 0.92, 800 * uiScale);
        int minWidth = (int) Math.min(screen.width * 0.80, 1000 * uiScale);
        int minHeight = (int) Math.min(screen.height * 0.75, 680 * uiScale);
        setMinimumSize(new Dimension(Math.max(800, minWidth), Math.max(560, minHeight)));
        setSize(width, height);
    }

    private JLabel titleLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, 15));
        label.setForeground(TEXT);
        return label;
    }

    private JLabel mutedLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.PLAIN, 12));
        label.setForeground(MUTED);
        return label;
    }

    private JLabel monoLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(monoFont(Font.BOLD, 15));
        label.setForeground(TEXT);
        return label;
    }

    private JButton primaryButton(String text) {
        FlatButton button = new FlatButton(text, true);
        button.setFont(font(Font.BOLD, 12));
        button.setBorder(new EmptyBorder(scaleInt(7), scaleInt(12), scaleInt(7), scaleInt(12)));
        return button;
    }

    private JButton secondaryButton(String text) {
        FlatButton button = new FlatButton(text, false);
        button.setFont(font(Font.BOLD, 12));
        button.setBorder(new EmptyBorder(scaleInt(6), scaleInt(10), scaleInt(6), scaleInt(10)));
        return button;
    }

    /** 自己绘制背景的按钮，避免 Windows 原生 LookAndFeel 忽略背景色导致白字不可见。 */
    private static class FlatButton extends JButton {
        private final boolean primary;

        FlatButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setUI(new BasicButtonUI());
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setForeground(primary ? Color.WHITE : TEXT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            Color fill;
            if (!isEnabled()) {
                fill = primary ? new Color(0xA8, 0xBD, 0xF3) : new Color(0xF7, 0xF8, 0xFA);
            } else if (getModel().isPressed()) {
                fill = primary ? new Color(0x1E, 0x54, 0xC8) : new Color(0xE7, 0xEF, 0xFF);
            } else if (getModel().isRollover()) {
                fill = primary ? new Color(0x3D, 0x7C, 0xF5) : new Color(0xF3, 0xF7, 0xFF);
            } else {
                fill = primary ? PRIMARY : Color.WHITE;
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, width, height, 12, 12);
            if (!primary) {
                g2.setColor(BORDER);
                g2.drawRoundRect(0, 0, width - 1, height - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(graphics);
        }
    }

    private class FileNameRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (row >= 0 && row < currentEntries.size()) {
                Entry entry = currentEntries.get(row);
                label.setIcon(entry.dir ? folderIcon : fileIcon);
                label.setIconTextGap(scaleInt(6));
                label.setText(" " + entry.name);
            } else {
                label.setIcon(null);
            }
            return label;
        }
    }

    private static class FileShapeIcon implements Icon {
        private final boolean folder;
        private final int size;

        FileShapeIcon(boolean folder, int size) {
            this.folder = folder;
            this.size = Math.max(12, size);
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = size;
            int h = size;
            if (folder) {
                g2.setColor(new Color(0xE2, 0xA0, 0x25));
                g2.fillRoundRect(x, y + h / 5, w - 1, h - h / 5 - 1, 3, 3);
                g2.setColor(new Color(0xF5, 0xBD, 0x4B));
                g2.fillRoundRect(x + 1, y + h / 8, Math.max(5, w / 2), h / 3, 3, 3);
                g2.fillRoundRect(x + 1, y + h / 4, w - 3, h - h / 4 - 2, 3, 3);
            } else {
                int margin = Math.max(2, w / 6);
                g2.setColor(new Color(0xE8, 0xF0, 0xFF));
                g2.fillRoundRect(x + margin, y, w - margin * 2, h - 1, 3, 3);
                g2.setColor(PRIMARY);
                g2.drawRoundRect(x + margin, y, w - margin * 2 - 1, h - 2, 3, 3);
                g2.setColor(new Color(0xA9, 0xC1, 0xF5));
                int lineLeft = x + margin * 2;
                int lineRight = x + w - margin * 2;
                g2.drawLine(lineLeft, y + h / 3, lineRight, y + h / 3);
                g2.drawLine(lineLeft, y + h / 2, lineRight, y + h / 2);
                g2.drawLine(lineLeft, y + h * 2 / 3, lineRight - margin, y + h * 2 / 3);
            }
            g2.dispose();
        }
    }

    private class DeviceRenderer extends JPanel implements ListCellRenderer<Device> {
        private final JLabel nameLabel = new JLabel();
        private final JLabel infoLabel = new JLabel();

        DeviceRenderer() {
            setLayout(new BorderLayout(0, 2));
            setBorder(new EmptyBorder(8, 10, 8, 10));
            nameLabel.setFont(font(Font.BOLD, 13));
            infoLabel.setFont(font(Font.PLAIN, 11));
            add(nameLabel, BorderLayout.NORTH);
            add(infoLabel, BorderLayout.SOUTH);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Device> list, Device value, int index, boolean isSelected, boolean cellHasFocus) {
            setOpaque(true);
            setBackground(isSelected ? new Color(0xE8, 0xF0, 0xFF) : Color.WHITE);
            String status = deviceStatus.getOrDefault(value.id, "未检测");
            String displayName = value.name == null || value.name.isEmpty() ? value.host : value.name;
            nameLabel.setText(displayName);
            infoLabel.setText(value.host + ":" + value.port + "  ·  " + status);
            infoLabel.setForeground("在线".equals(status) ? GREEN : ("离线".equals(status) ? RED : MUTED));
            return this;
        }
    }

    private static class TransferTableModel extends AbstractTableModel {
        private final TransferEngine engine;
        private final String[] columns = {"名称", "方向", "进度", "速度", "状态"};
        private List<TransferTask> tasks = new ArrayList<>();

        TransferTableModel(TransferEngine engine) {
            this.engine = engine;
        }

        void refresh() {
            tasks = engine.getTasks();
            fireTableDataChanged();
        }

        TransferTask taskAt(int row) {
            if (row < 0 || row >= tasks.size()) return null;
            return tasks.get(row);
        }

        @Override
        public int getRowCount() {
            return tasks.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 2 ? Integer.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            if (rowIndex < 0 || rowIndex >= tasks.size()) return "";
            TransferTask task = tasks.get(rowIndex);
            switch (columnIndex) {
                case 0: return task.name;
                case 1: return task.upload ? "↑ 上传" : "↓ 下载";
                case 2: return task.percent();
                case 3: return task.speedText();
                case 4: return task.statusText();
                default: return "";
            }
        }
    }

    private class ProgressRenderer extends javax.swing.JProgressBar implements TableCellRenderer {
        ProgressRenderer() {
            super(0, 100);
            setStringPainted(true);
            setBorder(new EmptyBorder(4, 4, 4, 4));
            setFont(font(Font.PLAIN, 11));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            int percent = value instanceof Number ? ((Number) value).intValue() : 0;
            setValue(percent);
            setString(percent + "%");
            setStringPainted(true);
            setForeground(PRIMARY);
            setBackground(Color.WHITE);
            return this;
        }
    }
}
