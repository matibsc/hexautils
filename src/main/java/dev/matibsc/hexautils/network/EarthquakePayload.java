package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record EarthquakePayload(Identifier dimension, long startTick, long seed, double duration) implements CustomPayload {
    public static final Id<EarthquakePayload> ID = new Id<>(Identifier.of("hexautils", "earthquake"));
    public static final PacketCodec<RegistryByteBuf, EarthquakePayload> CODEC = new PacketCodec<>() {
        public EarthquakePayload decode(RegistryByteBuf b) { return new EarthquakePayload(b.readIdentifier(), b.readLong(), b.readLong(), b.readDouble()); }
        public void encode(RegistryByteBuf b, EarthquakePayload p) { b.writeIdentifier(p.dimension); b.writeLong(p.startTick); b.writeLong(p.seed); b.writeDouble(p.duration); }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
