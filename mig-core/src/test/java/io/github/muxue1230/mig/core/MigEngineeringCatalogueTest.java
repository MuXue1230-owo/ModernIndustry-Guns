package io.github.muxue1230.mig.core;

import io.github.muxue1230.mig.core.data.MigEngineeringCatalogue;
import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MigEngineeringCatalogueTest {
    @Test
    void parsesFullEntriesAndMaterialOverrides() {
        String json = """
                {
                  "barrel_steel": {
                    "family": "METAL",
                    "density": 7850,
                    "solidus_c": 1450,
                    "boiling_c": 2860,
                    "specific_heat": 470,
                    "hardness": 7,
                    "conductivity": 35,
                    "strength_mpa": 740,
                    "toughness": 70,
                    "thermal_w_mk": 35.0,
                    "items": ["barrel_556_std", "mig:weapon_m4a1"]
                  },
                  "match_barrel_override": {
                    "material": "mi:alloy_steel",
                    "strength_mpa": 920,
                    "toughness": 78,
                    "thermal_w_mk": 38.5,
                    "items": ["barrel_762_match"]
                  }
                }
                """;

        MigEngineeringCatalogue.Snapshot snap = MigEngineeringCatalogue.parseJsonFiles(
                Map.of(ResourceLocation.fromNamespaceAndPath("mig", "weapons.json"), json)
        );

        ResourceLocation barrel556 = ResourceLocation.fromNamespaceAndPath("mig", "barrel_556_std");
        ResourceLocation m4a1 = ResourceLocation.fromNamespaceAndPath("mig", "weapon_m4a1");
        ResourceLocation match762 = ResourceLocation.fromNamespaceAndPath("mig", "barrel_762_match");

        assertTrue(snap.hasItemBinding(barrel556));
        assertTrue(snap.hasItemBinding(m4a1));
        assertTrue(snap.hasItemBinding(match762));

        MigMaterialSheet s1 = snap.sheetForItem(barrel556).orElseThrow();
        assertEquals(740, s1.strengthMpa());
        assertEquals(35_000, s1.thermalMilli());

        MigMaterialSheet s2 = snap.sheetForItem(match762).orElseThrow();
        assertEquals(920, s2.strengthMpa());
        assertEquals(38_500, s2.thermalMilli());

        MigMaterialSheet eff = snap.effectiveForItem(barrel556, 6, 1);
        assertNotNull(eff);
        assertEquals(9, eff.hardness());
    }
}
