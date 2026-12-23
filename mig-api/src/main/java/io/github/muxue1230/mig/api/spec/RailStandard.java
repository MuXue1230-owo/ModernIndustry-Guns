package io.github.muxue1230.mig.api.spec;

public enum RailStandard {
    NONE("none"),
    MIL_STD_1913("mil_std_1913"),
    SLOT_RAIL("slot_rail"),
    DOVETAIL("dovetail");

    private final String id;

    RailStandard(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static RailStandard fromString(String s) {
        String norm = s.trim().toLowerCase().replace('-', '_');
        for (RailStandard r : values()) {
            if (r.id.equals(norm) || r.name().equalsIgnoreCase(norm)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Unknown RailStandard: " + s);
    }
}
