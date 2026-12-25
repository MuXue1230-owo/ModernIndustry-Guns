package io.github.muxue1230.mig.api.weapon;

/**
 * 3-level zero-text malfunction types.
 * Never transmitted over the network to clients.
 */
public enum FaultType {
    NONE("none", FaultLevel.NONE),
    /** Level 1: Light strike / dud primer — cleared via tap-rack (R). */
    MISFIRE("misfire", FaultLevel.LEVEL_1),
    /** Level 2: Failure to feed — cleared via bolt lock/rack (Alt+R or rack step). */
    FAILURE_TO_FEED("failure_to_feed", FaultLevel.LEVEL_2),
    /** Level 2: Failure to eject / stovepipe — cleared via rack/eject. */
    STOVEPIPE("stovepipe", FaultLevel.LEVEL_2),
    /** Level 2: Failure to extract / broken casing — cleared via bolt lock/rack. */
    FTE("fte", FaultLevel.LEVEL_2),
    /** Level 2: Squib load / bore obstruction — cleared via rod/rack before firing next round. */
    SQUIB_LOAD("squib_load", FaultLevel.LEVEL_2),
    /** Level 3: Double feed — requires strict 4-step clearance (Alt+R -> G -> R -> G). */
    DOUBLE_FEED("double_feed", FaultLevel.LEVEL_3),
    /** Level 3: Overpressure chamber rupture — locks weapon pending gunsmith bench repair. */
    CHAMBER_RUPTURE("chamber_rupture", FaultLevel.LEVEL_3);

    private final String id;
    private final FaultLevel level;

    FaultType(String id, FaultLevel level) {
        this.id = id;
        this.level = level;
    }

    public String id() {
        return id;
    }

    public FaultLevel level() {
        return level;
    }

    public static FaultType fromString(String s) {
        for (FaultType t : values()) {
            if (t.id.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown FaultType: " + s);
    }
}
