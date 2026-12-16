package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.client.resurrection.ResurrectionClientEffect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class ResurrectionInputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void hexautils$holdRitual(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || !ResurrectionClientEffect.isControlled(player.getUuid())) return;
        Input input = (Input)(Object)this;
        input.movementForward = input.movementSideways = 0; input.jumping = input.sneaking = false;
        input.pressingForward = input.pressingBack = input.pressingLeft = input.pressingRight = false;
    }
}
