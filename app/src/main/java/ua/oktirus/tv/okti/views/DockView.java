package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1:1 recreation of the original borderless TV DockView across Naruto, Ghibli, and Hogwarts:
 * HorizontalScrollView with large free-form 116dp icons (no card boxes/borders),
 * 13sp bold title + 10sp muted subtitle turning gold on focus, and gentle icon lift + scale.
 */
public class DockView extends HorizontalScrollView {
    public interface OnDockInteractionListener {
        void onAppSelected(AppItem app);
        void onAppLongPressed(AppItem app);
        void onArchiveSelected();
        void onCardFocused(View cardView, String packageId, boolean userInitiated);
    }

    private final LinearLayout container;
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final Map<String, View> cardByPackage = new HashMap<>();
    private final android.os.Handler iconHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService iconExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long iconLoadGen = 0L;
    private volatile boolean disposed = false;
    private View archiveCard;
    private OnDockInteractionListener listener;
    private boolean suppressFocusCallbacks = false;
    private int computedCardWidth = 0;

    public DockView(Context context) {
        this(context, null);
    }

    public DockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setHorizontalScrollBarEnabled(false);
        setFillViewport(true);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipChildren(false);
        setClipToPadding(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setPadding(0, 0, 0, 0);

        container = new LinearLayout(context);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setGravity(Gravity.CENTER);
        container.setClipChildren(false);
        container.setClipToPadding(false);
        addView(container, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    public void setListener(OnDockInteractionListener listener) {
        this.listener = listener;
    }

    @Override
    public boolean executeKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if ("midnight".equals(ActiveTheme.current().descriptor().id)
                && event.getAction() == KeyEvent.ACTION_DOWN && event.hasNoModifiers()
                && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View current = findFocus();
            if (current != null && current.getParent() == container) {
                int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
                View next = current.focusSearch(direction);
                // Handle dock-to-dock moves here so ViewRoot doesn't add a system click to the bell.
                if (next != null && next != current && next.getParent() == container
                        && next.requestFocus(direction)) return true;
            }
        }
        return super.executeKeyEvent(event);
    }

    public void setApps(List<AppItem> apps) {
        suppressFocusCallbacks = true;
        iconLoadGen++;
        container.removeAllViews();
        cardByPackage.clear();

        Context ctx = getContext();
        int totalCount = (apps != null ? apps.size() : 0) + 1;
        computedCardWidth = computeCardWidth(getWidth(), totalCount);
        int cardWidth = computedCardWidth;

        if (apps != null) {
            for (int i = 0; i < apps.size(); i++) {
                AppItem app = apps.get(i);
                View card = buildAppCard(ctx, app, cardWidth);
                container.addView(card);
                cardByPackage.put(app.getPackageName(), card);
            }
        }

        archiveCard = buildArchiveCard(ctx, cardWidth);
        container.addView(archiveCard);

        wireHorizontalFocus();
        suppressFocusCallbacks = false;
    }

    private int computeCardWidth(int availableWidthPx, int itemCount) {
        Context ctx = getContext();
        int count = Math.max(1, itemCount);
        boolean compact = ctx.getResources().getDisplayMetrics().widthPixels
                / Math.max(1f, ctx.getResources().getDisplayMetrics().density) < 840f;
        int outerPad = ActiveTheme.dp(ctx, compact ? 48 : 80);
        int availWidth = availableWidthPx > 0 ? availableWidthPx
                : ctx.getResources().getDisplayMetrics().widthPixels - outerPad;
        int marginTotalPx = ActiveTheme.dp(ctx, compact ? 8 : 12) * count;
        int netWidth = Math.max(0, availWidth - marginTotalPx);
        int perCard = netWidth / count;
        int minW = ActiveTheme.dp(ctx, compact ? 88 : 112);
        int maxW = ActiveTheme.dp(ctx, compact ? 150 : 210);
        return Math.max(minW, Math.min(maxW, perCard));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && container.getChildCount() > 0) {
            int newW = computeCardWidth(w, container.getChildCount());
            if (newW != computedCardWidth) {
                computedCardWidth = newW;
                for (int i = 0; i < container.getChildCount(); i++) {
                    View child = container.getChildAt(i);
                    ViewGroup.LayoutParams lp = child.getLayoutParams();
                    if (lp != null && lp.width != newW) {
                        lp.width = newW;
                        child.setLayoutParams(lp);
                    }
                }
            }
        }
    }

    private void wireHorizontalFocus() {
        int count = container.getChildCount();
        for (int i = 0; i < count; i++) {
            View card = container.getChildAt(i);
            if (card.getId() == View.NO_ID) card.setId(View.generateViewId());
        }
        for (int i = 0; i < count; i++) {
            View card = container.getChildAt(i);
            card.setNextFocusLeftId(i > 0 ? container.getChildAt(i - 1).getId() : card.getId());
            card.setNextFocusRightId(i + 1 < count ? container.getChildAt(i + 1).getId() : card.getId());
            card.setNextFocusDownId(card.getId());
        }
    }

    /** Wires deterministic D-pad UP navigation for EVERY dock card (left side -> scene pill, right side -> effects shortcut). */
    public void wireUpNavigation(int leftUpId, int rightUpId) {
        int count = container.getChildCount();
        int split = Math.max(1, (count + 1) / 2);
        for (int i = 0; i < count; i++) {
            View card = container.getChildAt(i);
            int targetUp = (i < split) ? leftUpId : rightUpId;
            if (targetUp != View.NO_ID) {
                card.setNextFocusUpId(targetUp);
            }
        }
    }

    public View getCardForPackage(String packageName) {
        if (packageName == null) return null;
        if ("__archive__".equals(packageName)) return archiveCard;
        return cardByPackage.get(packageName);
    }

    public View getFirstPreferredFocusTarget() {
        if (container.getChildCount() > 0) return container.getChildAt(0);
        return archiveCard;
    }

    public View getArchiveCard() {
        return archiveCard;
    }

    private View buildAppCard(Context ctx, AppItem app, int cardWidth) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        boolean compact = ctx.getResources().getDisplayMetrics().widthPixels
                / Math.max(1f, ctx.getResources().getDisplayMetrics().density) < 840f;

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 6),
                ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 6));
        card.setTag(app.getPackageName());

        int marginH = ActiveTheme.dp(ctx, compact ? 4 : 6);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(marginH, 0, marginH, 0);
        card.setLayoutParams(cardLp);

        int iconSize = ActiveTheme.dp(ctx, compact ? 84 : 116);
        ImageView iconView = new ImageView(ctx);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        bindThemedIconAsync(iconView, "icons/icon-" + app.getKind() + ".webp", () -> {
            Drawable appIcon = app.getIconDrawable();
            if (appIcon != null) {
                iconView.setImageDrawable(appIcon);
                iconView.setPadding(ActiveTheme.dp(ctx, 14), ActiveTheme.dp(ctx, 14),
                        ActiveTheme.dp(ctx, 14), ActiveTheme.dp(ctx, 14));
            } else {
                iconView.setImageBitmap(createMonogramBitmap(ctx, app.getName(), iconSize));
            }
        });
        card.addView(iconView, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView nameView = new TextView(ctx);
        nameView.setText(app.getName());
        nameView.setTypeface(theme.getUiBold());
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 12 : 13);
        nameView.setTextColor(pal.paper);
        nameView.setGravity(Gravity.CENTER);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setPadding(0, ActiveTheme.dp(ctx, 6), 0, 0);
        nameView.setShadowLayer(6f, 0f, 1f, 0xaa000000);
        card.addView(nameView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView descView = new TextView(ctx);
        String desc = app.getDescription() != null && !app.getDescription().isEmpty() ? app.getDescription() : "Застосунок";
        descView.setText(desc);
        descView.setTypeface(theme.getUi());
        descView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        descView.setTextColor(pal.muted);
        descView.setGravity(Gravity.CENTER);
        descView.setSingleLine(true);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        descView.setPadding(0, ActiveTheme.dp(ctx, 2), 0, 0);
        descView.setShadowLayer(4f, 0f, 1f, 0xaa000000);
        card.addView(descView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setOnFocusChangeListener((v, hasFocus) -> {
            applyFocusVisual(iconView, nameView, descView, hasFocus);
            if (hasFocus) {
                centerCard(card);
                if (listener != null) {
                    listener.onCardFocused(card, app.getPackageName(), !suppressFocusCallbacks);
                }
            }
        });

        TVKeyHelper.attach(card, new TVKeyHelper.OnTVCardClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onAppSelected(app);
            }
            @Override public void onLongClick(View v) {
                if (listener != null) listener.onAppLongPressed(app);
            }
        });
        return card;
    }

    private View buildArchiveCard(Context ctx, int cardWidth) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        boolean compact = ctx.getResources().getDisplayMetrics().widthPixels
                / Math.max(1f, ctx.getResources().getDisplayMetrics().density) < 840f;

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 6),
                ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 6));
        card.setTag("__archive__");

        int marginH = ActiveTheme.dp(ctx, compact ? 4 : 6);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(marginH, 0, marginH, 0);
        card.setLayoutParams(cardLp);

        int iconSize = ActiveTheme.dp(ctx, compact ? 84 : 116);
        ImageView iconView = new ImageView(ctx);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        bindArchiveIconAsync(iconView, () -> iconView.setImageBitmap(createArchiveGlyphBitmap(ctx, iconSize)));
        card.addView(iconView, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView nameView = new TextView(ctx);
        nameView.setText(theme.strings().archiveLabel);
        nameView.setTypeface(theme.getUiBold());
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 12 : 13);
        nameView.setTextColor(pal.paper);
        nameView.setGravity(Gravity.CENTER);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setPadding(0, ActiveTheme.dp(ctx, 6), 0, 0);
        nameView.setShadowLayer(6f, 0f, 1f, 0xaa000000);
        card.addView(nameView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView descView = new TextView(ctx);
        descView.setText(theme.strings().archiveSubtitle);
        descView.setTypeface(theme.getUi());
        descView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        descView.setTextColor(pal.muted);
        descView.setGravity(Gravity.CENTER);
        descView.setSingleLine(true);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        descView.setPadding(0, ActiveTheme.dp(ctx, 2), 0, 0);
        descView.setShadowLayer(4f, 0f, 1f, 0xaa000000);
        card.addView(descView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setOnFocusChangeListener((v, hasFocus) -> {
            applyFocusVisual(iconView, nameView, descView, hasFocus);
            if (hasFocus) {
                centerCard(card);
                if (listener != null) {
                    listener.onCardFocused(card, "__archive__", !suppressFocusCallbacks);
                }
            }
        });

        TVKeyHelper.attach(card, new TVKeyHelper.OnTVCardClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onArchiveSelected();
            }
            @Override public void onLongClick(View v) {
                if (listener != null) listener.onArchiveSelected();
            }
        });
        return card;
    }

    private void applyFocusVisual(ImageView iconView, TextView nameView, TextView descView, boolean hasFocus) {
        ThemePalette pal = ActiveTheme.current().palette();
        float targetScale = hasFocus ? 1.05f : 1.0f;
        float targetTy = hasFocus ? -ActiveTheme.dp(getContext(), 6) : 0f;
        iconView.animate().scaleX(targetScale).scaleY(targetScale).translationY(targetTy).setDuration(150).start();
        if ("naruto".equals(ActiveTheme.current().descriptor().id)) {
            nameView.setTextColor(0xfffff3d0);
            descView.setTextColor(hasFocus ? 0xffc8cbb6 : 0xffa8b8b0);
        } else {
            nameView.setTextColor(hasFocus ? Color.WHITE
                    : Color.argb(235, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper)));
            descView.setTextColor(hasFocus ? pal.gold : pal.muted);
        }
    }

    private void centerCard(View card) {
        int scrollX = card.getLeft() - (getWidth() - card.getWidth()) / 2;
        if (getWidth() > 0) smoothScrollTo(Math.max(0, scrollX), 0);
    }

    private Bitmap createMonogramBitmap(Context ctx, String name, int sizePx) {
        String key = "__mono_" + (name != null ? name : "?");
        if (iconCache.containsKey(key)) return iconCache.get(key);
        int s = Math.max(64, sizePx);
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bmp);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float pad = s * 0.14f;
        float r = (s - pad * 2) / 2f;
        p.setColor(Color.argb(215, Color.red(pal.cardBg), Color.green(pal.cardBg), Color.blue(pal.cardBg)));
        c.drawCircle(s / 2f, s / 2f, r, p);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.025f);
        p.setColor(Color.argb(150, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
        c.drawCircle(s / 2f, s / 2f, r, p);

        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(pal.gold);
        p.setTypeface(theme.getDisplayBold());
        p.setTextSize(s * 0.36f);
        p.setTextAlign(android.graphics.Paint.Align.CENTER);
        String letter = name != null && !name.isEmpty() ? name.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) : "?";
        c.drawText(letter, s / 2f, s * 0.62f, p);

        iconCache.put(key, bmp);
        return bmp;
    }

    private Bitmap createArchiveGlyphBitmap(Context ctx, int sizePx) {
        String key = "__archive_glyph__";
        if (iconCache.containsKey(key)) return iconCache.get(key);
        int s = Math.max(64, sizePx);
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bmp);
        ThemePalette pal = ActiveTheme.current().palette();

        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float pad = s * 0.14f;
        float r = (s - pad * 2) / 2f;
        p.setColor(Color.argb(215, Color.red(pal.cardBg), Color.green(pal.cardBg), Color.blue(pal.cardBg)));
        c.drawCircle(s / 2f, s / 2f, r, p);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.025f);
        p.setColor(Color.argb(165, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
        c.drawCircle(s / 2f, s / 2f, r, p);

        // 2x2 rounded app grid inside circle
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(pal.paper);
        float box = s * 0.13f;
        float gap = s * 0.055f;
        float start = s / 2f - box - gap / 2f;
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                float x = start + col * (box + gap);
                float y = start + row * (box + gap);
                c.drawRoundRect(x, y, x + box, y + box, box * 0.25f, box * 0.25f, p);
            }
        }

        iconCache.put(key, bmp);
        return bmp;
    }

    private void bindThemedIconAsync(ImageView target, String assetPath, Runnable fallback) {
        if (assetPath == null || assetPath.endsWith("icon-.webp")) {
            fallback.run();
            return;
        }
        if (iconCache.containsKey(assetPath)) {
            Bitmap cached = iconCache.get(assetPath);
            if (cached != null && !cached.isRecycled()) {
                target.setPadding(0, 0, 0, 0);
                target.setImageBitmap(cached);
            } else {
                fallback.run();
            }
            return;
        }
        if (disposed || iconExecutor.isShutdown()) return;
        final long gen = iconLoadGen;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        try {
            iconExecutor.execute(() -> {
            Bitmap decoded = null;
            if (!disposed && gen == iconLoadGen && provider.exists(assetPath)) {
                try (InputStream is = provider.openStream(assetPath)) {
                    decoded = BitmapFactory.decodeStream(is);
                } catch (Exception ignored) {}
            }
            final Bitmap result = decoded;
            iconHandler.post(() -> {
                if (disposed || gen != iconLoadGen) {
                    if (result != null && !result.isRecycled()) result.recycle();
                    return;
                }
                Bitmap existing = iconCache.get(assetPath);
                if (existing != null && !existing.isRecycled()) {
                    if (result != null && result != existing && !result.isRecycled()) result.recycle();
                    target.setPadding(0, 0, 0, 0);
                    target.setImageBitmap(existing);
                    return;
                }
                iconCache.put(assetPath, result);
                if (result != null && !result.isRecycled()) {
                    target.setPadding(0, 0, 0, 0);
                    target.setImageBitmap(result);
                } else {
                    fallback.run();
                }
            });
        });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    private void bindArchiveIconAsync(ImageView target, Runnable fallback) {
        String key = "__archive_asset__";
        if (iconCache.containsKey(key)) {
            Bitmap cached = iconCache.get(key);
            if (cached != null && !cached.isRecycled()) {
                target.setImageBitmap(cached);
            } else {
                fallback.run();
            }
            return;
        }
        if (disposed || iconExecutor.isShutdown()) return;
        final long gen = iconLoadGen;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        try {
            iconExecutor.execute(() -> {
            Bitmap decoded = null;
            if (!disposed && gen == iconLoadGen) {
                for (String p : new String[]{"icons/icon-archive.webp", "icons/icon-all.webp"}) {
                    if (provider.exists(p)) {
                        try (InputStream is = provider.openStream(p)) {
                            decoded = BitmapFactory.decodeStream(is);
                        } catch (Exception ignored) {}
                        if (decoded != null) break;
                    }
                }
            }
            final Bitmap result = decoded;
            iconHandler.post(() -> {
                if (disposed || gen != iconLoadGen) {
                    if (result != null && !result.isRecycled()) result.recycle();
                    return;
                }
                Bitmap existing = iconCache.get(key);
                if (existing != null && !existing.isRecycled()) {
                    if (result != null && result != existing && !result.isRecycled()) result.recycle();
                    target.setImageBitmap(existing);
                    return;
                }
                iconCache.put(key, result);
                if (result != null && !result.isRecycled()) {
                    target.setImageBitmap(result);
                } else {
                    fallback.run();
                }
            });
        });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public void clearCache() {
        iconLoadGen++;
        iconHandler.removeCallbacksAndMessages(null);
        container.removeAllViews();
        cardByPackage.clear();
        archiveCard = null;
        for (Bitmap bmp : iconCache.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        iconCache.clear();
    }

    public void release() {
        disposed = true;
        iconExecutor.shutdownNow();
        clearCache();
    }
}
