package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public record ResurrectionPanelActionPayload(UUID session, int action, int page, UUID target) implements CustomPayload {
    public static final int PAGE = 0, REVIVE = 1, CLOSE = 2;
    public static final Id<ResurrectionPanelActionPayload> ID = new Id<>(Identifier.of("hexautils", "resurrection_action"));
    public static final PacketCodec<RegistryByteBuf, ResurrectionPanelActionPayload> CODEC = new PacketCodec<>() {
        public ResurrectionPanelActionPayload decode(RegistryByteBuf b) {
            return new ResurrectionPanelActionPayload(b.readUuid(), b.readVarInt(), b.readVarInt(), b.readUuid());
        }
        public void encode(RegistryByteBuf b, ResurrectionPanelActionPayload p) {
            b.writeUuid(p.session); b.writeVarInt(p.action); b.writeVarInt(p.page); b.writeUuid(p.target);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
