package ua.oktirus.tv.okti.effects;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HogwartsOwlMotionTest {
    private static final float X = 340f, NEXT = 600f, Y = 720f, RADIUS = 110f;
    private static final float WIDTH = 1920f;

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
