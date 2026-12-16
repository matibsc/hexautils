package dev.matibsc.hexautils.resurrection;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.UUID;

/** Durable intent: one consumed soul remains bound to one target and one physical campfire. */
public final class PendingResurrection {
    public enum Status { PREPARED, PENDING, RUNNING, LANDED }
    public final UUID operationId, targetId, reviverId;
    public final String targetName, reviverName;
    public final Identifier dimension;
    public final BlockPos campfire;
    public Status status = Status.PREPARED;
    public int elapsedTicks;
    public BlockPos landing;
    public boolean snapshotCaptured, originalNoGravity, originalInvulnerable, originalInvisible;
    public int originalGameMode;

    public PendingResurrection(UUID operationId, UUID targetId, String targetName, UUID reviverId,
                               String reviverName, Identifier dimension, BlockPos campfire) {
        this.operationId = operationId; this.targetId = targetId; this.targetName = targetName;
        this.reviverId = reviverId; this.reviverName = reviverName; this.dimension = dimension;
        this.campfire = campfire.toImmutable();
    }
    public NbtCompound writeNbt() {
        var nbt = new NbtCompound();
        nbt.putUuid("Operation", operationId); nbt.putUuid("Target", targetId); nbt.putString("TargetName", targetName);
        nbt.putUuid("Reviver", reviverId); nbt.putString("ReviverName", reviverName);
        nbt.putString("Dimension", dimension.toString()); nbt.putLong("Campfire", campfire.asLong());
        nbt.putString("Status", status.name()); nbt.putInt("ElapsedTicks", elapsedTicks);
        if (landing != null) nbt.putLong("Landing", landing.asLong());
        nbt.putBoolean("Snapshot", snapshotCaptured); nbt.putInt("OriginalGameMode", originalGameMode);
        nbt.putBoolean("OriginalNoGravity", originalNoGravity); nbt.putBoolean("OriginalInvulnerable", originalInvulnerable);
        nbt.putBoolean("OriginalInvisible", originalInvisible); return nbt;
    }
    public static PendingResurrection readNbt(NbtCompound nbt) {
        try {
            var dimension = Identifier.tryParse(nbt.getString("Dimension"));
            if (dimension == null || !nbt.containsUuid("Operation") || !nbt.containsUuid("Target") || !nbt.containsUuid("Reviver")) return null;
            var pending = new PendingResurrection(nbt.getUuid("Operation"), nbt.getUuid("Target"), nbt.getString("TargetName"),
                    nbt.getUuid("Reviver"), nbt.getString("ReviverName"), dimension, BlockPos.fromLong(nbt.getLong("Campfire")));
            pending.status = Status.valueOf(nbt.getString("Status"));
            pending.elapsedTicks = Math.clamp(nbt.getInt("ElapsedTicks"), 0, 720);
            if (nbt.contains("Landing")) pending.landing = BlockPos.fromLong(nbt.getLong("Landing"));
            pending.snapshotCaptured = nbt.getBoolean("Snapshot"); pending.originalGameMode = nbt.getInt("OriginalGameMode");
            pending.originalNoGravity = nbt.getBoolean("OriginalNoGravity"); pending.originalInvulnerable = nbt.getBoolean("OriginalInvulnerable");
            pending.originalInvisible = nbt.getBoolean("OriginalInvisible"); return pending;
        } catch (IllegalArgumentException invalid) { return null; }
    }
}
