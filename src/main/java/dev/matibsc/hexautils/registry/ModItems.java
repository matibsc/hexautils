package dev.matibsc.hexautils.registry;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.item.GuardianTikiSpawnEggItem;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.BucketItem;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public final class ModItems {
    public static final Item TIKI_WARRIOR_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "huevo_tiki_guerrero"),
            new SpawnEggItem(ModEntities.TIKI_WARRIOR, 0x34472B, 0xA25E36, new Item.Settings()));
    public static final Item IRON_TIKI_WARRIOR_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "huevo_tiki_guerrero_de_hierro"),
            new SpawnEggItem(ModEntities.IRON_TIKI_WARRIOR, 0x34472B, 0xBDBDBD, new Item.Settings()));
    public static final Item LIMBO_TITAN_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "limbo_titan_spawn_egg"),
            new SpawnEggItem(ModEntities.LIMBO_TITAN, 0x241B27, 0xFF7417, new Item.Settings()));
    public static final Item GUARDIAN_TIKI_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "guardian_tiki_spawn_egg"), new GuardianTikiSpawnEggItem());
    public static final Item GRIM_REAPER_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "grim_reaper_spawn_egg"),
            new SpawnEggItem(ModEntities.GRIM_REAPER, 0x15121B, 0x554260, new Item.Settings()));
    public static final Item SMALL_GRIM_REAPER_SPAWN_EGG = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "small_grim_reaper_spawn_egg"),
            new SpawnEggItem(ModEntities.SMALL_GRIM_REAPER, 0x211B27, 0x7B598F, new Item.Settings()));
    public static final Item LIMBO_WATER_BUCKET = Registry.register(Registries.ITEM,
            Identifier.of(HexaUtils.MOD_ID, "limbo_water_bucket"),
            new BucketItem(ModFluids.LIMBO_WATER, new Item.Settings().recipeRemainder(Items.BUCKET).maxCount(1)));
    public static final ItemGroup MAIN_GROUP = Registry.register(Registries.ITEM_GROUP,
            Identifier.of(HexaUtils.MOD_ID, "main"), FabricItemGroup.builder()
                    .displayName(Text.translatable("itemGroup.hexautils.main"))
                    .icon(() -> new ItemStack(GUARDIAN_TIKI_SPAWN_EGG))
                    .entries((context, entries) -> {
                        entries.add(GUARDIAN_TIKI_SPAWN_EGG);
                        entries.add(TIKI_WARRIOR_SPAWN_EGG);
                        entries.add(IRON_TIKI_WARRIOR_SPAWN_EGG);
                        entries.add(GRIM_REAPER_SPAWN_EGG);
                        entries.add(SMALL_GRIM_REAPER_SPAWN_EGG);
                        entries.add(LIMBO_TITAN_SPAWN_EGG);
                        entries.add(LIMBO_WATER_BUCKET);
                        entries.add(dev.matibsc.hexautils.resurrection.ResurrectionBlocks.CAMPFIRE_ITEM);
                    }).build());

    private ModItems() {}
    public static void initialize() {}
}
