package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;

/** Bounded pages of the server's authorized ban-list snapshot. */
public record ResurrectionPanelPayload(UUID session, BlockPos campfire, Identifier dimension, int page,
        int totalBanned, int souls, List<Entry> entries, int status, String message) implements CustomPayload {
    public static final int PAGE_SIZE = 32, OPEN = 0, UPDATE = 1, SUCCESS = 2, ERROR = 3, CLOSED = 4;
    public record Entry(UUID uuid, String name) {}
    public static final Id<ResurrectionPanelPayload> ID = new Id<>(Identifier.of("hexautils", "resurrection_panel"));
    public static final PacketCodec<RegistryByteBuf, ResurrectionPanelPayload> CODEC = new PacketCodec<>() {
        public ResurrectionPanelPayload decode(RegistryByteBuf b) {
            UUID id = b.readUuid(); BlockPos pos = b.readBlockPos(); Identifier dim = b.readIdentifier();
            int page = b.readVarInt(), total = b.readVarInt(), souls = b.readVarInt(), status = b.readVarInt();
            int count = b.readVarInt();
            if (count < 0 || count > PAGE_SIZE || page < 0 || total < 0 || souls < 0 || status < 0 || status > CLOSED)
                throw new IllegalArgumentException("Invalid resurrection panel page");
            var entries = new ArrayList<Entry>(count);
            for (int i = 0; i < count; i++) entries.add(new Entry(b.readUuid(), b.readString(64)));
            return new ResurrectionPanelPayload(id, pos, dim, page, total, souls, List.copyOf(entries), status, b.readString(512));
        }
        public void encode(RegistryByteBuf b, ResurrectionPanelPayload p) {
            if (p.entries.size() > PAGE_SIZE) throw new IllegalArgumentException("Oversized resurrection page");
            b.writeUuid(p.session); b.writeBlockPos(p.campfire); b.writeIdentifier(p.dimension);
            b.writeVarInt(p.page); b.writeVarInt(p.totalBanned); b.writeVarInt(p.souls); b.writeVarInt(p.status);
            b.writeVarInt(p.entries.size());
            for (Entry entry : p.entries) { b.writeUuid(entry.uuid); b.writeString(entry.name, 64); }
            b.writeString(p.message, 512);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
