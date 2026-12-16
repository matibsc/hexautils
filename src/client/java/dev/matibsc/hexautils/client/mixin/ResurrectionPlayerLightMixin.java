package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.resurrection.ResurrectionLighting;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(EntityRenderDispatcher.class)
abstract class ResurrectionPlayerLightMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int hexautils$keepNearbyPlayersVisible(int originalLight, Entity entity, double x, double y, double z,
                                                  float yaw, float tickDelta, MatrixStack matrices,
                                                  VertexConsumerProvider consumers, int packedLight) {
        return entity instanceof PlayerEntity && ResurrectionLighting.intensity() > 0
                ? ResurrectionLighting.FULLBRIGHT : originalLight;
    }
}
