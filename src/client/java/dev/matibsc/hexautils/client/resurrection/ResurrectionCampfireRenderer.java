package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.resurrection.ResurrectionCampfireBlockEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public final class ResurrectionCampfireRenderer extends GeoBlockRenderer<ResurrectionCampfireBlockEntity> {
    public static final float GROUND_OFFSET = 0.28f;

    public ResurrectionCampfireRenderer() { super(new ResurrectionCampfireModel()); }

    @Override public boolean rendersOutsideBoundingBox(ResurrectionCampfireBlockEntity block) { return true; }
    @Override public int getRenderDistance() { return 96; }

    @Override public RenderLayer getRenderType(ResurrectionCampfireBlockEntity block, Identifier texture,
                                               VertexConsumerProvider provider, float partialTick) {
        return RenderLayer.getEntityCutoutNoCull(texture);
    }

    @Override public void preRender(MatrixStack matrices, ResurrectionCampfireBlockEntity block, BakedGeoModel model,
                                    VertexConsumerProvider provider, VertexConsumer buffer, boolean reRender,
                                    float partialTick, int light, int overlay, int colour) {
        matrices.translate(0, GROUND_OFFSET, 0);
        super.preRender(matrices, block, model, provider, buffer, reRender, partialTick, light, overlay, colour);
    }

    @Override public void renderRecursively(MatrixStack matrices, ResurrectionCampfireBlockEntity block, GeoBone bone,
                                            RenderLayer layer, VertexConsumerProvider provider, VertexConsumer buffer,
                                            boolean reRender, float partialTick, int light, int overlay, int colour) {
        // The supplied atlas animates sixteen cutout fire planes; only those planes emit light.
        int emittedLight = bone.getName().startsWith("fire") || ResurrectionLighting.intensity() > 0
                ? ResurrectionLighting.FULLBRIGHT : light;
        super.renderRecursively(matrices, block, bone, layer, provider, buffer, reRender, partialTick, emittedLight, overlay, colour);
    }
}
