package dev.matibsc.hexautils.client.particle;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.ParticlesMode;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleGroup;
import net.minecraft.particle.SimpleParticleType;

import java.util.Optional;

/** A small drifting ash fleck, rendered by the normal vanilla particle batch. */
public final class LimboAmbientParticle extends SpriteBillboardParticle {
    public static final int MAX_LIFETIME_TICKS = 100;
    public static final int MAX_PARTICLES = 320;
    private static final ParticleGroup GROUP = new ParticleGroup(MAX_PARTICLES);
    private static final int[] COLORS = {0x93629F, 0x858187, 0xE28A46};

    private LimboAmbientParticle(ClientWorld world, double x, double y, double z, SpriteProvider sprites) {
        super(world, x, y, z);
        collidesWithWorld = false;
        gravityStrength = 0;
        velocityMultiplier = 1;
        maxAge = 80 + random.nextInt(MAX_LIFETIME_TICKS - 79);
        scale = 0.045f + random.nextFloat() * 0.045f;
        velocityX = (random.nextDouble() - 0.5) * 0.014;
        velocityY = -(0.006 + random.nextDouble() * 0.010);
        velocityZ = (random.nextDouble() - 0.5) * 0.014;
        setBoundingBoxSpacing(0.01f, 0.01f);
        setSprite(sprites);
        int color = COLORS[random.nextInt(COLORS.length)];
        float shade = 0.8f + random.nextFloat() * 0.2f;
        setColor((color >> 16 & 255) / 255f * shade,
                (color >> 8 & 255) / 255f * shade, (color & 255) / 255f * shade);
        setAlpha(0);
    }

    @Override
    public void tick() {
        if (MinecraftClient.getInstance().options.getParticles().getValue() == ParticlesMode.MINIMAL) {
            markDead();
            return;
        }
        super.tick();
        // Short fades avoid visible popping when ash appears or reaches its lifetime.
        setAlpha(Math.min(1, Math.min(age / 8f, (maxAge - age) / 16f)) * 0.95f);
    }

    @Override
    protected int getBrightness(float tickDelta) {
        return 0xF000F0;
    }

    @Override
    public ParticleTextureSheet getType() {
        return ParticleTextureSheet.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public Optional<ParticleGroup> getGroup() {
        return Optional.of(GROUP);
    }

    public static final class Factory implements ParticleFactory<SimpleParticleType> {
        private final SpriteProvider sprites;

        public Factory(SpriteProvider sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientWorld world,
                double x, double y, double z, double velocityX, double velocityY, double velocityZ) {
            return new LimboAmbientParticle(world, x, y, z, sprites);
        }
    }
}
