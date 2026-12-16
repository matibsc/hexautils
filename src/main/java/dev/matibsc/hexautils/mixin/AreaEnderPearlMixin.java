package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.area.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.util.*;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderPearlItem.class)
abstract class AreaEnderPearlMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void hexautils$protectPearl(World world, PlayerEntity player, Hand hand, CallbackInfoReturnable<TypedActionResult<ItemStack>> cir) {
        if (!AreaProtection.check(player, world, player.getBlockPos(), AreaPermissions.Rule.THROW_ENDER_PEARL))
            cir.setReturnValue(TypedActionResult.fail(player.getStackInHand(hand)));
    }
}
