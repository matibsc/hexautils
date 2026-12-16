package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record AreaWarningPayload(Identifier dimension, boolean active) implements CustomPayload {
    public static final Id<AreaWarningPayload> ID = new Id<>(Identifier.of("hexautils", "area_warning"));
    public static final PacketCodec<RegistryByteBuf, AreaWarningPayload> CODEC = new PacketCodec<>() {
        public AreaWarningPayload decode(RegistryByteBuf b) { return new AreaWarningPayload(b.readIdentifier(), b.readBoolean()); }
        public void encode(RegistryByteBuf b, AreaWarningPayload p) { b.writeIdentifier(p.dimension); b.writeBoolean(p.active); }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
