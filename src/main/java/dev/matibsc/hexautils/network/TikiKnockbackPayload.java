package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** One authoritative impulse to the struck player; vanilla velocity packets clamp each axis to 3.9. */
public record TikiKnockbackPayload(Identifier dimension, Vec3d velocity) implements CustomPayload {
    public static final Id<TikiKnockbackPayload> ID = new Id<>(Identifier.of("hexautils", "tiki_knockback"));
    public static final PacketCodec<RegistryByteBuf, TikiKnockbackPayload> CODEC = new PacketCodec<>() {
        @Override public TikiKnockbackPayload decode(RegistryByteBuf buf) {
            return new TikiKnockbackPayload(buf.readIdentifier(), new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()));
        }
        @Override public void encode(RegistryByteBuf buf, TikiKnockbackPayload value) {
            buf.writeIdentifier(value.dimension);
            buf.writeDouble(value.velocity.x); buf.writeDouble(value.velocity.y); buf.writeDouble(value.velocity.z);
        }
    };
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
