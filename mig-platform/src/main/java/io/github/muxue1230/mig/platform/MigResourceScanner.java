package io.github.muxue1230.mig.platform;

import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * Loader-agnostic startup resource scanner for {@code data/<ns>/<subPath>/*.json} files.
 */
public interface MigResourceScanner {
    MigResourceScanner EMPTY = subPath -> Map.of();

    /**
     * Scans startup mod data under {@code data/mig/<subPath>} (e.g. {@code "mi/engineering"}).
     *
     * @param subPath relative path under {@code data/<namespace>/}
     * @return map of resource ID to raw UTF-8 JSON contents
     */
    Map<ResourceLocation, String> scanModData(String subPath) throws IOException;

    @FunctionalInterface
    interface StreamSupplier {
        InputStream open() throws IOException;
    }
}
