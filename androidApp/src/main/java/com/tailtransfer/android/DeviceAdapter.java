package com.tailtransfer.android;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tailtransfer.core.Device;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DeviceAdapter extends BaseAdapter {
    private final Context context;
    private final List<Device> devices;
    private final Map<String, String> status = new HashMap<>();

    public DeviceAdapter(Context context, List<Device> devices) {
        this.context = context;
        this.devices = devices;
    }

    public void setStatus(String deviceId, String text) {
        status.put(deviceId, text);
    }

    @Override
    public int getCount() {
        return devices.size();
    }

    @Override
    public Device getItem(int position) {
        return devices.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Device device = devices.get(position);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12));
        row.setBackgroundColor(Color.WHITE);
        String displayName = device.name == null || device.name.trim().isEmpty() ? device.host : device.name;
        TextView name = Ui.text(context, displayName, 16, Ui.TEXT, true);
        row.addView(name);
        String state = status.getOrDefault(device.id, "未检测");
        int color = "在线".equals(state) ? Ui.GREEN : ("离线".equals(state) ? Ui.RED : Ui.MUTED);
        TextView info = Ui.text(context, device.host + ":" + device.port + "  ·  " + state, 12.5f, color, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Ui.dp(context, 3);
        row.addView(info, params);
        return row;
    }
}
