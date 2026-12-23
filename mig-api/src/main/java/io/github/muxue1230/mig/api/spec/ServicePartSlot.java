package io.github.muxue1230.mig.api.spec;

/**
 * Replaceable internal/wear service part slots serviced at the {@code mig:gunsmith_bench}.
 */
public enum ServicePartSlot {
    BARREL("barrel"),
    BOLT_CARRIER("bolt_carrier"),
    TRIGGER_GROUP("trigger_group"),
    RECOIL_SPRING("recoil_spring");

    private final String id;

    ServicePartSlot(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static ServicePartSlot fromString(String s) {
        for (ServicePartSlot slot : values()) {
            if (slot.id.equalsIgnoreCase(s) || slot.name().equalsIgnoreCase(s)) {
                return slot;
            }
        }
        throw new IllegalArgumentException("Unknown ServicePartSlot: " + s);
    }
}
