package dev.matibsc.hexautils.limbo;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

public record LimboRtpPoint(String name, BlockPos position) {
    public LimboRtpPoint { position = position.toImmutable(); }

    public NbtCompound toNbt() {
        var nbt = new NbtCompound();
        nbt.putString("Name", name);
        nbt.putInt("X", position.getX()); nbt.putInt("Y", position.getY()); nbt.putInt("Z", position.getZ());
        return nbt;
    }

    public static LimboRtpPoint fromNbt(NbtCompound nbt) {
        return new LimboRtpPoint(nbt.getString("Name"), new BlockPos(nbt.getInt("X"), nbt.getInt("Y"), nbt.getInt("Z")));
    }
}
