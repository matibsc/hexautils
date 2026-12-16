package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.entity.GrimReaperEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

/** Both provided models use the same original texture atlas. */
public final class GrimReaperModel<T extends GrimReaperEntity> extends GeoModel<T> {
    private static final Identifier TEXTURE = Identifier.of(HexaUtils.MOD_ID, "textures/entity/grim_reaper.png");
    private final Identifier model;
    private final Identifier animations;

    public GrimReaperModel(String variant) {
        model = Identifier.of(HexaUtils.MOD_ID, "geo/" + variant + ".geo.json");
        animations = Identifier.of(HexaUtils.MOD_ID, "animations/" + variant + ".animation.json");
    }

    @Override public Identifier getModelResource(T entity) { return model; }
    @Override public Identifier getTextureResource(T entity) { return TEXTURE; }
    @Override public Identifier getAnimationResource(T entity) { return animations; }
}
