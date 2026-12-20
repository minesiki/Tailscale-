package com.tailtransfer.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.tailtransfer.core.Device;
import com.tailtransfer.core.Entry;
import com.tailtransfer.core.Root;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LocalPickerActivity extends Activity {
    private static final int REQ_STORAGE = 2002;

    private TailFileApp app;
    private Device device;
    private String remotePath;
    private EntryAdapter adapter;
    private ListView listView;
    private TextView pathView;
    private TextView hintView;
    private TextView emptyView;
    private Button uploadButton;
    private LinearLayout permissionCard;
    private TextView permissionText;
    private final Set<String> selectedPaths = new LinkedHashSet<>();
    private final Map<String, File> selectedFiles = new LinkedHashMap<>();
    private final List<Entry> entries = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int loadSequence = 0;
    private boolean lastAccess = false;
    private String currentPath = "";
    private String currentParent = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = TailFileApp.get(this);
        String deviceId = getIntent().getStringExtra("deviceId");
        remotePath = getIntent().getStringExtra("remotePath");
        device = app.findDevice(deviceId);
        if (device == null || remotePath == null || remotePath.isEmpty()) {
            Toast.makeText(this, "上传目标无效", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        lastAccess = LocalStorage.hasBroadAccess(this);
        setContentView(buildUi());
        refreshPermissionCard();
        loadPath("");
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 10));

        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.outlineButton(this, "←");
        back.setOnClickListener(v -> {
            if (!goUpIfPossible()) finish();
        });
        top.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout titleColumn = new LinearLayout(this);
        titleColumn.setOrientation(LinearLayout.VERTICAL);
        titleColumn.addView(Ui.text(this, "选择要上传的内容", 19, Ui.TEXT, true));
        TextView target = Ui.text(this, "上传到 " + (device.name == null || device.name.isEmpty() ? device.host : device.name) + "  ·  " + remotePath, 12, Ui.MUTED, false);
        target.setSingleLine(true);
        target.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleColumn.addView(target);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = Ui.dp(this, 10);
        top.addView(titleColumn, titleParams);
        root.addView(top);

        permissionCard = Ui.card(this);
        permissionText = Ui.text(this, "", 13, Ui.MUTED, false);
        permissionCard.addView(permissionText);
        Button permissionButton = Ui.outlineButton(this, "授予所有文件访问");
        permissionButton.setOnClickListener(v -> PermissionHelper.requestStorage(this, REQ_STORAGE));
        Ui.addTop(permissionCard, permissionButton, 10);
        Ui.addTop(root, permissionCard, 12);

        pathView = Ui.text(this, "正在读取...", 13, Ui.TEXT, false);
        pathView.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        pathView.setBackground(Ui.roundStroke(this, Color.WHITE, Ui.BORDER, 12));
        Ui.addTop(root, pathView, 12);

        Button rootButton = Ui.outlineButton(this, "根目录");
        rootButton.setOnClickListener(v -> loadPath(""));
        Button upButton = Ui.outlineButton(this, "上一级");
        upButton.setOnClickListener(v -> {
            if (currentPath.isEmpty()) return;
            loadPath(currentParent.isEmpty() ? "" : currentParent);
        });
        Button refreshButton = Ui.outlineButton(this, "刷新");
        refreshButton.setOnClickListener(v -> loadPath(currentPath));
        Ui.addTop(root, Ui.weightedRow(this, rootButton, upButton, refreshButton), 8);

        hintView = Ui.text(this, "点按文件夹进入；勾选文件或文件夹（点复选框或长按）后上传。文件夹会连同子文件夹一起上传。", 12, Ui.MUTED, false);
        Ui.addTop(root, hintView, 8);

        FrameLayout holder = new FrameLayout(this);
        LinearLayout listCard = Ui.card(this);
        listCard.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        listView = new ListView(this);
        adapter = new EntryAdapter(this, selectedPaths);
        adapter.setSelectMode(true);
        adapter.setOnToggleListener(this::toggleSelection);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(Ui.BORDER));
        listView.setDividerHeight(Ui.dp(this, 1));
        listView.setBackgroundColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Entry entry = adapter.getItem(position);
            if (entry.dir) loadPath(entry.path);
            else toggleSelection(entry);
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            toggleSelection(adapter.getItem(position));
            return true;
        });
        listCard.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.addView(listCard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyView = Ui.text(this, "空文件夹", 13, Ui.MUTED, false);
        emptyView.setGravity(Gravity.CENTER);
        holder.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listView.setEmptyView(emptyView);
        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        holderParams.topMargin = Ui.dp(this, 8);
        root.addView(holder, holderParams);

        Button cancel = Ui.outlineButton(this, "取消");
        cancel.setOnClickListener(v -> finish());
        uploadButton = Ui.primaryButton(this, "上传所选 (0)");
        uploadButton.setOnClickListener(v -> confirmUpload());
        Ui.addTop(root, Ui.weightedRow(this, cancel, uploadButton), 10);
        updateUploadButton();
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void refreshPermissionCard() {
        boolean granted = LocalStorage.hasBroadAccess(this);
        permissionCard.setVisibility(granted ? View.GONE : View.VISIBLE);
        permissionText.setText(granted ? "" : "当前只能选择“应用目录”；授予“所有文件访问”后可选择手机内部存储。");
    }

    private void loadPath(String path) {
        final int sequence = ++loadSequence;
        hintView.setTextColor(Ui.MUTED);
        hintView.setText("正在读取本地目录...");
        app.getExecutor().execute(() -> {
            try {
                final List<Entry> loaded = new ArrayList<>();
                final String resolvedPath;
                final String parent;
                if (path == null || path.isEmpty()) {
                    List<Root> roots = LocalStorage.roots(this);
                    for (Root root : roots) {
                        File file = root.getFile().getCanonicalFile();
                        loaded.add(new Entry(root.getName(), file.getAbsolutePath(), true, 0, file.lastModified()));
                    }
                    resolvedPath = "";
                    parent = "";
                } else {
                    File dir = new File(path).getCanonicalFile();
                    if (!dir.exists() || !dir.isDirectory()) throw new IllegalStateException("文件夹不存在");
                    File[] children = dir.listFiles();
                    if (children == null) throw new IllegalStateException("无法读取该文件夹");
                    for (File child : children) {
                        if (child == null) continue;
                        loaded.add(new Entry(child.getName(), child.getAbsolutePath(), child.isDirectory(),
                                child.isDirectory() ? 0 : child.length(), child.lastModified()));
                    }
                    loaded.sort((a, b) -> {
                        if (a.dir != b.dir) return a.dir ? -1 : 1;
                        return a.name.compareToIgnoreCase(b.name);
                    });
                    resolvedPath = dir.getAbsolutePath();
                    parent = LocalStorage.parentWithinRoots(this, dir);
                }
                runOnUi(() -> {
                    if (sequence != loadSequence) return;
                    entries.clear();
                    entries.addAll(loaded);
                    currentPath = resolvedPath;
                    currentParent = parent;
                    pathView.setText(currentPath.isEmpty() ? "本地存储根目录（选择位置）" : currentPath);
                    adapter.setEntries(entries);
                    hintView.setTextColor(Ui.MUTED);
                    hintView.setText("点按文件夹进入；勾选文件或文件夹（点复选框或长按）后上传。文件夹会连同子文件夹一起上传。");
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    if (sequence != loadSequence) return;
                    hintView.setTextColor(Ui.RED);
                    hintView.setText("读取失败：" + message(error));
                });
            }
        });
    }

    private void toggleSelection(Entry entry) {
        if (selectedPaths.contains(entry.path)) {
            selectedPaths.remove(entry.path);
            selectedFiles.remove(entry.path);
        } else {
            selectedPaths.add(entry.path);
            selectedFiles.put(entry.path, new File(entry.path));
        }
        adapter.notifyDataSetChanged();
        updateUploadButton();
    }

    private void updateUploadButton() {
        if (uploadButton == null) return;
        int count = selectedFiles.size();
        uploadButton.setText(count == 0 ? "上传所选" : "上传所选 (" + count + ")");
        Ui.setEnabled(uploadButton, count > 0);
    }

    private void confirmUpload() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "请先选择要上传的文件或文件夹", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<File> files = new ArrayList<>(selectedFiles.values());
        String targetName = device.name == null || device.name.isEmpty() ? device.host : device.name;
        new AlertDialog.Builder(this)
                .setTitle("开始上传")
                .setMessage("将上传 " + files.size() + " 项到\n" + targetName + " · " + remotePath + "\n\n文件夹会连同子文件夹一起上传。")
                .setPositiveButton("上传", (dialog, which) -> {
                    app.getEngine().submitUpload(device, files, remotePath);
                    Toast.makeText(this, "已加入上传队列", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void runOnUi(Runnable action) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    private boolean goUpIfPossible() {
        if (currentPath.isEmpty()) return false;
        loadPath(currentParent.isEmpty() ? "" : currentParent);
        return true;
    }

    @Override
    public void onBackPressed() {
        if (!goUpIfPossible()) super.onBackPressed();
    }

    private static String message(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.isEmpty() ? "未知错误" : message;
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean access = LocalStorage.hasBroadAccess(this);
        if (access != lastAccess) {
            lastAccess = access;
            refreshPermissionCard();
            loadPath("");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean access = LocalStorage.hasBroadAccess(this);
        if (access != lastAccess) {
            lastAccess = access;
            refreshPermissionCard();
            loadPath("");
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
