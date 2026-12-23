package io.github.muxue1230.mig.api.weapon;

public enum FaultLevel {
    NONE(0),
    LEVEL_1(1),
    LEVEL_2(2),
    LEVEL_3(3);

    private final int level;

    FaultLevel(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }
}
