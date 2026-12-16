package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.area.*;
import net.minecraft.server.network.*;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerInteractionManager.class)
abstract class AreaBreakingMixin {
    @Shadow protected ServerPlayerEntity player;
    @Inject(method = "tryBreakBlock", at = @At("HEAD"), cancellable = true)
    private void hexautils$protectBreaking(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        var world = player.getServerWorld();
        if (AreaSelectionManager.isSelector(player.getMainHandStack())
                || !AreaProtection.check(player, world, pos, AreaPermissions.Rule.BREAK_BLOCKS)
                || !AreaProtection.checkCompanion(player, world, pos, world.getBlockState(pos), AreaPermissions.Rule.BREAK_BLOCKS)) cir.setReturnValue(false);
    }
}
