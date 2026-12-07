package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/** Short non-blocking toast banner for TV remote feedback. */
public class ToastOverlay extends FrameLayout {
    private final TextView textView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideRunnable = () -> setVisibility(View.GONE);

    public ToastOverlay(Context context) {
        super(context);
        setVisibility(View.GONE);
        setClickable(false);
        setFocusable(false);

        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        textView = new TextView(context);
        textView.setTypeface(theme.getUiBold());
        textView.setTextColor(pal.paper);
        textView.setTextSize(14);
        int padH = ActiveTheme.dp(context, 18);
        int padV = ActiveTheme.dp(context, 10);
        textView.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = ActiveTheme.createRoundedBorder(
                pal.panelStart, pal.accent, ActiveTheme.dp(context, 10), ActiveTheme.dp(context, 1.5f));
        textView.setBackground(bg);
        textView.setShadowLayer(8f, 0, 2f, Color.parseColor("#88000000"));

        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ActiveTheme.dp(context, 14);
        addView(textView, lp);
    }

    public void show(String message) {
        show(message, 2600);
    }

    public void show(String message, long durationMs) {
        handler.removeCallbacks(hideRunnable);
        textView.setText(message);
        setVisibility(View.VISIBLE);
        handler.postDelayed(hideRunnable, durationMs);
    }

    public void clear() {
        handler.removeCallbacks(hideRunnable);
        setVisibility(View.GONE);
    }

    @Override
    protected void onDetachedFromWindow() {
        clear();
        super.onDetachedFromWindow();
    }
}
