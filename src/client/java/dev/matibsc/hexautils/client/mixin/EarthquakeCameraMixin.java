package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.effect.EarthquakeClientEffect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class EarthquakeCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPos(Vec3d pos);
    @Inject(method = "update", at = @At("TAIL"))
    private void hexautils$shake(BlockView area, Entity focusedEntity, boolean thirdPerson, boolean inverseView, float tickDelta, CallbackInfo ci) {
        var offset = EarthquakeClientEffect.frame(MinecraftClient.getInstance());
        if (offset == dev.matibsc.hexautils.effect.EarthquakeMotion.Offset.ZERO) return;
        var camera = (Camera)(Object)this;
        setRotation(camera.getYaw() + (float)offset.yaw(), camera.getPitch() + (float)offset.pitch());
        // Camera.update resets its pose from the focused entity on every frame. The entity is never modified.
        double yaw = Math.toRadians(camera.getYaw());
        setPos(camera.getPos().add(Math.cos(yaw) * offset.x(), offset.y(), Math.sin(yaw) * offset.x()));
    }
}
