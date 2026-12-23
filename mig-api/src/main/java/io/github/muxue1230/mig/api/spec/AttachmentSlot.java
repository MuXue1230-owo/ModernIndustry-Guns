package io.github.muxue1230.mig.api.spec;

public enum AttachmentSlot {
    OPTIC("optic"),
    MUZZLE("muzzle"),
    UNDERBARREL("underbarrel"),
    MAGAZINE("magazine"),
    STOCK("stock"),
    RAIL_ADAPTER("rail_adapter");

    private final String id;

    AttachmentSlot(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static AttachmentSlot fromString(String s) {
        for (AttachmentSlot slot : values()) {
            if (slot.id.equalsIgnoreCase(s) || slot.name().equalsIgnoreCase(s)) {
                return slot;
            }
        }
        throw new IllegalArgumentException("Unknown AttachmentSlot: " + s);
    }
}
