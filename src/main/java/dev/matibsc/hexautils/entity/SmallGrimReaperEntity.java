package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.config.GrimReaperConfig;
import dev.matibsc.hexautils.limbo.LimboTeleportManager;
import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;

/** A successful physical melee hit requests one transfer; the manager handles cross-entity deduplication. */
public final class SmallGrimReaperEntity extends GrimReaperEntity {
    public static final float WIDTH = 0.65f, HEIGHT = 1.8f, MODEL_SCALE = 1.4f;

    public SmallGrimReaperEntity(EntityType<? extends SmallGrimReaperEntity> type, World world) {
        super(type, world);
        experiencePoints = 10;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return attributes(GrimReaperConfig.get().smallGrimReaper);
    }

    @Override protected boolean hasWalkingAttackAnimation() { return false; }

    @Override public boolean tryAttack(Entity target) {
        if (target instanceof ServerPlayerEntity player && LimboTeleportManager.isPending(player.getUuid())) return false;
        boolean connected = super.tryAttack(target);
        if (connected && target instanceof ServerPlayerEntity player
                && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && !player.getWorld().getRegistryKey().equals(LimboWorldgen.WORLD_KEY)) {
            LimboTeleportManager.send(player);
        }
        return connected;
    }
}
