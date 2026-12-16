package dev.matibsc.hexautils.registry;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.entity.GiantAnvilEntity;
import dev.matibsc.hexautils.entity.TikiKingEntity;
import dev.matibsc.hexautils.entity.GrimReaperEntity;
import dev.matibsc.hexautils.entity.SmallGrimReaperEntity;
import dev.matibsc.hexautils.entity.TikiWarriorEntity;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.config.GuardianTikiConfig;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModEntities {
    public static final EntityType<TikiWarriorEntity> TIKI_WARRIOR = warriorType("tiki_guerrero");
    public static final EntityType<TikiWarriorEntity> IRON_TIKI_WARRIOR = warriorType("tiki_guerrero_de_hierro");
    public static final EntityType<LimboTitanEntity> LIMBO_TITAN = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(HexaUtils.MOD_ID, "limbo_titan"),
            EntityType.Builder.create(LimboTitanEntity::new, SpawnGroup.MONSTER)
                    .dimensions(LimboTitanEntity.WIDTH, LimboTitanEntity.HEIGHT)
                    .maxTrackingRange(9).trackingTickInterval(1).build("hexautils:limbo_titan"));
    public static final EntityType<GrimReaperEntity> GRIM_REAPER = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(HexaUtils.MOD_ID, "grim_reaper"),
            EntityType.Builder.create(GrimReaperEntity::new, SpawnGroup.MONSTER)
                    .dimensions(GrimReaperEntity.WIDTH, GrimReaperEntity.HEIGHT)
                    .maxTrackingRange(8).trackingTickInterval(2).build("hexautils:grim_reaper"));
    public static final EntityType<SmallGrimReaperEntity> SMALL_GRIM_REAPER = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(HexaUtils.MOD_ID, "small_grim_reaper"),
            EntityType.Builder.create(SmallGrimReaperEntity::new, SpawnGroup.MONSTER)
                    .dimensions(SmallGrimReaperEntity.WIDTH, SmallGrimReaperEntity.HEIGHT)
                    .maxTrackingRange(8).trackingTickInterval(2).build("hexautils:small_grim_reaper"));
    public static final EntityType<GiantAnvilEntity> GIANT_ANVIL = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(HexaUtils.MOD_ID,"giant_anvil"),EntityType.Builder.create(GiantAnvilEntity::new,SpawnGroup.MISC)
                    .dimensions(20.16f,11.52f).maxTrackingRange(32).trackingTickInterval(2).build("hexautils:giant_anvil"));
    public static final EntityType<TikiKingEntity> TIKI_KING = kingType("tiki_king");
    // Existing worlds retain the actor's UUID and owner when their old cat ID loads as the new king.
    public static final EntityType<TikiKingEntity> LEGACY_TIKI_KING = kingType("tiki_king_placeholder");
    public static final EntityType<GuardianTikiEntity> GUARDIAN_TIKI = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(HexaUtils.MOD_ID, "guardian_tiki"),
            EntityType.Builder.create(GuardianTikiEntity::new, SpawnGroup.MONSTER)
                    // Vanilla expresses this range in chunks: round upward so all 50 blocks are covered.
                    .dimensions(2.8f, 5.5f)
                    .maxTrackingRange((GuardianTikiConfig.get().entityTrackingRange + 15) / 16)
                    .trackingTickInterval(1)
                    .build("hexautils:guardian_tiki"));

    private ModEntities() {}
    private static EntityType<TikiWarriorEntity> warriorType(String path) {
        return Registry.register(Registries.ENTITY_TYPE, Identifier.of(HexaUtils.MOD_ID, path),
                EntityType.Builder.create(TikiWarriorEntity::new, SpawnGroup.MONSTER)
                        .dimensions(TikiWarriorEntity.WIDTH, TikiWarriorEntity.HEIGHT)
                        .maxTrackingRange(8).trackingTickInterval(2).build("hexautils:" + path));
    }
    private static EntityType<TikiKingEntity> kingType(String path) {
        return Registry.register(Registries.ENTITY_TYPE, Identifier.of(HexaUtils.MOD_ID, path),
                EntityType.Builder.create(TikiKingEntity::new, SpawnGroup.CREATURE)
                        .dimensions(TikiKingEntity.WIDTH, TikiKingEntity.HEIGHT).maxTrackingRange(8).trackingTickInterval(1).build("hexautils:" + path));
    }
    public static void initialize() {
        FabricDefaultAttributeRegistry.register(TIKI_WARRIOR, TikiWarriorEntity.createAttributes(false));
        FabricDefaultAttributeRegistry.register(IRON_TIKI_WARRIOR, TikiWarriorEntity.createAttributes(true));
        FabricDefaultAttributeRegistry.register(LIMBO_TITAN, LimboTitanEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(GRIM_REAPER, GrimReaperEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(SMALL_GRIM_REAPER, SmallGrimReaperEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(GUARDIAN_TIKI, GuardianTikiEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(TIKI_KING, TikiKingEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(LEGACY_TIKI_KING, TikiKingEntity.createAttributes());
    }
}
