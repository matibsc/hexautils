package dev.matibsc.hexautils.client.entity;

import dev.matibsc.hexautils.entity.TikiWarriorEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class TikiWarriorModel extends GeoModel<TikiWarriorEntity> {
    private static final Identifier MODEL = Identifier.of("hexautils", "geo/tiki_warrior.geo.json");
    private static final Identifier ANIMATION = Identifier.of("hexautils", "animations/tiki_warrior.animation.json");
    private static final Identifier NORMAL = Identifier.of("hexautils", "textures/entity/tiki_warrior.png");
    private static final Identifier IRON = Identifier.of("hexautils", "textures/entity/iron_tiki_warrior.png");

    @Override public Identifier getModelResource(TikiWarriorEntity entity) { return MODEL; }
    @Override public Identifier getTextureResource(TikiWarriorEntity entity) { return entity.isIron() ? IRON : NORMAL; }
    @Override public Identifier getAnimationResource(TikiWarriorEntity entity) { return ANIMATION; }
}
