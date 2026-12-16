package dev.matibsc.hexautils.client.mixin;

import dev.matibsc.hexautils.network.ResurrectionOpenPayload;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireInteraction;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Empty hands also target the large model's outer logs, where vanilla has no block anchor to hit. */
@Mixin(MinecraftClient.class)
abstract class ResurrectionCampfireUseMixin {
    @Shadow private int itemUseCooldown;
    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void hexautils$useWholeCampfire(CallbackInfo ci) {
        var client = (MinecraftClient)(Object)this;
        if (client.player == null || client.world == null || client.currentScreen != null
                || !client.player.isAlive() || client.player.isSpectator()
                || !ClientPlayNetworking.canSend(ResurrectionOpenPayload.ID)) return;
        var eye = client.player.getEyePos();
        var end = eye.add(client.player.getRotationVec(1).multiply(Math.min(6, client.player.getBlockInteractionRange())));
        var anchor = ResurrectionCampfireInteraction.findLookedAt(client.world, eye, end, client.player);
        if (anchor == null) return;
        itemUseCooldown = 4;
        ClientPlayNetworking.send(new ResurrectionOpenPayload(anchor));
        ci.cancel();
    }
}
