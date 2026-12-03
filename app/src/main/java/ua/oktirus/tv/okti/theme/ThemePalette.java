package ua.oktirus.tv.okti.theme;

import android.graphics.Color;

/** Immutable color tokens for a loaded theme pack. */
public final class ThemePalette {
    public final int bg;
    public final int ink;
    public final int paper;
    public final int accent;
    public final int accentSecondary;
    public final int gold;
    public final int muted;
    public final int mutedLight;
    public final int white;
    public final int panelStart;
    public final int panelEnd;
    public final int cardBg;
    public final int cardActive;
    public final int cardBorder;
    public final int buttonBg;
    public final int buttonFocus;
    public final int translucentBg;
    public final int[] scrimLeft;
    public final int[] scrimBottom;

    public ThemePalette(int bg, int ink, int paper, int accent, int accentSecondary, int gold,
                        int muted, int mutedLight, int panelStart, int panelEnd,
                        int cardBg, int cardActive, int cardBorder, int buttonBg, int buttonFocus,
                        int translucentBg, int[] scrimLeft, int[] scrimBottom) {
        this.bg = bg;
        this.ink = ink;
        this.paper = paper;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.gold = gold;
        this.muted = muted;
        this.mutedLight = mutedLight;
        this.white = Color.WHITE;
        this.panelStart = panelStart;
        this.panelEnd = panelEnd;
        this.cardBg = cardBg;
        this.cardActive = cardActive;
        this.cardBorder = cardBorder;
        this.buttonBg = buttonBg;
        this.buttonFocus = buttonFocus;
        this.translucentBg = translucentBg;
        this.scrimLeft = scrimLeft;
        this.scrimBottom = scrimBottom;
    }

    public static ThemePalette defaultBuiltin() {
        return new ThemePalette(
                Color.parseColor("#0b1320"),
                Color.parseColor("#121f33"),
                Color.parseColor("#eef4fa"),
                Color.parseColor("#5bc0eb"),
                Color.parseColor("#f2c576"),
                Color.parseColor("#f2c576"),
                Color.parseColor("#8ea5ba"),
                Color.parseColor("#c8d7e6"),
                Color.parseColor("#15253c"),
                Color.parseColor("#0b1320"),
                Color.parseColor("#121f33"),
                Color.parseColor("#1d324d"),
                Color.parseColor("#5bc0eb"),
                Color.parseColor("#14243a"),
                Color.parseColor("#223b5c"),
                Color.parseColor("#880b1320"),
                new int[]{Color.parseColor("#cc0b1320"), Color.parseColor("#6e0b1320"), Color.TRANSPARENT},
                new int[]{Color.parseColor("#ed0b1320"), Color.parseColor("#a80b1320"), Color.TRANSPARENT}
        );
    }
}
