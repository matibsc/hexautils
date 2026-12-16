package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.area.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BucketItem;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
abstract class AreaBucketMixin {
    @Inject(method = "placeFluid", at = @At("HEAD"), cancellable = true)
    private void hexautils$protectFluid(PlayerEntity player, World world, BlockPos pos, BlockHitResult hit, CallbackInfoReturnable<Boolean> cir) {
        if (!AreaProtection.check(player, world, pos, AreaPermissions.Rule.BUILD_BLOCKS)) cir.setReturnValue(false);
    }
}
