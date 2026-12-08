package ua.oktirus.tv.okti.effects;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OrbitFlightTest {
    private static final float RADIUS = 52f;
    private static final float Y = 640f;

    @Test
    public void keepsOrbitingAndJoinsTheNextOrbitAtTheSamePhase() {
        OrbitFlight flight = new OrbitFlight(5400, 1.58f, 1.07f);
        OrbitFlight reference = new OrbitFlight(5400, 1.58f, 1.07f);
        flight.advance(350f, Y, RADIUS, 0L, 1920f, 1.18f);
        float top = flight.y();
        flight.advance(350f, Y, RADIUS, 2700L, 1920f, 1.18f);
        assertTrue(flight.y() - top > 2f * RADIUS);
        flight.advance(350f, Y, RADIUS, 5400L, 1920f, 1.18f);
        assertEquals(top, flight.y(), 0.01f);

        reference.advance(620f, Y, RADIUS, 0L, 1920f, 1.18f);
        flight.launch(620f, Y, RADIUS, 5550L);
        for (long time : new long[]{6550L, 8100L, 10950L}) {
            flight.advance(620f, Y, RADIUS, time, 1920f, 1.18f);
            reference.advance(620f, Y, RADIUS, time, 1920f, 1.18f);
            assertEquals(reference.x(), flight.x(), 0.01f);
            assertEquals(reference.y(), flight.y(), 0.01f);
        }
    }

    @Test
    public void reversingMidflightPreservesPositionAndVelocity() {
        OrbitFlight flight = new OrbitFlight(6800, 1.76f, 1.09f);
        flight.advance(350f, Y, RADIUS, 0L, 1920f, 1.18f);
        flight.launch(600f, Y, RADIUS, 1000L);
        flight.advance(600f, Y, RADIUS, 1299L, 1920f, 1.18f);
        float previousX = flight.x(), previousY = flight.y();
        flight.advance(600f, Y, RADIUS, 1300L, 1920f, 1.18f);
        float x = flight.x(), y = flight.y();
        int points = flight.trailCount();

        flight.launch(350f, Y, RADIUS, 1300L);
        flight.advance(350f, Y, RADIUS, 1300L, 1920f, 1.18f);
        assertEquals(x, flight.x(), 0.01f);
        assertEquals(y, flight.y(), 0.01f);
        assertEquals(points, flight.trailCount());
        flight.advance(350f, Y, RADIUS, 1301L, 1920f, 1.18f);
        assertEquals(x - previousX, flight.x() - x, 0.04f);
        assertEquals(y - previousY, flight.y() - y, 0.04f);
    }

    @Test
    public void keepsTheSleighInsideBothScreenEdges() {
        OrbitFlight flight = new OrbitFlight(6800, 1.76f, 1.09f);
        float viewport = 400f, clearance = 1.18f, margin = RADIUS * clearance;
        flight.advance(85f, Y, RADIUS, 0L, viewport, clearance);
        flight.advance(85f, Y, RADIUS, 5100L, viewport, clearance);
        assertTrue(flight.x() >= margin);
        flight.launch(315f, Y, RADIUS, 5100L);
        flight.advance(315f, Y, RADIUS, 8500L, viewport, clearance);
        assertTrue(flight.x() <= viewport - margin);
    }

    @Test
    public void handlesZeroRadiusWithoutNaNInOrbitGarlandAndFestiveHops() {
        OrbitFlight flight = new OrbitFlight(5400, 1.58f, 1.20f);
        flight.advance(300f, Y, RADIUS, 0L, 1920f, 0.6f);
        flight.launch(500f, Y, RADIUS, 100L);
        flight.advance(500f, Y, 0f, 200L, 1920f, 0.6f);
        assertTrue(Float.isFinite(flight.transfer()));
        assertTrue(Float.isFinite(flight.x()));
        assertTrue(Float.isFinite(flight.y()));

        MidnightGarlandRenderer garland = new MidnightGarlandRenderer();
        garland.updatePose(200f, Y, RADIUS, 0L, true);
        garland.hopTo(400f, Y, 0f, 50L);
        assertTrue("Zero-radius garland hop must be ignored", garland.isIdle(50L));

        FestiveFocusRenderer festive = new FestiveFocusRenderer();
        festive.hopTo(FestiveFocusRenderer.PAVUK, 400f, Y, 0f, 50L);
        assertTrue("Zero-radius festive hop must be ignored", festive.isIdle(FestiveFocusRenderer.PAVUK, 50L));
    }
}
