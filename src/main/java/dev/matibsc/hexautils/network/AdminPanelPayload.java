package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client requests a page; only a server response may open it. */
public record AdminPanelPayload(int panel) implements CustomPayload {
    public static final int GLOBAL = 0, GUARDIAN_TIKI = 1, LIMBO_TITAN = 2;
    public static final Id<AdminPanelPayload> ID = new Id<>(Identifier.of("hexautils", "admin_panel"));
    public static final PacketCodec<RegistryByteBuf, AdminPanelPayload> CODEC = new PacketCodec<>() {
        @Override public AdminPanelPayload decode(RegistryByteBuf buf) { return new AdminPanelPayload(buf.readUnsignedByte()); }
        @Override public void encode(RegistryByteBuf buf, AdminPanelPayload value) { buf.writeByte(value.panel); }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
