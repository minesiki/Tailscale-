package com.tailtransfer.android;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tailtransfer.core.Entry;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class EntryAdapter extends BaseAdapter {
    public interface OnToggleListener {
        void onToggle(Entry entry);
    }

    private final Context context;
    private final Set<String> selectedPaths;
    private List<Entry> entries = new ArrayList<>();
    private boolean selectMode;
    private OnToggleListener toggleListener;

    public EntryAdapter(Context context, Set<String> selectedPaths) {
        this.context = context;
        this.selectedPaths = selectedPaths;
    }

    public void setEntries(List<Entry> entries) {
        this.entries = entries == null ? new ArrayList<>() : entries;
        notifyDataSetChanged();
    }

    public void setSelectMode(boolean selectMode) {
        this.selectMode = selectMode;
        notifyDataSetChanged();
    }

    public void setOnToggleListener(OnToggleListener listener) {
        this.toggleListener = listener;
    }

    @Override
    public int getCount() {
        return entries.size();
    }

    @Override
    public Entry getItem(int position) {
        return entries.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Entry entry = entries.get(position);
        boolean checked = selectedPaths.contains(entry.path);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(context, 8), Ui.dp(context, 9), Ui.dp(context, 10), Ui.dp(context, 9));
        if (selectMode) {
            row.setBackgroundColor(checked ? Ui.LIGHT_BLUE : Color.WHITE);
        } else {
            row.setBackgroundColor(Color.TRANSPARENT);
        }

        CheckBox checkBox = new CheckBox(context);
        checkBox.setChecked(checked);
        checkBox.setFocusable(false);
        checkBox.setClickable(toggleListener != null);
        checkBox.setPadding(0, 0, 0, 0);
        if (toggleListener != null) {
            checkBox.setOnClickListener(v -> toggleListener.onToggle(entry));
        }
        checkBox.setVisibility(selectMode ? View.VISIBLE : View.GONE);
        row.addView(checkBox, new LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)));

        TextView icon = Ui.text(context, entry.dir ? "📁" : "📄", 20, Ui.TEXT, false);
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 34), Ui.dp(context, 34)));

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(context, entry.name, 15, Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        textColumn.addView(name);
        StringBuilder sub = new StringBuilder(entry.dir ? "文件夹" : Ui.formatSize(entry.size));
        if (entry.modified > 0) sub.append("  ·  ").append(Ui.formatDate(entry.modified));
        TextView info = Ui.text(context, sub.toString(), 12, Ui.MUTED, false);
        info.setSingleLine(true);
        info.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoParams.topMargin = Ui.dp(context, 2);
        textColumn.addView(info, infoParams);
        row.addView(textColumn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }
}
