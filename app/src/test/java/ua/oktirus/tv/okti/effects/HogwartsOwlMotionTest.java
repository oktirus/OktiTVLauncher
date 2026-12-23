package ua.oktirus.tv.okti.effects;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HogwartsOwlMotionTest {
    private static final float X = 340f, NEXT = 600f, Y = 720f, RADIUS = 110f;
    private static final float WIDTH = 1920f;

    @Test
    public void fullDockFlightKeepsFeetFixedAtBothEnds() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(207, Y, RADIUS, 0, 1920);
        owl.launch(1715, Y, RADIUS, 0);
        owl.advance(1715, Y, RADIUS, 150, 1920);
        assertEquals(207f, owl.x, 0.01f);
        owl.advance(1715, Y, RADIUS, 1620, 1920);
        assertTrue(owl.flying);
        assertEquals(1715f, owl.x, 0.01f);
    }

    @Test
    public void turnUsesPositionAtKeyTimeEvenAfterAMissedFrame() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(X, Y, RADIUS, 0, 1920);
        owl.launch(1120, Y, RADIUS, 0);
        owl.advance(1120, Y, RADIUS, 560, 1920);
        assertTrue(owl.x < NEXT);
        owl.launch(NEXT, Y, RADIUS, 640);
        owl.advance(NEXT, Y, RADIUS, 640, 1920);
        assertTrue(owl.x > NEXT);
        owl.advance(NEXT, Y, RADIUS, 1160, 1920);
        assertTrue("Return flight should face left", owl.heading < 0f);
    }

    @Test
    public void lateTurnMatchesMotionSampledAtTheSameInstant() {
        HogwartsOwl.Motion sparse = new HogwartsOwl.Motion();
        HogwartsOwl.Motion reference = new HogwartsOwl.Motion();
        for (HogwartsOwl.Motion owl : new HogwartsOwl.Motion[]{sparse, reference}) {
            owl.advance(X, Y, RADIUS, 0, 1920);
            owl.launch(NEXT, Y, RADIUS, 0);
            owl.advance(NEXT, Y, RADIUS, 975, 1920);
        }
        reference.advance(NEXT, Y, RADIUS, 1055, 1920);
        sparse.launch(X, Y, RADIUS, 1055);
        sparse.advance(X, Y, RADIUS, 1055, 1920);
        assertEquals(reference.open, sparse.open, 0.001f);
        assertEquals(reference.flare, sparse.flare, 0.001f);
        assertEquals(reference.y, sparse.y, 0.01f);
    }

    @Test
    public void projectedOwlKeepsAltitudeAndTucksFeetOnReversal() {
        for (int step : new int[]{16, 33, 80}) {
            HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
            long epoch = 160_000_000L;
            owl.advance(X, Y, RADIUS, epoch, (int) WIDTH);
            owl.launch(NEXT, Y, RADIUS, epoch);
            long turn = epoch + 720;
            owl.advance(NEXT, Y, RADIUS, turn, (int) WIDTH);
            float oldY = owl.y, oldX = owl.x;
            assertTrue(oldY < Y - 10f);
            owl.launch(X, Y, RADIUS, turn);
            owl.advance(X, Y, RADIUS, turn, (int) WIDTH);
            assertEquals(oldY, owl.y, 0.01f);
            assertEquals(oldX, owl.x, 0.01f);
            for (int ms = step; ms < 600; ms += step) {
                owl.advance(X, Y, RADIUS, turn + ms, (int) WIDTH);
                assertEquals(oldY, owl.y, 0.1f);
                if (Math.abs(owl.heading) < 0.3f) assertTrue(owl.tuck > 0.7f);
            }
            owl.advance(X, Y, RADIUS, turn + 1800, (int) WIDTH);
            assertFalse(owl.flying);
            assertEquals(Y, owl.y, 0.01f);
            assertEquals(X, owl.x, 0.01f);
        }
    }

    @Test
    public void fastInputsDoNotRestartTakeoffOrDropAnOpenWing() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(X, Y, RADIUS, 0, 1920);
        owl.launch(NEXT, Y, RADIUS, 0);
        for (int ms : new int[]{180, 380, 1420}) {
            float target = ms == 180 ? NEXT : ms == 380 ? 860f : 1120f;
            owl.advance(target, Y, RADIUS, ms, 1920);
            float y = owl.y, open = owl.open;
            assertTrue(open > 0.1f);
            owl.launch(target + 260f, Y, RADIUS, ms);
            owl.advance(target + 260f, Y, RADIUS, ms, 1920);
            assertEquals(y, owl.y, 0.01f);
            assertEquals(open, owl.open, 0.01f);
        }
    }

    @Test
    public void takeoffRaisesBothWingsBeforeTheFeetLeave() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(X, Y, RADIUS, 0, 1920);
        owl.launch(NEXT, Y, RADIUS, 0);
        owl.advance(NEXT, Y, RADIUS, 150, 1920);
        assertEquals(X, owl.x, 0.01f);
        assertEquals(Y, owl.y, 0.01f);
        assertTrue("Wings open " + owl.open, owl.open > 0.75f);
        owl.advance(NEXT, Y, RADIUS, 320, 1920);
        assertTrue(owl.x > X + 3f);
        assertTrue(owl.y < Y - 3f);
    }

    @Test
    public void secondReversalInsideATurnSwingsTheBankOver() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(X, Y, RADIUS, 0, 1920);
        owl.launch(NEXT, Y, RADIUS, 0);
        owl.advance(NEXT, Y, RADIUS, 600, 1920);
        owl.launch(X, Y, RADIUS, 600);
        owl.advance(X, Y, RADIUS, 785, 1920);
        float roll = owl.roll;
        assertTrue("Banked left " + roll, roll < -0.5f);
        owl.launch(NEXT, Y, RADIUS, 785);
        for (int ms = 785; ms <= 1200; ms += 16) {
            owl.advance(NEXT, Y, RADIUS, ms, 1920);
            assertEquals(roll, owl.roll, 0.3f);
            roll = owl.roll;
        }
    }

    @Test
    public void wingbeatDrivesMostlyDownwards() {
        HogwartsOwl.Motion owl = new HogwartsOwl.Motion();
        owl.advance(X, Y, RADIUS, 0, 1920);
        owl.launch(NEXT, Y, RADIUS, 0);
        owl.advance(NEXT, Y, RADIUS, 600, 1920);
        HogwartsOwl.Wing near = new HogwartsOwl.Wing(-1f);
        float shoulder = -0.454f, highest = 0f, lowest = -1f;
        for (int step = 0; step < 64; step++) {
            near.pose(owl, step * Math.PI / 32.0);
            // Leading edge at the tip.
            float tip = near.mesh[2 * HogwartsOwl.Wing.COLS + 1];
            highest = Math.min(highest, tip);
            lowest = Math.max(lowest, tip);
        }
        assertTrue("Raised tip " + highest, highest < shoulder - 0.15f);
        assertTrue("Lowered tip " + lowest, lowest > shoulder + 0.20f);
    }

    @Test
    public void owlUsesTheOriginalPlateAndLandsOnTheSameAnchor() {
        assertEquals(2, HogwartsSpellRenderer.platesFor("owl_post").size());
        assertTrue(HogwartsSpellRenderer.platesFor("owl_post").contains("owl_post-rig"));
        assertTrue(HogwartsSpellRenderer.platesFor("owl_post").contains("owl_post-poses"));
        OrbitFlight flight = new OrbitFlight(9000, 0f, 0f);
        float centerY = Y + 0.32f * RADIUS;
        flight.advance(X, centerY, RADIUS, 0L, WIDTH, 0.55f);
        launch(flight, NEXT, centerY, 100L);
        flight.advance(NEXT, centerY, RADIUS, 800L, WIDTH, 0.55f);
        assertTrue(flight.isTransferring(800L));
        assertTrue(flight.x() > X && flight.x() < NEXT);
        assertTrue(flight.y() < Y - 20f);
        assertEquals(RADIUS, flight.radius(), 0f);
        flight.advance(NEXT, centerY, RADIUS, 1500L, WIDTH, 0.55f);
        assertFalse(flight.isTransferring(1500L));
        assertEquals(NEXT, flight.x(), 0.01f);
        assertEquals(Y, flight.y(), 0.01f);
    }

    @Test
    public void reversingInFlightPreservesPositionAndVelocity() {
        OrbitFlight flight = new OrbitFlight(9000, 0f, 0f);
        float centerY = Y + 0.32f * RADIUS;
        long start = 160_000_000L;
        flight.advance(X, centerY, RADIUS, start, WIDTH, 0.55f);
        launch(flight, NEXT, centerY, start);
        flight.advance(NEXT, centerY, RADIUS, start + 499L, WIDTH, 0.55f);
        float previousX = flight.x();
        float previousY = flight.y();
        long turn = start + 500L;
        flight.advance(NEXT, centerY, RADIUS, turn, WIDTH, 0.55f);
        float x = flight.x();
        float y = flight.y();

        launch(flight, X, centerY, turn);
        flight.advance(X, centerY, RADIUS, turn, WIDTH, 0.55f);
        assertEquals(x, flight.x(), 0.01f);
        assertEquals(y, flight.y(), 0.01f);
        flight.advance(X, centerY, RADIUS, turn + 1L, WIDTH, 0.55f);
        assertEquals(x - previousX, flight.x() - x, 0.01f);
        assertEquals(y - previousY, flight.y() - y, 0.01f);
    }

    private static void launch(OrbitFlight flight, float x, float centerY, long now) {
        flight.launch(x, centerY, RADIUS, now, 1080L, 700L, 0.36f);
    }

    @Test
    public void aNarrowEdgePerchIsNotSubjectToFlightClearance() {
        OrbitFlight flight = new OrbitFlight(9000, 0f, 0f);
        float centerY = Y + 0.32f * RADIUS;
        float left = 34f;
        float right = 1280f - 34f;
        flight.advance(left, centerY, RADIUS, 0L, 1280f, 0f);
        assertEquals(left, flight.x(), 0f);
        launch(flight, right, centerY, 0L);
        flight.advance(right, centerY, RADIUS, 2000L, 1280f, 0f);
        assertEquals(right, flight.x(), 0f);
        assertEquals(Y, flight.y(), 0.01f);
    }

    @Test
    public void softenedCeilingAndScreenEdgesKeepAnUnobstructedPathIntact() {
        assertEquals(160f, HogwartsOwl.easeBelow(110f, 160f, 10f), 0f);
        assertEquals(210f, HogwartsOwl.easeBelow(210f, 160f, 10f), 0f);
        assertEquals(162.5f, HogwartsOwl.easeBelow(160f, 160f, 10f), 0f);
        assertEquals(120f, HogwartsOwl.keepWithin(20f, 120f, 1160f, 8f), 0f);
        assertEquals(1160f, HogwartsOwl.keepWithin(1260f, 120f, 1160f, 8f), 0f);
        assertEquals(640f, HogwartsOwl.keepWithin(640f, 120f, 1160f, 8f), 0f);
    }
}
