package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public record TikiActionPayload(UUID boss, int entityId, UUID session, int action, double a, double b, double c) implements CustomPayload {
    public static final Id<TikiActionPayload> ID = new Id<>(Identifier.of("hexautils", "tiki_action"));
    public static final int WALK_ADMIN=0, WALK_PLAYER=1, CLEAR_WALK=2, DEFENDING=3, TARGETING=4,
            STOP=5, SPIN=6, DASH=7, STOP_TASKS=8, RELOAD_AI=9, SAVE_SPIN=10, SAVE_DASH=11,
            HEALTH_MINUS=12, HEALTH_PLUS=13, RESISTANCE_MINUS=14, RESISTANCE_PLUS=15,
            REQUEST_KILL=16, CONFIRM_KILL=17, CANCEL_KILL=18, REFRESH_STATS=19,
            STUN=20, REMOVE_STUN=21, RESET_ANIMATION=22, SAVE_PLATES=23,
            SAVE_ANVIL=24, SPAWN_ANVIL=25, PLACE_PLATE=26, REMOVE_PLATE=27,
            SELECT_STATS=28, SET_MAX_HEALTH=29;
    public static final PacketCodec<RegistryByteBuf, TikiActionPayload> CODEC = new PacketCodec<>() {
        @Override public TikiActionPayload decode(RegistryByteBuf buf) {
            return new TikiActionPayload(buf.readUuid(), buf.readVarInt(), buf.readUuid(), buf.readUnsignedByte(), buf.readDouble(), buf.readDouble(), buf.readDouble());
        }
        @Override public void encode(RegistryByteBuf buf, TikiActionPayload value) {
            buf.writeUuid(value.boss); buf.writeVarInt(value.entityId); buf.writeUuid(value.session);
            buf.writeByte(value.action); buf.writeDouble(value.a); buf.writeDouble(value.b); buf.writeDouble(value.c);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
