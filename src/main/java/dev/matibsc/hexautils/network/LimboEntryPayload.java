package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

/** A server-issued arrival notification; clients cannot request a teleport with it. */
public record LimboEntryPayload(UUID eventId) implements CustomPayload {
    public static final Id<LimboEntryPayload> ID = new Id<>(Identifier.of("hexautils", "limbo_entry"));
    public static final PacketCodec<RegistryByteBuf, LimboEntryPayload> CODEC = new PacketCodec<>() {
        public LimboEntryPayload decode(RegistryByteBuf buffer) { return new LimboEntryPayload(buffer.readUuid()); }
        public void encode(RegistryByteBuf buffer, LimboEntryPayload payload) { buffer.writeUuid(payload.eventId()); }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
