package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.resurrection.ResurrectionLighting;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.minecraft.client.render.DimensionEffects;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(WorldRenderer.class)
abstract class ResurrectionCelestialMixin {
    // 1.21.1 ordinal 2 sets the shared sun/moon alpha. Later shader-reset calls must remain untouched.
    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", ordinal = 2,
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V"), index = 3)
    private float hexautils$fadeSunAndMoon(float alpha) {
        return ResurrectionAtmospherePalette.celestialAlpha(alpha, ResurrectionLighting.intensity());
    }

    @ModifyArg(method = "renderEndSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/VertexConsumer;color(I)Lnet/minecraft/client/render/VertexConsumer;"), index = 0)
    private int hexautils$darkenEndSkyCube(int color) {
        return ResurrectionAtmospherePalette.skyColor(color, ResurrectionLighting.intensity());
    }

    @Redirect(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/DimensionEffects;getFogColorOverride(FF)[F"))
    private float[] hexautils$fadeSunrise(DimensionEffects effects, float skyAngle, float tickDelta) {
        float[] color = effects.getFogColorOverride(skyAngle, tickDelta);
        float darkness = ResurrectionLighting.intensity();
        if (color == null || darkness == 0) return color;
        float[] ritual = color.clone();
        ritual[3] = ResurrectionAtmospherePalette.celestialAlpha(ritual[3], darkness);
        return ritual;
    }
}
