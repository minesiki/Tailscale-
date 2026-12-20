package com.tailtransfer.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.tailtransfer.core.TransferTask;

import java.util.ArrayList;
import java.util.List;

public class TransferAdapter extends BaseAdapter {
    private final Context context;
    private List<TransferTask> tasks = new ArrayList<>();

    public TransferAdapter(Context context) {
        this.context = context;
    }

    public void setTasks(List<TransferTask> tasks) {
        this.tasks = tasks == null ? new ArrayList<>() : tasks;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return tasks.size();
    }

    @Override
    public TransferTask getItem(int position) {
        return tasks.get(position);
    }

    @Override
    public long getItemId(int position) {
        return tasks.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        TransferTask task = tasks.get(position);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10));
        row.setBackgroundColor(android.graphics.Color.WHITE);

        TextView name = Ui.text(context, (task.upload ? "↑  " : "↓  ") + task.name, 14.5f, Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(name);

        int color;
        switch (task.status) {
            case DONE:
            case SKIPPED:
                color = Ui.GREEN;
                break;
            case FAILED:
                color = Ui.RED;
                break;
            case RUNNING:
                color = Ui.PRIMARY;
                break;
            default:
                color = Ui.MUTED;
        }
        String bytes = task.totalBytes > 0
                ? "  ·  " + Ui.formatSize(task.doneBytes) + " / " + Ui.formatSize(task.totalBytes)
                : "";
        String speed = task.speedText();
        String speedPart = speed == null || speed.isEmpty() ? "" : "  ·  " + speed;
        TextView status = Ui.text(context, task.statusText() + speedPart + bytes, 12, color, false);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = Ui.dp(context, 2);
        row.addView(status, statusParams);

        ProgressBar progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(task.percent());
        progress.setProgressTintList(ColorStateList.valueOf(task.status == TransferTask.Status.FAILED ? Ui.RED : Ui.PRIMARY));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.BORDER));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 8));
        progressParams.topMargin = Ui.dp(context, 6);
        row.addView(progress, progressParams);
        return row;
    }
}
