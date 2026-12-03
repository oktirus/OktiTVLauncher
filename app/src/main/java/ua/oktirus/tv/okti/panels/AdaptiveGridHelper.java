package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.util.DisplayMetrics;

public final class AdaptiveGridHelper {
    private AdaptiveGridHelper() {}

    public static int computeColumnCount(int availableWidthPx, int minCellWidthPx, int gapPx, int minCols, int maxCols) {
        if (availableWidthPx <= 0 || minCellWidthPx <= 0) return Math.max(1, minCols);
        int cols = (availableWidthPx + gapPx) / (minCellWidthPx + gapPx);
        return Math.max(minCols, Math.min(maxCols, cols));
    }

    public static int computeCellWidth(int availableWidthPx, int columns, int gapPx) {
        if (columns <= 0) return availableWidthPx;
        return Math.max(1, (availableWidthPx - gapPx * (columns - 1)) / columns);
    }

    public static boolean isCompactViewport(Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float widthDp = dm.widthPixels / Math.max(1f, dm.density);
        return widthDp < 840f;
    }
}
