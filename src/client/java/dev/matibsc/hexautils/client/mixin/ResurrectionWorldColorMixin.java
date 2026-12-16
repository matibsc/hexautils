package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.resurrection.ResurrectionLighting;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientWorld.class)
abstract class ResurrectionWorldColorMixin {
    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void hexautils$darkRitualSky(Vec3d cameraPos, float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
        float darkness = ResurrectionLighting.intensity();
        if (darkness > 0) cir.setReturnValue(cir.getReturnValue().multiply(ResurrectionAtmospherePalette.skyFactor(darkness)));
    }

    @Inject(method = "getCloudsColor", at = @At("RETURN"), cancellable = true)
    private void hexautils$darkRitualClouds(float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
        float darkness = ResurrectionLighting.intensity();
        if (darkness > 0) cir.setReturnValue(cir.getReturnValue().multiply(ResurrectionAtmospherePalette.cloudFactor(darkness)));
    }
}
