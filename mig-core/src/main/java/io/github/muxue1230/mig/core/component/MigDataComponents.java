package io.github.muxue1230.mig.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * DataComponentType lookup keys, Codecs/StreamCodecs, and safe readers for MI Core & MIG components.
 */
public final class MigDataComponents {
    // MI Core component IDs
    public static final ResourceLocation MI_TEMPERATURE = ResourceLocation.fromNamespaceAndPath("mi", "temperature");
    public static final ResourceLocation MI_WORKMANSHIP = ResourceLocation.fromNamespaceAndPath("mi", "workmanship");
    public static final ResourceLocation MI_HEAT_TREATMENT = ResourceLocation.fromNamespaceAndPath("mi", "heat_treatment");
    public static final ResourceLocation MI_PURITY = ResourceLocation.fromNamespaceAndPath("mi", "purity");
    public static final ResourceLocation MI_RESEARCH_TOPIC = ResourceLocation.fromNamespaceAndPath("mi", "research_topic");
    public static final ResourceLocation MI_SERVICE_PART = ResourceLocation.fromNamespaceAndPath("mi", "service_part");
    public static final ResourceLocation MI_SERVICE_STATE = ResourceLocation.fromNamespaceAndPath("mi", "service_state");

    // MIG component IDs
    public static final ResourceLocation MIG_WEAPON_STATE = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "weapon_state");
    public static final ResourceLocation MIG_HIDDEN_FAULTS = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "hidden_faults");
    public static final ResourceLocation MIG_MAGAZINE_STATE = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "magazine_state");
    public static final ResourceLocation MIG_ATTACHMENTS = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "attachments");
    public static final ResourceLocation MIG_OPTIC_STATE = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "optic_state");
    public static final ResourceLocation MIG_ARMOR_PLATE = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "armor_plate");
    public static final ResourceLocation MIG_SERVICE_PARTS = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "service_parts");
    public static final ResourceLocation MIG_PART_WEAR = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "part_wear");

    // Enum codecs
    public static final Codec<WeaponFsmState> FSM_STATE_CODEC = Codec.STRING.xmap(
            s -> WeaponFsmState.valueOf(s.toUpperCase()),
            s -> s.name().toLowerCase()
    );
    public static final Codec<FireMode> FIRE_MODE_CODEC = Codec.STRING.xmap(FireMode::fromString, FireMode::id);
    public static final Codec<FaultType> FAULT_TYPE_CODEC = Codec.STRING.xmap(FaultType::fromString, FaultType::id);
    public static final Codec<AttachmentSlot> ATTACHMENT_SLOT_CODEC = Codec.STRING.xmap(AttachmentSlot::fromString, AttachmentSlot::id);
    public static final Codec<ServicePartSlot> SERVICE_PART_SLOT_CODEC = Codec.STRING.xmap(ServicePartSlot::fromString, ServicePartSlot::id);

    // Persistent codecs
    public static final Codec<WeaponStateData> WEAPON_STATE_CODEC = RecordCodecBuilder.create(i -> i.group(
            FSM_STATE_CODEC.fieldOf("fsm_state").forGetter(WeaponStateData::fsmState),
            FIRE_MODE_CODEC.fieldOf("fire_mode").forGetter(WeaponStateData::fireMode),
            ResourceLocation.CODEC.optionalFieldOf("chambered_ammo").forGetter(s -> Optional.ofNullable(s.chamberedAmmoId())),
            Codec.INT.optionalFieldOf("barrel_temp", MigConstants.AMBIENT_TEMP_01K).forGetter(WeaponStateData::barrelTemp01K),
            Codec.INT.optionalFieldOf("barrel_wear", 0).forGetter(WeaponStateData::barrelWearBp),
            Codec.INT.optionalFieldOf("fouling", 0).forGetter(WeaponStateData::foulingBp),
            Codec.BOOL.optionalFieldOf("bolt_locked", false).forGetter(WeaponStateData::boltLocked),
            Codec.INT.optionalFieldOf("state_timer", 0).forGetter(WeaponStateData::stateTimerTicks),
            Codec.INT.optionalFieldOf("cook_off_ticks", 0).forGetter(WeaponStateData::cookOffTicks),
            FAULT_TYPE_CODEC.optionalFieldOf("fault_tag", FaultType.NONE).forGetter(WeaponStateData::diagnosticFaultTag),
            Codec.INT.optionalFieldOf("burst_remaining", 0).forGetter(WeaponStateData::burstRemaining),
            Codec.INT.optionalFieldOf("cycle_debt_mticks", 0).forGetter(WeaponStateData::cycleDebtMticks)
    ).apply(i, (fsm, mode, chambered, temp, wear, fouling, bolt, timer, cookOff, fault, burst, debt) ->
            new WeaponStateData(fsm, mode, chambered.orElse(null), temp, wear, fouling, bolt, timer, cookOff, fault, burst, debt)));

    /**
     * Network StreamCodec for {@code mig:weapon_state}: strictly strips {@code diagnosticFaultTag} to {@link FaultType#NONE}
     * and {@code cookOffTicks} to {@code 0} during serialization so hidden faults are never transmitted.
     */
    public static final StreamCodec<ByteBuf, WeaponStateData> WEAPON_STATE_STREAM_CODEC = new StreamCodec<>() {
        private static final StreamCodec<ByteBuf, WeaponFsmState> FSM_STREAM =
                ByteBufCodecs.idMapper(idx -> WeaponFsmState.values()[idx], WeaponFsmState::ordinal);
        private static final StreamCodec<ByteBuf, FireMode> MODE_STREAM =
                ByteBufCodecs.idMapper(idx -> FireMode.values()[idx], FireMode::ordinal);
        private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> OPT_RL_STREAM =
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC);

        @Override
        public WeaponStateData decode(ByteBuf buf) {
            WeaponFsmState fsm = FSM_STREAM.decode(buf);
            FireMode mode = MODE_STREAM.decode(buf);
            ResourceLocation chambered = OPT_RL_STREAM.decode(buf).orElse(null);
            int temp = ByteBufCodecs.VAR_INT.decode(buf);
            int wear = ByteBufCodecs.VAR_INT.decode(buf);
            int fouling = ByteBufCodecs.VAR_INT.decode(buf);
            boolean bolt = ByteBufCodecs.BOOL.decode(buf);
            int timer = ByteBufCodecs.VAR_INT.decode(buf);
            return new WeaponStateData(fsm, mode, chambered, temp, wear, fouling, bolt, timer, 0, FaultType.NONE);
        }

        @Override
        public void encode(ByteBuf buf, WeaponStateData value) {
            WeaponStateData clean = value.sanitizedForSync();
            FSM_STREAM.encode(buf, clean.fsmState());
            MODE_STREAM.encode(buf, clean.fireMode());
            OPT_RL_STREAM.encode(buf, Optional.ofNullable(clean.chamberedAmmoId()));
            ByteBufCodecs.VAR_INT.encode(buf, clean.barrelTemp01K());
            ByteBufCodecs.VAR_INT.encode(buf, clean.barrelWearBp());
            ByteBufCodecs.VAR_INT.encode(buf, clean.foulingBp());
            ByteBufCodecs.BOOL.encode(buf, clean.boltLocked());
            ByteBufCodecs.VAR_INT.encode(buf, clean.stateTimerTicks());
        }
    };

    /**
     * Server-only persistence Codec for {@code mig:hidden_faults} (no StreamCodec here;
     * {@code MigRegistriesNeo} registers an explicit zero-byte redacting StreamCodec on the wire).
     */
    public static final Codec<HiddenFaultData> HIDDEN_FAULT_CODEC = RecordCodecBuilder.create(i -> i.group(
            FAULT_TYPE_CODEC.fieldOf("fault_type").forGetter(HiddenFaultData::faultType),
            Codec.INT.optionalFieldOf("clearance_mask", 0).forGetter(HiddenFaultData::clearanceMask),
            Codec.LONG.optionalFieldOf("origin_tick", 0L).forGetter(HiddenFaultData::originTick)
    ).apply(i, HiddenFaultData::new));

    public static final Codec<MagazineStateData> MAGAZINE_STATE_CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("caliber").forGetter(MagazineStateData::caliberId),
            Codec.INT.fieldOf("capacity").forGetter(MagazineStateData::capacity),
            ResourceLocation.CODEC.listOf().optionalFieldOf("rounds", List.of()).forGetter(MagazineStateData::rounds)
    ).apply(i, MagazineStateData::new));

    public static final StreamCodec<ByteBuf, MagazineStateData> MAGAZINE_STATE_STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, MagazineStateData::caliberId,
            ByteBufCodecs.VAR_INT, MagazineStateData::capacity,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), MagazineStateData::rounds,
            MagazineStateData::new
    );

    public static final Codec<AttachmentsData.PartMeta> PART_META_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("wear_bp", 0).forGetter(AttachmentsData.PartMeta::wearBp),
            Codec.INT.optionalFieldOf("workmanship", MigConstants.DEFAULT_WORKMANSHIP).forGetter(AttachmentsData.PartMeta::workmanship),
            Codec.INT.optionalFieldOf("heat_treatment", MigConstants.DEFAULT_HEAT_TREATMENT).forGetter(AttachmentsData.PartMeta::heatTreatment),
            Codec.INT.optionalFieldOf("temperature_01k", MigConstants.AMBIENT_TEMP_01K).forGetter(AttachmentsData.PartMeta::temperature01K)
    ).apply(i, AttachmentsData.PartMeta::new));

    public static final StreamCodec<ByteBuf, AttachmentsData.PartMeta> PART_META_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AttachmentsData.PartMeta::wearBp,
            ByteBufCodecs.VAR_INT, AttachmentsData.PartMeta::workmanship,
            ByteBufCodecs.VAR_INT, AttachmentsData.PartMeta::heatTreatment,
            ByteBufCodecs.VAR_INT, AttachmentsData.PartMeta::temperature01K,
            AttachmentsData.PartMeta::new
    );

    public static final Codec<AttachmentsData> ATTACHMENTS_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(ATTACHMENT_SLOT_CODEC, ResourceLocation.CODEC).optionalFieldOf("parts", Map.of()).forGetter(AttachmentsData::attachedParts),
            Codec.BOOL.optionalFieldOf("tac_active", false).forGetter(AttachmentsData::tacticalDeviceActive),
            Codec.unboundedMap(ATTACHMENT_SLOT_CODEC, PART_META_CODEC).optionalFieldOf("meta", Map.of()).forGetter(AttachmentsData::partMeta)
    ).apply(i, AttachmentsData::new));

    public static final StreamCodec<ByteBuf, AttachmentsData> ATTACHMENTS_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(
                    size -> new EnumMap<AttachmentSlot, ResourceLocation>(AttachmentSlot.class),
                    ByteBufCodecs.idMapper(idx -> AttachmentSlot.values()[idx], AttachmentSlot::ordinal),
                    ResourceLocation.STREAM_CODEC
            ), AttachmentsData::attachedParts,
            ByteBufCodecs.BOOL, AttachmentsData::tacticalDeviceActive,
            ByteBufCodecs.map(
                    size -> new EnumMap<AttachmentSlot, AttachmentsData.PartMeta>(AttachmentSlot.class),
                    ByteBufCodecs.idMapper(idx -> AttachmentSlot.values()[idx], AttachmentSlot::ordinal),
                    PART_META_STREAM_CODEC
            ), AttachmentsData::partMeta,
            AttachmentsData::new
    );

    public static final Codec<InstalledServicePart> INSTALLED_SERVICE_PART_CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("part_id").forGetter(InstalledServicePart::partId),
            Codec.INT.optionalFieldOf("wear_bp", 0).forGetter(InstalledServicePart::wearBp),
            Codec.INT.optionalFieldOf("workmanship", MigConstants.DEFAULT_WORKMANSHIP).forGetter(InstalledServicePart::workmanship),
            Codec.INT.optionalFieldOf("heat_treatment", MigConstants.DEFAULT_HEAT_TREATMENT).forGetter(InstalledServicePart::heatTreatment),
            Codec.INT.optionalFieldOf("temperature_01k", MigConstants.AMBIENT_TEMP_01K).forGetter(InstalledServicePart::temperature01K)
    ).apply(i, InstalledServicePart::new));

    public static final StreamCodec<ByteBuf, InstalledServicePart> INSTALLED_SERVICE_PART_STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, InstalledServicePart::partId,
            ByteBufCodecs.VAR_INT, InstalledServicePart::wearBp,
            ByteBufCodecs.VAR_INT, InstalledServicePart::workmanship,
            ByteBufCodecs.VAR_INT, InstalledServicePart::heatTreatment,
            ByteBufCodecs.VAR_INT, InstalledServicePart::temperature01K,
            InstalledServicePart::new
    );

    public static final Codec<ServicePartsData> SERVICE_PARTS_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(SERVICE_PART_SLOT_CODEC, INSTALLED_SERVICE_PART_CODEC).optionalFieldOf("parts", Map.of()).forGetter(ServicePartsData::parts)
    ).apply(i, ServicePartsData::new));

    public static final StreamCodec<ByteBuf, ServicePartsData> SERVICE_PARTS_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(
                    size -> new EnumMap<ServicePartSlot, InstalledServicePart>(ServicePartSlot.class),
                    ByteBufCodecs.idMapper(idx -> ServicePartSlot.values()[idx], ServicePartSlot::ordinal),
                    INSTALLED_SERVICE_PART_STREAM_CODEC
            ), ServicePartsData::parts,
            ServicePartsData::new
    );

    public static final Codec<Integer> PART_WEAR_CODEC = Codec.INT;
    public static final StreamCodec<ByteBuf, Integer> PART_WEAR_STREAM_CODEC = ByteBufCodecs.VAR_INT;

    public static final Codec<OpticStateData> OPTIC_STATE_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("zoom_index", 0).forGetter(OpticStateData::zoomIndex),
            Codec.INT.optionalFieldOf("zero_distance_m", 100).forGetter(OpticStateData::zeroDistanceM),
            Codec.INT.optionalFieldOf("brightness", 5).forGetter(OpticStateData::reticleBrightness),
            Codec.BOOL.optionalFieldOf("thermal", false).forGetter(OpticStateData::thermalActive)
    ).apply(i, OpticStateData::new));

    public static final StreamCodec<ByteBuf, OpticStateData> OPTIC_STATE_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpticStateData::zoomIndex,
            ByteBufCodecs.VAR_INT, OpticStateData::zeroDistanceM,
            ByteBufCodecs.VAR_INT, OpticStateData::reticleBrightness,
            ByteBufCodecs.BOOL, OpticStateData::thermalActive,
            OpticStateData::new
    );

    public static final Codec<ArmorPlateData> ARMOR_PLATE_CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("plate_id").forGetter(ArmorPlateData::plateId),
            Codec.INT.fieldOf("integrity_bp").forGetter(ArmorPlateData::integrityBp)
    ).apply(i, ArmorPlateData::new));

    public static final StreamCodec<ByteBuf, ArmorPlateData> ARMOR_PLATE_STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, ArmorPlateData::plateId,
            ByteBufCodecs.VAR_INT, ArmorPlateData::integrityBp,
            ArmorPlateData::new
    );

    private MigDataComponents() {}

    @SuppressWarnings("unchecked")
    public static <T> Optional<DataComponentType<T>> lookup(ResourceLocation id) {
        return MigPlatform.registries().findDataComponentType(id).map(t -> (DataComponentType<T>) t);
    }

    public static int readTemperature(ItemStack stack) {
        Optional<DataComponentType<Integer>> type = lookup(MI_TEMPERATURE);
        if (type.isEmpty()) return MigConstants.AMBIENT_TEMP_01K;
        Integer val = stack.get(type.get());
        return val != null ? val : MigConstants.AMBIENT_TEMP_01K;
    }

    public static int readWorkmanship(ItemStack stack) {
        Optional<DataComponentType<Integer>> type = lookup(MI_WORKMANSHIP);
        if (type.isEmpty()) return MigConstants.DEFAULT_WORKMANSHIP;
        Integer val = stack.get(type.get());
        return val != null ? Math.max(0, Math.min(MigConstants.MAX_WORKMANSHIP, val)) : MigConstants.DEFAULT_WORKMANSHIP;
    }

    public static int readHeatTreatment(ItemStack stack) {
        Optional<DataComponentType<Integer>> type = lookup(MI_HEAT_TREATMENT);
        if (type.isEmpty()) return MigConstants.DEFAULT_HEAT_TREATMENT;
        Integer val = stack.get(type.get());
        return val != null ? Math.max(0, Math.min(MigConstants.MAX_HEAT_TREATMENT, val)) : MigConstants.DEFAULT_HEAT_TREATMENT;
    }

    public static PurityGrade readPurity(ItemStack stack) {
        Optional<DataComponentType<PurityGrade>> type = lookup(MI_PURITY);
        if (type.isEmpty()) return PurityGrade.INDUSTRIAL;
        PurityGrade val = stack.get(type.get());
        return val != null ? val : PurityGrade.INDUSTRIAL;
    }

    public static @Nullable ResourceLocation readResearchTopic(ItemStack stack) {
        Optional<DataComponentType<ResourceLocation>> type = lookup(MI_RESEARCH_TOPIC);
        return type.map(stack::get).orElse(null);
    }
}
