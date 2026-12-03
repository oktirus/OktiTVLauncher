package ua.oktirus.tv.okti.game;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class UnifiedRunnerTest {

    @Test
    public void builtinRunnerJumpCrouchAndObstacleFlow() {
        RunnerConfig cfg = RunnerConfig.defaultBuiltin();
        double[] seq = {0.2, 0.8, 0.85, 0.4};
        int[] idx = {0};
        RunnerPhysics p = new RunnerPhysics(cfg, "spark", () -> seq[idx[0]++ % seq.length]);

        assertEquals("ready", p.status);
        assertEquals("spark", p.hero);
        assertEquals("comet", p.cycleHero(1));
        assertEquals("spark", p.cycleHero(-1));

        p.start();
        assertEquals("running", p.status);
        assertTrue(p.jump());
        p.step(0.15);
        assertTrue("Hero should be airborne after jump", p.y > 0.0);

        // Fast-fall crouch brings hero down
        p.crouch();
        for (int i = 0; i < 15; i++) p.step(0.05);
        assertEquals(0.0, p.y, 0.01);

        // Ground crouch sets duck timer and reduces hitbox height
        p.crouch();
        assertTrue(p.duck > 0.5);
        assertEquals(28.0, p.box().h, 0.01);
        assertEquals("slide", RunnerPhysics.poseFor(p).mode);
    }

    @Test
    public void dataDrivenThreeHeroConfigSpawnsAllThreeObstacleSlots() throws Exception {
        String json = "{\n"
                + "  \"title\": \"Test 3-Hero\",\n"
                + "  \"heroes\": [\n"
                + "    {\"id\":\"h1\",\"name\":\"Hero 1\",\"width\":50,\"height\":70,\"cadence\":10,\"hopStyle\":\"sine\",\"hopAmplitude\":6},\n"
                + "    {\"id\":\"h2\",\"name\":\"Hero 2\",\"width\":60,\"height\":75,\"cadence\":8,\"hopStyle\":\"steps\",\"hopAmplitude\":9},\n"
                + "    {\"id\":\"h3\",\"name\":\"Hero 3\",\"width\":54,\"height\":68,\"cadence\":11,\"hopStyle\":\"none\",\"hopAmplitude\":0}\n"
                + "  ],\n"
                + "  \"obstacles\": {\n"
                + "    \"low\": {\"kind\":\"cauldron\",\"width\":62,\"height\":50},\n"
                + "    \"tall\": {\"kind\":\"tower\",\"width\":44,\"height\":74},\n"
                + "    \"aerial\": {\"kind\":\"bludger\",\"width\":42,\"height\":36}\n"
                + "  }\n"
                + "}";
        RunnerConfig cfg = RunnerConfig.parse(new JSONObject(json));
        assertEquals(3, cfg.heroes.size());

        // Pick low (<0.5), tall (>=0.5), aerial (>0.67 after distance > 900)
        final double[] pick = {0.2};
        RunnerPhysics p = new RunnerPhysics(cfg, "h2", () -> pick[0]);
        assertEquals("h2", p.hero);
        assertEquals("h3", p.cycleHero(1));
        assertEquals("h1", p.cycleHero(1));

        p.start();
        p.spawn();
        assertEquals("low", p.obstacles.get(0).slot);
        assertEquals("cauldron", p.obstacles.get(0).kind);

        pick[0] = 0.8;
        p.spawn();
        assertEquals("tall", p.obstacles.get(1).slot);
        assertEquals("tower", p.obstacles.get(1).kind);

        p.distance = 1200.0;
        pick[0] = 0.9;
        p.spawn();
        assertEquals("aerial", p.obstacles.get(2).slot);
        assertEquals("bludger", p.obstacles.get(2).kind);
        assertEquals(RunnerPhysics.GROUND - 96.0, p.obstacles.get(2).y, 0.01);
    }
}
