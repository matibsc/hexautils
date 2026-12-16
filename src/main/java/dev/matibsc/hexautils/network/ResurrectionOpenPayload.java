package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** A looked-at anchor intention. The server independently raycasts the campfire model. */
public record ResurrectionOpenPayload(BlockPos campfire) implements CustomPayload {
    public static final Id<ResurrectionOpenPayload> ID = new Id<>(Identifier.of("hexautils", "resurrection_open"));
    public static final PacketCodec<RegistryByteBuf, ResurrectionOpenPayload> CODEC = new PacketCodec<>() {
        public ResurrectionOpenPayload decode(RegistryByteBuf buffer) { return new ResurrectionOpenPayload(buffer.readBlockPos()); }
        public void encode(RegistryByteBuf buffer, ResurrectionOpenPayload payload) { buffer.writeBlockPos(payload.campfire); }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
