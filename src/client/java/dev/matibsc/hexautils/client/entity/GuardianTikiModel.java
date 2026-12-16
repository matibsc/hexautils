package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class GuardianTikiModel extends GeoModel<GuardianTikiEntity> {
    private static final Identifier MODEL = Identifier.of("hexautils", "geo/guardian_tiki.geo.json");
    private static final Identifier TEXTURE = Identifier.of("hexautils", "textures/entity/guardian_tiki.png");
    private static final Identifier ANIMATIONS = Identifier.of("hexautils", "animations/guardian_tiki.animation.json");
    @Override public Identifier getModelResource(GuardianTikiEntity entity) { return MODEL; }
    @Override public Identifier getTextureResource(GuardianTikiEntity entity) { return TEXTURE; }
    @Override public Identifier getAnimationResource(GuardianTikiEntity entity) { return ANIMATIONS; }
}
