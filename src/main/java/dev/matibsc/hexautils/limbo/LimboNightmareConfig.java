package dev.matibsc.hexautils.limbo;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.PersistentState;

/** World-owned changes are saved once in the overworld, shared by every dimension. */
public final class LimboNightmareConfig extends PersistentState {
    public static final String SAVE_ID = "hexautils_limbo_changes";
    public static final int DEFAULT_PROBABILITY = 10;
    private static final Type<LimboNightmareConfig> TYPE =
            new Type<>(LimboNightmareConfig::new, LimboNightmareConfig::readNbt, null);
    private boolean pesadillaLimboEnabled = true;
    private int pesadillaLimboProbability = DEFAULT_PROBABILITY;

    public static LimboNightmareConfig get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, SAVE_ID);
    }

    public boolean enabled() { return pesadillaLimboEnabled; }
    public int probability() { return pesadillaLimboProbability; }

    public void setEnabled(boolean enabled) {
        if (pesadillaLimboEnabled != enabled) {
            pesadillaLimboEnabled = enabled;
            markDirty();
        }
    }

    public void setProbability(int probability) {
        if (probability < 1 || probability > 100) throw new IllegalArgumentException("Probability must be between 1 and 100");
        if (pesadillaLimboProbability != probability) {
            pesadillaLimboProbability = probability;
            markDirty();
        }
    }

    /** One uniform integer draw: 1 selects exactly one outcome out of 100; 100 selects all. */
    public boolean roll(Random random) {
        return pesadillaLimboEnabled && random.nextInt(100) < pesadillaLimboProbability;
    }

    public static LimboNightmareConfig readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var state = new LimboNightmareConfig();
        if (nbt.contains("pesadillaLimboEnabled", NbtElement.BYTE_TYPE))
            state.pesadillaLimboEnabled = nbt.getBoolean("pesadillaLimboEnabled");
        if (nbt.contains("pesadillaLimboProbability", NbtElement.NUMBER_TYPE))
            state.pesadillaLimboProbability = MathHelper.clamp(nbt.getInt("pesadillaLimboProbability"), 1, 100);
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putInt("Version", 1);
        nbt.putBoolean("pesadillaLimboEnabled", pesadillaLimboEnabled);
        nbt.putInt("pesadillaLimboProbability", pesadillaLimboProbability);
        return nbt;
    }
}
