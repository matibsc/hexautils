package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.GiantAnvilEntity;
import net.minecraft.block.AnvilBlock;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;

/** The actual vanilla baked block model and textures; the independent entity retains all physics. */
public final class GiantAnvilRenderer extends EntityRenderer<GiantAnvilEntity> {
    public GiantAnvilRenderer(EntityRendererFactory.Context context){super(context);shadowRadius=3;}
    @Override public Identifier getTexture(GiantAnvilEntity entity){return Identifier.ofVanilla("textures/atlas/blocks.png");}
    @Override public void render(GiantAnvilEntity entity,float yaw,float delta,MatrixStack matrices,VertexConsumerProvider providers,int light){
        matrices.push();
        // The tracked scale controls both the vanilla silhouette and the entity's physical footprint.
        float s=entity.scale();matrices.scale(s,s,s);matrices.translate(-0.5,0,-0.5);
        var state=Blocks.ANVIL.getDefaultState().with(AnvilBlock.FACING,Direction.NORTH);
        MinecraftClient.getInstance().getBlockRenderManager().renderBlockAsEntity(state,matrices,providers,light,OverlayTexture.DEFAULT_UV);
        matrices.pop();super.render(entity,yaw,delta,matrices,providers,light);
    }
}
