package io.github.muxue1230.mig.api.spec;

public enum FireMode {
    SAFE("safe"),
    SEMI("semi"),
    AUTO("auto"),
    PUMP("pump"),
    BOLT("bolt"),
    BURST("burst");

    private final String id;

    FireMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static FireMode fromString(String s) {
        for (FireMode m : values()) {
            if (m.id.equalsIgnoreCase(s) || m.name().equalsIgnoreCase(s)) {
                return m;
            }
        }
        throw new IllegalArgumentException("Unknown FireMode: " + s);
    }
}
