package dev.matibsc.hexautils.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.matibsc.hexautils.client.resurrection.ResurrectionLighting;
import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs after Limbo's palette override; only changes the current frame's fog/background color. */
@Mixin(value = BackgroundRenderer.class, priority = 900)
abstract class ResurrectionFogColorMixin {
    @Shadow private static float red;
    @Shadow private static float green;
    @Shadow private static float blue;

    @Inject(method = "render", at = @At("TAIL"))
    private static void hexautils$matchFogToRitualNight(Camera camera, float tickDelta, ClientWorld world,
                                                       int viewDistance, float skyDarkness, CallbackInfo ci) {
        float darkness = ResurrectionLighting.intensity();
        if (darkness == 0) return;
        float factor = (float)ResurrectionAtmospherePalette.fogFactor(darkness);
        red *= factor; green *= factor; blue *= factor;
        RenderSystem.clearColor(red, green, blue, 0);
    }
}
