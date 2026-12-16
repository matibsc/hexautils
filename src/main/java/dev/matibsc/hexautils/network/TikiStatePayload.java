package dev.matibsc.hexautils.network;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public record TikiStatePayload(UUID boss, int entityId, UUID session, boolean open, boolean defending,
        boolean targeting, boolean stopped, double spinDamage, double spinSpeed,
        double dashMinimumDistance, double dashSpeed, int dashDuration, double health, double maxHealth,
        int resistance, boolean killConfirmation, boolean stunned, int plateX, int plateY, int plateZ,
        int anvilX, int anvilY, int anvilZ, boolean kingStats, double kingHealth, double kingMaxHealth,
        int kingResistance, boolean kingHealthEditable, String message) implements CustomPayload {
    public static final Id<TikiStatePayload> ID = new Id<>(Identifier.of("hexautils", "tiki_state"));
    public static final PacketCodec<RegistryByteBuf, TikiStatePayload> CODEC = new PacketCodec<>() {
        @Override public TikiStatePayload decode(RegistryByteBuf buf) {
            return new TikiStatePayload(buf.readUuid(), buf.readVarInt(), buf.readUuid(), buf.readBoolean(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt(),
                    buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                    buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readBoolean(), buf.readString(160));
        }
        @Override public void encode(RegistryByteBuf buf, TikiStatePayload v) {
            buf.writeUuid(v.boss); buf.writeVarInt(v.entityId); buf.writeUuid(v.session); buf.writeBoolean(v.open);
            buf.writeBoolean(v.defending); buf.writeBoolean(v.targeting); buf.writeBoolean(v.stopped);
            buf.writeDouble(v.spinDamage); buf.writeDouble(v.spinSpeed); buf.writeDouble(v.dashMinimumDistance); buf.writeDouble(v.dashSpeed);
            buf.writeVarInt(v.dashDuration); buf.writeDouble(v.health); buf.writeDouble(v.maxHealth);
            buf.writeVarInt(v.resistance); buf.writeBoolean(v.killConfirmation); buf.writeBoolean(v.stunned);
            buf.writeInt(v.plateX); buf.writeInt(v.plateY); buf.writeInt(v.plateZ);
            buf.writeInt(v.anvilX); buf.writeInt(v.anvilY); buf.writeInt(v.anvilZ);
            buf.writeBoolean(v.kingStats); buf.writeDouble(v.kingHealth); buf.writeDouble(v.kingMaxHealth);
            buf.writeVarInt(v.kingResistance); buf.writeBoolean(v.kingHealthEditable); buf.writeString(v.message, 160);
        }
    };
    public static TikiStatePayload of(GuardianTikiEntity tiki, UUID session, boolean open, String message) {
        return of(tiki, session, open, false, message);
    }
    public static TikiStatePayload of(GuardianTikiEntity tiki, UUID session, boolean open, boolean killConfirmation, String message) {
        return of(tiki, session, open, killConfirmation, false, message);
    }
    public static TikiStatePayload of(GuardianTikiEntity tiki, UUID session, boolean open, boolean killConfirmation, boolean kingStats, String message) {
        var settings = tiki.settings();
        var plates = settings.platePosition() == null ? tiki.getBlockPos() : settings.platePosition();
        var home = settings.anvilHome() == null ? tiki.getBlockPos().up(80) : settings.anvilHome();
        return new TikiStatePayload(tiki.getUuid(), tiki.getId(), session, open, tiki.isDefending(), tiki.isTargeting(), tiki.isStopped(),
                settings.spinDamage, settings.spinSpeed, settings.dashMinimumDistance, settings.dashSpeed, settings.dashDuration,
                tiki.effectiveHealth(), tiki.effectiveMaxHealth(), tiki.resistancePercent(), killConfirmation,
                tiki.isStunned(), plates.getX(), plates.getY(), plates.getZ(), home.getX(), home.getY(), home.getZ(),
                kingStats, tiki.encounter().kingHealth(), tiki.encounter().kingMaxHealth(), tiki.encounter().kingResistancePercent(),
                tiki.encounter().canAdjustKingHealth(), message);
    }
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
