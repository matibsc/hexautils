package dev.matibsc.hexautils.client.world;

import dev.matibsc.hexautils.world.limbo.LimboWorldgen;
import net.fabricmc.fabric.api.client.rendering.v1.DimensionRenderingRegistry;
import net.minecraft.client.render.DimensionEffects;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/** Dark enclosed sky, with black distant air fog and dense violet Limbo water. */
public final class LimboDimensionEffects extends DimensionEffects {
    public static final float MIN_AIR_FOG_START = 64.0f;
    public static final float AIR_FOG_START_FRACTION = 0.72f;
    public static final float AIR_FOG_END_EXTRA = 32.0f;
    public static final float WATER_FOG_START = 0.0f;
    public static final float WATER_FOG_END = 10.0f;
    public static final int WATER_FOG_COLOR = 0xC28ACF;

    private LimboDimensionEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    public static void initialize() {
        DimensionRenderingRegistry.registerDimensionEffects(LimboWorldgen.ID, new LimboDimensionEffects());
    }

    @Override public Vec3d adjustFogColor(Vec3d color, float sunHeight) { return Vec3d.ZERO; }
    @Override public boolean useThickFog(int cameraX, int cameraZ) { return false; }
    @Override public @Nullable float[] getFogColorOverride(float skyAngle, float tickDelta) { return null; }
}
