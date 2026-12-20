package com.tailtransfer.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.tailtransfer.core.Entry;
import com.tailtransfer.core.Root;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class FolderPickerActivity extends Activity {
    private static final int REQ_STORAGE = 4001;
    private TailFileApp app;
    private EntryAdapter adapter;
    private TextView pathView;
    private TextView hintView;
    private TextView emptyView;
    private Button chooseButton;
    private LinearLayout permissionCard;
    private TextView permissionText;
    private final List<Entry> entries = new ArrayList<>();
    private int loadSequence = 0;
    private boolean lastAccess = false;
    private String currentPath = "";
    private String currentParent = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = TailFileApp.get(this);
        lastAccess = LocalStorage.hasBroadAccess(this);
        setContentView(buildUi());
        refreshPermissionCard();
        String startPath = getIntent().getStringExtra("startPath");
        if (startPath != null && !startPath.isEmpty() && new File(startPath).isDirectory()) {
            loadPath(startPath);
        } else {
            loadPath("");
        }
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
        TextView title = Ui.text(this, "选择下载目录", 20, Ui.TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = Ui.dp(this, 10);
        top.addView(title, titleParams);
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

        hintView = Ui.text(this, "进入想要作为默认下载位置的文件夹，然后点击“选择此文件夹”。", 12, Ui.MUTED, false);
        Ui.addTop(root, hintView, 8);

        FrameLayout holder = new FrameLayout(this);
        LinearLayout listCard = Ui.card(this);
        listCard.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        ListView listView = new ListView(this);
        adapter = new EntryAdapter(this, new LinkedHashSet<>());
        adapter.setSelectMode(false);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(Ui.BORDER));
        listView.setDividerHeight(Ui.dp(this, 1));
        listView.setBackgroundColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Entry entry = adapter.getItem(position);
            if (entry.dir) loadPath(entry.path);
            else Toast.makeText(this, "请选择文件夹", Toast.LENGTH_SHORT).show();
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
        chooseButton = Ui.primaryButton(this, "选择此文件夹");
        chooseButton.setOnClickListener(v -> {
            if (currentPath.isEmpty()) {
                Toast.makeText(this, "请先进入一个文件夹", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent result = new Intent();
            result.putExtra("path", currentPath);
            setResult(RESULT_OK, result);
            finish();
        });
        Ui.addTop(root, Ui.weightedRow(this, cancel, chooseButton), 10);
        updateChooseButton();
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void refreshPermissionCard() {
        boolean granted = LocalStorage.hasBroadAccess(this);
        permissionCard.setVisibility(granted ? View.GONE : View.VISIBLE);
        permissionText.setText("当前未授予“所有文件访问”权限，只能选择应用目录。");
    }

    private void updateChooseButton() {
        if (chooseButton != null) Ui.setEnabled(chooseButton, !currentPath.isEmpty());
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
                    for (Root root : LocalStorage.roots(this)) {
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
                    pathView.setText(currentPath.isEmpty() ? "本地存储根目录（请选择位置）" : currentPath);
                    adapter.setEntries(entries);
                    hintView.setTextColor(Ui.MUTED);
                    hintView.setText("进入想要作为默认下载位置的文件夹，然后点击“选择此文件夹”。");
                    updateChooseButton();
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
            loadPath(currentPath);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean access = LocalStorage.hasBroadAccess(this);
        if (access != lastAccess) {
            lastAccess = access;
            refreshPermissionCard();
            loadPath(currentPath);
        }
    }
}
