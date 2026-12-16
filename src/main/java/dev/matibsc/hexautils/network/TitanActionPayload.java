package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

/** A boss-bound action; sequence and kill nonce prevent replaying mutations. */
public record TitanActionPayload(UUID boss, int entityId, UUID session, long sequence, int action,
        double a, double b, double c, UUID killNonce) implements CustomPayload {
    public static final UUID NO_CONFIRMATION = new UUID(0, 0);
    public static final Id<TitanActionPayload> ID = new Id<>(Identifier.of("hexautils", "titan_action"));
    public static final int WALK_ADMIN=0, WALK_PLAYER=1, CLEAR_WALK=2, DEFENDING=3, TARGETING=4,
            STOP=5, ROLL=6, PUNCH=7, JUMP=8, STOP_TASKS=9, RELOAD_AI=10,
            SAVE_ROLL=11, SAVE_PUNCH=12, SAVE_JUMP=13,
            HEALTH_MINUS=14, HEALTH_PLUS=15, RESISTANCE_MINUS=16, RESISTANCE_PLUS=17,
            REQUEST_KILL=18, CONFIRM_KILL=19, CANCEL_KILL=20, REFRESH_STATS=21,
            FIREBALL=22, SAVE_FIREBALL=23, WALK_SPEED_MINUS=24, WALK_SPEED_PLUS=25;
    public static final PacketCodec<RegistryByteBuf, TitanActionPayload> CODEC = new PacketCodec<>() {
        @Override public TitanActionPayload decode(RegistryByteBuf buf) {
            return new TitanActionPayload(buf.readUuid(), buf.readVarInt(), buf.readUuid(), buf.readVarLong(),
                    buf.readUnsignedByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readUuid());
        }
        @Override public void encode(RegistryByteBuf buf, TitanActionPayload value) {
            buf.writeUuid(value.boss); buf.writeVarInt(value.entityId); buf.writeUuid(value.session);
            buf.writeVarLong(value.sequence); buf.writeByte(value.action);
            buf.writeDouble(value.a); buf.writeDouble(value.b); buf.writeDouble(value.c); buf.writeUuid(value.killNonce);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
