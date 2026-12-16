package dev.matibsc.hexautils.client.resurrection;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.*;
import org.lwjgl.opengl.GL11;

/** Additive emissive ribbons respect terrain depth without writing a translucent wall into it. */
final class ResurrectionRenderLayer extends RenderLayer {
    private ResurrectionRenderLayer() { super("resurrection", VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS,
            2_097_152, false, true, () -> {}, () -> {}); }
    static final RenderLayer ENERGY = of("hexautils_resurrection_energy", VertexFormats.POSITION_COLOR,
            VertexFormat.DrawMode.QUADS, 2_097_152, false, true, MultiPhaseParameters.builder()
                    .program(LIGHTNING_PROGRAM)
                    .transparency(new Transparency("hexautils_additive", () -> {
                        RenderSystem.enableBlend(); RenderSystem.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                    }, () -> { RenderSystem.disableBlend(); RenderSystem.defaultBlendFunc(); }))
                    .cull(DISABLE_CULLING).depthTest(LEQUAL_DEPTH_TEST).writeMaskState(COLOR_MASK).target(WEATHER_TARGET).build(false));
}
