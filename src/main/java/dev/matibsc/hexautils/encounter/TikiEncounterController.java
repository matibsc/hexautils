package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.entity.*;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModBlocks;
import dev.matibsc.hexautils.block.TikiPressurePlateBlock;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.*;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import java.util.List;

/** All encounter decisions and persistent health live here, owned by one guardian. */
public final class TikiEncounterController {
    private final GuardianTikiEntity guardian;
    private TikiEncounterState state = TikiEncounterState.NORMAL_GUARDIAN, beforeFall = TikiEncounterState.NORMAL_GUARDIAN;
    private UUID anvilId, kingId, textId;
    private BlockPos placedPlate;
    private List<BlockPos> placedPositions = List.of();
    private boolean legacyPlate;
    private double kingMax = TikiEncounterConfig.get().kingMaxHealth, kingHealth = kingMax;
    private int kingResistance;
    private long pulseAt;
    private boolean pulseEmitted;
    public TikiEncounterController(GuardianTikiEntity guardian) { this.guardian = guardian; }
    private ServerWorld world() { return (ServerWorld)guardian.getWorld(); }
    public TikiEncounterState state() { return state; }
    public double kingHealth() { return kingHealth; }
    public double kingMaxHealth() { return kingMax; }
    public int kingResistancePercent() { return kingResistance; }
    public boolean setKingMaxHealth(double maximum) {
        if (!TikiSettings.between(maximum, 3, 1000000000)) return false;
        kingHealth = kingHealth / kingMax * maximum;
        kingMax = maximum;
        syncKingHealth();
        return true;
    }
    public void adjustKingResistance(int direction) {
        if (direction == -1 || direction == 1)
            kingResistance = Math.clamp(kingResistance + direction * GuardianTikiEntity.RESISTANCE_STEP_PERCENT,
                    0, GuardianTikiEntity.MAX_RESISTANCE_PERCENT);
    }
    public boolean canAdjustKingHealth() { return state.guardianActive() || state.fleeing(); }
    public void adjustKingHealth(int direction) {
        if (!canAdjustKingHealth() || direction != -1 && direction != 1) return;
        double next = Math.clamp(kingHealth + direction * kingMax * GuardianTikiEntity.HEALTH_STEP_FRACTION, 0, kingMax);
        if (next <= 0) { adminKillKing(); return; }
        if (state.fleeing() && direction < 0) damageKing(kingHealth - next);
        else { kingHealth = next; syncKingHealth(); }
    }
    public void adminKillKing() {
        if (state == TikiEncounterState.ENCOUNTER_CANCELLED || state == TikiEncounterState.KING_DEFEATED) return;
        kingHealth = 0;
        guardian.setCrushed(true);
        transition(TikiEncounterState.KING_DEFEATED);
        var actor = king();
        syncKingHealth();
        if (actor != null) actor.body().onDeath(actor.body().getDamageSources().genericKill());
        removePlate();
    }
    private void syncKingHealth() {
        var actor = king();
        if (actor != null) actor.syncHealth(kingHealth, kingMax);
    }
    public UUID kingId() { return kingId; }
    public UUID anvilId() { return anvilId; }
    public BlockPos placedPlate() { return placedPlate; }
    public static List<BlockPos> platePositions(BlockPos center) {
        return List.of(center, center.add(-2, 0, -2), center.add(2, 0, -2), center.add(-2, 0, 2), center.add(2, 0, 2));
    }
    public GiantAnvilEntity anvil() { return anvilId != null && world().getEntity(anvilId) instanceof GiantAnvilEntity entity ? entity : null; }
    public TikiKingActor king() { return kingId != null && world().getEntity(kingId) instanceof TikiKingActor actor ? actor : null; }
    private void transition(TikiEncounterState next) {
        if(state==next)return;
        var previous = state; state = next;
        LoggerFactory.getLogger("hexautils").info("Tiki encounter {} -> {}; guardian={}, king={} HP={}/{}, anvil={}, home={}, plate={}",
                previous, next, guardian.getUuid(), kingId, kingHealth, kingMax, anvilId, guardian.settings().anvilHome(), placedPlate);
    }
    public String spawnAnvil() {
        if (!state.guardianActive()) return "hexautils.message.anvil_unavailable_phase";
        var home = guardian.settings().anvilHome();
        if (home == null) return "hexautils.message.anvil_coordinates_missing";
        GiantAnvilEntity entity = anvil();
        if (entity == null && anvilId != null) return "hexautils.message.anvil_unloaded";
        if (entity == null) {
            entity = ModEntities.GIANT_ANVIL.create(world());
            if (entity == null) throw new IllegalStateException("Cannot create Giant Anvil");
            entity.suspend(guardian, new Vec3d(home.getX(),home.getY(),home.getZ()));
            anvilId = entity.getUuid();
            if (!world().spawnEntity(entity)) { anvilId = null; return "hexautils.message.anvil_spawn_failed"; }
        } else entity.suspend(guardian, new Vec3d(home.getX(),home.getY(),home.getZ()));
        return "";
    }
    public String placePlate() {
        if (!state.guardianActive()) return "hexautils.message.plates_unavailable_phase";
        BlockPos pos = guardian.settings().platePosition();
        if (pos == null) return "hexautils.message.plate_coordinates_missing";
        return installPlates(pos);
    }
    private String installPlates(BlockPos pos) {
        var positions = platePositions(pos);
        var plate = ModBlocks.TIKI_PRESSURE_PLATE.getDefaultState();
        boolean complete = pos.equals(placedPlate) && !legacyPlate;
        // Validate all five before replacing any existing block or retiring the previous display.
        for (var point : positions) {
            if (!world().isInBuildLimit(point) || !world().getWorldBorder().contains(point))
                return "hexautils.message.invalid_plate_coordinates";
            var block = world().getBlockState(point);
            boolean own = placedPositions.contains(point) && (block.isOf(ModBlocks.TIKI_PRESSURE_PLATE)
                    || legacyPlate && point.equals(placedPlate) && block.isOf(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE));
            if (!own && !block.isReplaceable()) return "hexautils.message.plate_occupied";
            if (!plate.canPlaceAt(world(), point)) return "hexautils.message.plate_support";
            complete &= block.isOf(ModBlocks.TIKI_PRESSURE_PLATE);
        }
        if (complete) { ensureText(); return ""; }
        removePlate();
        for (var point : positions) world().setBlockState(point, plate, 3);
        placedPlate = pos; placedPositions = positions; ensureText();
        world().getServer().getPlayerManager().broadcast(Text.translatableWithFallback("hexautils.encounter.plates_appeared", "◇ Las placas de presión del yunque han aparecido.")
                .styled(style -> style.withColor(0xE6A3A8)), false);
        return "";
    }
    private void ensureText() {
        if (placedPlate == null || textId != null) return;
        var display = EntityType.TEXT_DISPLAY.create(world());
        if (display == null) throw new IllegalStateException("Cannot create plate text display");
        display.refreshPositionAndAngles(placedPlate.getX()+0.5, placedPlate.getY()+1.2, placedPlate.getZ()+0.5, 0, 0);
        display.setText(Text.empty().append(Text.translatableWithFallback("hexautils.encounter.plate_instruction", "Presiona la placa cuando el Guardián Tiki esté bajo el yunque").formatted(Formatting.RED,Formatting.BOLD))
                .append("\n").append(Text.translatableWithFallback("hexautils.encounter.plate_opportunity", "¡No desperdicies la oportunidad!").styled(style -> style.withColor(Formatting.RED).withBold(false))));
        display.setLineWidth(400);display.setBackground(0); display.setBillboardMode(DisplayEntity.BillboardMode.CENTER); display.setViewRange(0.75f);
        display.addCommandTag(TikiEncounterManager.TEXT_TAG + guardian.getUuid());
        textId = display.getUuid(); world().spawnEntity(display);
    }
    public void removePlate() {
        for (var point : placedPositions) {
            var block = world().getBlockState(point);
            if (block.isOf(ModBlocks.TIKI_PRESSURE_PLATE)
                    || legacyPlate && point.equals(placedPlate) && block.isOf(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))
                world().setBlockState(point, Blocks.AIR.getDefaultState(), 3);
        }
        if(textId!=null)TikiEncounterManager.get(world()).retire(textId);
        if (textId != null && world().getEntity(textId) != null) world().getEntity(textId).discard();
        // A text entity in the plate chunk may still be loading; the tag cleanup covers that case too.
        if (placedPlate != null) for (Entity entity : world().getEntitiesByClass(DisplayEntity.TextDisplayEntity.class,
                new Box(placedPlate).expand(3), display -> display.getCommandTags().contains(TikiEncounterManager.TEXT_TAG+guardian.getUuid()))) entity.discard();
        textId = null; placedPlate = null; placedPositions = List.of(); legacyPlate = false;
    }
    public boolean triggerPlate(PlayerEntity player) {
        return player != null && checkPlates(player);
    }
    private boolean checkPlates(PlayerEntity trigger) {
        if (guardian.getWorld().isClient || !state.guardianActive() || guardian.isCrushed() || placedPlate == null || legacyPlate
                || trigger != null && trigger.getWorld() != guardian.getWorld()) return false;
        var anvil = anvil();
        if (anvil == null || anvil.mode() != GiantAnvilEntity.HOME) return false;
        var players = world().getEntitiesByClass(PlayerEntity.class,
                new Box(placedPlate).expand(2, 0, 2), p -> p.isAlive() && !p.isSpectator());
        int occupied = 0;
        boolean operator = false, triggerPressed = trigger == null;
        var positions = placedPositions;
        for (int i = 0; i < positions.size(); i++) {
            var point = positions.get(i);
            if (!world().isChunkLoaded(point) || !world().getBlockState(point).isOf(ModBlocks.TIKI_PRESSURE_PLATE)) continue;
            for (var player : players) if (TikiPressurePlateBlock.isPressing(player, point)) {
                occupied |= 1 << i;
                triggerPressed |= player == trigger;
                operator |= player instanceof ServerPlayerEntity serverPlayer && serverPlayer.hasPermissionLevel(1);
            }
        }
        // POWERED can lag after someone steps off; only the live occupancy snapshot activates the trap.
        if (!triggerPressed || !operator && occupied != 31 || !anvil.drop()) return false;
        beforeFall = state; transition(TikiEncounterState.ANVIL_FALLING); removePlate(); return true;
    }
    public void onAnvilLanded(GiantAnvilEntity anvil, boolean hit) {
        if (!anvil.getUuid().equals(anvilId) || state != TikiEncounterState.ANVIL_FALLING) return;
        if (!hit || !guardian.isAlive()) { transition(beforeFall); return; }
        crushGuardian();
    }
    private void crushGuardian(){guardian.setCrushed(true);transition(TikiEncounterState.GUARDIAN_CRUSHED);spawnKing();}
    public String manualCrush(){
        if(state.crushed())return "";
        if(!state.guardianActive())return "hexautils.message.stun_unavailable_phase";
        beforeFall=state;crushGuardian();return "";
    }
    public String manualRecover(){
        if(state==TikiEncounterState.KING_DEFEATED||state==TikiEncounterState.ENCOUNTER_CANCELLED)return "hexautils.message.encounter_ended";
        if(!guardian.isCrushed()){guardian.setStunned(false);return "";}
        // An admin interruption does not consume a life stage or heal the shared pool.
        var config=TikiEncounterConfig.get();
        TikiEncounterState next=kingHealth>kingMax*config.kingPhase1Threshold+1e-8?TikiEncounterState.NORMAL_GUARDIAN
                :kingHealth>kingMax*config.kingPhase2Threshold+1e-8?TikiEncounterState.GUARDIAN_RECOVERED_1:TikiEncounterState.GUARDIAN_RECOVERED_2;
        // Administrative healing cannot reopen appearances already completed.
        if (state == TikiEncounterState.KING_PHASE_3_FLEE || state == TikiEncounterState.KING_PHASE_2_RETURN
                || beforeFall == TikiEncounterState.GUARDIAN_RECOVERED_2) next = TikiEncounterState.GUARDIAN_RECOVERED_2;
        else if (next == TikiEncounterState.NORMAL_GUARDIAN && (state == TikiEncounterState.KING_PHASE_2_FLEE
                || state == TikiEncounterState.KING_PHASE_1_RETURN || beforeFall == TikiEncounterState.GUARDIAN_RECOVERED_1))
            next = TikiEncounterState.GUARDIAN_RECOVERED_1;
        recoverGuardian(next);return "";
    }
    private void recoverGuardian(TikiEncounterState next){
        var actor=king();transition(next);
        if(kingId!=null)TikiEncounterManager.get(world()).retire(kingId);
        kingId=null;if(actor!=null)actor.body().discard();guardian.recoverFromCrush();
    }
    private void emitPulse(TikiKingActor actor){actor.emitPulse();TikiPulseManager.emit(world(),guardian,actor.body());}
    private void spawnKing() {
        if (kingId != null) return;
        var config = TikiEncounterConfig.get();
        TikiEncounterState next = beforeFall == TikiEncounterState.GUARDIAN_RECOVERED_2 || kingHealth <= kingMax * config.kingPhase2Threshold
                ? TikiEncounterState.KING_PHASE_3_FLEE
                : beforeFall == TikiEncounterState.GUARDIAN_RECOVERED_1 || kingHealth <= kingMax * config.kingPhase1Threshold
                ? TikiEncounterState.KING_PHASE_2_FLEE : TikiEncounterState.KING_PHASE_1_FLEE;
        Vec3d spawn = TikiKingController.spawnPosition(guardian, anvil());
        if (spawn == null) return; // Retry on later ticks when a safe ground position is available.
        TikiKingActor actor = TikiKingFactory.spawn(world(), guardian, spawn); kingId = actor.body().getUuid();
        pulseAt = world().getTime() + TikiEncounterConfig.get().kingExplosionDelay; pulseEmitted = false;
        transition(next);
    }
    public void tick() {
        if (!guardian.isAlive()) return;
        if(state==TikiEncounterState.ANVIL_FALLING && anvil()!=null && anvil().mode()!=GiantAnvilEntity.FALLING)transition(beforeFall);
        if (state.crushed() && !guardian.isCrushed()) guardian.setCrushed(true);
        if (state == TikiEncounterState.GUARDIAN_CRUSHED) { if(guardian.age%20==0)spawnKing(); return; }
        if (legacyPlate && state.guardianActive() && guardian.age % 20 == 0
                && platePositions(placedPlate).stream().allMatch(world()::isChunkLoaded)) installPlates(placedPlate);
        if (state.guardianActive() && placedPlate != null) checkPlates(null);
        TikiKingActor actor = king();
        if (actor != null && state.kingActive()) {
            actor.syncHealth(kingHealth,kingMax);
            if (!pulseEmitted && world().getTime() >= pulseAt) { pulseEmitted = true; emitPulse(actor); }
            if (state.returning() && actor.body().getBoundingBox().intersects(guardian.getBoundingBox().expand(0.15))) kingTouchedGuardian(actor);
        }
        // If a helper was genuinely destroyed, its unload callback clears the UUID. A missing unloaded entity never creates a duplicate.
        if (state.kingActive() && kingId == null && guardian.age%20==0) {
            Vec3d spawn = TikiKingController.spawnPosition(guardian,anvil());
            if (spawn != null) kingId = TikiKingFactory.spawn(world(),guardian,spawn).body().getUuid();
        }
    }
    public boolean damageKing(double amount) {
        if (!state.fleeing() || !Double.isFinite(amount) || amount <= 0) return false;
        double threshold = state == TikiEncounterState.KING_PHASE_1_FLEE ? kingMax*TikiEncounterConfig.get().kingPhase1Threshold
                : state == TikiEncounterState.KING_PHASE_2_FLEE ? kingMax*TikiEncounterConfig.get().kingPhase2Threshold : 0;
        kingHealth = Math.max(threshold, kingHealth-amount);
        if (kingHealth <= threshold) transition(state == TikiEncounterState.KING_PHASE_1_FLEE ? TikiEncounterState.KING_PHASE_1_RETURN
                : state == TikiEncounterState.KING_PHASE_2_FLEE ? TikiEncounterState.KING_PHASE_2_RETURN : TikiEncounterState.KING_DEFEATED);
        TikiKingActor actor = king(); if (actor != null) actor.syncHealth(kingHealth,kingMax);
        return true;
    }
    public void kingTouchedGuardian(TikiKingActor actor) {
        if (!state.returning() || !actor.body().getUuid().equals(kingId)
                || !actor.body().getBoundingBox().intersects(guardian.getBoundingBox().expand(0.15))) return;
        emitPulse(actor); // The wave keeps its own origin/timer, even after this temporary actor is discarded.
        recoverGuardian(state == TikiEncounterState.KING_PHASE_1_RETURN ? TikiEncounterState.GUARDIAN_RECOVERED_1 : TikiEncounterState.GUARDIAN_RECOVERED_2);
    }
    public void helperDestroyed(Entity entity) {
        if (entity.getUuid().equals(anvilId)) {
            anvilId = null; if (state == TikiEncounterState.ANVIL_FALLING) transition(beforeFall);
        }
        if (entity.getUuid().equals(kingId)) kingId = null;
        if (entity.getUuid().equals(textId)) textId = null;
    }
    public void cleanup() {
        if(state==TikiEncounterState.ENCOUNTER_CANCELLED)return;
        TikiEncounterManager.get(world()).end(guardian.getUuid());
        TikiPulseManager.cancel(guardian.getUuid());
        transition(TikiEncounterState.ENCOUNTER_CANCELLED); removePlate();
        for (UUID id : new UUID[]{anvilId,kingId}) if (id != null && world().getEntity(id) != null) world().getEntity(id).discard();
        anvilId = kingId = null;
    }
    public NbtCompound write() {
        var nbt = new NbtCompound(); nbt.putString("State",state.name()); nbt.putString("BeforeFall",beforeFall.name());
        nbt.putDouble("KingHealth",kingHealth); nbt.putDouble("KingMaxHealth",kingMax);
        nbt.putInt("KingHealthVersion", 2);
        nbt.putInt("KingResistance", kingResistance);
        if (anvilId != null) nbt.putUuid("Anvil",anvilId); if (kingId != null) nbt.putUuid("King",kingId); if (textId != null) nbt.putUuid("PlateText",textId);
        if (placedPlate != null) nbt.putLong("PlacedPlate",placedPlate.asLong());
        nbt.putInt("PlateLayoutVersion", legacyPlate ? 1 : 2);
        nbt.putBoolean("PulseEmitted",pulseEmitted); nbt.putLong("PulseRemaining",Math.max(0,pulseAt-guardian.getWorld().getTime())); return nbt;
    }
    public void read(NbtCompound nbt) {
        state=parse(nbt.getString("State")); beforeFall=parse(nbt.getString("BeforeFall"));
        if (TikiSettings.between(nbt.getDouble("KingMaxHealth"),3,1000000000)) kingMax=nbt.getDouble("KingMaxHealth");
        if (TikiSettings.between(nbt.getDouble("KingHealth"),0,kingMax)) kingHealth=nbt.getDouble("KingHealth");
        if (nbt.getInt("KingHealthVersion") < 2 && TikiSettings.between(nbt.getDouble("KingMaxHealth"), 3, 1000000000)) {
            double fraction = kingHealth / kingMax;
            kingMax = Math.min(1000000000, kingMax * 3);
            kingHealth = kingMax * fraction;
        }
        kingResistance = Math.clamp(nbt.getInt("KingResistance"), 0, GuardianTikiEntity.MAX_RESISTANCE_PERCENT);
        anvilId=nbt.containsUuid("Anvil")?nbt.getUuid("Anvil"):null; kingId=nbt.containsUuid("King")?nbt.getUuid("King"):null;
        textId=nbt.containsUuid("PlateText")?nbt.getUuid("PlateText"):null;
        placedPlate=nbt.contains("PlacedPlate",4)?BlockPos.fromLong(nbt.getLong("PlacedPlate")):null;
        legacyPlate = placedPlate != null && nbt.getInt("PlateLayoutVersion") < 2;
        placedPositions = placedPlate == null ? List.of() : legacyPlate ? List.of(placedPlate) : platePositions(placedPlate);
        pulseEmitted=nbt.getBoolean("PulseEmitted"); pulseAt=guardian.getWorld().getTime()+Math.clamp(nbt.getLong("PulseRemaining"),0,1200);
    }
    private static TikiEncounterState parse(String value) {
        try { return TikiEncounterState.valueOf(value); } catch (IllegalArgumentException error) { return TikiEncounterState.NORMAL_GUARDIAN; }
    }
}
