package ua.oktirus.tv.okti.panels;

import android.view.View;

public final class PickerGrid {
    private PickerGrid() {}

    public static void wireGridFocus(View[][] grid) {
        wireGridFocus(grid, null);
    }

    /** Wires 2D grid D-pad navigation and traps edge presses so focus never escapes behind the modal sheet. */
    public static void wireGridFocus(View[][] grid, View topEscape) {
        int rows = grid.length;
        int topId = View.NO_ID;
        if (topEscape != null) {
            if (topEscape.getId() == View.NO_ID) topEscape.setId(View.generateViewId());
            topId = topEscape.getId();
        }
        View firstCell = null;
        for (int r = 0; r < rows; r++) {
            int cols = grid[r].length;
            for (int c = 0; c < cols; c++) {
                View v = grid[r][c];
                if (v == null) continue;
                if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
                if (firstCell == null) firstCell = v;

                View left = (c > 0) ? grid[r][c - 1] : null;
                v.setNextFocusLeftId(left != null ? left.getId() : v.getId());

                View right = (c + 1 < cols) ? grid[r][c + 1] : null;
                v.setNextFocusRightId(right != null ? right.getId() : v.getId());

                View up = (r > 0 && c < grid[r - 1].length) ? grid[r - 1][c] : null;
                if (up != null) {
                    v.setNextFocusUpId(up.getId());
                } else {
                    v.setNextFocusUpId(topId != View.NO_ID ? topId : v.getId());
                }

                View down = null;
                if (r + 1 < rows) {
                    int targetCol = Math.min(c, grid[r + 1].length - 1);
                    while (targetCol >= 0 && grid[r + 1][targetCol] == null) targetCol--;
                    if (targetCol >= 0) down = grid[r + 1][targetCol];
                }
                v.setNextFocusDownId(down != null ? down.getId() : v.getId());
            }
        }
        if (topEscape != null) {
            topEscape.setNextFocusDownId(firstCell != null ? firstCell.getId() : topEscape.getId());
        }
    }
}
