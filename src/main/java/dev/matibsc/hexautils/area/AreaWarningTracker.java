package dev.matibsc.hexautils.area;

import dev.matibsc.hexautils.network.AreaWarningPayload;
import net.minecraft.util.Identifier;
import java.util.*;

/** Transition state only; no repeated events while staying in A or moving from A to overlapping B. */
public final class AreaWarningTracker {
    private final Map<UUID, AreaWarningPayload> states = new HashMap<>();
    public AreaWarningPayload update(UUID player, Identifier dimension, boolean active) {
        var previous = states.get(player);
        if (previous != null && previous.active() == active && previous.dimension().equals(dimension)) return null;
        var next = new AreaWarningPayload(dimension, active); states.put(player, next);
        return previous == null && !active ? null : next;
    }
    public void forget(UUID player) { states.remove(player); }
    public void clear() { states.clear(); }
}
