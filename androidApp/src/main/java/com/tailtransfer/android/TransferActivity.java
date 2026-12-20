package com.tailtransfer.android;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

public class TransferActivity extends Activity {
    private TailFileApp app;
    private TransferAdapter adapter;
    private ListView listView;
    private TextView emptyView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed = false;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateTasks();
            if (resumed) handler.postDelayed(this, 300);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = TailFileApp.get(this);
        setContentView(buildUi());
        updateTasks();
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
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        top.addView(back, backParams);
        TextView title = Ui.text(this, "传输队列", 20, Ui.TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = Ui.dp(this, 10);
        top.addView(title, titleParams);
        Button clear = Ui.outlineButton(this, "清空已完成");
        clear.setOnClickListener(v -> {
            app.getEngine().clearFinished();
            updateTasks();
        });
        top.addView(clear, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(top);

        Ui.addTop(root, Ui.text(this, "传输在后台进行，返回或切换到其他应用后仍会继续。", 12.5f, Ui.MUTED, false), 6);

        FrameLayout holder = new FrameLayout(this);
        LinearLayout listCard = Ui.card(this);
        listCard.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        listView = new ListView(this);
        adapter = new TransferAdapter(this);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(Ui.BORDER));
        listView.setDividerHeight(Ui.dp(this, 1));
        listView.setBackgroundColor(Color.TRANSPARENT);
        listCard.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.addView(listCard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyView = Ui.text(this, "暂无传输任务", 13, Ui.MUTED, false);
        emptyView.setGravity(Gravity.CENTER);
        holder.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listView.setEmptyView(emptyView);
        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        holderParams.topMargin = Ui.dp(this, 10);
        root.addView(holder, holderParams);
        Ui.applySystemBarPadding(root, 16, 14, 16, 10);
        return root;
    }

    private void updateTasks() {
        if (adapter == null) return;
        adapter.setTasks(app.getEngine().getTasks());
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
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
