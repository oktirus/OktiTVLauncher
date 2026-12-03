package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/** D-pad friendly toggle switch styled with the active theme palette. */
public class OktiSwitch extends View {
    public interface OnCheckedChangeListener {
        void onCheckedChanged(OktiSwitch sw, boolean isChecked);
    }

    private boolean checked = false;
    private OnCheckedChangeListener listener;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    public OktiSwitch(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        borderPaint.setStyle(Paint.Style.STROKE);
        setOnClickListener(v -> toggle());
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    public boolean isChecked() { return checked; }

    public void setChecked(boolean checked) {
        this.checked = checked;
        invalidate();
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
        this.listener = listener;
    }

    public void toggle() {
        checked = !checked;
        invalidate();
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = ActiveTheme.dp(getContext(), 54);
        int h = ActiveTheme.dp(getContext(), 30);
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        ThemePalette pal = ActiveTheme.current().palette();
        float pad = ActiveTheme.dp(getContext(), 2);
        trackRect.set(pad, pad, w - pad, h - pad);
        float radius = (h - pad * 2f) / 2f;

        trackPaint.setColor(checked ? pal.accent : pal.buttonBg);
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

        boolean focused = isFocused();
        borderPaint.setStrokeWidth(ActiveTheme.dp(getContext(), focused ? 2.2f : 1.0f));
        borderPaint.setColor(focused ? pal.gold : Color.argb(120, Color.red(pal.mutedLight), Color.green(pal.mutedLight), Color.blue(pal.mutedLight)));
        canvas.drawRoundRect(trackRect, radius, radius, borderPaint);

        float thumbR = radius - ActiveTheme.dp(getContext(), 3);
        float cx = checked ? (w - pad - radius) : (pad + radius);
        thumbPaint.setColor(checked ? pal.ink : pal.paper);
        canvas.drawCircle(cx, h / 2f, thumbR, thumbPaint);
    }
}
