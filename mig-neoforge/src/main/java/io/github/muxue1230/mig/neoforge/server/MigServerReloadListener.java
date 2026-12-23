package io.github.muxue1230.mig.neoforge.server;

import io.github.muxue1230.mig.core.data.MigDatapackReloaders;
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
 * Reloads {@code data/<ns>/mig/{caliber,ammo,part,weapon,armor_plate,block_ballistics}/*.json}
 * into {@link MigDatapackReloaders}.
 */
public final class MigServerReloadListener extends SimplePreparableReloadListener<MigDatapackReloaders.RegistrySnapshot> {
    private static final Logger LOGGER = LoggerFactory.getLogger(MigServerReloadListener.class);

    @Override
    protected MigDatapackReloaders.RegistrySnapshot prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, String> calibers = readFolder(manager, "mig/caliber");
        Map<ResourceLocation, String> ammos = readFolder(manager, "mig/ammo");
        Map<ResourceLocation, String> parts = readFolder(manager, "mig/part");
        Map<ResourceLocation, String> weapons = readFolder(manager, "mig/weapon");
        Map<ResourceLocation, String> plates = readFolder(manager, "mig/armor_plate");
        Map<ResourceLocation, String> blocks = readFolder(manager, "mig/block_ballistics");
        return MigDatapackReloaders.parseAll(calibers, ammos, parts, weapons, plates, blocks);
    }

    @Override
    protected void apply(MigDatapackReloaders.RegistrySnapshot snapshot, ResourceManager manager, ProfilerFiller profiler) {
        MigDatapackReloaders.updateSnapshot(snapshot);
        LOGGER.info("[mig] Reloaded datapack specs: {} calibers, {} ammos, {} parts, {} optics, {} weapons, {} plates, {} block ballistics",
                snapshot.calibers().size(), snapshot.ammos().size(), snapshot.parts().size(),
                snapshot.optics().size(), snapshot.weapons().size(), snapshot.armorPlates().size(),
                snapshot.blockBallistics().size());
    }

    private static Map<ResourceLocation, String> readFolder(ResourceManager manager, String folder) {
        Map<ResourceLocation, String> out = new LinkedHashMap<>();
        Map<ResourceLocation, Resource> found = manager.listResources(folder, rl -> rl.getPath().endsWith(".json"));
        String prefix = folder + "/";
        for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
            ResourceLocation rawId = entry.getKey();
            String path = rawId.getPath();
            String rel = path.startsWith(prefix) ? path.substring(prefix.length()) : path;
            if (rel.endsWith(".json")) {
                rel = rel.substring(0, rel.length() - 5);
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(rawId.getNamespace(), rel);
            try (InputStream in = entry.getValue().open()) {
                out.put(id, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                LOGGER.warn("[mig] Failed to read datapack file {}: {}", rawId, e.toString());
            }
        }
        return out;
    }
}
