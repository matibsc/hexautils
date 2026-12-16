package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.resurrection.ResurrectionLighting;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.texture.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Changes the 16×16 lighting texture sampled by actual terrain/entity shaders. */
@Mixin(LightmapTextureManager.class)
abstract class ResurrectionLightmapMixin {
    @Shadow private boolean dirty;
    @Unique private float hexautils$previousRitualDarkness;
    @Unique private float hexautils$ritualDarkness;

    @Inject(method = "update", at = @At("HEAD"))
    private void hexautils$refreshRitualLighting(float tickDelta, CallbackInfo ci) {
        hexautils$ritualDarkness = ResurrectionLighting.intensity();
        // Rebuild throughout fades and once after cancellation/leave/finish to restore vanilla pixels.
        if (hexautils$ritualDarkness > 0 || hexautils$previousRitualDarkness > 0) dirty = true;
        hexautils$previousRitualDarkness = hexautils$ritualDarkness;
    }

    @Redirect(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/texture/NativeImage;setColor(III)V"))
    private void hexautils$dimTerrainTexel(NativeImage image, int blockLight, int skyLight, int abgr) {
        image.setColor(blockLight, skyLight,
                ResurrectionAtmospherePalette.lightmapColor(abgr, blockLight, hexautils$ritualDarkness));
    }
}
