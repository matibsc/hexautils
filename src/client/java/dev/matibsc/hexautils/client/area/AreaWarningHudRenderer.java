package dev.matibsc.hexautils.client.area;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.matibsc.hexautils.area.WarningOverlayLayout;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

public final class AreaWarningHudRenderer {
    private static final Identifier TEXTURE = Identifier.of("hexautils", "textures/gui/area_warning.png");
    public static void initialize() {
        HudRenderCallback.EVENT.register((context, counter) -> {
            var client = MinecraftClient.getInstance(); float alpha = AreaWarningClient.opacity();
            if (alpha <= 0 || client.world == null || client.player == null) return;
            var layout = WarningOverlayLayout.cover(context.getScaledWindowWidth(), context.getScaledWindowHeight());
            context.getMatrices().push();
            RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShaderColor(1, 1, 1, alpha);
            try {
                context.getMatrices().translate(layout.x(), layout.y(), 0);
                context.getMatrices().scale((float)layout.scale(), (float)layout.scale(), 1);
                context.drawTexture(TEXTURE, 0, 0, 0, 0, 1920, 1080, 1920, 1080);
            } finally { context.getMatrices().pop(); RenderSystem.setShaderColor(1, 1, 1, 1); RenderSystem.disableBlend(); }
        });
    }
}
