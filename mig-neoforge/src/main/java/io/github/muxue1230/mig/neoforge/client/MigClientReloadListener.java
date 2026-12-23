package io.github.muxue1230.mig.neoforge.client;

import io.github.muxue1230.mig.pose.timeline.PoseTrackLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client resource reload listener loading {@code assets/<ns>/mig/pose/*.json} into {@link PoseTrackLoader}.
 */
public final class MigClientReloadListener extends SimplePreparableReloadListener<PoseTrackLoader.Snapshot> {
    private static final Logger LOGGER = LoggerFactory.getLogger(MigClientReloadListener.class);

    @Override
    protected PoseTrackLoader.Snapshot prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, String> raw = new LinkedHashMap<>();
        String folder = "mig/pose";
        String prefix = folder + "/";
        Map<ResourceLocation, Resource> found = manager.listResources(folder, rl -> rl.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
            ResourceLocation rawId = entry.getKey();
            String path = rawId.getPath();
            String rel = path.startsWith(prefix) ? path.substring(prefix.length()) : path;
            if (rel.endsWith(".json")) {
                rel = rel.substring(0, rel.length() - 5);
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(rawId.getNamespace(), rel);
            try (InputStream in = entry.getValue().open()) {
                raw.put(id, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                LOGGER.warn("[mig] Failed to read pose asset {}: {}", rawId, e.toString());
            }
        }
        return PoseTrackLoader.parseAll(raw);
    }

    @Override
    protected void apply(PoseTrackLoader.Snapshot prepared, ResourceManager manager, ProfilerFiller profiler) {
        PoseTrackLoader.applySnapshot(prepared);
        LOGGER.info("[mig] Reloaded {} client pose timelines", prepared.size());
    }
}
