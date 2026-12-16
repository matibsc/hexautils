package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.TikiKingEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class TikiKingModel extends GeoModel<TikiKingEntity> {
    private static final Identifier MODEL = Identifier.of("hexautils", "geo/tiki_king.geo.json");
    private static final Identifier TEXTURE = Identifier.of("hexautils", "textures/entity/tiki_king.png");
    private static final Identifier ANIMATIONS = Identifier.of("hexautils", "animations/tiki_king.animation.json");
    @Override public Identifier getModelResource(TikiKingEntity entity) { return MODEL; }
    @Override public Identifier getTextureResource(TikiKingEntity entity) { return TEXTURE; }
    @Override public Identifier getAnimationResource(TikiKingEntity entity) { return ANIMATIONS; }
}
