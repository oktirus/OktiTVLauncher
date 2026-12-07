package ua.oktirus.tv.okti.game;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Unified data-driven runner physics shared identically across all themes.
 * World geometry: 1280x540, GROUND=440, jump vy=-810, gravity=2100, speed 360->760.
 */
public class RunnerPhysics {
    public static final double W = 1280.0;
    public static final double H = 540.0;
    public static final double GROUND = 440.0;

    public static class Rect {
        public double x, y, w, h;
        public Rect(double x, double y, double w, double h) {
            this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    public static boolean overlap(Rect a, Rect b) {
        return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y;
    }

    public static class Obstacle {
        public int id;
        public String slot; // "low", "tall", "aerial"
        public String kind;
        public double x, y, w, h;
        public boolean passed;

        public Obstacle(int id, String slot, String kind, double x, double y, double w, double h) {
            this.id = id;
            this.slot = slot;
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.passed = false;
        }
    }

    public static class Pose {
        public int frame;
        public String mode; // "jump", "slide", "run", "idle"
        public double hop;

        public Pose(int frame, String mode, double hop) {
            this.frame = frame;
            this.mode = mode;
            this.hop = hop;
        }
    }

    public interface RandomSource {
        double nextDouble();
    }

    private final RunnerConfig config;
    private final RandomSource randomSource;
    public String hero;
    public String status = "ready"; // "ready", "running", "paused", "over"
    public double distance = 0.0;
    public double elapsed = 0.0;
    public double y = 0.0;
    public double vy = 0.0;
    public double duck = 0.0;
    public double speed = 360.0;
    public List<Obstacle> obstacles = new ArrayList<>();
    public double next = 1.8;
    public int sequence = 0;
    public int cleared = 0;

    public RunnerPhysics(RunnerConfig config) {
        this(config, null, new Random()::nextDouble);
    }

    public RunnerPhysics(RunnerConfig config, String heroId, RandomSource randomSource) {
        this.config = config != null ? config : RunnerConfig.defaultBuiltin();
        this.randomSource = randomSource != null ? randomSource : new Random()::nextDouble;
        setHero(heroId);
        reset();
    }

    public RunnerConfig getConfig() {
        return config;
    }

    public void setHero(String heroId) {
        this.hero = config.findHero(heroId).id;
    }

    public String cycleHero(int delta) {
        List<RunnerConfig.HeroDef> list = config.heroes;
        int cur = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(hero)) { cur = i; break; }
        }
        int nextIdx = ((cur + delta) % list.size() + list.size()) % list.size();
        hero = list.get(nextIdx).id;
        return hero;
    }

    public RunnerConfig.HeroDef getHeroDef() {
        return config.findHero(hero);
    }

    public static Pose poseFor(RunnerPhysics run) {
        RunnerConfig.HeroDef def = run.getHeroDef();
        double rate = def.cadence * Math.sqrt(run.speed / 360.0);
        if (run.y > 1.0 || (def.animatedJump && run.vy < 0.0)) {
            // The second row of an animated jump atlas is takeoff, idle, apex, landing.
            int frame = 4;
            if (def.animatedJump && run.vy >= -420.0) {
                frame = run.vy <= 310.0 ? 6 : 7;
            }
            return new Pose(frame, "jump", 0.0);
        }
        if (run.duck > 0.0) {
            double progress = Math.max(0.0, Math.min(0.999, 1.0 - run.duck / 0.72));
            int frame = Math.min(3, (int) Math.floor(progress * 4.0));
            return new Pose(frame, "slide", 0.0);
        }
        if ("running".equals(run.status) || "paused".equals(run.status)) {
            double phase = (run.elapsed * rate) % 4.0;
            if (phase < 0) phase += 4.0;
            int frame = (int) Math.floor(phase) % 4;
            double hop = 0.0;
            if ("steps".equals(def.hopStyle)) {
                double[] steps = new double[]{0.0, -def.hopAmplitude * 0.33, -def.hopAmplitude, 0.0};
                hop = steps[frame];
            } else if ("sine".equals(def.hopStyle)) {
                hop = -Math.abs(Math.sin(phase * Math.PI * 0.5)) * def.hopAmplitude;
            }
            return new Pose(frame, "run", hop);
        }
        return new Pose(5, "idle", 0.0);
    }

    public void reset() {
        status = "ready";
        distance = 0.0;
        elapsed = 0.0;
        y = 0.0;
        vy = 0.0;
        duck = 0.0;
        speed = 360.0;
        obstacles.clear();
        next = 1.8;
        sequence = 0;
        cleared = 0;
    }

    public void start() {
        reset();
        status = "running";
    }

    public boolean jump() {
        if (!"running".equals(status) || y > 0.5) return false;
        duck = 0.0;
        vy = -810.0;
        y = 0.01;
        return true;
    }

    public void crouch() {
        if (!"running".equals(status)) return;
        if (y > 0.0) {
            vy = Math.max(400.0, vy);
        } else {
            duck = 0.72;
        }
    }

    public Rect box() {
        RunnerConfig.HeroDef h = getHeroDef();
        double height = duck > 0.0 ? 28.0 : h.height;
        return new Rect(185.0, GROUND - y - height, h.width, height);
    }

    public void spawn() {
        double pick = randomSource.nextDouble();
        String slot;
        if (distance > 900.0 && pick > 0.67) {
            slot = "aerial";
        } else if (pick < 0.5) {
            slot = "low";
        } else {
            slot = "tall";
        }
        RunnerConfig.ObstacleDef def = config.obstacleForSlot(slot);
        double yPos = "aerial".equals(slot) ? GROUND - 96.0 : GROUND - def.height;
        obstacles.add(new Obstacle(++sequence, slot, def.kind, W + 70.0, yPos, def.width, def.height));
    }

    public void step(double dt) {
        if (!"running".equals(status)) return;
        double remaining = Math.min(Math.max(dt, 0.0), 0.25);
        while (remaining > 0.0 && "running".equals(status)) {
            double s = Math.min(remaining, 1.0 / 120.0);
            remaining -= s;
            elapsed += s;
            speed = Math.min(760.0, 360.0 + distance * 0.012);
            distance += speed * s;
            duck = Math.max(0.0, duck - s);

            if (y > 0.0 || vy < 0.0) {
                vy += 2100.0 * s;
                y -= vy * s;
                if (y < 0.0) {
                    y = 0.0;
                    vy = 0.0;
                }
            }

            next -= s;
            if (next <= 0.0) {
                spawn();
                next = 1.28 + randomSource.nextDouble() * 0.72;
            }

            Rect player = box();
            for (Obstacle o : obstacles) {
                o.x -= speed * s;
                if (!o.passed && o.x + o.w < player.x) {
                    o.passed = true;
                    cleared++;
                }
                Rect oBox = new Rect(o.x + 5.0, o.y + 5.0, o.w - 10.0, o.h - 7.0);
                if (overlap(player, oBox)) {
                    status = "over";
                    break;
                }
            }

            Iterator<Obstacle> it = obstacles.iterator();
            while (it.hasNext()) {
                Obstacle o = it.next();
                if (o.x + o.w <= -60.0) it.remove();
            }
        }
    }

    public int getScore() {
        return (int) Math.floor(distance / 10.0);
    }
}
