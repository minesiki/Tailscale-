package com.tailtransfer.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.tailtransfer.core.ApiInfo;
import com.tailtransfer.core.Device;
import com.tailtransfer.core.NetUtil;
import com.tailtransfer.core.RemoteClient;
import com.tailtransfer.core.TransferTask;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_POST_NOTIFICATIONS = 1001;
    private static final int REQ_STORAGE = 1002;

    private TailFileApp app;
    private DeviceAdapter deviceAdapter;
    private TextView serverStatus;
    private TextView addressView;
    private TextView tokenView;
    private TextView permissionText;
    private TextView devicesEmpty;
    private TextView transferSummary;
    private LinearLayout permissionCard;
    private Button permissionButton;
    private Button serviceButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed = false;
    private String addressText = "";
    private float appliedScale = 1f;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateTransferSummary();
            if (resumed) handler.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = TailFileApp.get(this);
        appliedScale = Ui.scale(this);
        deviceAdapter = new DeviceAdapter(this, app.getConfig().devices);
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_POST_NOTIFICATIONS);
        }
        ensureServiceRunning();
        refreshServerCard();
        handler.postDelayed(this::refreshServerCard, 700);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 10));

        TextView title = Ui.text(this, "Tailscale 互传", 24, Ui.TEXT, true);
        root.addView(title);
        TextView subtitle = Ui.text(this, "通过 Tailscale 在 Windows 和 Android 之间传文件", 12.5f, Ui.MUTED, false);
        Ui.addTop(root, subtitle, 2);

        LinearLayout serverCard = Ui.card(this);
        serverStatus = Ui.text(this, "● 文件服务", 14, Ui.GREEN, true);
        serverCard.addView(serverStatus);
        Ui.addTop(serverCard, Ui.text(this, "本机 Tailscale 地址", 12, Ui.MUTED, false), 10);
        addressView = Ui.mono(this, "", 17, Ui.TEXT, true);
        Ui.addTop(serverCard, addressView, 2);
        Ui.addTop(serverCard, Ui.text(this, "访问码（对方添加本机时填写）", 12, Ui.MUTED, false), 10);
        tokenView = Ui.mono(this, app.getConfig().token, 24, Ui.TEXT, true);
        tokenView.setLetterSpacing(0.12f);
        Ui.addTop(serverCard, tokenView, 2);
        Button copyAddress = Ui.outlineButton(this, "复制地址");
        copyAddress.setOnClickListener(v -> copyAddress());
        Button copyToken = Ui.outlineButton(this, "复制访问码");
        copyToken.setOnClickListener(v -> copyText(app.getConfig().token, "访问码"));
        Ui.addTop(serverCard, Ui.weightedRow(this, copyAddress, copyToken), 12);
        Button settingsButton = Ui.outlineButton(this, "设置");
        settingsButton.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        serviceButton = Ui.outlineButton(this, "停止");
        serviceButton.setOnClickListener(v -> toggleService());
        Ui.addTop(serverCard, Ui.weightedRow(this, settingsButton, serviceButton), 8);
        Ui.addTop(root, serverCard, 12);

        permissionCard = Ui.card(this);
        permissionText = Ui.text(this, "", 13, Ui.MUTED, false);
        permissionCard.addView(permissionText);
        permissionButton = Ui.outlineButton(this, "去授权");
        permissionButton.setOnClickListener(v -> PermissionHelper.requestStorage(this, REQ_STORAGE));
        Ui.addTop(permissionCard, permissionButton, 10);
        Ui.addTop(root, permissionCard, 10);

        LinearLayout devicesHeader = Ui.row(this);
        TextView devicesTitle = Ui.text(this, "设备", 18, Ui.TEXT, true);
        devicesHeader.addView(devicesTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button addButton = Ui.primaryButton(this, "添加设备");
        addButton.setOnClickListener(v -> showDeviceDialog(null));
        Button refreshButton = Ui.outlineButton(this, "刷新");
        refreshButton.setOnClickListener(v -> refreshDeviceStatuses());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addParams.leftMargin = Ui.dp(this, 8);
        devicesHeader.addView(addButton, addParams);
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshParams.leftMargin = Ui.dp(this, 8);
        devicesHeader.addView(refreshButton, refreshParams);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.topMargin = Ui.dp(this, 16);
        root.addView(devicesHeader, headerParams);

        FrameLayout holder = new FrameLayout(this);
        LinearLayout listCard = Ui.card(this);
        listCard.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        ListView deviceList = new ListView(this);
        deviceList.setAdapter(deviceAdapter);
        deviceList.setDivider(new ColorDrawable(Ui.BORDER));
        deviceList.setDividerHeight(Ui.dp(this, 1));
        deviceList.setBackgroundColor(Color.TRANSPARENT);
        deviceList.setOnItemClickListener((parent, view, position, id) -> openDevice(deviceAdapter.getItem(position)));
        deviceList.setOnItemLongClickListener((parent, view, position, id) -> {
            showDeviceMenu(deviceAdapter.getItem(position));
            return true;
        });
        listCard.addView(deviceList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.addView(listCard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        devicesEmpty = Ui.text(this, "还没有设备\n在另一台设备打开“Tailscale 互传”，复制它的 Tailscale 地址和访问码后，点击“添加设备”。", 13, Ui.MUTED, false);
        devicesEmpty.setGravity(Gravity.CENTER);
        devicesEmpty.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        holder.addView(devicesEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        holderParams.topMargin = Ui.dp(this, 8);
        root.addView(holder, holderParams);

        transferSummary = Ui.text(this, "传输队列为空（点击查看）", 13, Ui.PRIMARY, true);
        transferSummary.setGravity(Gravity.CENTER);
        transferSummary.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        transferSummary.setBackground(Ui.round(this, Ui.LIGHT_BLUE, 14));
        transferSummary.setOnClickListener(v -> startActivity(new Intent(this, TransferActivity.class)));
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryParams.topMargin = Ui.dp(this, 10);
        root.addView(transferSummary, summaryParams);
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void ensureServiceRunning() {
        if (!FileShareService.isRunning()) {
            try {
                startForegroundService(new Intent(this, FileShareService.class));
            } catch (Exception e) {
                Toast.makeText(this, "启动文件服务失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void toggleService() {
        if (FileShareService.isRunning()) {
            stopService(new Intent(this, FileShareService.class));
        } else {
            try {
                startForegroundService(new Intent(this, FileShareService.class));
            } catch (Exception e) {
                Toast.makeText(this, "启动文件服务失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
        handler.postDelayed(this::refreshServerCard, 400);
    }

    private void refreshServerCard() {
        boolean running = FileShareService.isRunning();
        String error = FileShareService.getLastError();
        if (running) {
            serverStatus.setText("● 文件服务运行中");
            serverStatus.setTextColor(Ui.GREEN);
            serviceButton.setText("停止");
        } else {
            serverStatus.setText(error == null || error.isEmpty() ? "● 文件服务已停止" : "● 启动失败");
            serverStatus.setTextColor(Ui.RED);
            serviceButton.setText("启动");
        }
        String ip = NetUtil.firstTailscaleIpv4();
        if (ip.isEmpty()) {
            addressText = "";
            addressView.setText("未检测到 Tailscale 地址\n请先打开 Tailscale 并连接");
            addressView.setTextColor(Ui.RED);
        } else {
            addressText = ip + ":" + FileShareService.PORT;
            addressView.setText(addressText);
            addressView.setTextColor(Ui.TEXT);
        }
        tokenView.setText(app.getConfig().token);
        refreshPermissionCard();
        deviceAdapter.notifyDataSetChanged();
        updateDevicesEmpty();
    }

    private void refreshPermissionCard() {
        boolean granted = LocalStorage.hasBroadAccess(this);
        permissionCard.setVisibility(granted ? View.GONE : View.VISIBLE);
        if (Build.VERSION.SDK_INT >= 30) {
            permissionText.setText("当前仅共享“应用目录”。授予“所有文件访问”后，可浏览并向其他设备共享手机内部存储。");
            permissionButton.setText("授予所有文件访问");
        } else {
            permissionText.setText("当前仅共享“应用目录”。授予存储权限后，可浏览并向其他设备共享手机存储。");
            permissionButton.setText("授予存储权限");
        }
    }

    private void updateDevicesEmpty() {
        if (devicesEmpty != null) {
            devicesEmpty.setVisibility(app.getConfig().devices.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void openDevice(Device device) {
        Intent intent = new Intent(this, RemoteBrowserActivity.class);
        intent.putExtra("deviceId", device.id);
        startActivity(intent);
    }

    private void showDeviceMenu(Device device) {
        String[] items = {"打开文件浏览", "测试连接", "编辑", "删除"};
        new AlertDialog.Builder(this)
                .setTitle(device.name)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            openDevice(device);
                            break;
                        case 1:
                            testDevice(device);
                            break;
                        case 2:
                            showDeviceDialog(device);
                            break;
                        case 3:
                            deleteDevice(device);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void testDevice(Device device) {
        deviceAdapter.setStatus(device.id, "检测中");
        deviceAdapter.notifyDataSetChanged();
        app.getExecutor().execute(() -> {
            try {
                ApiInfo info = new RemoteClient(device).info();
                runOnUi(() -> {
                    deviceAdapter.setStatus(device.id, "在线");
                    deviceAdapter.notifyDataSetChanged();
                    Toast.makeText(this, "连接成功：" + info.name + " (" + info.os + ")", Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    deviceAdapter.setStatus(device.id, "离线");
                    deviceAdapter.notifyDataSetChanged();
                    Toast.makeText(this, "连接失败：" + message(error), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void refreshDeviceStatuses() {
        List<Device> devices = new ArrayList<>(app.getConfig().devices);
        for (Device device : devices) deviceAdapter.setStatus(device.id, "检测中");
        deviceAdapter.notifyDataSetChanged();
        for (Device device : devices) {
            app.getExecutor().execute(() -> {
                try {
                    new RemoteClient(device).info();
                    runOnUi(() -> {
                        deviceAdapter.setStatus(device.id, "在线");
                        deviceAdapter.notifyDataSetChanged();
                    });
                } catch (Exception error) {
                    runOnUi(() -> {
                        deviceAdapter.setStatus(device.id, "离线");
                        deviceAdapter.notifyDataSetChanged();
                    });
                }
            });
        }
    }

    private void deleteDevice(Device device) {
        new AlertDialog.Builder(this)
                .setTitle("删除设备")
                .setMessage("删除设备“" + device.name + "”？")
                .setPositiveButton("删除", (dialog, which) -> {
                    app.getConfig().devices.remove(device);
                    app.saveConfig();
                    deviceAdapter.notifyDataSetChanged();
                    updateDevicesEmpty();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeviceDialog(Device existing) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 4));
        content.addView(Ui.text(this,
                "在另一台设备打开“Tailscale 互传”，把首页显示的 Tailscale 地址和访问码填到这里。两台设备需要在同一个 Tailnet 中，并保持 Tailscale 连接。",
                13, Ui.MUTED, false));

        EditText nameField = editText("可留空，默认使用地址", existing == null ? "" : existing.name, InputType.TYPE_CLASS_TEXT);
        EditText hostField = editText("例如 100.64.1.2 或设备名", existing == null ? "" : existing.host, InputType.TYPE_CLASS_TEXT);
        EditText portField = editText("8123", existing == null ? "8123" : String.valueOf(existing.port), InputType.TYPE_CLASS_NUMBER);
        EditText tokenField = editText("对方首页显示的 8 位访问码", existing == null ? "" : existing.token, InputType.TYPE_CLASS_TEXT);
        addDialogField(content, "名称（可留空）", nameField);
        addDialogField(content, "Tailscale 地址", hostField);
        addDialogField(content, "端口", portField);
        addDialogField(content, "访问码", tokenField);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "添加设备" : "编辑设备")
                .setView(scroll)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = nameField.getText().toString().trim();
            String host = hostField.getText().toString().trim();
            String token = tokenField.getText().toString().trim();
            if (host.isEmpty()) {
                Toast.makeText(this, "请填写 Tailscale 地址", Toast.LENGTH_SHORT).show();
                return;
            }
            int port;
            try {
                String portText = portField.getText().toString().trim();
                port = portText.isEmpty() ? 8123 : Integer.parseInt(portText);
            } catch (NumberFormatException e) {
                Toast.makeText(this, "端口必须是 1 到 65535 的数字", Toast.LENGTH_SHORT).show();
                return;
            }
            if (port < 1 || port > 65535) {
                Toast.makeText(this, "端口必须是 1 到 65535 的数字", Toast.LENGTH_SHORT).show();
                return;
            }
            if (token.isEmpty()) {
                Toast.makeText(this, "请填写对方首页显示的访问码", Toast.LENGTH_SHORT).show();
                return;
            }
            if (name.isEmpty()) name = host;
            Device device = existing;
            if (device == null) {
                device = new Device(name, host, port, token);
                app.getConfig().devices.add(device);
            } else {
                device.name = name;
                device.host = host;
                device.port = port;
                device.token = token;
            }
            app.saveConfig();
            deviceAdapter.setStatus(device.id, "未检测");
            deviceAdapter.notifyDataSetChanged();
            updateDevicesEmpty();
            dialog.dismiss();
            refreshDeviceStatuses();
        }));
        dialog.show();
    }

    private EditText editText(String hint, String value, int inputType) {
        EditText editText = new EditText(this);
        editText.setHint(hint);
        editText.setInputType(inputType);
        editText.setText(value);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.scaledSp(this, 15));
        editText.setTextColor(Ui.TEXT);
        editText.setHintTextColor(Color.rgb(0x9C, 0xA3, 0xAF));
        editText.setSingleLine(true);
        editText.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        return editText;
    }

    private void addDialogField(LinearLayout parent, String label, EditText field) {
        TextView caption = Ui.text(this, label, 12, Ui.MUTED, false);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = Ui.dp(this, 10);
        parent.addView(caption, captionParams);
        parent.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void copyAddress() {
        if (addressText.isEmpty()) {
            Toast.makeText(this, "未检测到 Tailscale 地址", Toast.LENGTH_SHORT).show();
            return;
        }
        copyText(addressText, "地址");
    }

    private void copyText(String text, String label) {
        if (text == null || text.isEmpty()) return;
        ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (manager != null) {
            manager.setPrimaryClip(ClipData.newPlainText("Tailscale 互传", text));
            Toast.makeText(this, label + "已复制", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateTransferSummary() {
        if (transferSummary == null) return;
        int running = 0;
        int done = 0;
        int failed = 0;
        for (TransferTask task : app.getEngine().getTasks()) {
            if (task.status == TransferTask.Status.RUNNING || task.status == TransferTask.Status.QUEUED) running++;
            else if (task.status == TransferTask.Status.DONE || task.status == TransferTask.Status.SKIPPED) done++;
            else if (task.status == TransferTask.Status.FAILED) failed++;
        }
        if (running + done + failed == 0) {
            transferSummary.setText("传输队列为空（点击查看）");
        } else {
            transferSummary.setText("传输队列：进行中 " + running + " · 完成 " + done + " · 失败 " + failed + "（点击查看）");
        }
    }

    private void runOnUi(Runnable action) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    private static String message(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.isEmpty() ? "未知错误" : message;
    }

    @Override
    protected void onResume() {
        super.onResume();
        float scale = Ui.scale(this);
        if (Math.abs(scale - appliedScale) > 0.001f) {
            appliedScale = scale;
            recreate();
            return;
        }
        resumed = true;
        refreshServerCard();
        if (!app.getConfig().devices.isEmpty()) refreshDeviceStatuses();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshServerCard();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
