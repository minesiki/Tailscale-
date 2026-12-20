package com.tailtransfer.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.tailtransfer.core.AppConfig;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends Activity {
    private static final int REQ_FOLDER = 3001;
    private static final int REQ_STORAGE = 3002;

    private TailFileApp app;
    private final List<RadioButton> scaleButtons = new ArrayList<>();
    private TextView pathView;
    private LinearLayout permissionCard;
    private TextView permissionText;
    private String selectedSaveDir = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = TailFileApp.get(this);
        selectedSaveDir = app.getConfig().saveDir == null ? "" : app.getConfig().saveDir.trim();
        setContentView(buildUi());
        refreshPermissionCard();
        updatePathView();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 10));

        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.outlineButton(this, "←");
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView title = Ui.text(this, "设置", 20, Ui.TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = Ui.dp(this, 10);
        top.addView(title, titleParams);
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);

        LinearLayout pageCard = Ui.card(this);
        pageCard.addView(Ui.text(this, "页面大小", 16, Ui.TEXT, true));
        Ui.addTop(pageCard, Ui.text(this, "以当前界面为 100%，每次增加 25%，最大 200%。保存后返回页面生效。", 13, Ui.MUTED, false), 6);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        String[] labels = {"100%（默认）", "125%", "150%", "175%", "200%"};
        double currentScale = app.getConfig().uiScale;
        for (int i = 0; i < labels.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setText(labels[i]);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.scaledSp(this, 14));
            button.setTextColor(Ui.TEXT);
            button.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            group.addView(button, new RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            scaleButtons.add(button);
            if (Math.abs(currentScale - (1.0 + i * 0.25)) < 0.01) button.setChecked(true);
        }
        Ui.addTop(pageCard, group, 4);
        Ui.addTop(content, pageCard, 12);

        LinearLayout downloadCard = Ui.card(this);
        downloadCard.addView(Ui.text(this, "默认下载路径", 16, Ui.TEXT, true));
        Ui.addTop(downloadCard, Ui.text(this, "从其他设备下载的文件保存到这里。", 13, Ui.MUTED, false), 6);
        pathView = Ui.text(this, "", 13, Ui.TEXT, false);
        pathView.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        pathView.setBackground(Ui.roundStroke(this, Color.WHITE, Ui.BORDER, 10));
        Ui.addTop(downloadCard, pathView, 8);
        Button chooseDir = Ui.outlineButton(this, "选择目录");
        chooseDir.setOnClickListener(v -> openFolderPicker());
        Button restoreDefault = Ui.outlineButton(this, "恢复默认");
        restoreDefault.setOnClickListener(v -> {
            selectedSaveDir = "";
            updatePathView();
        });
        Ui.addTop(downloadCard, Ui.weightedRow(this, chooseDir, restoreDefault), 10);
        Ui.addTop(downloadCard, Ui.text(this, "“恢复默认/自动”时：有所有文件访问权限则使用系统 Download 下的 Tailscale互传，否则使用应用专属目录。", 12, Ui.MUTED, false), 8);
        Ui.addTop(content, downloadCard, 12);

        permissionCard = Ui.card(this);
        permissionText = Ui.text(this, "", 13, Ui.MUTED, false);
        permissionCard.addView(permissionText);
        Button permissionButton = Ui.outlineButton(this, "授予所有文件访问");
        permissionButton.setOnClickListener(v -> PermissionHelper.requestStorage(this, REQ_STORAGE));
        Ui.addTop(permissionCard, permissionButton, 10);
        Ui.addTop(content, permissionCard, 12);

        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = Ui.dp(this, 10);
        root.addView(scroll, scrollParams);

        Button cancel = Ui.outlineButton(this, "取消");
        cancel.setOnClickListener(v -> finish());
        Button save = Ui.primaryButton(this, "保存");
        save.setOnClickListener(v -> saveSettings());
        Ui.addTop(root, Ui.weightedRow(this, cancel, save), 10);
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void refreshPermissionCard() {
        if (permissionCard == null) return;
        boolean granted = LocalStorage.hasBroadAccess(this);
        permissionCard.setVisibility(granted ? View.GONE : View.VISIBLE);
        permissionText.setText("当前未授予“所有文件访问”权限，选择下载路径时只能看到应用目录。授权后可以选择手机内部存储中的文件夹。");
    }

    private void updatePathView() {
        if (pathView == null) return;
        if (selectedSaveDir == null || selectedSaveDir.trim().isEmpty()) {
            pathView.setText("自动：" + LocalStorage.defaultDownloadDir(this).getAbsolutePath());
        } else {
            pathView.setText(selectedSaveDir);
        }
    }

    private void openFolderPicker() {
        File startDir;
        if (selectedSaveDir == null || selectedSaveDir.trim().isEmpty()) {
            startDir = LocalStorage.downloadDir(this);
        } else {
            startDir = new File(selectedSaveDir);
        }
        Intent intent = new Intent(this, FolderPickerActivity.class);
        intent.putExtra("startPath", startDir.getAbsolutePath());
        startActivityForResult(intent, REQ_FOLDER);
    }

    private void saveSettings() {
        double scale = 1.0;
        for (int i = 0; i < scaleButtons.size(); i++) {
            if (scaleButtons.get(i).isChecked()) {
                scale = 1.0 + i * 0.25;
                break;
            }
        }
        String dir = selectedSaveDir == null ? "" : selectedSaveDir.trim();
        if (!dir.isEmpty()) {
            File folder = new File(dir);
            if (!folder.exists() && !folder.mkdirs() && !folder.isDirectory()) {
                Toast.makeText(this, "无法创建下载目录", Toast.LENGTH_LONG).show();
                return;
            }
            if (!folder.isDirectory()) {
                Toast.makeText(this, "下载路径不是文件夹", Toast.LENGTH_LONG).show();
                return;
            }
        }
        AppConfig config = app.getConfig();
        config.uiScale = com.tailtransfer.core.ConfigStore.normalizeScale(scale);
        config.saveDir = dir;
        app.saveConfig();
        Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FOLDER && resultCode == RESULT_OK && data != null) {
            String path = data.getStringExtra("path");
            selectedSaveDir = path == null ? "" : path;
            updatePathView();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionCard();
        updatePathView();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshPermissionCard();
        updatePathView();
    }
}
