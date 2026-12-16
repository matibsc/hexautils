package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.resurrection.ResurrectionAtmospherePalette;

/** No saved client/world settings: intensity comes solely from nearby active server ritual events. */
public final class ResurrectionLighting {
    public static final int FULLBRIGHT = 0x00F000F0;
    private ResurrectionLighting() { }
    public static float intensity() { return ResurrectionAtmospherePalette.clamp(ResurrectionClientEffect.darkness()); }
}
