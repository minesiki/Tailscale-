package com.tailtransfer.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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
import com.tailtransfer.core.ListResponse;
import com.tailtransfer.core.RemoteClient;
import com.tailtransfer.core.TransferTask;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class RemoteBrowserActivity extends Activity {
    private TailFileApp app;
    private Device device;
    private EntryAdapter adapter;
    private ListView listView;
    private TextView pathView;
    private TextView hintView;
    private TextView emptyView;
    private TextView transferSummary;
    private Button selectButton;
    private Button downloadButton;
    private Button uploadButton;
    private Button filterButton;
    private final Set<String> selectedPaths = new LinkedHashSet<>();
    private final List<Entry> entries = new ArrayList<>();
    private final List<Entry> allEntries = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean selectMode = false;
    private boolean resumed = false;
    private int loadSequence = 0;
    private String currentPath = "";
    private String currentParent = "";
    private static final String BASE_HINT = "点按文件夹进入，点按文件下载；长按任意项可直接下载（含文件夹）；“多选”可同时选择多项。";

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
        String deviceId = getIntent().getStringExtra("deviceId");
        device = app.findDevice(deviceId);
        if (device == null) {
            Toast.makeText(this, "设备不存在", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        setContentView(buildUi());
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
        TextView title = Ui.text(this, device.name == null || device.name.isEmpty() ? device.host : device.name, 19, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleColumn.addView(title);
        titleColumn.addView(Ui.text(this, device.host + ":" + device.port, 12, Ui.MUTED, false));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = Ui.dp(this, 10);
        top.addView(titleColumn, titleParams);
        root.addView(top);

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

        selectButton = Ui.outlineButton(this, "多选");
        selectButton.setOnClickListener(v -> setSelectMode(!selectMode));
        downloadButton = Ui.primaryButton(this, "下载所选");
        downloadButton.setVisibility(View.GONE);
        downloadButton.setOnClickListener(v -> downloadSelected());
        uploadButton = Ui.outlineButton(this, "上传到此处");
        uploadButton.setOnClickListener(v -> openLocalPicker());
        Ui.addTop(root, Ui.weightedRow(this, selectButton, downloadButton, uploadButton), 8);

        filterButton = Ui.outlineButton(this, specialFilterLabel());
        filterButton.setOnClickListener(v -> toggleSpecialFilter());
        Ui.addTop(root, filterButton, 8);

        hintView = Ui.text(this, BASE_HINT, 12, Ui.MUTED, false);
        Ui.addTop(root, hintView, 8);

        FrameLayout holder = new FrameLayout(this);
        LinearLayout listCard = Ui.card(this);
        listCard.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        listView = new ListView(this);
        adapter = new EntryAdapter(this, selectedPaths);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(Ui.BORDER));
        listView.setDividerHeight(Ui.dp(this, 1));
        listView.setBackgroundColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Entry entry = adapter.getItem(position);
            if (selectMode) {
                toggleSelection(entry);
            } else if (entry.dir) {
                loadPath(entry.path);
            } else {
                startDownload(Collections.singletonList(entry));
                Toast.makeText(this, "已加入下载队列：" + entry.name, Toast.LENGTH_SHORT).show();
            }
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Entry entry = adapter.getItem(position);
            if (selectMode) toggleSelection(entry);
            else confirmDownload(entry);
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

        transferSummary = Ui.text(this, "传输队列为空（点击查看）", 13, Ui.PRIMARY, true);
        transferSummary.setGravity(Gravity.CENTER);
        transferSummary.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        transferSummary.setBackground(Ui.round(this, Ui.LIGHT_BLUE, 14));
        transferSummary.setOnClickListener(v -> startActivity(new Intent(this, TransferActivity.class)));
        Ui.addTop(root, transferSummary, 10);
        updateActionButtons();
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void loadPath(String path) {
        final int sequence = ++loadSequence;
        hintView.setTextColor(Ui.MUTED);
        hintView.setText("正在读取...");
        app.getExecutor().execute(() -> {
            try {
                ListResponse response = new RemoteClient(device).list(path);
                runOnUi(() -> {
                    if (sequence != loadSequence) return;
                    applyResponse(response);
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    if (sequence != loadSequence) return;
                    hintView.setTextColor(Ui.RED);
                    hintView.setText("加载失败：" + message(error));
                    if (currentPath.isEmpty()) pathView.setText("设备根目录（读取失败）");
                });
            }
        });
    }

    private void applyResponse(ListResponse response) {
        allEntries.clear();
        if (response.entries != null) allEntries.addAll(response.entries);
        currentPath = response.path == null ? "" : response.path;
        currentParent = response.parent == null ? "" : response.parent;
        pathView.setText(currentPath.isEmpty() ? "设备根目录（请选择共享位置）" : currentPath);
        selectedPaths.clear();
        selectMode = false;
        adapter.setSelectMode(false);
        updateFilterButtonText();
        showFilteredEntries();
        hintView.setTextColor(Ui.MUTED);
        hintView.setText(BASE_HINT);
        updateActionButtons();
    }

    private String specialFilterLabel() {
        return app.getConfig().hideSpecialFiles ? "显示系统/隐藏文件" : "隐藏系统/隐藏文件";
    }

    private void updateFilterButtonText() {
        if (filterButton != null) filterButton.setText(specialFilterLabel());
    }

    private void toggleSpecialFilter() {
        app.getConfig().hideSpecialFiles = !app.getConfig().hideSpecialFiles;
        app.saveConfig();
        selectedPaths.clear();
        selectMode = false;
        adapter.setSelectMode(false);
        updateFilterButtonText();
        showFilteredEntries();
        updateActionButtons();
    }

    private void showFilteredEntries() {
        entries.clear();
        boolean hide = app.getConfig().hideSpecialFiles;
        for (Entry entry : allEntries) {
            if (!hide || (!entry.hidden && !entry.system)) entries.add(entry);
        }
        adapter.setEntries(entries);
        if (emptyView != null) {
            emptyView.setText(entries.isEmpty() && hide ? "没有可显示的文件（已隐藏系统和隐藏文件）" : "空文件夹");
        }
    }

    private void setSelectMode(boolean enabled) {
        selectMode = enabled;
        if (!enabled) selectedPaths.clear();
        adapter.setSelectMode(enabled);
        updateActionButtons();
    }

    private void toggleSelection(Entry entry) {
        if (selectedPaths.contains(entry.path)) selectedPaths.remove(entry.path);
        else selectedPaths.add(entry.path);
        adapter.notifyDataSetChanged();
        updateActionButtons();
    }

    private void updateActionButtons() {
        if (selectButton == null) return;
        selectButton.setText(selectMode ? "取消" : "多选");
        downloadButton.setVisibility(selectMode ? View.VISIBLE : View.GONE);
        downloadButton.setText(selectedPaths.isEmpty() ? "下载所选" : "下载所选 (" + selectedPaths.size() + ")");
        Ui.setEnabled(downloadButton, selectMode && !selectedPaths.isEmpty());
        Ui.setEnabled(uploadButton, true);
    }

    private boolean goUpIfPossible() {
        if (selectMode) {
            setSelectMode(false);
            return true;
        }
        if (currentPath.isEmpty()) return false;
        loadPath(currentParent.isEmpty() ? "" : currentParent);
        return true;
    }

    private void downloadSelected() {
        if (selectedPaths.isEmpty()) return;
        List<Entry> selected = new ArrayList<>();
        for (Entry entry : entries) {
            if (selectedPaths.contains(entry.path)) selected.add(entry);
        }
        if (selected.isEmpty()) return;
        startDownload(selected);
        setSelectMode(false);
    }

    private void startDownload(List<Entry> items) {
        File directory = LocalStorage.downloadDir(this);
        app.getEngine().submitDownload(device, items, directory);
        hintView.setTextColor(Ui.MUTED);
        hintView.setText("已加入下载队列，保存到 " + directory.getAbsolutePath());
        updateTransferSummary();
    }

    private void confirmDownload(Entry entry) {
        File directory = LocalStorage.downloadDir(this);
        new AlertDialog.Builder(this)
                .setTitle("下载")
                .setMessage("将下载“" + entry.name + "”到：\n" + directory.getAbsolutePath())
                .setPositiveButton("下载", (dialog, which) -> {
                    startDownload(Collections.singletonList(entry));
                    Toast.makeText(this, "已加入下载队列：" + entry.name, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openLocalPicker() {
        if (currentPath.isEmpty()) {
            Toast.makeText(this, "请先进入对方的某个文件夹", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, LocalPickerActivity.class);
        intent.putExtra("deviceId", device.id);
        intent.putExtra("remotePath", currentPath);
        startActivity(intent);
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
        resumed = true;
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
    public void onBackPressed() {
        if (!goUpIfPossible()) super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
