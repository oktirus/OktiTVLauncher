package ua.oktirus.tv.okti.theme;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/**
 * Active runtime theme holder replacing static per-franchise *Theme constants.
 * Always initialized via ThemeManager before views are constructed.
 */
public final class ActiveTheme {
    private static volatile ActiveTheme instance;

    private final ThemeDescriptor descriptor;
    private final ThemeAssetProvider assets;

    private Typeface uiRegular;
    private Typeface uiMedium;
    private Typeface uiBold;
    private Typeface displayRegular;
    private Typeface displayBold;
    private Typeface displayItalicBold;

    ActiveTheme(ThemeDescriptor descriptor, ThemeAssetProvider assets) {
        this.descriptor = descriptor;
        this.assets = assets;
    }

    static void setCurrent(ActiveTheme next) {
        ActiveTheme prev = instance;
        instance = next;
        if (prev != null) prev.clearFontCache();
    }

    public static ActiveTheme currentOrNull() {
        return instance;
    }

    public static ActiveTheme current() {
        ActiveTheme t = instance;
        if (t == null) {
            throw new IllegalStateException("ThemeManager.ensureInitialized(context) must be called first.");
        }
        return t;
    }

    public ThemeDescriptor descriptor() { return descriptor; }
    public ThemePalette palette() { return descriptor.palette; }
    public ThemeStrings strings() { return descriptor.strings; }
    public ThemeAssetProvider assets() { return assets; }

    public synchronized void clearFontCache() {
        uiMedium = null;
        uiRegular = null;
        uiBold = null;
        displayRegular = null;
        displayBold = null;
        displayItalicBold = null;
    }

    public synchronized Typeface getUi() {
        if (uiRegular == null) {
            uiRegular = loadOrFallback(descriptor.uiFontRegular, 0, Typeface.SANS_SERIF);
        }
        return uiRegular;
    }

    public synchronized Typeface getUiMedium() {
        if (uiMedium == null) uiMedium = loadOrFallback(descriptor.uiFontRegular, 500, getUiBold());
        return uiMedium;
    }

    public synchronized Typeface getUiBold() {
        if (uiBold == null) {
            Typeface tf = tryLoad(descriptor.uiFontBold, 700);
            if (tf == null) {
                try { tf = Typeface.create(getUi(), Typeface.BOLD); }
                catch (Exception e) { tf = getUi(); }
            }
            uiBold = tf != null ? tf : getUi();
        }
        return uiBold;
    }

    public synchronized Typeface getDisplay() {
        if (displayRegular == null) {
            displayRegular = loadOrFallback(descriptor.displayFontRegular, 0, getUi());
        }
        return displayRegular;
    }

    public synchronized Typeface getDisplayBold() {
        if (displayBold == null) {
            Typeface tf = tryLoad(descriptor.displayFontBold, 700);
            if (tf == null) {
                try { tf = Typeface.create(getDisplay(), Typeface.BOLD); }
                catch (Exception e) { tf = getDisplay(); }
            }
            displayBold = tf != null ? tf : getDisplay();
        }
        return displayBold;
    }

    public synchronized Typeface getDisplayItalicBold() {
        if (displayItalicBold == null) {
            Typeface tf = tryLoad(descriptor.displayFontItalicBold, 700);
            if (tf == null) {
                try { tf = Typeface.create(getDisplayBold(), Typeface.BOLD_ITALIC); }
                catch (Exception e) { tf = getDisplayBold(); }
            }
            displayItalicBold = tf != null ? tf : getDisplayBold();
        }
        return displayItalicBold;
    }

    private Typeface loadOrFallback(String path, int weight, Typeface fallback) {
        Typeface tf = tryLoad(path, weight);
        return tf != null ? tf : fallback;
    }

    private Typeface tryLoad(String path, int weight) {
        if (path == null || path.isEmpty()) return null;
        try {
            return assets.loadTypeface(path, weight);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()
        );
    }

    public GradientDrawable createPanelBackground() {
        ThemePalette p = palette();
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{p.panelStart, p.panelEnd}
        );
        gd.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        return gd;
    }

    public static GradientDrawable createRoundedBorder(int bgColor, int borderColor, float radiusPx, float strokePx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            gd.setStroke((int) strokePx, borderColor);
        }
        return gd;
    }
}
