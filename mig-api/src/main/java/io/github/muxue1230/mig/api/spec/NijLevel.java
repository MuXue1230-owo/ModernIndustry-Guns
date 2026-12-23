package io.github.muxue1230.mig.api.spec;

public enum NijLevel {
    IIA("iia"),
    IIIA("iiia"),
    III("iii"),
    IV("iv");

    private final String id;

    NijLevel(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static NijLevel fromString(String s) {
        for (NijLevel lvl : values()) {
            if (lvl.id.equalsIgnoreCase(s) || lvl.name().equalsIgnoreCase(s)) {
                return lvl;
            }
        }
        throw new IllegalArgumentException("Unknown NijLevel: " + s);
    }
}
