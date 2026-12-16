package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.resurrection.ResurrectionManager;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import java.util.UUID;

/** The same authoritative clock/trajectory is used by each nearby observer, including late arrivals. */
public record ResurrectionRitualPayload(int event, UUID operation, UUID target, String targetName,
        Identifier dimension, BlockPos campfire, int elapsed, long worldTick, Vec3d landing, double highY) implements CustomPayload {
    public static final int SYNC = 0, STOP = 1, LANDED = 2;
    public static final Id<ResurrectionRitualPayload> ID = new Id<>(Identifier.of("hexautils", "resurrection_ritual"));
    public static ResurrectionRitualPayload from(int event, ResurrectionManager.Snapshot s) {
        return new ResurrectionRitualPayload(event, s.operation(), s.target(), s.targetName(), s.dimension(),
                s.campfire(), s.elapsedTicks(), s.worldTick(), s.landing(), s.highY());
    }
    public static final PacketCodec<RegistryByteBuf, ResurrectionRitualPayload> CODEC = new PacketCodec<>() {
        public ResurrectionRitualPayload decode(RegistryByteBuf b) {
            return new ResurrectionRitualPayload(b.readVarInt(), b.readUuid(), b.readUuid(), b.readString(64),
                    b.readIdentifier(), b.readBlockPos(), b.readVarInt(), b.readLong(),
                    new Vec3d(b.readDouble(), b.readDouble(), b.readDouble()), b.readDouble());
        }
        public void encode(RegistryByteBuf b, ResurrectionRitualPayload p) {
            b.writeVarInt(p.event); b.writeUuid(p.operation); b.writeUuid(p.target); b.writeString(p.targetName, 64);
            b.writeIdentifier(p.dimension); b.writeBlockPos(p.campfire); b.writeVarInt(p.elapsed); b.writeLong(p.worldTick);
            b.writeDouble(p.landing.x); b.writeDouble(p.landing.y); b.writeDouble(p.landing.z); b.writeDouble(p.highY);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
