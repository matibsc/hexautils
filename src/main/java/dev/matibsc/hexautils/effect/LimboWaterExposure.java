package dev.matibsc.hexautils.effect;

import dev.matibsc.hexautils.HexaUtils;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.DamageTiltS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Permanent per-player heart loss, without changing other health modifiers. */
public final class LimboWaterExposure {
    public static final int LOSS_INTERVAL_TICKS = 50;
    public static final float HEALTH_PER_HEART = 2.0f;
    public static final float MINIMUM_HEALTH = 2.0f;
    public static final Identifier MODIFIER_ID = Identifier.of(HexaUtils.MOD_ID, "limbo_water_health_decay");
    private static final String NBT_KEY = "HexaUtilsLimboWaterExposure";

    private double removedHealth;
    private int exposureTicks;

    public void tick(ServerPlayerEntity player, boolean touchingWater) {
        if (!player.isAlive()) return;
        double previousLoss = removedHealth;
        boolean lossStep = false;
        if (touchingWater) {
            if (++exposureTicks >= LOSS_INTERVAL_TICKS) {
                exposureTicks = 0;
                lossStep = true;
            }
        } else {
            exposureTicks = 0;
        }
        if (removedHealth > 0.0 || lossStep) apply(player, lossStep);
        if (lossStep && removedHealth > previousLoss) {
            notifyHeartLoss(player);
        }
    }

    private static void notifyHeartLoss(ServerPlayerEntity player) {
        if (player.networkHandler == null) return;
        // Vanilla client damage feedback provides the hurt sound, flash and camera movement.
        // No extra HP loss, armor wear, knockback or server invulnerability is introduced.
        player.networkHandler.sendPacket(new EntityDamageS2CPacket(player, player.getDamageSources().generic()));
        player.networkHandler.sendPacket(new DamageTiltS2CPacket(player.getId(), player.getYaw()));
    }

    public void apply(ServerPlayerEntity player) {
        apply(player, false);
    }

    private void apply(ServerPlayerEntity player, boolean lossStep) {
        var attribute = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (attribute == null) return;
        if (removedHealth <= 0.0 && !lossStep) {
            attribute.removeModifier(MODIFIER_ID);
            return;
        }

        // Vanilla multiplies ADD_VALUE modifiers too. Compensate so one step always removes
        // exactly two HP, including health boosts, equipment and percentage modifiers.
        double additive = attribute.getBaseValue();
        double baseMultiplier = 1.0;
        double totalMultiplier = 1.0;
        for (var modifier : attribute.getModifiers()) {
            if (modifier.id().equals(MODIFIER_ID)) continue;
            switch (modifier.operation()) {
                case ADD_VALUE -> additive += modifier.value();
                case ADD_MULTIPLIED_BASE -> baseMultiplier += modifier.value();
                case ADD_MULTIPLIED_TOTAL -> totalMultiplier *= 1.0 + modifier.value();
            }
        }
        double multiplier = baseMultiplier * totalMultiplier;
        double originalRaw = additive * multiplier;
        double original = attribute.getAttribute().value().clamp(originalRaw);
        if (!Double.isFinite(originalRaw) || !Double.isFinite(multiplier) || multiplier <= 0.0) {
            attribute.removeModifier(MODIFIER_ID);
            return;
        }
        double minimum = Math.min(original, MINIMUM_HEALTH);
        if (lossStep) {
            double remaining = Math.max(0.0, original - minimum - removedHealth);
            removedHealth += Math.min(HEALTH_PER_HEART, remaining);
        }
        double effectiveLoss = Math.min(removedHealth, Math.max(0.0, original - minimum));
        // Equipment bonuses are temporary attributes and return on the first tick after login.
        // Cap the effective penalty at one heart without reducing the saved permanent loss.
        if (effectiveLoss == 0.0) {
            attribute.removeModifier(MODIFIER_ID);
            return;
        }
        double target = Math.max(minimum, original - effectiveLoss);
        double amount = (target - originalRaw) / multiplier;
        updateModifier(attribute, amount);
        // Actual loss is capacity clamping; audiovisual hit feedback is sent only on a new step.
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    private static void updateModifier(EntityAttributeInstance attribute, double amount) {
        var current = attribute.getModifier(MODIFIER_ID);
        if (current != null && Math.abs(current.value() - amount) < 1.0e-9) return;
        attribute.removeModifier(MODIFIER_ID);
        attribute.addTemporaryModifier(new EntityAttributeModifier(MODIFIER_ID, amount,
                EntityAttributeModifier.Operation.ADD_VALUE));
    }

    public void reset(ServerPlayerEntity player) {
        removedHealth = 0.0;
        exposureTicks = 0;
        var attribute = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (attribute != null) attribute.removeModifier(MODIFIER_ID);
    }

    public void writeNbt(NbtCompound playerNbt) {
        if (removedHealth == 0.0 && exposureTicks == 0) {
            playerNbt.remove(NBT_KEY);
            return;
        }
        var nbt = new NbtCompound();
        nbt.putDouble("RemovedHealth", removedHealth);
        nbt.putInt("ExposureTicks", exposureTicks);
        playerNbt.put(NBT_KEY, nbt);
    }

    public void readNbt(NbtCompound playerNbt) {
        var nbt = playerNbt.getCompound(NBT_KEY);
        double savedLoss = nbt.getDouble("RemovedHealth");
        removedHealth = Double.isFinite(savedLoss) ? Math.max(0.0, savedLoss) : 0.0;
        // Older recovery counters and healing credits are deliberately ignored.
        exposureTicks = Math.clamp(nbt.getInt("ExposureTicks"), 0, LOSS_INTERVAL_TICKS - 1);
    }
}
