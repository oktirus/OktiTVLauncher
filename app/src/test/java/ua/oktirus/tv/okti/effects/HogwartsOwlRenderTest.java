package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

import static org.junit.Assert.assertTrue;

/** Pixel checks on the packaged art, for defects that the motion numbers cannot show. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HogwartsOwlRenderTest {
    private static final int BACKDROP = 0xff0b1a22, WIDTH = 700, HEIGHT = 200;
    private static final float HOME = 207f, NEXT = 458f, PERCH = 150f, RADIUS = 134f;
    private static final long EPOCH = 160_000_000L;
    private static final int TILE = 144, FIRST_LOOK = 36, LAST_LOOK = 51, FIRST_PREEN = 52, PREEN_COUNT = 20;

    private final HogwartsOwl owl = new HogwartsOwl();
    private final Bitmap frame = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
    private Bitmap rig, poses;

    @Before
    public void loadPackagedArt() throws Exception {
        rig = decode("rig");
        poses = decode("poses");
        owl.installWing(HogwartsOwl.extractWing(rig));
        render(HOME, 0);
    }

    @After
    public void release() {
        owl.releaseWing();
        rig.recycle();
        poses.recycle();
        frame.recycle();
    }

    @Test
    public void touchdownOnEitherSideNeverMirrorsTheBreast() {
        owl.hopTo(NEXT, PERCH, RADIUS, EPOCH + 1000);
        assertSettles(NEXT, 1000);
        owl.hopTo(HOME, PERCH, RADIUS, EPOCH + 4000);
        assertSettles(HOME, 4000);
    }

    private void assertSettles(float x, long departure) {
        render(x, departure + 1168);
        int[] previous = pixels(x);
        for (long ms = 1184; ms <= 1440; ms += 16) {
            render(x, departure + ms);
            int[] current = pixels(x);
            double change = 0;
            for (int i = 0; i < current.length; i++) {
                change += Math.abs(Color.green(current[i]) - Color.green(previous[i]));
            }
            change /= current.length;
            // Scales with the owl's area; the mirrored breast gave twice this at any size.
            assertTrue("Jump of " + change + " at " + ms + " ms near x=" + x, change < 4.3);
            previous = current;
        }
    }

    @Test
    public void midAirTurnLeavesNoSeamAcrossTheBody() {
        owl.hopTo(NEXT, PERCH, RADIUS, EPOCH + 1000);
        for (long ms = 1016; ms <= 1720; ms += 16) render(NEXT, ms);
        owl.hopTo(HOME, PERCH, RADIUS, EPOCH + 1720);
        double worst = 0;
        for (long ms = 1720; ms <= 2100; ms += 16) {
            render(HOME, ms);
            worst = Math.max(worst, darkestSeam());
        }
        assertTrue("Dark line of " + worst, worst < 9.0);
    }

    @Test
    public void everyHeadTurnPoseHasAClearEye() {
        int needed = Math.min(eyeColour(tile(FIRST_LOOK)), eyeColour(tile(LAST_LOOK))) * 3 / 4;
        assertTrue("Eye colour not found in the end poses", needed > 8);
        for (int i = FIRST_LOOK; i <= LAST_LOOK; i++) {
            int found = eyeColour(tile(i));
            assertTrue("Washed out eye in tile " + i + ": " + found + " of " + needed, found >= needed);
        }
    }

    @Test
    public void headTurnKeepsTheBodyStill() {
        int[] rest = tile(FIRST_LOOK);
        int start = 60 * TILE;
        for (int i = FIRST_LOOK; i <= LAST_LOOK; i++) {
            int[] pose = tile(i);
            double change = 0;
            for (int at = start; at < pose.length; at++) {
                change += Math.abs(Color.green(pose[at]) - Color.green(rest[at]));
            }
            change /= pose.length - start;
            assertTrue("Body changed by " + change + " in tile " + i, change < 0.8);
        }
    }

    @Test
    public void lookingLeftKeepsTheNeckWhole() {
        // With this epoch the fifth gesture turns left.
        for (long ms = 32_200; ms <= 35_700; ms += 50) {
            render(HOME, ms);
            assertTrue("Dark line of " + darkestSeam() + " at " + ms + " ms", darkestSeam() < 9.0);
            int[] before = null;
            for (int y = 58; y <= 100; y++) {
                int[] now = contour(y);
                if (before != null) {
                    int step = Math.max(Math.abs(now[0] - before[0]), Math.abs(now[1] - before[1]));
                    assertTrue("Notch of " + step + " px at y=" + y + ", " + ms + " ms", step <= 3);
                }
                before = now;
            }
        }
    }

    @Test
    public void idleKeepsBothFeetOnThePerchAndVariesTheRoutine() {
        int[] first = null;
        boolean different = false;
        for (long ms = 0; ms <= 22_800; ms += 40) {
            render(HOME, ms);
            int[] bounds = contour((int) PERCH - 5);
            assertTrue("Lost a foot at " + ms, bounds[0] < HOME - 8 && bounds[1] > HOME + 8);
            if (ms == 2400) first = pixels(HOME);
            if (ms == 17_000) {
                int[] next = pixels(HOME);
                int changed = 0;
                for (int i = 25 * 140; i < 72 * 140; i++) {
                    if (Math.abs(Color.green(first[i]) - Color.green(next[i])) > 20) changed++;
                }
                different = changed > 100;
            }
        }
        assertTrue("Same head pose after the old 14.6 s loop", different);
    }

    @Test
    public void preenKeyframesAreOpaqueSharpAndKeepFeetFixed() {
        int[] rest = tile(FIRST_PREEN);
        int restRightEdge = tileRightEdge(rest, 55, 115);
        int deepRightEdge = tileRightEdge(tile(FIRST_PREEN + 15), 55, 115);
        assertTrue("Raised wing should extend past folded rest flank (" + deepRightEdge + " vs " + restRightEdge + ")",
                deepRightEdge >= restRightEdge + 8);
        // Every intermediate preen frame must have crisp opaque wing/head pixels (no translucent ghost wing)
        // and distinct progression from its neighbors across all 20 reserved slots.
        for (int i = 0; i < PREEN_COUNT; i++) {
            int[] current = tile(FIRST_PREEN + i);
            int semiTransparent = 0, solid = 0;
            for (int px : current) {
                int a = Color.alpha(px);
                if (a >= 240) solid++;
                else if (a >= 32 && a <= 200) semiTransparent++;
            }
            assertTrue("Preen tile " + i + " has too many translucent pixels (" + semiTransparent + "/" + solid + ")",
                    solid > 5500 && semiTransparent < solid * 0.14);
            if (i > 0) {
                int[] prev = tile(FIRST_PREEN + i - 1);
                double diff = 0;
                for (int k = 0; k < current.length; k++) {
                    diff += Math.abs(Color.green(current[k]) - Color.green(prev[k]));
                }
                diff /= current.length;
                assertTrue("Adjacent preen keyframes " + (i - 1) + " and " + i + " should differ cleanly: " + diff,
                        diff > 0.6);
            }
        }
        // Verify full 20-frame preening choreography hits every slot 1..19 and retracts cleanly on takeoff.
        boolean[] seen = new boolean[PREEN_COUNT];
        for (float t = 0.0f; t <= 4.0f; t += 0.01f) {
            int f = HogwartsOwl.preenFrame(t, 0, 1f);
            assertTrue("Invalid preen frame " + f, f >= 0 && f < PREEN_COUNT);
            seen[f] = true;
        }
        for (int i = 0; i < PREEN_COUNT; i++) {
            assertTrue("Preen frame " + i + " was never reached by preenFrame()", seen[i]);
        }
        assertTrue(HogwartsOwl.preenFrame(0.0f, 0, 1f) == 0);
        assertTrue(HogwartsOwl.preenFrame(3.90f, 0, 1f) == 0);
        assertTrue(HogwartsOwl.preenFrame(1.00f, 0, 0.5f) == 5);
        assertTrue(HogwartsOwl.preenFrame(1.00f, 0, 0.0f) == 0);
    }

    private static int tileRightEdge(int[] tile, int yFrom, int yTo) {
        int rightmost = 0;
        for (int y = yFrom; y < yTo; y++) {
            for (int x = TILE - 1; x >= 0; x--) {
                if (Color.alpha(tile[y * TILE + x]) >= 128) {
                    rightmost = Math.max(rightmost, x);
                    break;
                }
            }
        }
        return rightmost;
    }

    private int[] contour(int y) {
        int[] row = new int[WIDTH];
        frame.getPixels(row, 0, WIDTH, 0, y, WIDTH, 1);
        int left = 0, right = WIDTH - 1;
        while (left < right && Color.green(row[left]) < 100) left++;
        while (right > left && Color.green(row[right]) < 100) right--;
        return new int[] {left, right};
    }

    private int[] tile(int index) {
        int[] out = new int[TILE * TILE];
        poses.getPixels(out, 0, TILE, index % 9 * TILE, index / 9 * TILE, TILE, TILE);
        return out;
    }

    /** Pixels of the iris: the only strong yellow between the brow and the bill. */
    private static int eyeColour(int[] tile) {
        int count = 0;
        for (int y = 22; y < 46; y++) {
            for (int x = 54; x < 96; x++) {
                int color = tile[y * TILE + x];
                if (Color.red(color) - Color.blue(color) > 40) count++;
            }
        }
        return count;
    }

    /** A straight hairline wider than the bill or a feather: every pixel of a run darker than both sides. */
    private double darkestSeam() {
        double worst = 0;
        int run = 24;
        int[] all = new int[WIDTH * HEIGHT];
        frame.getPixels(all, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        for (int y = 40; y < PERCH - 4; y++) {
            for (int x = 100; x < WIDTH - 100; x++) {
                double least = 255;
                for (int i = 0; i < run && least > worst; i++) {
                    int at = y * WIDTH + x + i;
                    int side = Math.min(Color.green(all[at - 2 * WIDTH]), Color.green(all[at + 2 * WIDTH]));
                    least = Math.min(least, side - Color.green(all[at]));
                }
                worst = Math.max(worst, least);
            }
        }
        return worst;
    }

    private int[] pixels(float x) {
        int[] out = new int[140 * HEIGHT];
        frame.getPixels(out, 0, 140, Math.round(x) - 70, 0, 140, HEIGHT);
        return out;
    }

    private void render(float x, long ms) {
        frame.eraseColor(BACKDROP);
        owl.draw(new Canvas(frame), rig, poses, x, PERCH, RADIUS, EPOCH + ms, false);
    }

    private static Bitmap decode(String name) throws Exception {
        File file = new File(System.getProperty("okti.themeSourcesDir"),
                "hogwarts/overrides/effects/effect-owl_post-" + name + ".webp");
        try (InputStream in = new FileInputStream(file)) {
            return BitmapFactory.decodeStream(in);
        }
    }
}
