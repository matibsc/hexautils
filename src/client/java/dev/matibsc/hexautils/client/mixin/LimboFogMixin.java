package dev.matibsc.hexautils.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.matibsc.hexautils.client.world.LimboDimensionEffects;
import dev.matibsc.hexautils.registry.ModFluids;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.FogShape;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BackgroundRenderer.class)
abstract class LimboFogMixin {
    @Shadow private static float red;
    @Shadow private static float green;
    @Shadow private static float blue;

    @Inject(method = "applyFog", at = @At("TAIL"))
    private static void hexautils$applyLimboAtmosphere(Camera camera, BackgroundRenderer.FogType fogType,
                                                      float viewDistance, boolean thickFog, float tickDelta,
                                                      CallbackInfo ci) {
        var world = MinecraftClient.getInstance().world;
        if (world == null || hexautils$hasVisionEffect(camera)) return;

        var medium = camera.getSubmersionType();
        if (medium == CameraSubmersionType.WATER && hexautils$isLimboWater(world, camera)) {
            RenderSystem.setShaderFogStart(LimboDimensionEffects.WATER_FOG_START);
            RenderSystem.setShaderFogEnd(LimboDimensionEffects.WATER_FOG_END);
            RenderSystem.setShaderFogShape(FogShape.SPHERE);
        } else if (medium == CameraSubmersionType.NONE && world.getRegistryKey().equals(LimboWorldgen.WORLD_KEY)) {
            float start = Math.max(LimboDimensionEffects.MIN_AIR_FOG_START,
                    viewDistance * LimboDimensionEffects.AIR_FOG_START_FRACTION);
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(Math.max(start + LimboDimensionEffects.AIR_FOG_END_EXTRA,
                    viewDistance + LimboDimensionEffects.AIR_FOG_END_EXTRA));
            RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private static void hexautils$tintLimboWater(Camera camera, float tickDelta, ClientWorld world,
                                               int viewDistance, float skyDarkness, CallbackInfo ci) {
        if (camera.getSubmersionType() != CameraSubmersionType.WATER || hexautils$hasVisionEffect(camera)
                || !hexautils$isLimboWater(world, camera)) return;
        int color = LimboDimensionEffects.WATER_FOG_COLOR;
        red = ((color >> 16) & 255) / 255.0f;
        green = ((color >> 8) & 255) / 255.0f;
        blue = (color & 255) / 255.0f;
        RenderSystem.clearColor(red, green, blue, 0.0f);
    }

    @Unique private static boolean hexautils$isLimboWater(ClientWorld world, Camera camera) {
        var fluid = world.getFluidState(BlockPos.ofFloored(camera.getPos()));
        return fluid.isOf(ModFluids.LIMBO_WATER) || fluid.isOf(ModFluids.FLOWING_LIMBO_WATER);
    }

    @Unique private static boolean hexautils$hasVisionEffect(Camera camera) {
        return camera.getFocusedEntity() instanceof LivingEntity living
                && (living.hasStatusEffect(StatusEffects.BLINDNESS) || living.hasStatusEffect(StatusEffects.DARKNESS));
    }
}
