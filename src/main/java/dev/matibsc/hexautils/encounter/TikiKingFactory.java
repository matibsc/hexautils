package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.registry.ModEntities;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

/** Creates the king actor without resetting the encounter's shared health. */
public final class TikiKingFactory {
    private TikiKingFactory() {}
    public static TikiKingActor spawn(ServerWorld world, GuardianTikiEntity guardian, Vec3d position) {
        TikiKingActor actor = ModEntities.TIKI_KING.create(world);
        if (actor == null) throw new IllegalStateException("Cannot create Tiki King actor");
        actor.bind(guardian);
        actor.body().refreshPositionAndAngles(position.x, position.y, position.z, guardian.getYaw(), 0);
        actor.syncHealth(guardian.encounter().kingHealth(), guardian.encounter().kingMaxHealth());
        if (!world.spawnEntity(actor.body())) throw new IllegalStateException("Cannot spawn Tiki King actor");
        return actor;
    }
}
