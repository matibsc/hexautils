package dev.matibsc.hexautils.resurrection;

import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.math.value.Constant;

import java.util.List;

/** Stateless seeking preserves GeckoLib's original easing curves for observers joining mid-ritual. */
public final class ResurrectionAnimationSampler {
    private ResurrectionAnimationSampler() { }

    public static double sample(List<Keyframe<MathValue>> frames, double tick, boolean rotation, int axis, double fallback) {
        if (frames.isEmpty()) return fallback;
        tick = Double.isFinite(tick) ? Math.max(0, tick) : 0;
        double elapsed = 0;
        Keyframe<MathValue> selected = frames.getLast();
        double local = selected.length();
        for (var frame : frames) {
            double next = elapsed + frame.length();
            if (next > tick) {
                selected = frame; local = tick - elapsed; break;
            }
            elapsed = next;
        }
        double start = value(selected.startValue(), rotation, axis);
        double end = value(selected.endValue(), rotation, axis);
        return EasingType.lerpWithOverride(new AnimationPoint(selected, local, selected.length(), start, end), null);
    }

    private static double value(MathValue value, boolean rotation, int axis) {
        double result = value.get();
        // Gecko's baker has already converted constants to radians and flipped Bedrock X/Y.
        if (rotation && !(value instanceof Constant)) {
            result = Math.toRadians(result);
            if (axis == 0 || axis == 1) result *= -1;
        }
        return result;
    }
}
