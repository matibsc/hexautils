package dev.matibsc.hexautils.area;

import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import org.slf4j.LoggerFactory;
import java.util.*;

/** One save in the overworld for all dimensions. No global state survives a server change. */
public final class AreaManager extends PersistentState {
    public static final String SAVE_ID = "hexautils_areas";
    private static final Type<AreaManager> TYPE = new Type<>(AreaManager::new, AreaManager::readNbt, null);
    private final Map<String, AreaRegion> regions = new TreeMap<>();
    // 64-block XZ cells, full Y bounds verified at lookup. Very large regions use a bounded fallback.
    private final Map<Identifier, Map<Long, List<AreaRegion>>> cells = new HashMap<>();
    private final Map<Identifier, List<AreaRegion>> large = new HashMap<>();
    private static final long MAX_CELLS_PER_REGION = 4096;
    public static AreaManager get(MinecraftServer server) { return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, SAVE_ID); }
    public AreaRegion find(String name) { return regions.get(key(name)); }
    public List<AreaRegion> list() { return List.copyOf(regions.values()); }
    public boolean create(AreaRegion region) {
        if (!validName(region.name()) || regions.containsKey(key(region.name()))) return false;
        regions.put(key(region.name()), region); rebuild(); markDirty(); return true;
    }
    public boolean remove(String name) {
        if (regions.remove(key(name)) == null) return false;
        rebuild(); markDirty(); return true;
    }
    public void update(AreaRegion region) {
        if (!regions.containsKey(key(region.name()))) throw new IllegalArgumentException("Unknown area");
        regions.put(key(region.name()), region); rebuild(); markDirty();
    }
    public boolean allows(Identifier dimension, BlockPos pos, AreaPermissions.Rule rule) {
        for (var region : candidates(dimension, pos))
            if (region.contains(dimension, pos) && !region.permissions().allows(rule)) return false;
        for (var region : large.getOrDefault(dimension, List.of()))
            if (region.contains(dimension, pos) && !region.permissions().allows(rule)) return false;
        return true;
    }
    public boolean warningAt(Identifier dimension, BlockPos pos) {
        for (var region : candidates(dimension, pos)) if (region.warning() && region.contains(dimension, pos)) return true;
        for (var region : large.getOrDefault(dimension, List.of())) if (region.warning() && region.contains(dimension, pos)) return true;
        return false;
    }
    private List<AreaRegion> candidates(Identifier dimension, BlockPos pos) {
        var index = cells.get(dimension);
        return index == null ? List.of() : index.getOrDefault(cell(pos.getX() >> 6, pos.getZ() >> 6), List.of());
    }
    private static long cell(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    private void rebuild() {
        cells.clear(); large.clear();
        for (var r : regions.values()) {
            int ax = r.min().getX() >> 6, bx = r.max().getX() >> 6, az = r.min().getZ() >> 6, bz = r.max().getZ() >> 6;
            if ((long)(bx - ax + 1) * (bz - az + 1) > MAX_CELLS_PER_REGION) {
                large.computeIfAbsent(r.dimension(), ignored -> new ArrayList<>()).add(r); continue;
            }
            var index = cells.computeIfAbsent(r.dimension(), ignored -> new HashMap<>());
            for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++)
                index.computeIfAbsent(cell(x, z), ignored -> new ArrayList<>()).add(r);
        }
    }
    public static boolean validName(String name) {
        return !name.isEmpty() && name.length() <= 64 && name.codePoints().allMatch(c -> Character.isLetterOrDigit(c) || c == '_' || c == '-');
    }
    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    public static AreaManager readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var state = new AreaManager();
        for (var value : nbt.getList("Areas", NbtElement.COMPOUND_TYPE)) try {
            var region = AreaRegion.fromNbt((NbtCompound) value);
            if (validName(region.name())) state.regions.putIfAbsent(key(region.name()), region);
        } catch (RuntimeException error) { LoggerFactory.getLogger("hexautils").warn("Ignoring invalid saved area", error); }
        state.rebuild(); return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var list = new NbtList(); for (var region : regions.values()) list.add(region.toNbt());
        nbt.putInt("Version", 1); nbt.put("Areas", list); return nbt;
    }
}
