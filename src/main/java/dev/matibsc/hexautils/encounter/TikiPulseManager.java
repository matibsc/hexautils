package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.entity.*;
import dev.matibsc.hexautils.network.TikiPulsePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.*;
import net.minecraft.registry.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import java.util.*;

/** Server waves survive their temporary king actor; the expanding front strikes each player once. */
public final class TikiPulseManager {
    public static final RegistryKey<DamageType> DAMAGE=RegistryKey.of(RegistryKeys.DAMAGE_TYPE,Identifier.of("hexautils","tiki_king_pulse"));
    private static final Map<ServerWorld,List<Wave>> waves=new HashMap<>();
    private static final class Wave {
        final UUID guardian;
        final TikiPulsePayload visual;
        final DamageSource source;
        final double damage,knockback,up;
        final Set<UUID> hit=new HashSet<>();
        final Set<UUID> viewers=new HashSet<>();
        final Map<UUID,Box> previousPlayers=new HashMap<>();
        int lastAge;
        Wave(GuardianTikiEntity owner,TikiPulsePayload visual){
            guardian=owner.getUuid();this.visual=visual;
            // The source stays at the actual wave center, even if the cat runs away or despawns.
            source=new DamageSource(owner.getWorld().getRegistryManager().get(RegistryKeys.DAMAGE_TYPE).entryOf(DAMAGE),visual.origin());
            var config=TikiEncounterConfig.get();damage=config.kingExplosionDamage;knockback=config.kingExplosionKnockback;up=config.kingExplosionKnockbackUp;
        }
    }
    private TikiPulseManager(){}
    public static void initialize(){
        PayloadTypeRegistry.playS2C().register(TikiPulsePayload.ID,TikiPulsePayload.CODEC);
        ServerTickEvents.END_WORLD_TICK.register(TikiPulseManager::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server->waves.clear());
    }
    public static void emit(ServerWorld world,GuardianTikiEntity guardian,Entity king){
        var config=TikiEncounterConfig.get();
        var visual=new TikiPulsePayload(UUID.randomUUID(),world.getRegistryKey().getValue(),king.getPos().add(0,0.35,0),world.getTime(),
                (float)config.kingExplosionRadius,config.kingExplosionDuration,config.kingExplosionParticleCount);
        var wave=new Wave(guardian,visual);waves.computeIfAbsent(world,key->new ArrayList<>()).add(wave);
        for(var player:world.getPlayers())sendVisual(wave,player);
    }
    private static void sendVisual(Wave wave,ServerPlayerEntity player){
        if(!wave.viewers.contains(player.getUuid())&&player.squaredDistanceTo(wave.visual.origin())<=80*80&&ServerPlayNetworking.canSend(player,TikiPulsePayload.ID)){
            wave.viewers.add(player.getUuid());ServerPlayNetworking.send(player,wave.visual);
        }
    }
    public static void cancel(UUID guardian){for(var active:waves.values())active.removeIf(wave->wave.guardian.equals(guardian));}
    private static void tick(ServerWorld world){
        var active=waves.get(world);if(active==null)return;
        for(var wave:active){
            int age=(int)Math.clamp(world.getTime()-wave.visual.start(),0,wave.visual.duration());
            double previous=TikiPulseMotion.radius(wave.lastAge,wave.visual.radius(),wave.visual.duration());
            double current=TikiPulseMotion.radius(age,wave.visual.radius(),wave.visual.duration());
            for(var player:world.getPlayers()){
                sendVisual(wave,player);
                if(age<=wave.lastAge||!GuardianTikiEntity.validPlayer(player)||wave.hit.contains(player.getUuid()))continue;
                Box box=player.getBoundingBox(),old=wave.previousPlayers.put(player.getUuid(),box);
                if(!TikiPulseMotion.crosses(old==null?box:box.union(old),wave.visual.origin(),previous,current))continue;
                wave.hit.add(player.getUuid());double y=player.getVelocity().y;
                if(player.damage(wave.source,(float)wave.damage))
                    TikiPlayerImpact.push(player,player.getPos().subtract(wave.visual.origin()),wave.knockback,wave.up,y,false);
            }
            wave.lastAge=age;
        }
        active.removeIf(wave->world.getTime()-wave.visual.start()>=wave.visual.duration());
        if(active.isEmpty())waves.remove(world);
    }
}
