package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public record TitanStatePayload(UUID boss, int entityId, UUID session, boolean open,
        boolean defending, boolean targeting, boolean stopped, boolean rolling,
        double rollDamage, double rollSpeed, double punchDamage, double punchSpeed, double punchRange,
        double jumpDamage, double jumpSpeed, double fireballDamage, double fireballSpeed, int fireballGhosts,
        double health, double maxHealth, int resistance, double walkingSpeed,
        boolean killConfirmation, UUID killNonce, String message) implements CustomPayload {
    public static final Id<TitanStatePayload> ID = new Id<>(Identifier.of("hexautils", "titan_state"));
    public static final PacketCodec<RegistryByteBuf, TitanStatePayload> CODEC = new PacketCodec<>() {
        @Override public TitanStatePayload decode(RegistryByteBuf buf) {
            return new TitanStatePayload(buf.readUuid(), buf.readVarInt(), buf.readUuid(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt(),
                    buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readDouble(),
                    buf.readBoolean(), buf.readUuid(), buf.readString(160));
        }
        @Override public void encode(RegistryByteBuf buf, TitanStatePayload value) {
            buf.writeUuid(value.boss); buf.writeVarInt(value.entityId); buf.writeUuid(value.session); buf.writeBoolean(value.open);
            buf.writeBoolean(value.defending); buf.writeBoolean(value.targeting); buf.writeBoolean(value.stopped); buf.writeBoolean(value.rolling);
            buf.writeDouble(value.rollDamage); buf.writeDouble(value.rollSpeed);
            buf.writeDouble(value.punchDamage); buf.writeDouble(value.punchSpeed); buf.writeDouble(value.punchRange);
            buf.writeDouble(value.jumpDamage); buf.writeDouble(value.jumpSpeed);
            buf.writeDouble(value.fireballDamage); buf.writeDouble(value.fireballSpeed); buf.writeVarInt(value.fireballGhosts);
            buf.writeDouble(value.health); buf.writeDouble(value.maxHealth); buf.writeVarInt(value.resistance);
            buf.writeDouble(value.walkingSpeed);
            buf.writeBoolean(value.killConfirmation); buf.writeUuid(value.killNonce); buf.writeString(value.message, 160);
        }
    };
    public static TitanStatePayload of(LimboTitanEntity titan, UUID session, boolean open, boolean confirmation, UUID nonce, String message) {
        var settings = titan.settings();
        return new TitanStatePayload(titan.getUuid(), titan.getId(), session, open,
                titan.isDefending(), titan.isTargeting(), titan.isStopped(), titan.combat().rolling(),
                settings.rollDamage, settings.rollSpeed, settings.punchDamage, settings.punchSpeed, settings.punchRange,
                settings.jumpDamage, settings.jumpSpeed, settings.fireballDamage, settings.fireballSpeed, settings.fireballGhosts,
                titan.effectiveHealth(), titan.effectiveMaxHealth(), titan.resistancePercent(), titan.walkingSpeed(),
                confirmation, confirmation ? nonce : TitanActionPayload.NO_CONFIRMATION, message);
    }
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
