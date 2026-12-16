package dev.matibsc.hexautils.limbo;

import dev.matibsc.hexautils.area.AreaManager;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.PersistentState;
import java.util.*;

/** World-owned destinations, shared by every dimension and retained across reloads. */
public final class LimboRtpManager extends PersistentState {
    public static final String SAVE_ID = "hexautils_limbo_rtp";
    private static final Type<LimboRtpManager> TYPE = new Type<>(LimboRtpManager::new, LimboRtpManager::readNbt, null);
    private final Map<String, LimboRtpPoint> points = new TreeMap<>();

    public static LimboRtpManager get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, SAVE_ID);
    }
    public static boolean validName(String name) { return AreaManager.validName(name); }
    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    public List<LimboRtpPoint> list() { return List.copyOf(points.values()); }
    public LimboRtpPoint find(String name) { return points.get(key(name)); }
    public boolean create(LimboRtpPoint point) {
        if (!validName(point.name()) || points.containsKey(key(point.name()))) return false;
        points.put(key(point.name()), point); markDirty(); return true;
    }
    public boolean remove(String name) {
        if (points.remove(key(name)) == null) return false;
        markDirty(); return true;
    }
    public LimboRtpPoint choose(Random random) {
        var candidates = list();
        return candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
    }
    public static LimboRtpManager readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var manager = new LimboRtpManager();
        for (var entry : nbt.getList("Points", NbtElement.COMPOUND_TYPE)) {
            var point = LimboRtpPoint.fromNbt((NbtCompound) entry);
            if (validName(point.name())) manager.points.putIfAbsent(key(point.name()), point);
        }
        return manager;
    }
    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var list = new NbtList();
        for (var point : points.values()) list.add(point.toNbt());
        nbt.putInt("Version", 1); nbt.put("Points", list); return nbt;
    }
}
