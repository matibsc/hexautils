package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.resurrection.ResurrectionManager;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** C2S intentions cannot move, build, attack or drop inventory during the server-owned descent. */
@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerResurrectionMixin {
    @Shadow public ServerPlayerEntity player;
    @Inject(method = {"onPlayerMove", "onPlayerAction", "onPlayerInteractBlock", "onPlayerInteractItem", "onPlayerInteractEntity",
            "onPlayerInput", "onVehicleMove", "onClientCommand", "onUpdatePlayerAbilities", "onClickSlot", "onCreativeInventoryAction"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V",
                    shift = At.Shift.AFTER), cancellable = true)
    private void hexautils$protectResurrection(CallbackInfo info) {
        if (ResurrectionManager.controlsPlayer(player.getUuid())) info.cancel();
    }
}
