package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class LimboTitanModel extends GeoModel<LimboTitanEntity> {
    private static final Identifier MODEL = Identifier.of("hexautils", "geo/limbo_titan.geo.json");
    private static final Identifier TEXTURE = Identifier.of("hexautils", "textures/entity/limbo_titan.png");
    private static final Identifier ANIMATIONS = Identifier.of("hexautils", "animations/limbo_titan.animation.json");

    @Override public Identifier getModelResource(LimboTitanEntity titan) { return MODEL; }
    @Override public Identifier getTextureResource(LimboTitanEntity titan) { return TEXTURE; }
    @Override public Identifier getAnimationResource(LimboTitanEntity titan) { return ANIMATIONS; }
}
