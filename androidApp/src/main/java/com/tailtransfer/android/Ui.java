package com.tailtransfer.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tailtransfer.core.FileNames;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Ui {
    public static final int BG = Color.rgb(244, 246, 250);
    public static final int CARD = Color.WHITE;
    public static final int PRIMARY = Color.rgb(47, 111, 237);
    public static final int TEXT = Color.rgb(31, 41, 55);
    public static final int MUTED = Color.rgb(107, 114, 128);
    public static final int GREEN = Color.rgb(22, 163, 74);
    public static final int RED = Color.rgb(220, 38, 38);
    public static final int BORDER = Color.rgb(229, 231, 235);
    public static final int LIGHT_BLUE = Color.rgb(232, 240, 255);

    private Ui() {
    }

    public static float scale(Context context) {
        try {
            double value = TailFileApp.get(context).getConfig().uiScale;
            if (Double.isNaN(value) || value < 1.0) return 1f;
            if (value > 2.0) return 2f;
            return (float) value;
        } catch (Exception ignored) {
            return 1f;
        }
    }

    public static float scaledSp(Context context, float sizeSp) {
        return sizeSp * scale(context);
    }

    public static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable round(Context context, int fill, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static GradientDrawable roundStroke(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(context, radiusDp));
        drawable.setStroke(Math.max(1, dp(context, 1)), stroke);
        return drawable;
    }

    public static TextView text(Context context, CharSequence value, float sizeSp, int color, boolean medium) {
        TextView textView = new TextView(context);
        textView.setText(value);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSp(context, sizeSp));
        textView.setTextColor(color);
        textView.setLineSpacing(0, 1.15f);
        textView.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return textView;
    }

    public static TextView mono(Context context, CharSequence value, float sizeSp, int color, boolean bold) {
        TextView textView = new TextView(context);
        textView.setText(value);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSp(context, sizeSp));
        textView.setTextColor(color);
        textView.setTypeface(Typeface.create("monospace", bold ? Typeface.BOLD : Typeface.NORMAL));
        textView.setTextIsSelectable(false);
        return textView;
    }

    public static Button primaryButton(Context context, String text) {
        return button(context, text, true);
    }

    public static Button outlineButton(Context context, String text) {
        return button(context, text, false);
    }

    private static Button button(Context context, String text, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSp(context, 14));
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setIncludeFontPadding(false);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9));
        button.setBackgroundTintList(null);
        button.setGravity(Gravity.CENTER);
        button.setStateListAnimator(null);
        if (primary) {
            button.setBackground(round(context, PRIMARY, 12));
            button.setTextColor(Color.WHITE);
        } else {
            button.setBackground(roundStroke(context, Color.WHITE, BORDER, 12));
            button.setTextColor(TEXT);
        }
        return button;
    }

    public static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(context, CARD, 16));
        card.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 16));
        return card;
    }

    public static void addTop(LinearLayout parent, View child, float topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(parent.getContext(), topDp);
        parent.addView(child, params);
    }

    public static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        return row;
    }

    public static LinearLayout weightedRow(Context context, View... views) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) params.leftMargin = dp(context, 8);
            row.addView(views[i], params);
        }
        return row;
    }

    public static void setEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.45f);
    }

    public static String formatSize(long bytes) {
        return FileNames.formatBytes(bytes);
    }

    public static String formatDate(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    /**
     * Android 15 等系统强制 edge-to-edge 时，让页面内容避开状态栏和导航栏。
     * base 值为页面设计时使用的 dp 基础内边距，系统栏 inset 再额外叠加。
     */
    @SuppressWarnings("deprecation")
    public static void applySystemBarPadding(final View root, final float leftDp, final float topDp,
                                             final float rightDp, final float bottomDp) {
        final Context context = root.getContext();
        if (Build.VERSION.SDK_INT >= 30 && context instanceof Activity) {
            ((Activity) context).getWindow().setDecorFitsSystemWindows(false);
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left;
            int top;
            int right;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                // Android 10 及以下系统默认不会把内容放进状态栏，无需重复加 inset。
                left = 0;
                top = 0;
                right = 0;
                bottom = 0;
            }
            view.setPadding(dp(context, leftDp) + left, dp(context, topDp) + top,
                    dp(context, rightDp) + right, dp(context, bottomDp) + bottom);
            return insets;
        });
        root.requestApplyInsets();
    }
}
