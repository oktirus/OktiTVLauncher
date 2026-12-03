package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.Quote;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Calm ambient clock + theme quote overlay.
 * MainActivity hides the Home shell while this overlay is visible so clocks never duplicate.
 */
public class AmbientOverlay extends FrameLayout {
    private final TextView clockView;
    private final TextView dateView;
    private final TextView quoteView;
    private final TextView authorView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", new Locale("uk", "UA"));
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM", new Locale("uk", "UA"));
    private Runnable onDismiss;

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (getVisibility() != VISIBLE) return;
            updateClock();
            handler.postDelayed(this, 10_000);
        }
    };

    public AmbientOverlay(Context context) {
        super(context);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setVisibility(GONE);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.START | Gravity.BOTTOM);
        int pad = ActiveTheme.dp(context, 48);
        box.setPadding(pad, pad, pad, pad);

        clockView = new TextView(context);
        clockView.setTypeface(theme.getDisplayBold());
        clockView.setTextColor(pal.paper);
        clockView.setTextSize(72);
        clockView.setShadowLayer(20f, 0, 4f, Color.parseColor("#99000000"));
        box.addView(clockView);

        dateView = new TextView(context);
        dateView.setTypeface(theme.getUi());
        dateView.setTextColor(pal.mutedLight);
        dateView.setTextSize(18);
        dateView.setShadowLayer(12f, 0, 2f, Color.parseColor("#99000000"));
        box.addView(dateView);

        quoteView = new TextView(context);
        quoteView.setTypeface(theme.getDisplay());
        quoteView.setTextColor(pal.paper);
        quoteView.setTextSize(22);
        quoteView.setShadowLayer(12f, 0, 2f, Color.parseColor("#99000000"));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ActiveTheme.dp(context, 620), LayoutParams.WRAP_CONTENT);
        qlp.topMargin = ActiveTheme.dp(context, 22);
        box.addView(quoteView, qlp);

        authorView = new TextView(context);
        authorView.setTypeface(theme.getUiBold());
        authorView.setTextColor(pal.gold);
        authorView.setTextSize(14);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = ActiveTheme.dp(context, 8);
        box.addView(authorView, alp);

        addView(box, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setOnClickListener(v -> dismiss());
    }

    public void setOnDismissListener(Runnable listener) {
        this.onDismiss = listener;
    }

    public void showForScene(Scene scene) {
        updateClock();
        Quote q = scene != null ? CatalogData.getQuotes().get(scene.getId()) : null;
        if (q != null) {
            quoteView.setText("«" + q.getText() + "»");
            authorView.setText(q.getAuthor());
        } else {
            quoteView.setText("");
            authorView.setText(ActiveTheme.current().strings().appTitle);
        }
        setVisibility(VISIBLE);
        requestFocus();
        handler.removeCallbacks(clockTick);
        handler.postDelayed(clockTick, 10_000);
    }

    public void dismiss() {
        hideQuietly();
        if (onDismiss != null) onDismiss.run();
    }

    public void hideQuietly() {
        handler.removeCallbacks(clockTick);
        setVisibility(GONE);
    }

    public void pause() {
        handler.removeCallbacks(clockTick);
    }

    public void resume() {
        if (getVisibility() == VISIBLE) {
            updateClock();
            handler.removeCallbacks(clockTick);
            handler.postDelayed(clockTick, 10_000);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(clockTick);
        super.onDetachedFromWindow();
    }

    private void updateClock() {
        Date now = new Date();
        clockView.setText(timeFmt.format(now));
        dateView.setText(dateFmt.format(now));
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return false;
        }
        dismiss();
        return true;
    }
}
