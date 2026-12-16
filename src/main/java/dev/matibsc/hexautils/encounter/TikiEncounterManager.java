package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.entity.GiantAnvilEntity;
import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Deferred cleanup also covers helpers whose chunks were unloaded when their guardian died. */
public final class TikiEncounterManager extends PersistentState {
    public static final String TEXT_TAG = "hexautils_tiki_plate:";
    private static final Type<TikiEncounterManager> TYPE = new Type<>(TikiEncounterManager::new, (nbt, lookup) -> {
        var state = new TikiEncounterManager();
        for (var value : nbt.getList("EndedGuardians", 8)) {
            try { state.ended.add(UUID.fromString(value.asString())); } catch (IllegalArgumentException ignored) { }
        }
        for(var value:nbt.getList("RetiredHelpers",8))try{state.retired.add(UUID.fromString(value.asString()));}catch(IllegalArgumentException ignored){}
        return state;
    }, null);
    private final Set<UUID> ended = new HashSet<>();
    private final Set<UUID> retired = new HashSet<>();
    public static TikiEncounterManager get(ServerWorld world) { return world.getPersistentStateManager().getOrCreate(TYPE, "hexautils_tiki_encounters"); }
    public void end(UUID guardian) { if (ended.add(guardian)) markDirty(); }
    public void retire(UUID helper) { if(retired.add(helper))markDirty(); }
    public static void initialize() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            UUID owner = entity instanceof GiantAnvilEntity anvil ? anvil.guardianId()
                    : entity instanceof TikiKingActor actor ? actor.guardianId() : null;
            if (owner == null) for (String tag : entity.getCommandTags()) if (tag.startsWith(TEXT_TAG)) {
                try { owner = UUID.fromString(tag.substring(TEXT_TAG.length())); } catch (IllegalArgumentException ignored) { }
            }
            if (get(world).retired.contains(entity.getUuid()) || owner != null && get(world).ended.contains(owner)) entity.discard();
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof GuardianTikiEntity guardian && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy())
                guardian.encounter().cleanup();
            else if(entity.getRemovalReason()!=null && entity.getRemovalReason().shouldDestroy()){
                UUID owner=entity instanceof GiantAnvilEntity anvil?anvil.guardianId():entity instanceof TikiKingActor actor?actor.guardianId():null;
                if(owner==null)for(String tag:entity.getCommandTags())if(tag.startsWith(TEXT_TAG))try{owner=UUID.fromString(tag.substring(TEXT_TAG.length()));}catch(IllegalArgumentException ignored){}
                if(owner!=null && world.getEntity(owner) instanceof GuardianTikiEntity guardian)guardian.encounter().helperDestroyed(entity);
            }
        });
    }
    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        var list = new NbtList(); for (UUID id : ended) list.add(NbtString.of(id.toString()));
        nbt.put("EndedGuardians", list);
        var helpers=new NbtList();for(UUID id:retired)helpers.add(NbtString.of(id.toString()));nbt.put("RetiredHelpers",helpers);return nbt;
    }
}
