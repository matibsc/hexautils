package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.area.*;
import net.minecraft.block.BlockState;
import net.minecraft.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class AreaBlockItemMixin {
    @Inject(method = "canPlace", at = @At("HEAD"), cancellable = true)
    private void hexautils$protectPlacement(ItemPlacementContext ctx, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        var player = ctx.getPlayer();
        if (!AreaProtection.check(player, ctx.getWorld(), ctx.getBlockPos(), AreaPermissions.Rule.BUILD_BLOCKS)
                || !AreaProtection.checkCompanion(player, ctx.getWorld(), ctx.getBlockPos(), state, AreaPermissions.Rule.BUILD_BLOCKS)) cir.setReturnValue(false);
    }
}
