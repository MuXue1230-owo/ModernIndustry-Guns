package io.github.muxue1230.mig.neoforge.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client configuration for stencil eye-relief vs optional PiP FBO scope rendering.
 */
public final class MigClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLE_PIP_SCOPE;
    public static final ModConfigSpec.IntValue PIP_RESOLUTION;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("optics");
        ENABLE_PIP_SCOPE = builder
                .comment("Enable optional Picture-in-Picture (PiP) FBO secondary scope pass (stencil eye-relief is default).")
                .define("enablePipScope", false);
        PIP_RESOLUTION = builder
                .comment("Square FBO resolution in pixels when PiP scope rendering is enabled.")
                .defineInRange("pipResolution", 256, 64, 1024);
        builder.pop();
        SPEC = builder.build();
    }

    private MigClientConfig() {}
}
