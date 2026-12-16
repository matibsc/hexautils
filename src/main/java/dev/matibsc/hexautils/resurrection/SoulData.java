package dev.matibsc.hexautils.resurrection;

import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.PersistentState;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;

/** One world-owned ledger survives player deaths, dimensions, reconnects and server restarts. */
public final class SoulData extends PersistentState {
    public static final String SAVE_ID = "hexautils_resurrection";
    public static final int DEFAULT_SOULS = 1, MAX_SOULS = 1_000_000;
    private static final Type<SoulData> TYPE = new Type<>(SoulData::new, SoulData::readNbt, null);
    private record Account(String name, int souls) { }
    private final Map<UUID, Account> accounts = new LinkedHashMap<>();
    private final Map<UUID, PendingResurrection> pending = new LinkedHashMap<>();

    public static SoulData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, SAVE_ID);
    }
    public int souls(UUID id) { var account = accounts.get(id); return account == null ? DEFAULT_SOULS : account.souls; }
    public void remember(UUID id, String name) {
        var previous = accounts.get(id);
        if (previous == null || !Objects.equals(previous.name, name)) {
            accounts.put(id, new Account(name, previous == null ? DEFAULT_SOULS : previous.souls)); markDirty();
        }
    }
    public void setSouls(UUID id, String name, int amount) {
        if (amount < 0 || amount > MAX_SOULS) throw new IllegalArgumentException("Soul balance is outside its supported bounds");
        accounts.put(id, new Account(name, amount)); markDirty();
    }
    public Map<UUID, String> knownPlayers() {
        var result = new LinkedHashMap<UUID, String>(); accounts.forEach((id, account) -> result.put(id, account.name)); return Map.copyOf(result);
    }
    public PendingResurrection pending(UUID target) { return pending.get(target); }
    public List<PendingResurrection> pending() { return List.copyOf(pending.values()); }
    /** Atomic in-memory debit + intent; the caller durably flushes this before touching banned-players.json. */
    public boolean prepare(PendingResurrection operation) {
        if (pending.containsKey(operation.targetId) || souls(operation.reviverId) < 1) return false;
        setSouls(operation.reviverId, operation.reviverName, souls(operation.reviverId) - 1);
        remember(operation.targetId, operation.targetName); pending.put(operation.targetId, operation); markDirty(); return true;
    }
    public void rollbackPrepared(UUID target) {
        var operation = pending.get(target);
        if (operation == null || operation.status != PendingResurrection.Status.PREPARED) return;
        setSouls(operation.reviverId, operation.reviverName, Math.min(MAX_SOULS, souls(operation.reviverId) + 1));
        pending.remove(target); markDirty();
    }
    public void completed(UUID target) { if (pending.remove(target) != null) markDirty(); }

    /** Checked atomic replacement avoids vanilla PersistentState.save swallowing disk failures. */
    public void flush(MinecraftServer server) throws IOException {
        var directory = server.getSavePath(WorldSavePath.ROOT).resolve("data"); Files.createDirectories(directory);
        var destination = directory.resolve(SAVE_ID + ".dat"); var temporary = directory.resolve(SAVE_ID + ".dat.tmp");
        var root = new NbtCompound(); root.put("data", writeNbt(new NbtCompound(), server.getRegistryManager()));
        root.putInt("DataVersion", net.minecraft.SharedConstants.getGameVersion().getSaveVersion().getId());
        NbtIo.writeCompressed(root, temporary);
        try (var file = FileChannel.open(temporary, StandardOpenOption.WRITE)) { file.force(true); }
        try { Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING); }
        setDirty(false);
    }
    public static SoulData readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var data = new SoulData();
        for (var value : nbt.getList("Accounts", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value;
            if (entry.containsUuid("Uuid")) data.accounts.put(entry.getUuid("Uuid"),
                    new Account(entry.getString("Name"), Math.clamp(entry.getInt("Souls"), 0, MAX_SOULS)));
        }
        for (var value : nbt.getList("Pending", NbtElement.COMPOUND_TYPE)) {
            var operation = PendingResurrection.readNbt((NbtCompound)value);
            if (operation != null) data.pending.putIfAbsent(operation.targetId, operation);
        }
        return data;
    }
    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var entries = new NbtList();
        accounts.forEach((id, account) -> {
            var value = new NbtCompound(); value.putUuid("Uuid", id); value.putString("Name", account.name);
            value.putInt("Souls", account.souls); entries.add(value);
        });
        var operations = new NbtList(); pending.values().forEach(operation -> operations.add(operation.writeNbt()));
        nbt.putInt("Version", 1); nbt.put("Accounts", entries); nbt.put("Pending", operations); return nbt;
    }
}
