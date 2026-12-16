package dev.matibsc.hexautils.area;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Immutable, inclusive block bounds. Continuous membership is [min, max + 1). */
public record AreaRegion(String name, Identifier dimension, BlockPos min, BlockPos max,
                         AreaPermissions permissions, boolean warning) {
    public static AreaRegion between(String name, Identifier dimension, BlockPos a, BlockPos b) {
        return new AreaRegion(name, dimension,
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())),
                AreaPermissions.ALLOW_ALL, false);
    }
    public boolean contains(Identifier world, BlockPos pos) {
        return dimension.equals(world) && pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }
    public AreaRegion withPermission(AreaPermissions.Rule rule, boolean value) {
        return new AreaRegion(name, dimension, min, max, permissions.with(rule, value), warning);
    }
    public AreaRegion withWarning(boolean value) { return new AreaRegion(name, dimension, min, max, permissions, value); }
    public NbtCompound toNbt() {
        var n = new NbtCompound(); n.putString("Name", name); n.putString("Dimension", dimension.toString());
        n.putLong("Min", min.asLong()); n.putLong("Max", max.asLong());
        n.putBoolean("ThrowEnderPearl", permissions.throwEnderPearl()); n.putBoolean("BuildBlocks", permissions.buildBlocks());
        n.putBoolean("BreakBlocks", permissions.breakBlocks()); n.putBoolean("Warning", warning); return n;
    }
    public static AreaRegion fromNbt(NbtCompound n) {
        var bounds = between(n.getString("Name"), Identifier.of(n.getString("Dimension")),
                BlockPos.fromLong(n.getLong("Min")), BlockPos.fromLong(n.getLong("Max")));
        return new AreaRegion(bounds.name, bounds.dimension, bounds.min, bounds.max,
                new AreaPermissions(!n.contains("ThrowEnderPearl") || n.getBoolean("ThrowEnderPearl"),
                        !n.contains("BuildBlocks") || n.getBoolean("BuildBlocks"),
                        !n.contains("BreakBlocks") || n.getBoolean("BreakBlocks")), n.getBoolean("Warning"));
    }
}
