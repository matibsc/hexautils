package dev.matibsc.hexautils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;

/** One event per wave, including waves whose king is despawned immediately afterwards. */
public record TikiPulsePayload(UUID id,Identifier dimension,Vec3d origin,long start,float radius,int duration,int count) implements CustomPayload {
    public static final Id<TikiPulsePayload> ID=new Id<>(Identifier.of("hexautils","tiki_king_pulse"));
    public static final PacketCodec<RegistryByteBuf,TikiPulsePayload> CODEC=new PacketCodec<>(){
        @Override public TikiPulsePayload decode(RegistryByteBuf b){return new TikiPulsePayload(b.readUuid(),b.readIdentifier(),new Vec3d(b.readDouble(),b.readDouble(),b.readDouble()),b.readLong(),b.readFloat(),b.readVarInt(),b.readVarInt());}
        @Override public void encode(RegistryByteBuf b,TikiPulsePayload p){b.writeUuid(p.id);b.writeIdentifier(p.dimension);b.writeDouble(p.origin.x);b.writeDouble(p.origin.y);b.writeDouble(p.origin.z);b.writeLong(p.start);b.writeFloat(p.radius);b.writeVarInt(p.duration);b.writeVarInt(p.count);}
    };
    @Override public Id<? extends CustomPayload> getId(){return ID;}
}
