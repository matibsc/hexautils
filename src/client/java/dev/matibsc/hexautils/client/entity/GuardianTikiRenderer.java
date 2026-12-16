package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexConsumer;

public final class GuardianTikiRenderer extends GeoEntityRenderer<GuardianTikiEntity> {
    public GuardianTikiRenderer(EntityRendererFactory.Context context) {
        super(context, new GuardianTikiModel());
        shadowRadius = 1.3f;
    }
    @Override public void preRender(MatrixStack matrices,GuardianTikiEntity entity,BakedGeoModel model,
            VertexConsumerProvider buffers,VertexConsumer vertices,boolean reRender,float delta,int light,int overlay,int color){
        if(entity.isCrushed())matrices.scale(1,entity.crushedScaleY(),1);
        super.preRender(matrices,entity,model,buffers,vertices,reRender,delta,light,overlay,color);
    }
}
