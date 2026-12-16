package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.registry.ModItems;
import dev.matibsc.hexautils.resurrection.ResurrectionBlocks;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireBlock;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireBlockEntity;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireInteraction;
import dev.matibsc.hexautils.resurrection.ResurrectionAnimationSampler;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.math.value.Constant;
import java.util.List;

public final class ResurrectionCampfireGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void onlyOriginalResurrectionCutleryPaysForTheRevival(TestContext context) {
        for (Identifier id : new Identifier[]{ResurrectionCampfireBlock.SPOON, ResurrectionCampfireBlock.FORK}) {
            context.assertTrue(Registries.ITEM.containsId(id), "The real dedicated-server dependency must provide " + id);
            var item = Registries.ITEM.get(id);
            context.assertTrue(item != Items.AIR && ResurrectionCampfireBlock.isResurrectionTool(new ItemStack(item)),
                    "The original resurrection tool must pay for a revival");
        }
        for (Identifier id : new Identifier[]{ResurrectionCampfireBlock.WOODEN_SPOON, ResurrectionCampfireBlock.METAL_FORK})
            context.assertTrue(!ResurrectionCampfireBlock.isResurrectionTool(Registries.ITEM.get(id).getDefaultStack()), "Ordinary cutlery cannot pay for resurrection");
        context.assertTrue(!ResurrectionCampfireBlock.isResurrectionTool(ItemStack.EMPTY)
                        && !ResurrectionCampfireBlock.isResurrectionTool(new ItemStack(Items.STICK)),
                "Bare hands and unrelated items cannot pay for resurrection");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void physicalAnchorKeepsItsAnimatedEntityAndPersistentMode(TestContext context) {
        BlockPos pos = context.getAbsolutePos(new BlockPos(2, 3, 2));
        var previous = context.getWorld().getBlockState(pos);
        try {
            context.getWorld().setBlockState(pos, ResurrectionBlocks.CAMPFIRE.getDefaultState(), Block.NOTIFY_ALL);
            var block = context.getWorld().getBlockEntity(pos);
            context.assertTrue(block instanceof ResurrectionCampfireBlockEntity, "Placement creates the registered Gecko block entity");
            var campfire = (ResurrectionCampfireBlockEntity)block;
            campfire.setRitualActive(true);
            context.assertTrue(campfire.isRitualActive() && context.getWorld().getBlockEntity(pos) == campfire,
                    "Starting the ritual preserves the existing physical block entity");
            var encoded = Block.STATE_IDS.getRawId(context.getWorld().getBlockState(pos));
            context.assertTrue(Block.STATE_IDS.get(encoded).get(ResurrectionCampfireBlock.RITUAL),
                    "Vanilla serialized block state must retain the synchronized ritual animation mode");
            campfire.setRitualActive(false);
            context.assertTrue(!campfire.isRitualActive(), "Completion restores idle animation");
            context.getWorld().setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            campfire.setRitualActive(true);
            context.assertTrue(context.getWorld().getBlockState(pos).isAir(), "A stale ritual cannot recreate a removed campfire");
        } finally { context.getWorld().setBlockState(pos, previous, Block.NOTIFY_ALL); }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void outerLogsCanBeTargetedButNotThroughASolidWall(TestContext context) {
        // Keep both the viewer and elevated ray inside the template's 8x8x8 barrier enclosure.
        BlockPos pos = context.getAbsolutePos(new BlockPos(6, 3, 3));
        var previous = context.getWorld().getBlockState(pos);
        BlockPos wall = pos.add(-4, 2, 0);
        var oldWall = context.getWorld().getBlockState(wall);
        try {
            context.getWorld().setBlockState(pos, ResurrectionBlocks.CAMPFIRE.getDefaultState(), Block.NOTIFY_ALL);
            Vec3d eye = Vec3d.ofBottomCenter(pos).add(-6, 2.5, 0);
            Vec3d end = eye.add(6, 0, 0);
            var viewer = new ArmorStandEntity(context.getWorld(), eye.x, eye.y, eye.z);
            context.assertTrue(context.getWorld().getBlockEntity(pos) instanceof ResurrectionCampfireBlockEntity,
                    "The outer-log fixture must place a live campfire block entity");
            context.assertTrue(!context.getWorld().getBlockEntity(pos).isRemoved(),
                    "The outer-log fixture's campfire block entity must not be removed");
            var chunk = context.getWorld().getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
            context.assertTrue(chunk != null && chunk.getBlockEntities().containsKey(pos),
                    "The outer-log fixture's loaded chunk must expose its campfire block entity");
            var entry = ResurrectionCampfireInteraction.modelBounds(pos).raycast(eye, end);
            context.assertTrue(entry.isPresent(), "The six-block ray must enter the elevated model bounds");
            var before = context.getWorld().raycast(new RaycastContext(eye, entry.orElseThrow(),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, viewer));
            context.assertTrue(before.getType() == HitResult.Type.MISS,
                    "The initial outer-log ray must be unobstructed; found " + before.getType() + " at "
                            + before.getBlockPos() + " with " + context.getWorld().getBlockState(before.getBlockPos()));
            var target = ResurrectionCampfireInteraction.findLookedAt(context.getWorld(), eye, end, viewer);
            context.assertTrue(pos.equals(target),
                    "Clicking the actual elevated outer model should resolve its one physical anchor, found " + target);
            context.getWorld().setBlockState(wall, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
            context.assertTrue(ResurrectionCampfireInteraction.findLookedAt(context.getWorld(), eye, end, viewer) == null,
                    "A solid wall in front of the model must block the server-side interaction");
        } finally {
            context.getWorld().setBlockState(pos, previous, Block.NOTIFY_ALL);
            context.getWorld().setBlockState(wall, oldWall, Block.NOTIFY_ALL);
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void campfireBlockItemAppearsInTheExistingCreativeGroup(TestContext context) {
        ModItems.MAIN_GROUP.updateEntries(new ItemGroup.DisplayContext(FeatureFlags.VANILLA_FEATURES, true,
                context.getWorld().getRegistryManager()));
        context.assertTrue(ModItems.MAIN_GROUP.getDisplayStacks().stream().anyMatch(stack -> stack.isOf(ResurrectionBlocks.CAMPFIRE_ITEM)),
                "The existing Hexa Utils creative tab includes the original animated campfire block item");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void absoluteAvatarAnimationCanSeekWithoutAFrameHistory(TestContext context) {
        List<Keyframe<MathValue>> track = List.of(
                new Keyframe<>(20, new Constant(0), new Constant(10)),
                new Keyframe<>(20, new Constant(10), new Constant(20)));
        for (int pass = 0; pass < 3; pass++) {
            context.assertEquals(16d, ResurrectionAnimationSampler.sample(track, 32, false, 0, 0),
                    "Late observers receive the current pose immediately");
            context.assertEquals(4d, ResurrectionAnimationSampler.sample(track, 8, false, 0, 0),
                    "Rewind and culling must not depend on a prior rendered frame");
            context.assertEquals(10d, ResurrectionAnimationSampler.sample(track, 20, false, 0, 0),
                    "A segment boundary remains continuous");
            context.assertEquals(20d, ResurrectionAnimationSampler.sample(track, 100, false, 0, 0),
                    "A completed channel holds its original final pose");
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void avatarAnimationPreservesOriginalSplineEasingAndBakedAngles(TestContext context) {
        var curve = new Keyframe<MathValue>(20, new Constant(0), new Constant(10), EasingType.CATMULLROM,
                List.of(new Constant(0), new Constant(10)));
        context.assertEquals(2.03125d, ResurrectionAnimationSampler.sample(List.of(curve), 5, false, 0, 0),
                "The supplied Catmull-Rom motion must keep its original control points");
        var rotation = new Keyframe<MathValue>(20, new Constant(0), new Constant(Math.PI / 2));
        context.assertEquals(Math.PI / 4, ResurrectionAnimationSampler.sample(List.of(rotation), 10, true, 0, 0),
                "Gecko's baked radians cannot be converted twice");
        context.assertEquals(1d, ResurrectionAnimationSampler.sample(List.of(), 30, false, 0, 1),
                "Missing transform channels retain their model defaults");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void ritualLightingRestoresEveryVanillaTexelAndPreservesFullbright(TestContext context) {
        for (int color : new int[]{0xFF234567, 0xFFFFFFFF, 0xAA123456, 0x00000000}) {
            for (int block = 0; block < 16; block++) context.assertEquals(color,
                    ResurrectionAtmospherePalette.lightmapColor(color, block, 0),
                    "Inactive/cancelled rituals must leave the original ABGR lighting byte-identical");
            for (float darkness : new float[]{0, 0.1f, 0.5f, 1}) context.assertEquals(color,
                    ResurrectionAtmospherePalette.lightmapColor(color, 15, darkness),
                    "Player/campfire/VFX fullbright texels must remain visible during the real environmental darkening");
        }
        context.assertEquals(1d, ResurrectionAtmospherePalette.skyFactor(0), "Sky color restores exactly after the ritual");
        context.assertEquals(1d, ResurrectionAtmospherePalette.fogFactor(0), "Fog color restores exactly after the ritual");
        context.assertEquals(0f, ResurrectionAtmospherePalette.celestialAlpha(1, 1), "Sun/moon cannot pierce the peak ritual darkness");
        context.assertEquals(0xFF123456, ResurrectionAtmospherePalette.skyColor(0xFF123456, 0),
                "End sky's original vertex colors must restore exactly");
        context.assertEquals(0f, ResurrectionAtmospherePalette.darknessForSequence(0), "Activation starts in the normal world");
        context.assertEquals(1f, ResurrectionAtmospherePalette.darknessForSequence(10), "Peak darkness starts at10s");
        context.assertEquals(1f, ResurrectionAtmospherePalette.darknessForSequence(26), "The plateau remains full until26s");
        context.assertEquals(0f, ResurrectionAtmospherePalette.darknessForSequence(33), "Fade restores the environment by33s");
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-campfire")
    public void ritualLightingDimsSkyLitTerrainButKeepsARealLocalFireGlow(TestContext context) {
        int day = 0xFFFFFFFF;
        int terrain = ResurrectionAtmospherePalette.lightmapColor(day, 0, 1) & 0xFFFFFF;
        int glow = ResurrectionAtmospherePalette.lightmapColor(day, 14, 1) & 0xFFFFFF;
        context.assertTrue((terrain & 255) <= 4 && ((terrain >> 8) & 255) <= 4 && ((terrain >> 16) & 255) <= 4,
                "Unlit sky-bright terrain becomes genuinely dark even with gamma enabled");
        context.assertTrue((glow & 255) > 60 && ((glow >> 8) & 255) > 60,
                "Nearby block-emitted firelight still illuminates the real terrain instead of a black screen rectangle");
        context.assertTrue(ResurrectionAtmospherePalette.skyFactor(1) < 0.01
                        && ResurrectionAtmospherePalette.fogFactor(1) < 0.01,
                "Peak sky and distant background must match the reference's extremely dark environment");
        context.complete();
    }
}
