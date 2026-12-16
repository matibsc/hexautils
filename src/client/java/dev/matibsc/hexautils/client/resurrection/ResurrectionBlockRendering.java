package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.resurrection.ResurrectionBlocks;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireBlockEntity;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireInteraction;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

public final class ResurrectionBlockRendering {
    private ResurrectionBlockRendering() { }

    public static void initialize() {
        WorldRenderEvents.BLOCK_OUTLINE.register((context, outline) -> {
            if (outline.blockState().isOf(ResurrectionBlocks.CAMPFIRE)) return false;
            var player = MinecraftClient.getInstance().player;
            if (player == null) return true;
            var eye = player.getEyePos();
            var end = eye.add(player.getRotationVec(1).multiply(Math.min(6, player.getBlockInteractionRange())));
            return ResurrectionCampfireInteraction.findLookedAt(context.world(), eye, end, player) == null;
        });
        BlockEntityRendererRegistry.register(ResurrectionBlocks.CAMPFIRE_ENTITY, context -> new ResurrectionCampfireRenderer());
        ResurrectionCampfireRenderer itemRenderer = new ResurrectionCampfireRenderer();
        ResurrectionCampfireBlockEntity preview = new ResurrectionCampfireBlockEntity(BlockPos.ORIGIN,
                ResurrectionBlocks.CAMPFIRE.getDefaultState());
        BuiltinItemRendererRegistry.INSTANCE.register(ResurrectionBlocks.CAMPFIRE_ITEM,
                (stack, mode, matrices, providers, light, overlay) ->
                        itemRenderer.render(preview, 0, matrices, providers, light, overlay));
    }
}
