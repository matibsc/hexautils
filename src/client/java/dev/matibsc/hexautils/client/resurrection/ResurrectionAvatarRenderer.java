package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.HexaUtils;
import dev.matibsc.hexautils.resurrection.ResurrectionAnimationSampler;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Map;

/** One lightweight instance per ritual; draws the supplied rig with the player's actual skin. */
public final class ResurrectionAvatarRenderer {
    public static final double ANIMATION_LENGTH = 12.5;
    public static final double VISIBLE_ANIMATION_END = 12.1599;
    private final Avatar avatar = new Avatar();
    private final AvatarRenderer renderer = new AvatarRenderer();

    /** Matrices must already point at the server-controlled player's interpolated feet. */
    public void render(MatrixStack matrices, VertexConsumerProvider consumers, int light,
                       Identifier skin, double animationSeconds, float alpha) {
        if (skin == null || !Float.isFinite(alpha) || alpha <= 0) return;
        avatar.skin = skin;
        avatar.seconds = Math.min(ANIMATION_LENGTH, Math.max(0, Double.isFinite(animationSeconds) ? animationSeconds : 0));
        avatar.alpha = Math.min(1, alpha);
        var layer = RenderLayer.getEntityTranslucent(skin);
        renderer.render(matrices, avatar, consumers, layer, consumers.getBuffer(layer), light, 0);
    }

    /** Fits the storyboard's 18–31s appearance/ascent/descent without its final hidden frame. */
    public static double animationSecondsForSequence(double ritualSeconds) {
        return Math.max(0, Math.min(1, (ritualSeconds - 18) / 13)) * VISIBLE_ANIMATION_END;
    }

    private static final class Avatar implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        private Identifier skin;
        private double seconds;
        private float alpha;
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) { }
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
        @Override public double getTick(Object object) { return seconds * 20; }
    }

    private static final class AvatarModel extends GeoModel<Avatar> {
        private static final Identifier MODEL = Identifier.of(HexaUtils.MOD_ID, "geo/wide_player.geo.json");
        private static final Identifier ANIMATIONS = Identifier.of(HexaUtils.MOD_ID, "animations/wide_player.animation.json");
        private static final Map<String, String> ALIASES = Map.of(
                "left_foot", "left_leg_2", "right_foot", "right_leg_2", "body_upper", "body_2",
                "left_hand", "left_arm_2", "right_hand", "right_arm_2");

        @Override public Identifier getModelResource(Avatar avatar) { return MODEL; }
        @Override public Identifier getTextureResource(Avatar avatar) { return avatar.skin; }
        @Override public Identifier getAnimationResource(Avatar avatar) { return ANIMATIONS; }

        @Override public void handleAnimations(Avatar avatar, long instance, AnimationState<Avatar> state, float partialTick) {
            // Absolute evaluation avoids restarting on culling, camera changes or late S2C snapshots.
            for (GeoBone bone : getAnimationProcessor().getRegisteredBones()) {
                var initial = bone.getInitialSnapshot();
                bone.setRotX(initial.getRotX()); bone.setRotY(initial.getRotY()); bone.setRotZ(initial.getRotZ());
                bone.setPosX(initial.getOffsetX()); bone.setPosY(initial.getOffsetY()); bone.setPosZ(initial.getOffsetZ());
                bone.setScaleX(initial.getScaleX()); bone.setScaleY(initial.getScaleY()); bone.setScaleZ(initial.getScaleZ());
            }
            var animation = getAnimation(avatar, "revive");
            if (animation == null) return;
            double tick = Math.min(animation.length(), avatar.seconds * 20);
            for (BoneAnimation track : animation.boneAnimations()) {
                GeoBone bone = getAnimationProcessor().getBone(track.boneName());
                if (bone != null) apply(bone, track, tick, false, track.boneName().equals("wide_player"));
            }
            for (BoneAnimation track : animation.boneAnimations()) {
                String alias = ALIASES.get(track.boneName());
                if (alias == null) continue;
                GeoBone bone = getAnimationProcessor().getBone(alias);
                if (bone != null) apply(bone, track, tick, true, false);
            }
        }

        private static void apply(GeoBone bone, BoneAnimation track, double tick, boolean additive, boolean rootMotion) {
            var rotation = track.rotationKeyFrames();
            if (!rotation.xKeyframes().isEmpty()) {
                var initial = bone.getInitialSnapshot();
                bone.setRotX((float)sample(rotation, 0, tick, true, 0) + (additive ? bone.getRotX() : initial.getRotX()));
                bone.setRotY((float)sample(rotation, 1, tick, true, 0) + (additive ? bone.getRotY() : initial.getRotY()));
                bone.setRotZ((float)sample(rotation, 2, tick, true, 0) + (additive ? bone.getRotZ() : initial.getRotZ()));
            }
            var position = track.positionKeyFrames();
            if (!rootMotion && !position.xKeyframes().isEmpty()) {
                bone.setPosX((float)sample(position, 0, tick, false, 0) + (additive ? bone.getPosX() : 0));
                bone.setPosY((float)sample(position, 1, tick, false, 0) + (additive ? bone.getPosY() : 0));
                bone.setPosZ((float)sample(position, 2, tick, false, 0) + (additive ? bone.getPosZ() : 0));
            }
            var scale = track.scaleKeyFrames();
            if (!scale.xKeyframes().isEmpty()) {
                bone.setScaleX((float)sample(scale, 0, tick, false, 1));
                bone.setScaleY((float)sample(scale, 1, tick, false, 1));
                bone.setScaleZ((float)sample(scale, 2, tick, false, 1));
            }
        }

        private static double sample(KeyframeStack<Keyframe<MathValue>> frames, int axis, double tick, boolean rotation, double fallback) {
            return ResurrectionAnimationSampler.sample(switch (axis) {
                case 0 -> frames.xKeyframes(); case 1 -> frames.yKeyframes(); default -> frames.zKeyframes();
            }, tick, rotation, axis, fallback);
        }
    }

    private static final class AvatarRenderer extends GeoObjectRenderer<Avatar> {
        private AvatarRenderer() { super(new AvatarModel()); }
        @Override public long getInstanceId(Avatar avatar) { return 0; }
        @Override public Color getRenderColor(Avatar avatar, float partial, int light) {
            return Color.ofRGBA(1f, 1f, 1f, avatar.alpha);
        }
        @Override public void preRender(MatrixStack matrices, Avatar avatar, BakedGeoModel model,
                                        VertexConsumerProvider consumers, VertexConsumer buffer, boolean reRender,
                                        float partial, int light, int overlay, int colour) {
            objectRenderTranslations = new Matrix4f(matrices.peek().getPositionMatrix());
            // GeoObjectRenderer's normal +0.5/+0.51 item offset would detach this avatar from its player.
            scaleModelForRender(scaleWidth, scaleHeight, matrices, avatar, model, reRender, partial, light, overlay);
        }
    }
}
