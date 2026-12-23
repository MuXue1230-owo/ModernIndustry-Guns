package io.github.muxue1230.mig.api.spec;

public enum TechTier {
    R1("r1", 1),
    R2("r2", 2),
    R3("r3", 3),
    R4("r4", 4);

    private final String id;
    private final int level;

    TechTier(String id, int level) {
        this.id = id;
        this.level = level;
    }

    public String id() {
        return id;
    }

    public int level() {
        return level;
    }

    public static TechTier fromString(String s) {
        for (TechTier t : values()) {
            if (t.id.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown TechTier: " + s);
    }
}
