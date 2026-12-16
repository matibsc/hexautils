package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.entity.titan.TitanCombat;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.util.math.MatrixStack;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class LimboTitanRenderer extends GeoEntityRenderer<LimboTitanEntity> {
    public LimboTitanRenderer(EntityRendererFactory.Context context) {
        super(context, new LimboTitanModel());
        shadowRadius = 2.0f;
    }

    @Override protected void applyRotations(LimboTitanEntity titan, MatrixStack matrices, float age,
            float bodyYaw, float delta, float scale) {
        // The shared mouth transform uses this authoritative yaw, including the first frame and late tracking.
        if (titan.isAlive() && titan.visualAttack() == TitanCombat.FIREBALL && titan.attackAge(delta) < titan.attackDuration())
            bodyYaw = titan.attackYaw();
        super.applyRotations(titan, matrices, age, bodyYaw, delta, scale);
    }

    @Override public boolean shouldRender(LimboTitanEntity titan, Frustum frustum, double x, double y, double z) {
        // Arms and rolling poses extend beyond the physical collision box supplied by the server.
        return titan.shouldRender(x, y, z)
                && frustum.isVisible(titan.getBoundingBox().expand(3.4, 3.0, 3.4));
    }
}
