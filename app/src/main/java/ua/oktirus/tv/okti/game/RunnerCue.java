package ua.oktirus.tv.okti.game;

public enum RunnerCue {
    START("start"),
    JUMP("jump"),
    SLIDE("slide"),
    HIT("hit"),
    POINT("point"),
    HERO("hero");

    public final String assetName;

    RunnerCue(String assetName) {
        this.assetName = assetName;
    }
}
