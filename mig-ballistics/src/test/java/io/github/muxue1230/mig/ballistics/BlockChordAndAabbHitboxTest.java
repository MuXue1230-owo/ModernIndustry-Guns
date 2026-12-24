package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for oblique block chords (no double obliquity) and AABB-based mob hitboxes. */
class BlockChordAndAabbHitboxTest {

    @Test
    void blockResistanceUsesChordLengthExactlyOnce() {
        BlockBallisticsSpec wall = new BlockBallisticsSpec(
                ResourceLocation.fromNamespaceAndPath("minecraft", "stone"), false, 10_000, 85, false, 0);
        // Steep 60 deg incidence, chord already 2 m for a 1 m block: armor must be exactly 2x, not 4x.
        TerminalBallistics.BlockImpactResult r = TerminalBallistics.evaluateBlockImpact(
                wall, 2_000_000, 104_720, 800_000, 30_000, 9_999);
        assertEquals(20_000L, r.effectiveArmorUm());
    }

    @Test
    void aabbHitboxCoversTallMobsAndSplitsZones() {
        // 2.9 m tall, 0.6 m wide (enderman-like)
        SegmentedHitbox.BoxUm bb = new SegmentedHitbox.BoxUm(-300_000, 0, -300_000, 300_000, 2_900_000, 300_000);
        SegmentedHitbox.BipedHitbox hb = SegmentedHitbox.BipedHitbox.forAabb(bb);
        var head = hb.intersect(-2_000_000, 2_700_000, 0, 2_000_000, 2_700_000, 0);
        assertTrue(head.isPresent());
        assertEquals(SegmentedHitbox.BodyZone.HEAD, head.get().zone());
        var torso = hb.intersect(-2_000_000, 1_700_000, 0, 2_000_000, 1_700_000, 0);
        assertEquals(SegmentedHitbox.BodyZone.TORSO, torso.orElseThrow().zone());
        // Above the real bounding box (where a fixed 1.8 m biped would never matter) must miss.
        assertTrue(hb.intersect(-2_000_000, 3_300_000, 0, 2_000_000, 3_300_000, 0).isEmpty());
    }
}
