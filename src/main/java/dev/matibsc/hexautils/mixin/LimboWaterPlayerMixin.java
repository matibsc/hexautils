package dev.matibsc.hexautils.mixin;

import dev.matibsc.hexautils.effect.LimboWaterExposure;
import dev.matibsc.hexautils.effect.LimboWaterExposureAccess;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerEntity.class)
abstract class LimboWaterPlayerMixin implements LimboWaterExposureAccess {
    @Unique private final LimboWaterExposure hexautils$limboWaterExposure = new LimboWaterExposure();

    @Override public LimboWaterExposure hexautils$getLimboWaterExposure() {
        return hexautils$limboWaterExposure;
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void hexautils$readExposure(NbtCompound nbt, CallbackInfo ci) {
        hexautils$limboWaterExposure.readNbt(nbt);
        hexautils$limboWaterExposure.apply((ServerPlayerEntity) (Object) this);
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void hexautils$writeExposure(NbtCompound nbt, CallbackInfo ci) {
        hexautils$limboWaterExposure.writeNbt(nbt);
    }
}
