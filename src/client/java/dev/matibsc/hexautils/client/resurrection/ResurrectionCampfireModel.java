package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.resurrection.ResurrectionCampfireBlockEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

public final class ResurrectionCampfireModel extends GeoModel<ResurrectionCampfireBlockEntity> {
    private static final Identifier MODEL = Identifier.of(HexaUtils.MOD_ID, "geo/fogata.geo.json");
    private static final Identifier TEXTURE = Identifier.of(HexaUtils.MOD_ID, "textures/block/fogata_red_fire.png");
    private static final Identifier ANIMATIONS = Identifier.of(HexaUtils.MOD_ID, "animations/fogata.animation.json");

    @Override public Identifier getModelResource(ResurrectionCampfireBlockEntity block) { return MODEL; }
    @Override public Identifier getTextureResource(ResurrectionCampfireBlockEntity block) { return TEXTURE; }
    @Override public Identifier getAnimationResource(ResurrectionCampfireBlockEntity block) { return ANIMATIONS; }
}
