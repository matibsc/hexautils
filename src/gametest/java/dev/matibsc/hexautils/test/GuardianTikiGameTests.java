package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.entity.TikiAttackMotion;
import dev.matibsc.hexautils.entity.GiantAnvilEntity;
import dev.matibsc.hexautils.entity.TikiSpinWave;
import dev.matibsc.hexautils.encounter.*;
import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.network.*;
import dev.matibsc.hexautils.registry.ModEntities;
import dev.matibsc.hexautils.registry.ModBlocks;
import dev.matibsc.hexautils.block.TikiPressurePlateBlock;
import net.minecraft.block.PressurePlateBlock;
import net.minecraft.sound.SoundEvents;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundCategory;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

/** Real dedicated-server world ticks and damage calculation, excluded from the production JAR. */
public final class GuardianTikiGameTests implements FabricGameTest {
    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-king-model", tickLimit=25)
    public void realKingReplacesCatsAndPreservesSavedLegacyOwnership(TestContext ctx) {
        var tiki = encounterBoss(ctx);
        ctx.assertTrue(tiki.encounter().manualCrush().isEmpty(), "Stun must create the new actor");
        var king = tiki.encounter().king();
        ctx.assertTrue(king instanceof dev.matibsc.hexautils.entity.TikiKingEntity && king.body().getType() == ModEntities.TIKI_KING,
                "Encounter must spawn the GeckoLib king type");
        ctx.assertTrue(!(king.body() instanceof net.minecraft.entity.passive.CatEntity), "New king must have no cat behavior");
        ctx.assertTrue(king.body().isCustomNameVisible() && king.body().getCustomName().getStyle().getColor().getRgb() == 0xAA55FF,
                "The visible king nametag must be purple");
        ctx.assertTrue(net.minecraft.registry.Registries.ITEM.getIds().stream().noneMatch(id -> id.getNamespace().equals("hexautils") && id.getPath().contains("king") && id.getPath().contains("egg")),
                "King must have no spawn egg");
        var nbt = new NbtCompound(); king.body().writeNbt(nbt);
        var legacy = ModEntities.LEGACY_TIKI_KING.create(ctx.getWorld()); legacy.readNbt(nbt);
        ctx.assertTrue(legacy.guardianId().equals(tiki.getUuid()) && legacy.getUuid().equals(king.body().getUuid())
                && legacy.isCustomNameVisible() && legacy.getHeight() == dev.matibsc.hexautils.entity.TikiKingEntity.HEIGHT,
                "Saved helper UUID, owner and new appearance must survive legacy loading");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dual-stats", tickLimit=40)
    public void statsSelectionEditsOnlyItsAuthorizedPoolAndPersists(TestContext ctx) {
        var tiki = encounterBoss(ctx); var admin = player(ctx, 24, 3, 100); var other = player(ctx, 25, 3, 100);
        admin.permission = other.permission = 4;
        UUID token = TikiControlNetwork.createSession(admin, tiki), otherToken = TikiControlNetwork.createSession(other, tiki);
        double original = tiki.effectiveMaxHealth();
        at(ctx, 1, () -> {
            ctx.assertTrue(TikiControlNetwork.process(other, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SELECT_STATS, 1, 0, 0)) == null,
                    "Another operator cannot borrow the stats session");
            var response = TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SELECT_STATS, 1, 0, 0));
            ctx.assertTrue(response.kingStats() && response.kingMaxHealth() == 900, "Dropdown must receive the selected king stats");
            TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SET_MAX_HEALTH, 600, 0, 0));
            ctx.assertTrue(tiki.encounter().kingMaxHealth() == 600 && tiki.encounter().kingHealth() == 600 && tiki.effectiveMaxHealth() == original,
                    "King Max HP must preserve health fraction without modifying Guardian");
        }, admin, other);
        at(ctx, 3, () -> {
            TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, RESISTANCE_PLUS, 0, 0, 0));
            TikiControlNetwork.process(other, new TikiActionPayload(tiki.getUuid(), tiki.getId(), otherToken, RESISTANCE_PLUS, 0, 0, 0));
            ctx.assertTrue(tiki.encounter().kingResistancePercent() == 5 && tiki.resistancePercent() == 5, "Operators must have independent target selections");
        }, admin, other);
        at(ctx, 5, () -> {
            var response = TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SET_MAX_HEALTH, Double.NaN, 0, 0));
            ctx.assertTrue(!response.message().isEmpty() && tiki.encounter().kingMaxHealth() == 600, "Non-finite maximum health must be rejected");
        }, admin, other);
        at(ctx, 7, () -> {
            TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, REQUEST_KILL, 0, 0, 0));
            var response = TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SELECT_STATS, 0, 0, 0));
            ctx.assertTrue(!response.kingStats() && !response.killConfirmation(), "Changing target must cancel any old kill confirmation");
        }, admin, other);
        at(ctx, 9, () -> {
            TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, CONFIRM_KILL, 0, 0, 0));
            ctx.assertTrue(tiki.isAlive() && tiki.encounter().kingHealth() == 600, "Stale confirmation must kill neither target");
        }, admin, other);
        at(ctx, 11, () -> {
            TikiControlNetwork.process(admin, new TikiActionPayload(tiki.getUuid(), tiki.getId(), token, SET_MAX_HEALTH, 1000000, 0, 0));
            ctx.assertTrue(tiki.effectiveMaxHealth() == 1000000 && tiki.effectiveHealth() == 1000000 && tiki.getMaxHealth() == 100,
                    "Guardian maximum must remain an effective pool above vanilla's attribute cap");
            var nbt = new NbtCompound(); tiki.writeCustomDataToNbt(nbt);
            var copy = ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); copy.readCustomDataFromNbt(nbt);
            ctx.assertTrue(copy.effectiveMaxHealth() == 1000000 && copy.encounter().kingMaxHealth() == 600
                    && copy.encounter().kingResistancePercent() == 5, "Both independent stat pools must persist in the Guardian NBT");
            cleanup(admin, other); ctx.complete();
        }, admin, other);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-king-resistance", tickLimit=30)
    public void kingResistanceAndMaximumKeepPhaseThresholdsAndDoNotReopenStages(TestContext ctx) {
        var tiki = encounterBoss(ctx); var encounter = tiki.encounter();
        encounter.setKingMaxHealth(600); for (int i = 0; i < 10; i++) encounter.adjustKingResistance(1);
        encounter.manualCrush(); var actor = encounter.king(); actor.body().setAiDisabled(true);
        actor.body().damage(actor.body().getDamageSources().generic(), 60);
        ctx.assertTrue(Math.abs(encounter.kingHealth() - 570) < 0.01, "King's 50% resistance must mitigate real incoming damage");
        encounter.damageKing(1000);
        ctx.assertTrue(encounter.kingHealth() == 400 && encounter.state() == TikiEncounterState.KING_PHASE_1_RETURN,
                "First return threshold must follow the configured maximum");
        encounter.adjustKingHealth(1); ctx.assertTrue(encounter.kingHealth() == 400, "Return must retain its invulnerable threshold");
        encounter.manualRecover(); tiki.setAiDisabled(true); encounter.manualCrush();
        encounter.adjustKingHealth(1); encounter.manualRecover(); tiki.setAiDisabled(true); encounter.manualCrush();
        ctx.assertTrue(encounter.state() == TikiEncounterState.KING_PHASE_2_FLEE && encounter.kingHealth() == 430,
                "Administrative healing must not reopen the already completed first appearance");
        encounter.adminKillKing();
        ctx.assertTrue(tiki.isAlive() && tiki.isCrushed() && encounter.kingHealth() == 0 && encounter.state() == TikiEncounterState.KING_DEFEATED,
                "Killing selected king must preserve the Guardian and the terminal encounter");
        encounter.setKingMaxHealth(900); encounter.adjustKingHealth(1);
        ctx.assertTrue(encounter.kingHealth() == 0 && !encounter.manualRecover().isEmpty(), "Stats edits must not revive a defeated encounter");
        ctx.complete();
    }
    private static void forceArena(TestContext ctx, int minimumZ, int maximumZ) {
        var first=new ChunkPos(ctx.getAbsolutePos(new BlockPos(0,1,minimumZ)));
        var last=new ChunkPos(ctx.getAbsolutePos(new BlockPos(35,1,maximumZ)));
        for(int x=first.x;x<=last.x;x++) for(int z=first.z;z<=last.z;z++) ctx.getWorld().setChunkForced(x,z,true);
    }
    private static GuardianTikiEntity boss(TestContext ctx) {
        // EMPTY_STRUCTURE tickets cover only its own bounds. Our physical Dash arena is larger.
        forceArena(ctx,0,7);
        for (int x=0; x<36; x++) for (int z=0; z<8; z++) {
            ctx.setBlockState(new BlockPos(x,1,z), Blocks.STONE);
            // Remove old test beacons/ceilings too: physical 3D trajectories extend above the template.
            for (int y=2;y<40;y++) ctx.setBlockState(new BlockPos(x,y,z), Blocks.AIR);
        }
        var tiki = ctx.spawnEntity(ModEntities.GUARDIAN_TIKI, new BlockPos(2,2,3));
        tiki.setPosition(ctx.getAbsolute(new Vec3d(2.5,2,3.5)));
        tiki.setAiDisabled(true);
        tiki.toggleTargeting();
        return tiki;
    }
    private static final class TestPlayer extends ServerPlayerEntity {
        int permission;
        int anvilSounds;
        int serverTicks;
        Vec3d strongestImpulse = Vec3d.ZERO;
        TestPlayer(TestContext ctx, ConnectedClientData data) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions());
        }
        @Override protected int getPermissionLevel() { return permission; }
        @Override public void tick() {
            super.tick();
            serverTicks++;
        }
        @Override public void playSoundToPlayer(SoundEvent sound, SoundCategory category, float volume, float pitch) {
            if (sound == SoundEvents.BLOCK_ANVIL_LAND) anvilSounds++;
            super.playSoundToPlayer(sound, category, volume, pitch);
        }
        @Override public void setVelocity(Vec3d velocity) {
            super.setVelocity(velocity);
            if (strongestImpulse != null && velocity.horizontalLengthSquared() > strongestImpulse.horizontalLengthSquared()) strongestImpulse = velocity;
        }
    }
    private static TestPlayer player(TestContext ctx, int x, int z, float health) {
        UUID id=UUID.randomUUID();
        var data=ConnectedClientData.createDefault(new GameProfile(id,"tiki-"+id.toString().substring(0,8)),false);
        var player = new TestPlayer(ctx,data);
        var connection=new ClientConnection(NetworkSide.SERVERBOUND);
        new EmbeddedChannel(connection);
        ctx.getWorld().getServer().getPlayerManager().onPlayerConnect(connection,player,data);
        player.changeGameMode(GameMode.SURVIVAL);
        var pos=ctx.getAbsolutePos(new BlockPos(x,2,z));
        player.teleport(ctx.getWorld(),pos.getX()+0.5,pos.getY(),pos.getZ()+0.5,0,0);
        player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(health);
        player.setHealth(health);
        return player;
    }
    private static void cleanup(ServerPlayerEntity... players) { for(var p: players) p.getServer().getPlayerManager().remove(p); }
    private static void place(ServerPlayerEntity player, GuardianTikiEntity tiki, double dx, double dz) {
        Vec3d pos=tiki.getPos().add(dx,0,dz);
        player.teleport(player.getServerWorld(),pos.x,pos.y,pos.z,0,0);
        player.setVelocity(Vec3d.ZERO);
    }
    private static String diagnostics(GuardianTikiEntity tiki, ServerPlayerEntity player) {
        return " [hp="+player.getHealth()+", player="+player.getPos()+", boss="+tiki.getPos()
                +", armor="+player.getArmor()+", toughness="+player.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS)
                +", distance="+player.distanceTo(tiki)+", active="+tiki.combat().active()
                +", attackAge="+tiki.attackAge(0)+", entityAge="+tiki.age+", duration="+tiki.attackDuration()+"]";
    }
    private static void at(TestContext ctx, long tick, Runnable task, ServerPlayerEntity... players) {
        ctx.runAtTick(tick,()->{
            try { task.run(); }
            catch (RuntimeException | Error failure) { cleanup(players); throw failure; }
        });
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-health", tickLimit=30)
    public void effectivePoolAndPersistence(TestContext ctx) {
        var tiki=boss(ctx);
        var one=player(ctx,3,3,100);
        var two=player(ctx,4,3,100);
        at(ctx,1, () -> {
            double initial=tiki.effectiveHealth();
            tiki.damage(tiki.getDamageSources().playerAttack(one),1000);
            tiki.damage(tiki.getDamageSources().playerAttack(two),1000);
            ctx.assertTrue(Math.abs(tiki.effectiveHealth()-(initial-2000))<0.01,"Independent attackers must both reduce the effective pool");
            tiki.damage(tiki.getDamageSources().playerAttack(one),1000);
            ctx.assertTrue(Math.abs(tiki.effectiveHealth()-(initial-2000))<0.01,"One attacker cannot bypass its hurt window");
            ctx.assertTrue(tiki.isAlive() && tiki.effectiveHealthFraction()>0.99,"Damage beyond vanilla max health must not kill the boss");
            tiki.settings().setSpin(42,1.25); tiki.settings().setDash(48,2.25,650); tiki.toggleDefending();
            var tag=new NbtCompound(); tiki.writeCustomDataToNbt(tag);
            var restored=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); restored.readCustomDataFromNbt(tag);
            ctx.assertTrue(Math.abs(restored.effectiveHealth()-tiki.effectiveHealth())<0.01,"Effective health must survive NBT round trip");
            ctx.assertTrue(restored.settings().spinDamage==42 && restored.settings().spinSpeed==1.25
                    && restored.settings().dashMinimumDistance==48 && restored.settings().dashSpeed==2.25 && restored.settings().dashDuration==650,"All five live values must persist");
            ctx.assertTrue(restored.isDefending(),"Defending toggle must persist");
            tiki.reloadAi(); ctx.assertTrue(Math.abs(tiki.effectiveHealth()-(initial-2000))<0.01,"Reload AI must not heal");
            tiki.timeUntilRegen=0;
            tiki.damage(tiki.getDamageSources().genericKill(),Float.MAX_VALUE);
            ctx.assertTrue(!tiki.isAlive() && tiki.effectiveHealthFraction()==0,"Admin kill must still work");
            cleanup(one,two); ctx.complete();
        },one,two);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-spin-fast", tickLimit=170)
    public void fastSpinAreaAndVanillaArmor(TestContext ctx) {
        var tiki=boss(ctx); tiki.settings().setSpin(35,1);
        var plain=player(ctx,5,3,100); var diamond=player(ctx,2,6,100);
        place(plain,tiki,3,0); place(diamond,tiki,0,3);
        var protection=ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT).getEntry(Enchantments.PROTECTION).orElseThrow();
        ItemStack[] armor={new ItemStack(Items.DIAMOND_BOOTS),new ItemStack(Items.DIAMOND_LEGGINGS),new ItemStack(Items.DIAMOND_CHESTPLATE),new ItemStack(Items.DIAMOND_HELMET)};
        EquipmentSlot[] slots={EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
        for(int i=0;i<4;i++){ armor[i].addEnchantment(protection,3); diamond.equipStack(slots[i],armor[i]); }
        // The embedded connection has no ServerNetworkIo tick. Drive vanilla equipment sync once.
        diamond.playerTick();
        // Real connected players have 60 ticks of vanilla join protection. Let that expire.
        at(ctx,66,()->{
            ctx.assertTrue(diamond.getArmor()==20 && diamond.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS)==8,
                    "Vanilla diamond equipment modifiers must be active before testing mitigation"+diagnostics(tiki,diamond));
            ctx.assertTrue(tiki.combat().startSpin(),"Manual spin must start");
            ctx.assertTrue(!tiki.combat().startSpin(),"Spin must not overlap");
            ctx.assertTrue(tiki.attackDuration()==80,"Spin Speed 1 must preserve the original four-second clip");
        },plain,diamond);
        at(ctx,67,()->ctx.assertTrue(plain.getHealth()==100,"Windup must precede the hit"+diagnostics(tiki,plain)),plain,diamond);
        at(ctx,88,()->{
            ctx.assertTrue(Math.abs(plain.getHealth()-65)<0.02,"AoE spin must hit an unarmored player for 35"+diagnostics(tiki,plain));
            float damage=100-diamond.getHealth();
            ctx.assertTrue(damage>9.9 && damage<10.2,"Diamond Protection III should receive about 10 HP, got "+damage+diagnostics(tiki,diamond));
        },plain,diamond);
        at(ctx,148,()->{
            ctx.assertTrue(!tiki.combat().active(),"Normal spin must finish after the original four-second clip"+diagnostics(tiki,plain));
            ctx.assertTrue(Math.abs(plain.getHealth()-65)<0.02,"Each player must be hit only once"+diagnostics(tiki,plain));
            cleanup(plain,diamond); ctx.complete();
        },plain,diamond);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-spin-slow", tickLimit=240)
    public void slowSpinCannotHitTheSamePlayerTwice(TestContext ctx) {
        var tiki=boss(ctx); tiki.settings().setSpin(35,0.5);
        var target=player(ctx,5,3,100); place(target,tiki,3,0);
        at(ctx,66,()->{
            ctx.assertTrue(tiki.combat().startSpin(),"Slow spin must start");
            ctx.assertTrue(tiki.attackDuration()==160,"Playback speed must scale the whole ability duration");
        },target);
        at(ctx,80,()->ctx.assertTrue(target.getHealth()==100,"Slow windup must scale with speed"+diagnostics(tiki,target)),target);
        at(ctx,102,()->ctx.assertTrue(Math.abs(target.getHealth()-65)<0.02,"Slow spin must hit during its scaled active window"+diagnostics(tiki,target)),target);
        for(int tick=103;tick<126;tick++) at(ctx,tick,()->{
            place(target,tiki,3,0);
            target.timeUntilRegen=0;
        },target);
        at(ctx,229,()->{
            ctx.assertTrue(!tiki.combat().active(),"Half-speed spin must finish after 160 ticks");
            ctx.assertTrue(Math.abs(target.getHealth()-65)<0.02,"Return to the swept area must not cause a second hit, even without vanilla hurt immunity"+diagnostics(tiki,target));
            cleanup(target); ctx.complete();
        },target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-distance", tickLimit=30)
    public void dashMinimumIsConfigurableAndHasNoMaximum(TestContext ctx) {
        var tiki=boss(ctx); var target=player(ctx,12,3,100);
        at(ctx,1,()->{
            place(target,tiki,9.99,0);
            ctx.assertTrue(!tiki.combat().startDash(),"Default minimum must ignore 9.99 blocks");
            place(target,tiki,10,0);
            ctx.assertTrue(tiki.combat().startDash(),"Exactly ten blocks must permit Dash"); tiki.combat().cancel();
        },target);
        at(ctx,3,()->{
            tiki.settings().setDash(20,1.5,400);
            place(target,tiki,19.99,0);
            ctx.assertTrue(!tiki.combat().startDash(),"Panel minimum 20 must ignore closer players");
            place(target,tiki,20,0);
            ctx.assertTrue(tiki.combat().startDash(),"Panel minimum 20 must include exactly 20"); tiki.combat().cancel();
        },target);
        at(ctx,5,()->{
            ctx.assertTrue(tiki.settings().setDash(5,1.5,400),"Panel must allow minimum 5");
            place(target,tiki,4.99,0); ctx.assertTrue(!tiki.combat().startDash(),"Minimum 5 must ignore 4.99");
            place(target,tiki,5,0); ctx.assertTrue(tiki.combat().startDash(),"Minimum 5 must include exactly 5"); tiki.combat().cancel();
        },target);
        at(ctx,7,()->{
            place(target,tiki,200,0);
            ctx.assertTrue(tiki.combat().startDash(),"There must be no maximum selection radius"); tiki.combat().cancel();
        },target);
        at(ctx,9,()->{
            target.changeGameMode(GameMode.SPECTATOR); place(target,tiki,-12,0);
            ctx.assertTrue(tiki.combat().startDash(),"A spectator behind the boss must remain a valid target");
            ctx.assertTrue(Math.abs(tiki.getYaw()-90)<0.1,"Rear target must orient Dash along -X");
            tiki.combat().cancel(); cleanup(target); ctx.complete();
        },target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-admin", tickLimit=30)
    public void creativeAdminAndManualWalkAllowDash(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,17,3,100); admin.permission=4;
        admin.changeGameMode(GameMode.CREATIVE); place(admin,tiki,15,0);
        double[] start={0};
        at(ctx,1,()->{
            tiki.walkTo(admin);
            start[0]=tiki.getX();
            ctx.assertTrue(tiki.combat().startDash(),"Manual Dash must replace a walk order and accept the creative admin as its target"+diagnostics(tiki,admin));
            ctx.assertTrue(tiki.walkTarget()==null,"Manual Dash must clear the previous walk override");
        },admin);
        at(ctx,6,()->{
            ctx.assertTrue(tiki.getX()>start[0]+2,"Creative-target Dash must physically move along +X"+diagnostics(tiki,admin));
            ctx.assertTrue(admin.getHealth()==100,"Creative admin remains immune to damage");
        },admin);
        at(ctx,16,()->{
            ctx.assertTrue(!tiki.combat().active(),"Dash must end on arrival"+diagnostics(tiki,admin));
            ctx.assertTrue(tiki.getX()<=admin.getX() && admin.getX()-tiki.getX()<2,"Dash must reach the creative target without overshooting"+diagnostics(tiki,admin));
            ctx.assertTrue(tiki.getVelocity().horizontalLengthSquared()<0.001,"Arrival must remove the Dash impulse");
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-wall", tickLimit=100)
    public void dashCollisionAndWall(TestContext ctx) {
        var tiki=boss(ctx); var near=player(ctx,5,3,100); var far=player(ctx,17,3,100);
        place(near,tiki,3,0); place(far,tiki,15,0);
        for(int y=2;y<9;y++)for(int z=0;z<8;z++)ctx.setBlockState(new BlockPos(10,y,z),Blocks.STONE);
        double start=tiki.getX();
        at(ctx,66,()->ctx.assertTrue(tiki.combat().startDash(),"A fifteen-block target must permit Dash"+diagnostics(tiki,far)),near,far);
        at(ctx,80,()->{
            ctx.assertTrue(tiki.getX()>start+1,"Dash must physically move the boss"+diagnostics(tiki,near));
            ctx.assertTrue(tiki.getBoundingBox().maxX<=ctx.getAbsolutePos(new BlockPos(10,2,3)).getX()+0.01,"Dash must collide with the wall"+diagnostics(tiki,near));
            ctx.assertTrue(Math.abs(near.getHealth()-65)<0.02,"An intervening player must take exactly one hit"+diagnostics(tiki,near));
            ctx.assertTrue(far.getHealth()==100,"A distant selected target outside the travelled path must not take damage");
            ctx.assertTrue(!tiki.combat().active(),"Dash must end after collision/duration");
            cleanup(near,far); ctx.complete();
        },near,far);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-defaults", tickLimit=5)
    public void defaultsAndTrackingCoverFiftyBlocks(TestContext ctx) {
        var tiki=boss(ctx);
        ctx.assertTrue(tiki.getMaxHealth()==100 && tiki.effectiveMaxHealth()==250000,"Both health defaults must be half their previous values");
        ctx.assertTrue(tiki.resistancePercent()==0,"Resistance must default to zero");
        ctx.assertTrue(GuardianTikiConfig.get().spinSpeed==1 && tiki.settings().spinSpeed==1,"New bosses must default to Spin Speed 1");
        ctx.assertTrue(GuardianTikiConfig.get().bossbarRange==50,"Bossbar relevance must extend through fifty blocks");
        ctx.assertTrue(tiki.settings().dashMinimumDistance==10,"Dash minimum must default to ten blocks");
        ctx.assertTrue(ModEntities.GUARDIAN_TIKI.getMaxTrackDistance()*16>=50,"Entity tracking range uses chunk units and must cover fifty blocks");
        ctx.complete();
    }

    private static void place3d(ServerPlayerEntity player, Vec3d position) {
        player.teleport(player.getServerWorld(),position.x,position.y,position.z,0,0);
        player.setVelocity(Vec3d.ZERO);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-level", tickLimit=40)
    public void dashSelectsSameHeightInsteadOfACloserRaisedPlayer(TestContext ctx) {
        var tiki=boss(ctx); tiki.setNoGravity(true);
        var tooNear=player(ctx,3,3,100); var raised=player(ctx,20,3,100); var target=player(ctx,27,3,100);
        raised.changeGameMode(GameMode.CREATIVE); tooNear.changeGameMode(GameMode.CREATIVE); target.changeGameMode(GameMode.CREATIVE);
        Vec3d origin=tiki.getPos();
        place3d(tooNear,origin.add(9.9,0,0)); place3d(raised,origin.add(12,12,0)); place3d(target,origin.add(24,0,0));
        at(ctx,1,()->ctx.assertTrue(tiki.combat().startDash(),"Same-height player must be selected despite a closer raised player"),tooNear,raised,target);
        at(ctx,5,()->ctx.assertTrue(Math.abs(tiki.getY()-origin.y)<0.001 && tiki.getX()>origin.x+2,
                "Dash must travel horizontally"+diagnostics(tiki,target)),tooNear,raised,target);
        at(ctx,24,()->{
            ctx.assertTrue(!tiki.combat().active() && tiki.distanceTo(target)<3 && tiki.getX()<=target.getX(),
                    "Dash must reach and stop before the valid same-height target"+diagnostics(tiki,target));
            ctx.assertTrue(tiki.getVelocity().lengthSquared()<0.001,"Arrival must cancel thrust");
            cleanup(tooNear,raised,target); ctx.complete();
        },tooNear,raised,target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-height-change", tickLimit=20)
    public void dashRejectsLowerTargetsAndCancelsIfTheTargetChangesHeight(TestContext ctx) {
        var tiki=boss(ctx); tiki.setNoGravity(true);
        var target=player(ctx,15,3,100); target.changeGameMode(GameMode.CREATIVE);
        Vec3d origin=tiki.getPos().add(0,12,0); tiki.setPosition(origin);
        at(ctx,1,()->{
            ctx.assertTrue(!tiki.combat().startDash(),"A player on a lower floor must be ignored");
            place3d(target,origin.add(12,0,0));
            ctx.assertTrue(tiki.combat().startDash(),"Aligning the player's height must permit Dash");
        },target);
        at(ctx,3,()->place3d(target,origin.add(12,2,0)),target);
        at(ctx,6,()->{
            ctx.assertTrue(!tiki.combat().active() && Math.abs(tiki.getY()-origin.y)<0.001,
                    "A target leaving the height band must cancel rather than steer Dash upward");
            ctx.assertTrue(tiki.getVelocity().lengthSquared()<0.001 && target.getHealth()==100,"Height cancellation must stop safely");
            cleanup(target); ctx.complete();
        },target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-height-boundary", tickLimit=10)
    public void dashRejectsVerticalTargetsAndUsesHalfBlockFeetTolerance(TestContext ctx) {
        var tiki=boss(ctx); tiki.setNoGravity(true);
        var target=player(ctx,2,3,100); target.changeGameMode(GameMode.CREATIVE); Vec3d origin=tiki.getPos();
        at(ctx,1,()->{
            place3d(target,origin.add(0,16,0)); ctx.assertTrue(!tiki.combat().startDash(),"A pure vertical target is ineligible");
            place3d(target,origin.add(12,0.5001,0)); ctx.assertTrue(!tiki.combat().startDash(),"A raised floor outside tolerance is ineligible");
            place3d(target,origin.add(12,-0.5001,0)); ctx.assertTrue(!tiki.combat().startDash(),"A lower floor outside tolerance is ineligible");
            place3d(target,origin.add(10,0.5,0)); ctx.assertTrue(tiki.combat().startDash(),"Exactly half a block and ten horizontal blocks must be valid"); tiki.combat().cancel();
            place3d(target,origin.add(10,-0.5,0)); ctx.assertTrue(tiki.combat().startDash(),"The lower half-block boundary must be valid"); tiki.combat().cancel();
            place3d(target,origin.add(9.99,0.5,0)); ctx.assertTrue(!tiki.combat().startDash(),"Height tolerance must not reduce the horizontal distance minimum");
            cleanup(target); ctx.complete();
        },target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-elevated-bystander", tickLimit=160)
    public void dashDoesNotDamagePlayersOnHigherFloorsAlongItsPath(TestContext ctx) {
        var tiki=boss(ctx);var target=player(ctx,22,3,100);var above=player(ctx,9,3,100);
        target.setNoGravity(true); above.setNoGravity(true);
        Vec3d origin=tiki.getPos();place3d(above,origin.add(8,2,0));
        boolean[] started={false};
        ctx.runAtEveryTick(()->{
            if(started[0])return;
            // Forced tickets are asynchronous. Wait for entity ticks along the entire route before
            // starting an ability whose duration follows world time rather than entity age.
            for(int x=0;x<36;x++)if(!ctx.getWorld().shouldTickEntity(ctx.getAbsolutePos(new BlockPos(x,2,3))))return;
            if(tiki.age<2)return;
            // Both players must outlive vanilla's 60 server ticks of join immunity: otherwise
            // neither the target damage nor the elevated bystander's immunity is meaningful.
            if(target.serverTicks<=60 || above.serverTicks<=60)return;
            try {
                started[0]=true;
                ctx.assertTrue(tiki.combat().startDash(),"Same-level distant target must start Dash");
                at(ctx,ctx.getTick()+24,()->{
                    ctx.assertTrue(above.getY()-origin.y>1.9 && above.getHealth()==100 && above.strongestImpulse.horizontalLength()<0.5,
                            "Tall boss collision volumes must not damage or launch elevated bystanders during Dash"+diagnostics(tiki,above)+", impulse="+above.strongestImpulse);
                    ctx.assertTrue(!tiki.combat().active() && tiki.distanceTo(target)<3,"Dash must still reach its valid target"+diagnostics(tiki,target));
                    ctx.assertTrue(Math.abs(target.getHealth()-65)<0.02,"The same-level survival target must take exactly one real Dash hit"+diagnostics(tiki,target));
                    cleanup(target,above);ctx.complete();
                },target,above);
            } catch(RuntimeException|Error failure) { cleanup(target,above);throw failure; }
        });
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-effect-motion", tickLimit=5)
    public void sweepEmitsProgressivelyAndDischargesOutward(TestContext ctx) {
        int count=40; double previous=-1;
        for(int section=0;section<count;section++) {
            double birth=TikiAttackMotion.sectionBirth(section,count,1);
            ctx.assertTrue(birth>previous && birth>=15 && birth<=25,"Each sweep section must be born progressively within the blade's active window");
            previous=birth;
            double angle=TikiAttackMotion.sweepProgress(birth,1)*Math.PI*2;
            Vec3d velocity=TikiAttackMotion.spinVelocity(angle,0.5,0.1,0.2);
            Vec3d radial=new Vec3d(Math.cos(angle),0,Math.sin(angle));
            ctx.assertTrue(Math.abs(velocity.dotProduct(radial)-0.5)<1e-8 && velocity.y>0,"Discharge must travel outward and upward at every sword angle");
            Vec3d tangent=new Vec3d(-Math.sin(angle),0,Math.cos(angle));
            ctx.assertTrue(Math.abs(velocity.dotProduct(tangent)-0.1)<1e-8,"Tangential discharge must follow the reversed angular sweep");
        }
        Vec3d origin=new Vec3d(1,2,3), target=origin.add(0.3,-0.4,0.2);
        Vec3d step=TikiAttackMotion.dashStep(origin,target,4);
        ctx.assertTrue(origin.add(step).squaredDistanceTo(target)<1e-8,"Final fast 3D step must clamp exactly to the target");
        ctx.assertTrue(TikiAttackMotion.dashStep(target,target,4).equals(Vec3d.ZERO),"Arrival must produce no further step");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-stats-health", tickLimit=70)
    public void statsStepsClampAndRequireAuthority(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,3,3,100); var other=player(ctx,4,3,100);
        admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki);
        double max=tiki.effectiveMaxHealth();
        at(ctx,1,()->{
            ctx.assertTrue(TikiControlNetwork.process(other,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,HEALTH_MINUS,0,0,0))==null,
                    "A forged Stats health request must be rejected");
            ctx.assertTrue(tiki.effectiveHealth()==max,"Unauthorized Stats requests must preserve health");
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,HEALTH_MINUS,0,0,0));
            ctx.assertTrue(Math.abs(tiki.effectiveHealth()-max*0.95)<1e-8 && response.health()==tiki.effectiveHealth()
                    && response.maxHealth()==max && Math.abs(tiki.effectiveHealthFraction()-0.95)<1e-6,
                    "One health decrement must remove exactly five percent and sync Stats/bossbar");
        },admin,other);
        at(ctx,3,()->TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,HEALTH_PLUS,0,0,0)),admin,other);
        at(ctx,5,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,HEALTH_PLUS,0,0,0));
            ctx.assertTrue(tiki.effectiveHealth()==max,"Healing must clamp to the maximum");
            TikiControlNetwork.process(other,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,RESISTANCE_PLUS,0,0,0));
            ctx.assertTrue(tiki.resistancePercent()==0,"Unauthorized resistance requests must be rejected");
        },admin,other);
        at(ctx,7,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,RESISTANCE_MINUS,0,0,0));
            ctx.assertTrue(tiki.resistancePercent()==0,"Resistance decrement must clamp at zero");
        },admin,other);
        for(int i=0;i<20;i++) at(ctx,9+i*2,()->TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,RESISTANCE_PLUS,0,0,0)),admin,other);
        at(ctx,50,()->{
            ctx.assertTrue(tiki.resistancePercent()==95,"Repeated five-percent increments must stop at 95");
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,RESISTANCE_MINUS,0,0,0));
            ctx.assertTrue(tiki.resistancePercent()==90 && response.resistance()==90,"Resistance decrement must be exactly five percent");
            for(int i=0;i<20;i++) tiki.adjustHealth(-1);
            ctx.assertTrue(!tiki.isAlive() && tiki.effectiveHealth()==0,"Health decrement must clamp at zero and trigger death");
            cleanup(admin,other); ctx.complete();
        },admin,other);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-resistance", tickLimit=90)
    public void resistanceMitigatesDamageAndPersists(TestContext ctx) {
        var tiki=boss(ctx); var attacker=player(ctx,3,3,100);
        for(int i=0;i<5;i++) tiki.adjustResistance(1);
        double before=tiki.effectiveHealth();
        at(ctx,66,()->{
            tiki.damage(tiki.getDamageSources().playerAttack(attacker),100);
            ctx.assertTrue(Math.abs(tiki.effectiveHealth()-(before-75))<0.01,"25 percent resistance must receive 75 percent of normal damage");
            var tag=new NbtCompound(); tiki.writeCustomDataToNbt(tag);
            var restored=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); restored.readCustomDataFromNbt(tag);
            ctx.assertTrue(restored.resistancePercent()==25 && restored.effectiveHealth()==tiki.effectiveHealth(),"Resistance and health must survive a schema-seven NBT round trip");
            var buffer=new net.minecraft.network.RegistryByteBuf(io.netty.buffer.Unpooled.buffer(),ctx.getWorld().getRegistryManager());
            try {
                var state=TikiStatePayload.of(tiki,UUID.randomUUID(),true,true,"Are you sure?");
                TikiStatePayload.CODEC.encode(buffer,state);
                ctx.assertTrue(TikiStatePayload.CODEC.decode(buffer).equals(state),"Stats and confirmation data must survive the wire codec");
            } finally { buffer.release(); }
            for(int i=0;i<14;i++) tiki.adjustResistance(1);
        },attacker);
        at(ctx,78,()->{
            tiki.timeUntilRegen=0;
            double current=tiki.effectiveHealth(); tiki.damage(tiki.getDamageSources().playerAttack(attacker),100);
            ctx.assertTrue(tiki.resistancePercent()==95 && Math.abs(tiki.effectiveHealth()-(current-5))<0.01,"Maximum resistance must still allow five percent damage");
            cleanup(attacker); ctx.complete();
        },attacker);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-health-migration", tickLimit=5)
    public void legacyPoolsHalveExactlyOncePreservingPercentage(TestContext ctx) {
        var tiki=boss(ctx);
        tiki.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(200);
        tiki.getAttributeInstance(EntityAttributes.GENERIC_STEP_HEIGHT).setBaseValue(0.6);
        var tag=new NbtCompound(); tiki.writeCustomDataToNbt(tag);
        tag.putInt("TikiSchemaVersion",5); tag.putDouble("TikiEffectiveMaxHealth",500000); tag.putDouble("TikiEffectiveHealth",250000);
        var restored=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); restored.readCustomDataFromNbt(tag);
        ctx.assertTrue(restored.getMaxHealth()==100 && restored.effectiveMaxHealth()==250000 && restored.effectiveHealth()==125000
                && restored.getAttributeValue(EntityAttributes.GENERIC_STEP_HEIGHT)==1.05,"Legacy migration must halve both maximums, preserve half health and update step height"
                + " [vanilla="+restored.getMaxHealth()+", maximum="+restored.effectiveMaxHealth()+", current="+restored.effectiveHealth()
                +", step="+restored.getAttributeValue(EntityAttributes.GENERIC_STEP_HEIGHT)+"]");
        var current=new NbtCompound(); restored.writeCustomDataToNbt(current);
        var second=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); second.readCustomDataFromNbt(current);
        ctx.assertTrue(second.getMaxHealth()==100 && second.effectiveMaxHealth()==250000 && second.effectiveHealth()==125000,
                "Reloading the migrated entity must not halve it a second time");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-kill-confirm", tickLimit=30)
    public void killRequiresConfirmationAndBypassesImmunity(TestContext ctx) {
        var tiki=boss(ctx); var other=ctx.spawnEntity(ModEntities.GUARDIAN_TIKI,new BlockPos(7,2,3)); other.setAiDisabled(true);
        var admin=player(ctx,3,3,100); admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CONFIRM_KILL,0,0,0));
            ctx.assertTrue(tiki.isAlive(),"YES without a first KILL request must not kill");
        },admin);
        at(ctx,3,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,REQUEST_KILL,0,0,0));
            ctx.assertTrue(response.killConfirmation() && tiki.isAlive(),"First KILL must only arm the confirmation");
        },admin);
        at(ctx,5,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CANCEL_KILL,0,0,0));
            ctx.assertTrue(!response.killConfirmation() && tiki.isAlive(),"CANCEL must disarm without killing");
        },admin);
        at(ctx,7,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CONFIRM_KILL,0,0,0));
            ctx.assertTrue(tiki.isAlive(),"Cancelled confirmation must not remain usable");
        },admin);
        at(ctx,9,()->TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,REQUEST_KILL,0,0,0)),admin);
        at(ctx,11,()->{
            ctx.assertTrue(TikiControlNetwork.process(admin,new TikiActionPayload(other.getUuid(),other.getId(),token,CONFIRM_KILL,0,0,0))==null && other.isAlive(),
                    "A confirmation must never authorize a different boss");
            admin.permission=0;
            ctx.assertTrue(TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CONFIRM_KILL,0,0,0))==null && tiki.isAlive(),
                    "Revoked operator permission must block YES");
        },admin);
        at(ctx,13,()->{
            admin.permission=4;
            tiki.setInvulnerable(true); tiki.timeUntilRegen=999; tiki.toggleDefending(); tiki.toggleStop();
            for(int i=0;i<19;i++) tiki.adjustResistance(1);
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CONFIRM_KILL,0,0,0));
            ctx.assertTrue(!tiki.isAlive() && tiki.effectiveHealth()==0 && tiki.resistancePercent()==95 && other.isAlive(),
                    "Confirmed Kill must ignore invulnerability, hurt immunity, Stop, Defending, NoAI and resistance");
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-kill-expiry", tickLimit=220)
    public void killConfirmationExpires(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,3,3,100); admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,REQUEST_KILL,0,0,0)),admin);
        at(ctx,205,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,CONFIRM_KILL,0,0,0));
            ctx.assertTrue(tiki.isAlive() && !response.killConfirmation(),"A stale YES must not kill after the confirmation expires");
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-global-admin", tickLimit=30)
    public void globalPanelRequiresOperatorAndSelectsNearest(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,3,3,100); var user=player(ctx,4,3,100); admin.permission=4;
        at(ctx,1,()->{
            ctx.assertTrue(AdminPanelNetwork.process(user,new AdminPanelPayload(AdminPanelPayload.GLOBAL))==null
                    && TikiControlNetwork.openNearest(user)==null,"Ordinary users must not open either admin panel");
            ctx.assertTrue(AdminPanelNetwork.process(admin,new AdminPanelPayload(AdminPanelPayload.GLOBAL)) instanceof AdminPanelPayload,
                    "The operator must receive an authoritative global-panel opening response");
        },admin,user);
        at(ctx,7,()->{
            var response=AdminPanelNetwork.process(admin,new AdminPanelPayload(AdminPanelPayload.GUARDIAN_TIKI));
            ctx.assertTrue(response instanceof TikiStatePayload state && state.open() && state.boss().equals(tiki.getUuid()),
                    "Direct Tiki opening must select the nearest boss on the server and create a session");
        },admin,user);
        at(ctx,13,()->ctx.assertTrue(AdminPanelNetwork.process(admin,new AdminPanelPayload(99))==null,"Unimplemented pages must not open"),admin,user);
        at(ctx,19,()->{
            admin.permission=0;
            ctx.assertTrue(AdminPanelNetwork.process(admin,new AdminPanelPayload(AdminPanelPayload.GLOBAL))==null,"Opening must recheck operator permission each time");
            cleanup(admin,user); ctx.complete();
        },admin,user);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-ribbon-camera", tickLimit=5)
    public void swordRibbonsRemainWideFromEveryCameraDirection(TestContext ctx) {
        Vec3d up=new Vec3d(0,1,0);
        for(Vec3d view:new Vec3d[]{up,up.negate(),new Vec3d(1,0,0),new Vec3d(0,0,1),new Vec3d(1,1,1).normalize()}) {
            Vec3d right=up.crossProduct(view); if(right.lengthSquared()<0.01)right=new Vec3d(1,0,0); else right=right.normalize();
            for(int i=0;i<16;i++) {
                double a=i*Math.PI/8; Vec3d tangent=new Vec3d(-Math.sin(a),0,Math.cos(a));
                Vec3d side=TikiAttackMotion.ribbonSide(tangent,view,right);
                ctx.assertTrue(Math.abs(side.lengthSquared()-1)<1e-8 && Math.abs(side.dotProduct(tangent))<1e-8
                        && Math.abs(side.dotProduct(view))<1e-8,"Ribbon width must remain unit, perpendicular and camera-facing above, below, sideways and along the blade tangent");
            }
        }
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-spin-multipliers", tickLimit=5)
    public void spinSpeedMapsToTheOriginalAssetClock(TestContext ctx) {
        var tiki=boss(ctx);
        for(double speed:new double[]{0.5,1,2}) {
            tiki.settings().setSpin(35,speed);
            ctx.assertTrue(tiki.combat().startSpin(),"Spin must start at each multiplier");
            ctx.assertTrue(tiki.attackDuration()==(int)(80/speed) && tiki.attackSpeed()==speed,"Full original clip duration must scale exactly once");
            ctx.assertTrue(TikiAttackMotion.animationTick(20/speed,speed)==20,"Animation must reach its same central sword pose at inverse-scaled wall time");
            ctx.assertTrue(TikiAttackMotion.sweepProgress(15/speed,speed)==0
                    && Math.abs(TikiAttackMotion.sweepProgress(25/speed,speed)-1)<1e-8,"Sweep must remain aligned with the original waist keys");
            tiki.combat().cancel();
        }
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-walk-steps", tickLimit=260)
    public void walkPlayerClimbsAndDescendsAndRepaths(TestContext ctx) {
        var tiki=boss(ctx); tiki.setAiDisabled(false);
        var admin=player(ctx,3,3,100); admin.permission=4; admin.changeGameMode(GameMode.CREATIVE);
        var target=player(ctx,18,3,100);
        for(int x=8;x<=20;x++)for(int z=0;z<8;z++)ctx.setBlockState(new BlockPos(x,2,z),Blocks.STONE);
        Vec3d high=ctx.getAbsolute(new Vec3d(18.5,3,3.5)); place3d(target,high);
        UUID session=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,WALK_PLAYER,0,0,0));
            ctx.assertTrue(target.getUuid().equals(tiki.walkTarget()),"Walk to Player must select the survival player");
        },admin,target);
        at(ctx,110,()->{
            ctx.assertTrue(tiki.getX()>ctx.getAbsolutePos(new BlockPos(9,2,3)).getX() && tiki.getY()>high.y-0.2,
                    "Navigation must climb the one-block platform"+diagnostics(tiki,target));
            place3d(target,ctx.getAbsolute(new Vec3d(28.5,2,3.5)));
        },admin,target);
        at(ctx,235,()->{
            ctx.assertTrue(tiki.distanceTo(target)<3 && Math.abs(tiki.getY()-target.getY())<0.2,
                    "Walk must recalculate for the moved target and descend"+diagnostics(tiki,target));
            ctx.assertTrue(target.getUuid().equals(tiki.walkTarget()),"Arrival must retain the follow order");
            cleanup(admin,target); ctx.complete();
        },admin,target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-walk-obstacle", tickLimit=250)
    public void walkAdminRoutesAroundABlockingWall(TestContext ctx) {
        var tiki=boss(ctx); tiki.setAiDisabled(false);
        // The detour must keep ticking when it leaves the narrow Dash arena.
        forceArena(ctx,-6,16);
        var admin=player(ctx,24,3,100); admin.permission=4; admin.changeGameMode(GameMode.CREATIVE);
        for(int x=0;x<36;x++)for(int z=-6;z<17;z++) {
            ctx.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<12;y++)ctx.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        for(int z=0;z<8;z++)for(int y=2;y<9;y++)ctx.setBlockState(new BlockPos(10,y,z),Blocks.STONE);
        Vec3d obstacle=ctx.getAbsolute(new Vec3d(10,2,0));
        var wall=new net.minecraft.util.math.Box(obstacle,obstacle.add(1,7,8));
        UUID session=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,WALK_ADMIN,0,0,0)),admin);
        for(int tick=4;tick<230;tick++) at(ctx,tick,()->ctx.assertTrue(!tiki.getBoundingBox().intersects(wall),"Walk must never phase through the wall"),admin);
        at(ctx,235,()->{
            ctx.assertTrue(tiki.distanceTo(admin)<3 && tiki.getX()>wall.maxX,"Walk to Admin must route around the wall"+diagnostics(tiki,admin));
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-dash-impulse", tickLimit=105)
    public void dashContactLaunchesHorizontallyOnceAndDodgersEscape(TestContext ctx) {
        var tiki=boss(ctx); var victim=player(ctx,5,3,100); var dodger=player(ctx,8,3,100); var target=player(ctx,24,3,100);
        target.changeGameMode(GameMode.CREATIVE);
        place(victim,tiki,3,0); place(dodger,tiki,6,0); place(target,tiki,22,0);
        at(ctx,66,()->{
            victim.setVelocity(0,-0.12,0);
            ctx.assertTrue(tiki.combat().startDash(),"Dash must start toward its distant creative target");
            place(dodger,tiki,6,7);
        },victim,dodger,target);
        at(ctx,85,()->{
            ctx.assertTrue(Math.abs(victim.getHealth()-65)<0.02,"Real swept contact must retain exactly 35 damage once"+diagnostics(tiki,victim));
            ctx.assertTrue(Math.abs(victim.strongestImpulse.horizontalLength()-9.1)<1e-6
                    && victim.strongestImpulse.y<=0 && victim.strongestImpulse.x>8,
                    "Dash must launch along the impact horizontally without vanilla's upward hurt kick: "+victim.strongestImpulse);
            ctx.assertTrue(dodger.getHealth()==100 && dodger.strongestImpulse.equals(Vec3d.ZERO),"A player outside the actual swept volume must not be hit or pulled");
            place(victim,tiki,0,0); victim.timeUntilRegen=0;
        },victim,dodger,target);
        at(ctx,90,()->{
            ctx.assertTrue(victim.getHealth()==65,"One Dash cannot damage the same victim again");
            var buffer=new net.minecraft.network.RegistryByteBuf(io.netty.buffer.Unpooled.buffer(),ctx.getWorld().getRegistryManager());
            try {
                var impulse=new TikiKnockbackPayload(ctx.getWorld().getRegistryKey().getValue(),victim.strongestImpulse);
                TikiKnockbackPayload.CODEC.encode(buffer,impulse);
                ctx.assertTrue(TikiKnockbackPayload.CODEC.decode(buffer).equals(impulse),"Full Dash impulse must survive the wire without vanilla's 3.9 cap");
            } finally { buffer.release(); }
            cleanup(victim,dodger,target); ctx.complete();
        },victim,dodger,target);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-spin-impulse", tickLimit=165)
    public void spinImpulseIsOutwardAndSmallerWithASmallHop(TestContext ctx) {
        var tiki=boss(ctx); var victim=player(ctx,5,3,100); place(victim,tiki,3,0);
        at(ctx,66,()->ctx.assertTrue(tiki.combat().startSpin(),"Spin must start"),victim);
        at(ctx,90,()->{
            ctx.assertTrue(victim.getHealth()==65,"Spin damage must remain 35");
            ctx.assertTrue(Math.abs(victim.strongestImpulse.horizontalLength()-2)<1e-6
                    && Math.abs(victim.strongestImpulse.y-0.22)<1e-6 && victim.strongestImpulse.x>1.99,
                    "Spin must push outward with a smaller horizontal impulse and small positive Y: "+victim.strongestImpulse);
            place(victim,tiki,3,0); victim.timeUntilRegen=0;
        },victim);
        at(ctx,150,()->{
            ctx.assertTrue(victim.getHealth()==65,"Spin must retain its one-hit-per-victim contract");
            cleanup(victim); ctx.complete();
        },victim);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-ai-recovery", tickLimit=130)
    public void reloadReleasesRunningControlsAndPreservesStats(TestContext ctx) {
        var tiki=boss(ctx); tiki.setAiDisabled(false);
        var admin=player(ctx,22,3,100); admin.permission=4; admin.changeGameMode(GameMode.CREATIVE);
        tiki.adjustHealth(-1); tiki.adjustResistance(1); tiki.settings().setSpin(42,1.25); tiki.settings().setDash(5,1.5,400);
        double health=tiki.effectiveHealth(); double[] start={tiki.getX()};
        at(ctx,1,()->tiki.walkTo(admin),admin);
        at(ctx,30,()->{
            ctx.assertTrue(tiki.getX()>start[0]+0.3,"The control goal must be running before Reload AI"+diagnostics(tiki,admin));
            tiki.reloadAi();
            ctx.assertTrue(tiki.walkTarget()==null && !tiki.combat().active() && tiki.combat().cooldown()==0
                    && tiki.getNavigation().isIdle(),"Reload must cancel tasks/navigation/attack timers");
            ctx.assertTrue(tiki.effectiveHealth()==health && tiki.resistancePercent()==5 && tiki.settings().spinDamage==42
                    && tiki.settings().spinSpeed==1.25 && !tiki.isTargeting(),"Reload must preserve health, resistance, attack settings and toggles");
            start[0]=tiki.getX(); tiki.walkTo(admin);
        },admin);
        at(ctx,55,()->{
            ctx.assertTrue(tiki.getX()>start[0]+0.3,"A new Walk order must work after resetting a running control goal"+diagnostics(tiki,admin));
            tiki.reloadAi(); ctx.assertTrue(tiki.combat().startSpin(),"Spin must work immediately after Reload");
            tiki.reloadAi(); place(admin,tiki,15,0); start[0]=tiki.getX();
            ctx.assertTrue(tiki.combat().startDash(),"Dash must work immediately after recovering an active Spin");
        },admin);
        at(ctx,59,()->{
            ctx.assertTrue(tiki.getX()>start[0]+2,"Recovered Dash must physically move");
            tiki.reloadAi(); tiki.reloadAi(); tiki.walkTo(admin); start[0]=tiki.getX();
        },admin);
        at(ctx,85,()->{
            ctx.assertTrue(tiki.getX()>start[0]+0.1,"Repeated recovery must not orphan controls or duplicate goals");
            ctx.assertTrue(tiki.effectiveHealth()==health && tiki.resistancePercent()==5,"Recovery must not reset Stats");
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-stun-animation", tickLimit=70)
    public void stunFreezesEveryAxisAndResetAnimationPreservesWalkAndStats(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,22,3,100); admin.permission=4; admin.changeGameMode(GameMode.CREATIVE);
        UUID token=TikiControlNetwork.createSession(admin,tiki);
        tiki.adjustHealth(-1); tiki.adjustResistance(1); double health=tiki.effectiveHealth(); Vec3d[] frozen={Vec3d.ZERO};
        at(ctx,1,()->{
            ctx.assertTrue(tiki.combat().startDash(),"Dash must start before stun");
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,STUN,0,0,0));
            frozen[0]=tiki.getPos(); tiki.setVelocity(2,2,2);
            ctx.assertTrue(response.stunned() && response.message().isEmpty() && !tiki.combat().active(),"Stun must cancel an attack silently");
        },admin);
        at(ctx,12,()->{
            ctx.assertTrue(tiki.getPos().squaredDistanceTo(frozen[0])<1e-8 && tiki.getVelocity().equals(Vec3d.ZERO),"Stun must freeze all axes including gravity and outside impulses");
            ctx.assertTrue(!tiki.combat().startDash() && !tiki.combat().startSpin() && !tiki.canTargetNaturally(),"Stun must block attacks and targeting");
            tiki.walkTo(admin); ctx.assertTrue(tiki.walkTarget()==null,"Stun must reject walk orders");
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,REMOVE_STUN,0,0,0));
            ctx.assertTrue(!tiki.isStunned() && tiki.combat().startSpin(),"Remove Stun must immediately restore abilities");
        },admin);
        at(ctx,14,()->{
            Vec3d before=tiki.getPos();
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,RESET_ANIMATION,0,0,0));
            ctx.assertTrue(!tiki.combat().active() && tiki.visualAttack()==0 && tiki.attackDuration()==0
                    && tiki.getPos().equals(before),"Reset Animation must clear attack visuals without moving the entity");
            ctx.assertTrue(tiki.effectiveHealth()==health && tiki.resistancePercent()==5,"Animation reset must preserve Stats");
            tiki.walkTo(admin); tiki.resetAnimation();
            ctx.assertTrue(tiki.walkTarget().equals(admin.getUuid()),"Reset Animation must preserve a normal walk order");
            tiki.setAiDisabled(false);
        },admin);
        at(ctx,35,()->{
            ctx.assertTrue(tiki.getX()>frozen[0].x+0.3,"Walking must still work after Stun and Reset Animation");
            cleanup(admin); ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-plate-settings", tickLimit=30)
    public void plateCoordinatesValidatePersistAndNeverPlaceBlocks(TestContext ctx) {
        var tiki=boss(ctx); var admin=player(ctx,3,3,100); var other=player(ctx,4,3,100); admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki); BlockPos point=ctx.getAbsolutePos(new BlockPos(8,2,3));
        var blockBefore=ctx.getWorld().getBlockState(point);
        at(ctx,1,()->{
            ctx.assertTrue(TikiControlNetwork.process(other,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_PLATES,point.getX(),point.getY(),point.getZ()))==null
                    && tiki.settings().platePosition()==null,"Unauthorized requests must not save plate coordinates");
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_PLATES,point.getX(),point.getY(),point.getZ()));
            ctx.assertTrue(point.equals(tiki.settings().platePosition()) && response.message().isEmpty() && response.plateX()==point.getX(),"Save must authoritatively sync coordinates silently");
        },admin,other);
        at(ctx,3,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_PLATES,1.5,point.getY(),point.getZ()));
            ctx.assertTrue(!response.message().isEmpty() && point.equals(tiki.settings().platePosition()),"Fractional block coordinates must fail without corrupting the saved point");
            ctx.assertTrue(!tiki.settings().setPlatePosition(ctx.getWorld(),Double.NaN,0,0)
                    && !tiki.settings().setPlatePosition(ctx.getWorld(),0,ctx.getWorld().getTopY(),0)
                    && !tiki.settings().setPlatePosition(ctx.getWorld(),30000000,0,0),"NaN, invalid height and world bounds must fail");
            var nbt=new NbtCompound(); tiki.writeCustomDataToNbt(nbt);
            var restored=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld()); restored.readCustomDataFromNbt(nbt);
            ctx.assertTrue(point.equals(restored.settings().platePosition()),"PlatePosition must survive NBT save/load");
            ctx.assertTrue(ctx.getWorld().getBlockState(point).equals(blockBefore),"Configuration must not place or remove any block");
            cleanup(admin,other); ctx.complete();
        },admin,other);
    }

    private static GuardianTikiEntity encounterBoss(TestContext ctx){
        var first=new ChunkPos(ctx.getAbsolutePos(new BlockPos(-16,1,-18)));
        var last=new ChunkPos(ctx.getAbsolutePos(new BlockPos(40,1,22)));
        for(int x=first.x;x<=last.x;x++)for(int z=first.z;z<=last.z;z++)ctx.getWorld().setChunkForced(x,z,true);
        var tiki=boss(ctx);
        for(int x=-16;x<=40;x++)for(int z=-18;z<=22;z++){
            ctx.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<42;y++){
                var pos=new BlockPos(x,y,z);
                if(!ctx.getWorld().getBlockState(ctx.getAbsolutePos(pos)).isAir())ctx.setBlockState(pos,Blocks.AIR);
            }
        }
        BlockPos plate=ctx.getAbsolutePos(new BlockPos(24,2,3));
        BlockPos home=ctx.getAbsolutePos(new BlockPos(2,24,3));
        tiki.settings().setPlatePosition(ctx.getWorld(),plate.getX(),plate.getY(),plate.getZ());
        tiki.settings().setAnvilHome(ctx.getWorld(),home.getX(),home.getY(),home.getZ());
        ctx.assertTrue(tiki.encounter().spawnAnvil().isEmpty(),"Configured anvil must spawn");return tiki;
    }
    private static void dropAnvil(TestContext ctx,GuardianTikiEntity tiki,TestPlayer admin){
        admin.permission = 4;
        ctx.assertTrue(tiki.encounter().placePlate().isEmpty(),"All five plates must be placeable");
        var pos=tiki.settings().platePosition();place3d(admin,new Vec3d(pos.getX()+0.5,pos.getY()+0.07,pos.getZ()+0.5));
        ctx.assertTrue(tiki.encounter().triggerPlate(admin),"An operator physically on a custom plate must trigger the anvil");
        ctx.assertTrue(!tiki.encounter().triggerPlate(admin),"The same activation cannot run twice");
    }
    private static void assertCrushed(TestContext ctx,GuardianTikiEntity tiki,TikiEncounterState state){
        ctx.assertTrue(tiki.encounter().state()==state && tiki.isCrushed()&&tiki.isStunned()
                &&tiki.getHeight()<0.8&&!tiki.combat().active(),"Expected flattened phase "+state+", got "+tiki.encounter().state()+" size="+tiki.getHeight());
        ctx.assertTrue(tiki.encounter().king()!=null,"A crushed encounter must have exactly one king actor");
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-five-place",tickLimit=12)
    public void plateFormationUsesFivePositionsAndValidatesBeforeReplacingOldPlates(TestContext ctx) {
        var tiki=encounterBoss(ctx); var center=tiki.settings().platePosition();
        ctx.assertTrue(tiki.encounter().placePlate().isEmpty(),"Valid supported formation must be installed");
        var positions=TikiEncounterController.platePositions(center);
        ctx.assertTrue(positions.size()==5 && new java.util.HashSet<>(positions).size()==5,"Formation must have five distinct positions");
        ctx.assertTrue(positions.contains(center) && positions.contains(center.add(-2,0,-2)) && positions.contains(center.add(2,0,2)),
                "Configured position must be the center of a five-by-five formation");
        for(var point:positions) ctx.assertTrue(ctx.getWorld().getBlockState(point).isOf(ModBlocks.TIKI_PRESSURE_PLATE),"Every position must use the custom block");
        var next=center.add(-12,0,0); var blocked=next.add(2,0,2); ctx.getWorld().setBlockState(blocked,Blocks.STONE.getDefaultState(),3);
        tiki.settings().setPlatePosition(ctx.getWorld(),next.getX(),next.getY(),next.getZ());
        ctx.assertTrue(!tiki.encounter().placePlate().isEmpty(),"An occupied corner must reject the whole placement");
        for(var point:positions) ctx.assertTrue(ctx.getWorld().getBlockState(point).isOf(ModBlocks.TIKI_PRESSURE_PLATE),"Failed replacement must preserve all old plates");
        ctx.assertTrue(ctx.getWorld().getBlockState(next).isAir() && tiki.encounter().placedPlate().equals(center),"Failed replacement must not install a partial formation");
        ctx.getWorld().setBlockState(blocked,Blocks.AIR.getDefaultState(),3); ctx.getWorld().setBlockState(blocked.down(),Blocks.AIR.getDefaultState(),3);
        ctx.assertTrue(!tiki.encounter().placePlate().isEmpty(),"Unsupported corner must reject the whole formation");
        ctx.getWorld().setBlockState(blocked.down(),Blocks.STONE.getDefaultState(),3);
        ctx.assertTrue(tiki.encounter().placePlate().isEmpty(),"Fixing all positions must permit atomic replacement");
        for(var point:positions) ctx.assertTrue(ctx.getWorld().getBlockState(point).isAir(),"Replacing center must remove the entire old formation");
        tiki.encounter().removePlate();
        for(var point:TikiEncounterController.platePositions(next)) ctx.assertTrue(ctx.getWorld().getBlockState(point).isAir(),"Remove must clean all five positions");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-five-simultaneous",tickLimit=18)
    public void allFiveNonOperatorsMustRemainOnThePlatesAtTheSameTime(TestContext ctx) {
        var tiki=encounterBoss(ctx); ctx.assertTrue(tiki.encounter().placePlate().isEmpty(),"Formation must place");
        var positions=TikiEncounterController.platePositions(tiki.encounter().placedPlate());
        TestPlayer[] players=new TestPlayer[5]; for(int i=0;i<5;i++) players[i]=player(ctx,32,3,100);
        at(ctx,1,()->{
            for(int i=0;i<4;i++){var pos=positions.get(i);place3d(players[i],Vec3d.ofBottomCenter(pos).add(0,0.07,0));}
            ctx.assertTrue(!tiki.encounter().triggerPlate(players[0]),"Four non-operators cannot activate the anvil");
            // Simulate the vanilla release delay: stale POWERED values must never count as live players.
            for(var pos:positions) ctx.getWorld().setBlockState(pos,ModBlocks.TIKI_PRESSURE_PLATE.getDefaultState().with(PressurePlateBlock.POWERED,true),3);
            ctx.assertTrue(!tiki.encounter().triggerPlate(players[0]),"Stale pressed block states cannot replace missing players");
            var pos=positions.get(4);place3d(players[4],Vec3d.ofBottomCenter(pos).add(0,0.07,0));players[4].changeGameMode(GameMode.SPECTATOR);
            ctx.assertTrue(!tiki.encounter().triggerPlate(players[0]),"A spectator cannot occupy the fifth plate");
        },players);
        at(ctx,3,()->{
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.HOME,"Automatic tick must leave anvil at home without five eligible players");
            players[4].changeGameMode(GameMode.SURVIVAL);
            place3d(players[0],Vec3d.ofBottomCenter(positions.get(0)).add(0,2,0));
            ctx.assertTrue(!tiki.encounter().triggerPlate(players[4]),"Leaving a plate before the fifth presses must prevent activation");
            place3d(players[0],Vec3d.ofBottomCenter(positions.get(0)).add(0,0.07,0));
        },players);
        at(ctx,6,()->{
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.FALLING && tiki.encounter().state()==TikiEncounterState.ANVIL_FALLING,
                    "Live simultaneous occupancy must activate automatically on the server tick");
            for(var pos:positions) ctx.assertTrue(ctx.getWorld().getBlockState(pos).isAir(),"Activation must consume all five plates");
            ctx.assertTrue(!tiki.encounter().triggerPlate(players[0]),"Consumed formation cannot trigger again");
            cleanup(players);ctx.complete();
        },players);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-one-op",tickLimit=10)
    public void oneOperatorOnAnyCornerCanActivateButANonOperatorCannot(TestContext ctx) {
        var tiki=encounterBoss(ctx);var operator=player(ctx,24,3,100);
        ctx.assertTrue(tiki.encounter().placePlate().isEmpty(),"Formation must place");
        var positions=TikiEncounterController.platePositions(tiki.encounter().placedPlate());
        at(ctx,1,()->{
            place3d(operator,Vec3d.ofBottomCenter(positions.get(3)).add(0,0.07,0));
            ctx.assertTrue(!tiki.encounter().triggerPlate(operator),"One ordinary player must not trigger even at a corner");
            operator.permission=1;operator.changeGameMode(GameMode.SPECTATOR);
            ctx.assertTrue(!tiki.encounter().triggerPlate(operator),"An operator in spectator mode must not press the plate");
            operator.changeGameMode(GameMode.CREATIVE);
            ctx.assertTrue(tiki.encounter().triggerPlate(operator),"An operator of level one or above on any single plate must bypass the five-player requirement");
            ctx.assertTrue(!tiki.encounter().triggerPlate(operator),"Operator activation must still be single-use");
            cleanup(operator);ctx.complete();
        },operator);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-held-plate",tickLimit=20)
    public void customPlateStaysPressedWhileOccupiedAndReleasesAfterSteppingOff(TestContext ctx) {
        var tiki=encounterBoss(ctx);var occupant=player(ctx,32,3,100);tiki.encounter().placePlate();var center=tiki.encounter().placedPlate();
        at(ctx,1,()->{
            place3d(occupant,Vec3d.ofBottomCenter(center).add(0,0.07,0));
            ctx.getWorld().getBlockState(center).onEntityCollision(ctx.getWorld(),center,occupant);
            ctx.assertTrue(ctx.getWorld().getBlockState(center).get(PressurePlateBlock.POWERED),"Player collision must press the custom plate");
        },occupant);
        at(ctx,7,()->{
            ctx.assertTrue(ctx.getWorld().getBlockState(center).get(PressurePlateBlock.POWERED) && tiki.encounter().anvil().mode()==GiantAnvilEntity.HOME,
                    "Holding a single plate must keep its visual pressed while leaving the anvil at home");
            place3d(occupant,Vec3d.ofBottomCenter(center).add(8,0,0));
        },occupant);
        at(ctx,11,()->{
            ctx.assertTrue(!ctx.getWorld().getBlockState(center).get(PressurePlateBlock.POWERED),"Stepping off must release the plate promptly");
            cleanup(occupant);ctx.complete();
        },occupant);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-anvil-global-sound",tickLimit=80)
    public void anvilLandingSoundsOnceForDistantPlayersAndOtherDimensions(TestContext ctx) {
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);var distant=player(ctx,32,3,100);var nether=player(ctx,32,3,100);
        admin.changeGameMode(GameMode.CREATIVE);distant.changeGameMode(GameMode.CREATIVE);nether.changeGameMode(GameMode.CREATIVE);
        at(ctx,1,()->{
            place3d(distant,tiki.getPos().add(1000,0,0));
            nether.teleport(nether.getServer().getWorld(net.minecraft.world.World.NETHER),0.5,100,0.5,0,0);
            dropAnvil(ctx,tiki,admin);
            ctx.assertTrue(admin.anvilSounds==0 && distant.anvilSounds==0 && nether.anvilSounds==0,"Starting the fall must not play the landing sound");
        },admin,distant,nether);
        at(ctx,45,()->{
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.LANDED,"Anvil must land physically before the sound assertion");
            ctx.assertTrue(admin.anvilSounds==1 && distant.anvilSounds==1 && nether.anvilSounds==1,"Landing must reach every connected player regardless of distance or dimension");
        },admin,distant,nether);
        at(ctx,65,()->{
            ctx.assertTrue(admin.anvilSounds==1 && distant.anvilSounds==1 && nether.anvilSounds==1,"LANDED ticks must not repeat the sound");
            cleanup(admin,distant,nether);ctx.complete();
        },admin,distant,nether);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-migrate-plates-hp",tickLimit=30)
    public void oldKingHealthTriplesOnceAndSavedSinglePlateBecomesFiveCustomPlates(TestContext ctx) {
        var tiki=encounterBoss(ctx); var center=tiki.settings().platePosition();
        ctx.assertTrue(tiki.encounter().kingMaxHealth()==900,"New king maximum must be three times the old 300 HP");
        var old=new NbtCompound();old.putString("State","NORMAL_GUARDIAN");old.putDouble("KingMaxHealth",300);old.putDouble("KingHealth",200);
        old.putLong("PlacedPlate",center.asLong());old.putUuid("Anvil",tiki.encounter().anvilId());
        ctx.getWorld().setBlockState(center,Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE.getDefaultState(),3);
        tiki.encounter().read(old);
        ctx.assertTrue(tiki.encounter().kingMaxHealth()==900 && tiki.encounter().kingHealth()==600,"Legacy HP must scale maximum and remaining health together");
        var saved=tiki.encounter().write();tiki.encounter().read(saved);
        ctx.assertTrue(tiki.encounter().kingMaxHealth()==900 && tiki.encounter().kingHealth()==600,"Saving and reloading must not triple HP twice");
        at(ctx,23,()->{
            for(var pos:TikiEncounterController.platePositions(center)) ctx.assertTrue(ctx.getWorld().getBlockState(pos).isOf(ModBlocks.TIKI_PRESSURE_PLATE),"Loaded legacy formation must migrate all five blocks");
            var migrated=tiki.encounter().write();ctx.assertTrue(migrated.getInt("PlateLayoutVersion")==2,"Successful migration must persist the new layout version");
            var custom=new NbtCompound();custom.putString("State","KING_DEFEATED");custom.putDouble("KingMaxHealth",500);custom.putDouble("KingHealth",0);
            var copy=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld());copy.encounter().read(custom);
            ctx.assertTrue(copy.encounter().kingMaxHealth()==1500 && copy.encounter().kingHealth()==0
                    && copy.encounter().state()==TikiEncounterState.KING_DEFEATED,"Custom legacy maxima triple but a defeated king must never revive");
            ctx.complete();
        });
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-anvil-home",tickLimit=30)
    public void anvilHomeIsPersistentUniqueAndAdminAuthorized(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);var other=player(ctx,25,3,100);admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki);UUID anvil=tiki.encounter().anvilId();
        at(ctx,1,()->{
            var response=TikiControlNetwork.process(other,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SPAWN_ANVIL,0,0,0));
            ctx.assertTrue(response==null,"Unauthorized clients must not spawn or reposition an anvil");
            response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SPAWN_ANVIL,0,0,0));
            ctx.assertTrue(response!=null&&response.message().isEmpty()&&tiki.encounter().anvilId().equals(anvil),"Repeated Spawn Anvil must reuse its UUID silently");
            var entity=tiki.encounter().anvil();var home=tiki.settings().anvilHome();
            ctx.assertTrue(entity.mode()==GiantAnvilEntity.HOME&&entity.hasNoGravity()&&entity.getPos().equals(new Vec3d(home.getX(),home.getY(),home.getZ())),"Anvil must wait exactly at its configured coordinates");
            ctx.assertTrue(entity.scale()==14.4f&&Math.abs(entity.getBoundingBox().getLengthX()-12.96)<1e-6
                    &&Math.abs(entity.getBoundingBox().getLengthY()-11.52)<1e-6&&Math.abs(entity.getBoundingBox().getLengthZ()-20.16)<1e-6,
                    "The anvil model and rectangular footprint must shrink together by ten percent");
            var nbt=new NbtCompound();entity.writeNbt(nbt);var restored=ModEntities.GIANT_ANVIL.create(ctx.getWorld());restored.readNbt(nbt);
            ctx.assertTrue(restored.home().equals(entity.home())&&restored.guardianId().equals(tiki.getUuid())&&restored.mode()==GiantAnvilEntity.HOME,"Anvil home, owner and mode must survive NBT");
            ctx.assertTrue(restored.scale()==entity.scale()&&Math.abs(restored.getBoundingBox().getLengthX()-12.96)<1e-6
                    &&Math.abs(restored.getBoundingBox().getLengthZ()-20.16)<1e-6,"NBT reload must preserve the resized rectangular footprint");
            var bossNbt=new NbtCompound();tiki.writeCustomDataToNbt(bossNbt);var bossCopy=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld());bossCopy.readCustomDataFromNbt(bossNbt);
            ctx.assertTrue(bossCopy.settings().anvilHome().equals(home)&&bossCopy.encounter().anvilId().equals(anvil),"Guardian must persist both anvil configuration and unique helper reference");
            cleanup(admin,other);ctx.complete();
        },admin,other);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-anvil-resize",tickLimit=30)
    public void legacyAnvilResizesOnceWithoutResettingItsState(TestContext ctx){
        var tiki=encounterBoss(ctx);var original=tiki.encounter().anvil();
        for(byte mode:new byte[]{GiantAnvilEntity.HOME,GiantAnvilEntity.FALLING,GiantAnvilEntity.LANDED}){
            var old=new NbtCompound();original.writeNbt(old);
            old.remove("AnvilSizeVersion");old.putFloat("AnvilScale",16);old.putByte("Mode",mode);old.putLong("ReturnRemaining",37);
            var restored=ModEntities.GIANT_ANVIL.create(ctx.getWorld());restored.readNbt(old);
            ctx.assertTrue(restored.scale()==14.4f&&restored.mode()==mode&&restored.hasNoGravity()==(mode!=GiantAnvilEntity.FALLING),
                    "Legacy anvils must shrink without changing a suspended, falling or landed state");
            ctx.assertTrue(restored.home().equals(original.home())&&restored.guardianId().equals(tiki.getUuid())&&restored.getPos().equals(original.getPos()),
                    "Resizing must preserve the owner and exact home/current coordinates");
            var saved=new NbtCompound();restored.writeNbt(saved);
            ctx.assertTrue(saved.getInt("AnvilSizeVersion")==2&&saved.getLong("ReturnRemaining")==37,
                    "Resized anvils must persist the migration marker and pending return delay");
            var again=ModEntities.GIANT_ANVIL.create(ctx.getWorld());again.readNbt(saved);
            ctx.assertTrue(again.scale()==restored.scale()&&again.mode()==mode&&again.getBoundingBox().equals(restored.getBoundingBox()),
                    "Saving and loading again must not shrink an anvil twice");
        }
        var custom=new NbtCompound();original.writeNbt(custom);custom.remove("AnvilSizeVersion");custom.putFloat("AnvilScale",20);
        var resizedCustom=ModEntities.GIANT_ANVIL.create(ctx.getWorld());resizedCustom.readNbt(custom);
        ctx.assertTrue(resizedCustom.scale()==18f,"An existing custom size must also receive the relative ten-percent reduction");
        ctx.complete();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-anvil-roof",tickLimit=180)
    public void aRoofBlocksAnvilCrushingAndItStillReturnsHome(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.changeGameMode(GameMode.CREATIVE);
        for(int x=-6;x<=12;x++)for(int z=-9;z<=15;z++)ctx.setBlockState(new BlockPos(x,12,z),Blocks.STONE);
        at(ctx,1,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,50,()->{
            ctx.assertTrue(!tiki.isCrushed()&&tiki.encounter().king()==null&&tiki.encounter().state()==TikiEncounterState.NORMAL_GUARDIAN,"A roof must stop the actual falling path before Guardian contact");
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.LANDED,"World collision must start the return delay even after a miss");
        },admin);
        at(ctx,165,()->{
            var anvil=tiki.encounter().anvil();ctx.assertTrue(anvil.mode()==GiantAnvilEntity.HOME&&anvil.getPos().equals(anvil.home())&&anvil.hasNoGravity(),"A missed anvil must return to its exact home after the landing delay");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-three-phases",tickLimit=710)
    public void allThreeKingAppearancesShareHealthAndOnlyTwoRestoreGuardian(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.permission=4;admin.changeGameMode(GameMode.CREATIVE);
        tiki.adjustHealth(-1);tiki.adjustResistance(1);tiki.adjustResistance(1);tiki.settings().setSpin(42,1.25);
        double hp=tiki.effectiveHealth();long[] pulse={0};UUID[] kings=new UUID[3];
        at(ctx,1,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,45,()->{
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_1_FLEE);kings[0]=tiki.encounter().kingId();
            ctx.assertTrue(tiki.encounter().kingHealth()==900&&tiki.effectiveHealth()==hp&&tiki.resistancePercent()==10,"First appearance starts at 900 HP without changing Guardian Stats");
            var nbt=new NbtCompound();tiki.writeCustomDataToNbt(nbt);var copy=ModEntities.GUARDIAN_TIKI.create(ctx.getWorld());copy.readCustomDataFromNbt(nbt);
            ctx.assertTrue(copy.isCrushed()&&copy.encounter().state()==TikiEncounterState.KING_PHASE_1_FLEE&&copy.encounter().kingId().equals(kings[0])&&copy.encounter().kingHealth()==900,"Crushed phase and unique actor must persist across reload");
        },admin);
        at(ctx,145,()->{
            var actor=tiki.encounter().king();pulse[0]=actor.pulseStart();
            ctx.assertTrue(pulse[0]>0,"King must emit its one delayed pulse");
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.HOME,"Anvil returns independently while King still flees");
        },admin);
        at(ctx,150,()->ctx.assertTrue(tiki.encounter().king().pulseStart()==pulse[0],"The five-second pulse must not repeat"),admin);
        at(ctx,155,()->{
            var actor=tiki.encounter().king();actor.body().damage(actor.body().getDamageSources().generic(),1000);
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.KING_PHASE_1_RETURN&&Math.abs(tiki.encounter().kingHealth()-600)<1e-6,"Oversized damage must clamp exactly to the first threshold");
            ctx.assertTrue(!actor.body().damage(actor.body().getDamageSources().generic(),1000)&&tiki.encounter().kingHealth()==600,"Returning king must reject all additional damage");
            tiki.setStunned(false);tiki.reloadAi();ctx.assertTrue(tiki.isCrushed()&&tiki.isStunned(),"Admin AI recovery must not unlock a crushed encounter");
        },admin);
        // Let the king run its actual path back from the distant arena edge; do not teleport it for a passing test.
        at(ctx,330,()->{
            var actor=tiki.encounter().king();
            String navigation=actor==null?"":", king="+actor.body().getPos()+", guardian="+tiki.getPos()+", distance="+actor.body().distanceTo(tiki)
                    +", idle="+actor.body().getNavigation().isIdle()+", path="+actor.body().getNavigation().getCurrentPath();
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.GUARDIAN_RECOVERED_1&&!tiki.isCrushed()&&!tiki.isStunned(),"King must physically path back and restore the first Guardian phase; got "+tiki.encounter().state()+navigation);
            ctx.assertTrue(tiki.effectiveHealth()==hp&&tiki.resistancePercent()==10&&tiki.settings().spinDamage==42,"Recovery must not heal or reset Stats/settings");
            tiki.setAiDisabled(true);tiki.toggleStop();
            // Recovery deliberately resumes normal AI. Prepare the next trap by returning the Guardian under its anvil.
            tiki.setPosition(ctx.getAbsolute(new Vec3d(2.5,2,3.5)));
        },admin);
        at(ctx,331,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,375,()->{
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_2_FLEE);kings[1]=tiki.encounter().kingId();
            ctx.assertTrue(!kings[0].equals(kings[1])&&Math.abs(tiki.encounter().kingHealth()-600)<1e-6,"Second actor must keep the shared 2/3 HP pool");
            var actor=tiki.encounter().king();actor.body().damage(actor.body().getDamageSources().generic(),1000);
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.KING_PHASE_2_RETURN&&Math.abs(tiki.encounter().kingHealth()-300)<1e-6,"Second damage threshold must clamp to 1/3");
        },admin);
        at(ctx,485,()->{
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.GUARDIAN_RECOVERED_2&&tiki.effectiveHealth()==hp&&!tiki.isCrushed(),"Second physical return must restore Guardian without healing");
            tiki.setAiDisabled(true);tiki.toggleStop();
            tiki.setPosition(ctx.getAbsolute(new Vec3d(2.5,2,3.5)));
        },admin);
        at(ctx,495,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,540,()->{
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_3_FLEE);kings[2]=tiki.encounter().kingId();
            ctx.assertTrue(Math.abs(tiki.encounter().kingHealth()-300)<1e-6,"Third appearance must keep 1/3 HP");
            var actor=tiki.encounter().king();actor.body().damage(actor.body().getDamageSources().generic(),1000);
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.KING_DEFEATED&&tiki.encounter().kingHealth()==0&&!actor.body().isAlive(),"Third phase must actually kill the actor and end the encounter");
            tiki.setStunned(false);tiki.reloadAi();ctx.assertTrue(tiki.isCrushed()&&tiki.isStunned()&&!tiki.combat().startSpin()&&!tiki.combat().startDash(),"Final Guardian must stay flattened and inactive");
            ctx.assertTrue(!tiki.encounter().spawnAnvil().isEmpty()&&!tiki.encounter().placePlate().isEmpty(),"A defeated encounter cannot be rearmed");
        },admin);
        at(ctx,670,()->{
            ctx.assertTrue(tiki.encounter().anvil().mode()==GiantAnvilEntity.HOME&&tiki.encounter().anvil().getPos().equals(tiki.encounter().anvil().home()),"Final anvil still returns home");
            ctx.assertTrue(tiki.isCrushed()&&tiki.effectiveHealth()==hp&&tiki.resistancePercent()==10&&tiki.encounter().king()==null,"Final death must not restore Guardian or create another King");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-king-flee",tickLimit=130)
    public void kingRoutesAwayAndCannotRecoverGuardianBeforeThreshold(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.changeGameMode(GameMode.CREATIVE);Vec3d[] start={Vec3d.ZERO};
        at(ctx,1,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,45,()->{
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_1_FLEE);
            start[0]=tiki.encounter().king().body().getPos();place3d(admin,start[0].add(2,0,0));
        },admin);
        at(ctx,100,()->{
            var actor=tiki.encounter().king();
            ctx.assertTrue(actor.body().getPos().distanceTo(start[0])>2&&actor.body().distanceTo(admin)>4,"Flee AI must actually navigate away from the nearby player");
            actor.body().setAiDisabled(true);actor.body().setPosition(tiki.getPos());tiki.encounter().kingTouchedGuardian(actor);
            ctx.assertTrue(tiki.isCrushed()&&tiki.encounter().state()==TikiEncounterState.KING_PHASE_1_FLEE,"Even accidental physical contact during flee cannot recover Guardian");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-plate-lifecycle",tickLimit=30)
    public void plateTextIsUniqueAndRemovingItPreservesTheEncounter(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,20,3,100);admin.permission=4;UUID token=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,PLACE_PLATE,0,0,0));
            var pos=tiki.settings().platePosition();
            ctx.assertTrue(ctx.getWorld().getBlockState(pos).isOf(ModBlocks.TIKI_PRESSURE_PLATE),"Place button must install a custom plate at the configured center");
            tiki.encounter().placePlate();
            var texts=ctx.getWorld().getEntitiesByClass(net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.class,new net.minecraft.util.math.Box(pos).expand(3),
                    e->e.getCommandTags().contains(TikiEncounterManager.TEXT_TAG+tiki.getUuid()));
            ctx.assertTrue(texts.size()==1&&texts.getFirst().getBackground()==0&&texts.getFirst().getText().getSiblings().stream().anyMatch(line ->
                    line.getContent() instanceof net.minecraft.text.TranslatableTextContent content && content.getKey().equals("hexautils.encounter.plate_opportunity")),
                    "Reusing a plate must retain one floating transparent localized instruction display");
        },admin);
        at(ctx,3,()->{
            UUID anvil=tiki.encounter().anvilId();var pos=tiki.settings().platePosition();
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,REMOVE_PLATE,0,0,0));
            ctx.assertTrue(ctx.getWorld().getBlockState(pos).isAir()&&tiki.encounter().placedPlate()==null&&tiki.encounter().state()==TikiEncounterState.NORMAL_GUARDIAN
                    &&tiki.encounter().anvilId().equals(anvil),"Remove button deletes only the plate/display and preserves encounter/anvil");
            ctx.assertTrue(ctx.getWorld().getEntitiesByClass(net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.class,new net.minecraft.util.math.Box(pos).expand(3),
                    e->e.getCommandTags().contains(TikiEncounterManager.TEXT_TAG+tiki.getUuid())).isEmpty(),"Remove must discard the associated text");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-encounter-cleanup",tickLimit=90)
    public void guardianDeathCleansHelpersAndPreventsOrphanReload(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.changeGameMode(GameMode.CREATIVE);
        at(ctx,1,()->dropAnvil(ctx,tiki,admin),admin);
        at(ctx,45,()->{
            UUID anvil=tiki.encounter().anvilId(),king=tiki.encounter().kingId();tiki.adminKill();
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.ENCOUNTER_CANCELLED&&ctx.getWorld().getEntity(anvil)==null&&ctx.getWorld().getEntity(king)==null,"Administrative Guardian death must clean the active king and anvil");
            var orphan=ModEntities.GIANT_ANVIL.create(ctx.getWorld());orphan.suspend(tiki,tiki.getPos().add(0,25,0));ctx.getWorld().spawnEntity(orphan);
            ctx.assertTrue(orphan.isRemoved(),"Deferred helper loading for a destroyed Guardian must be cleaned by the persistent encounter index");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="tiki-security", tickLimit=35)
    public void adminAuthorityAndLiveSettings(TestContext ctx) {
        var tiki=boss(ctx); var other=ctx.spawnEntity(ModEntities.GUARDIAN_TIKI,new BlockPos(7,2,3)); other.setAiDisabled(true);
        var admin=player(ctx,3,3,100); var unauthorized=player(ctx,4,3,100);
        admin.permission=4;
        UUID token=TikiControlNetwork.createSession(admin,tiki);
        at(ctx,1,()->{
            var forged=new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_SPIN,80,4,0);
            ctx.assertTrue(TikiControlNetwork.process(unauthorized,forged)==null && tiki.settings().spinDamage==35,"Non-admin packet must not change settings");
            var stale=new TikiActionPayload(other.getUuid(),other.getId(),token,SAVE_SPIN,80,4,0);
            ctx.assertTrue(TikiControlNetwork.process(admin,stale)==null && other.settings().spinDamage==35,"Session must not control a different Tiki");
            var invalid=new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_SPIN,Double.NaN,4,0);
            TikiControlNetwork.process(admin,invalid);
            ctx.assertTrue(tiki.settings().spinDamage==35,"NaN must be rejected on the server");
        },admin,unauthorized);
        at(ctx,3,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_SPIN,44,3,0));
            ctx.assertTrue(tiki.settings().spinDamage==44 && tiki.settings().spinSpeed==3,"Valid Spin values must apply live to the selected entity");
        },admin,unauthorized);
        at(ctx,5,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,SAVE_DASH,50,2,600));
            ctx.assertTrue(tiki.settings().dashMinimumDistance==50 && tiki.settings().dashSpeed==2 && tiki.settings().dashDuration==600,"Dash settings must apply live");
        },admin,unauthorized);
        at(ctx,7,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,STOP,0,0,0));
            ctx.assertTrue(tiki.isStopped() && !tiki.combat().startSpin(),"Stop must prevent attacks");
        },admin,unauthorized);
        at(ctx,9,()->{
            admin.permission=0;
            ctx.assertTrue(TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),token,STOP,0,0,0))==null && tiki.isStopped(),"Revoking admin permission must invalidate later requests");
            cleanup(admin,unauthorized); ctx.complete();
        },admin,unauthorized);
    }

    private static void diamondProtectionThree(TestContext ctx,TestPlayer player){
        var protection=ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT).getEntry(Enchantments.PROTECTION).orElseThrow();
        ItemStack[] armor={new ItemStack(Items.DIAMOND_BOOTS),new ItemStack(Items.DIAMOND_LEGGINGS),new ItemStack(Items.DIAMOND_CHESTPLATE),new ItemStack(Items.DIAMOND_HELMET)};
        EquipmentSlot[] slots={EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
        for(int i=0;i<4;i++){armor[i].addEnchantment(protection,3);player.equipStack(slots[i],armor[i]);}
        player.playerTick();
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-pulse-damage",tickLimit=125)
    public void expandingKingPulseReachesDistantArmorOnceAndMatchesTheWire(TestContext ctx){
        var tiki=boss(ctx);var victim=player(ctx,8,3,100);var outside=player(ctx,11,3,100);
        diamondProtectionThree(ctx,victim);place(victim,tiki,5.5,0);place(outside,tiki,8,0);
        var king=ModEntities.TIKI_KING.create(ctx.getWorld());king.bind(tiki);king.setPosition(tiki.getPos());king.setAiDisabled(true);ctx.getWorld().spawnEntity(king);
        at(ctx,66,()->{
            ctx.assertTrue(victim.getArmor()==20&&victim.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS)==8,"Diamond/Prot III equipment must be active");
            TikiPulseManager.emit(ctx.getWorld(),tiki,king);
            var packet=new TikiPulsePayload(UUID.randomUUID(),ctx.getWorld().getRegistryKey().getValue(),king.getPos().add(0,0.35,0),ctx.getWorld().getTime(),7,24,64);
            var buffer=new net.minecraft.network.RegistryByteBuf(io.netty.buffer.Unpooled.buffer(),ctx.getWorld().getRegistryManager());
            try{TikiPulsePayload.CODEC.encode(buffer,packet);ctx.assertTrue(packet.equals(TikiPulsePayload.CODEC.decode(buffer)),"The visual event must retain the exact gameplay origin, radius, duration and start");}finally{buffer.release();}
        },victim,outside);
        at(ctx,76,()->ctx.assertTrue(victim.getHealth()==100&&outside.getHealth()==100,"A player 5.5 blocks away cannot be hit before the front reaches them"),victim,outside);
        at(ctx,86,()->{
            ctx.assertTrue(Math.abs(victim.getHealth()-84)<0.02,"Actual diamond/Prot III mitigation must leave exactly 16 HP damage: "+victim.getHealth());
            ctx.assertTrue(Math.abs(victim.strongestImpulse.horizontalLength()-2.6)<1e-6&&victim.strongestImpulse.x>2.5,"Pulse must launch outward once at its configured strength");
            victim.timeUntilRegen=0;place(victim,tiki,6.5,0);
        },victim,outside);
        at(ctx,97,()->{
            ctx.assertTrue(Math.abs(victim.getHealth()-84)<0.02&&outside.getHealth()==100,"The same wave cannot hit twice, or hit outside its real 7-block radius");
            cleanup(victim,outside);king.discard();ctx.complete();
        },victim,outside);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-return-pulse",tickLimit=125)
    public void returnPulseKeepsExpandingAfterKingDespawnAndGuardianRecovery(TestContext ctx){
        var tiki=encounterBoss(ctx);var victim=player(ctx,8,3,100);place(victim,tiki,5.5,0);
        at(ctx,66,()->{
            ctx.assertTrue(tiki.encounter().manualCrush().isEmpty(),"Manual crush must start the same encounter");
            tiki.encounter().damageKing(1000);
            var actor=tiki.encounter().king();actor.body().setAiDisabled(true);actor.body().setPosition(tiki.getPos());
            tiki.encounter().kingTouchedGuardian(actor);
            ctx.assertTrue(actor.body().isRemoved()&&!tiki.isCrushed()&&tiki.encounter().state()==TikiEncounterState.GUARDIAN_RECOVERED_1,"Real contact must recover Guardian immediately after starting the return wave");
            tiki.toggleStop();tiki.setAiDisabled(true);
        },victim);
        at(ctx,76,()->ctx.assertTrue(victim.getHealth()==100,"The return pulse must expand, not damage the whole radius instantly"),victim);
        at(ctx,95,()->{
            ctx.assertTrue(Math.abs(victim.getHealth()-(100-TikiEncounterConfig.get().kingExplosionDamage))<0.02,"A discarded King must still leave an authoritative moving damage front");
            ctx.assertTrue(victim.strongestImpulse.x>2.5,"Return explosion must keep its outward impulse");
            cleanup(victim);ctx.complete();
        },victim);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-manual-phases",tickLimit=35)
    public void stunAndRemoveUseTheEncounterAndNeverHealOrConsumeAHealthStage(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.permission=4;admin.changeGameMode(GameMode.CREATIVE);
        UUID session=TikiControlNetwork.createSession(admin,tiki);double hp=tiki.effectiveHealth();UUID[] actor=new UUID[1];
        at(ctx,1,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,STUN,0,0,0));
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_1_FLEE);actor[0]=tiki.encounter().kingId();
            ctx.assertTrue(response.stunned()&&response.message().isEmpty()&&tiki.effectiveHealth()==hp,"Stun must flatten and start the same King phase without changing Guardian HP");
            tiki.encounter().damageKing(25);
        },admin);
        at(ctx,3,()->{
            var response=TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,REMOVE_STUN,0,0,0));
            ctx.assertTrue(response.message().isEmpty()&&!tiki.isCrushed()&&!tiki.isStunned()&&tiki.encounter().king()==null
                    &&tiki.encounter().kingHealth()==875&&tiki.encounter().state()==TikiEncounterState.NORMAL_GUARDIAN,"Manual remove must restore AI/model and keep an unfinished first health stage");
            ctx.assertTrue(ctx.getWorld().getEntity(actor[0])==null,"Manual remove must discard its temporary actor");
            tiki.setAiDisabled(true);
        },admin);
        at(ctx,4,()->{
            var unloaded=ModEntities.TIKI_KING.create(ctx.getWorld());unloaded.bind(tiki);unloaded.setUuid(actor[0]);unloaded.setPosition(tiki.getPos().add(12,0,0));
            boolean spawned=ctx.getWorld().spawnEntity(unloaded);
            ctx.assertTrue(!spawned||unloaded.isRemoved(),"An actor retired by Remove Stun must not reappear when its unloaded chunk comes back");
        },admin);
        at(ctx,5,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,STUN,0,0,0));
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_1_FLEE);
            ctx.assertTrue(tiki.encounter().kingHealth()==875,"Stun again must not refill the saved HP");
            UUID unique=tiki.encounter().kingId();tiki.encounter().manualCrush();ctx.assertTrue(unique.equals(tiki.encounter().kingId()),"Repeated manual Stun cannot duplicate the King");
            tiki.encounter().damageKing(1000);
        },admin);
        at(ctx,7,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,REMOVE_STUN,0,0,0));
            ctx.assertTrue(tiki.encounter().state()==TikiEncounterState.GUARDIAN_RECOVERED_1&&tiki.encounter().kingHealth()==600,"Manual recovery at a completed threshold preserves the correct next stage");
            tiki.setAiDisabled(true);
        },admin);
        at(ctx,9,()->{
            TikiControlNetwork.process(admin,new TikiActionPayload(tiki.getUuid(),tiki.getId(),session,STUN,0,0,0));
            assertCrushed(ctx,tiki,TikiEncounterState.KING_PHASE_2_FLEE);ctx.assertTrue(tiki.encounter().kingHealth()==600&&tiki.effectiveHealth()==hp,"Next Stun must use the second phase and persistent HP");
            cleanup(admin);ctx.complete();
        },admin);
    }

    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-flee-boundary",tickLimit=130)
    public void kingFleeCanPassThirtyButStaysInsideEightyBlocksAtPlayerSprintSpeed(TestContext ctx){
        var tiki=encounterBoss(ctx);var admin=player(ctx,24,3,100);admin.changeGameMode(GameMode.CREATIVE);
        ctx.assertTrue(TikiEncounterConfig.get().kingFleeRadius==80,"The default and upgraded flee radius must be eighty blocks");
        Vec3d[] previous={Vec3d.ZERO};double[] maximum={0},travelled={0};
        at(ctx,1,()->tiki.encounter().manualCrush(),admin);
        at(ctx,4,()->{
            var actor=tiki.encounter().king();
            ctx.assertTrue(actor!=null,"The King must load before exercising its flee boundary");
            // The distant physical probe is outside encounterBoss's cleared forty-block arena.
            // Load and clear its corridor so neighboring test structures cannot shorten a valid tangent.
            BlockPos probeBase = tiki.getBlockPos();
            ChunkPos firstProbeChunk = new ChunkPos(probeBase.add(74, 0, -5));
            ChunkPos lastProbeChunk = new ChunkPos(probeBase.add(87, 0, 8));
            for(int x=firstProbeChunk.x;x<=lastProbeChunk.x;x++)for(int z=firstProbeChunk.z;z<=lastProbeChunk.z;z++)
                ctx.getWorld().setChunkForced(x,z,true);
            for(int x=74;x<=87;x++)for(int z=-5;z<=8;z++)for(int y=0;y<=4;y++)
                ctx.getWorld().setBlockState(probeBase.add(x,y,z),Blocks.AIR.getDefaultState());
            var boundary=ModEntities.TIKI_KING.create(ctx.getWorld());boundary.bind(tiki);
            boundary.setPosition(tiki.getPos().add(79.2,0,0));
            boundary.move(net.minecraft.entity.MovementType.SELF,new Vec3d(4,0,0));
            ctx.assertTrue(Math.abs(boundary.getPos().subtract(tiki.getPos()).horizontalLength()+boundary.getWidth()/2d-80)<0.001,
                    "Actual outward movement must keep the king's body inside eighty blocks of its Guardian");
            boundary.move(net.minecraft.entity.MovementType.SELF,new Vec3d(3,0,3));
            double diagonalRadius=boundary.getPos().subtract(tiki.getPos()).horizontalLength()+boundary.getWidth()/2d;
            ctx.assertTrue(Math.abs(diagonalRadius-80)<0.001,
                    "Diagonal impulses must obey the same circular eighty-block boundary [radius="+diagonalRadius
                            +", king="+boundary.getPos()+", guardian="+tiki.getPos()+"]");
            actor.body().setPosition(tiki.getPos().add(29.2,0,0));place(admin,tiki,27,0);
            actor.body().move(net.minecraft.entity.MovementType.SELF,new Vec3d(4,0,0));
            ctx.assertTrue(actor.body().getPos().subtract(tiki.getPos()).horizontalLength()>30,"The old thirty-block boundary must no longer stop fleeing");
            previous[0]=actor.body().getPos();
        },admin);
        for(int tick=5;tick<110;tick++)at(ctx,tick,()->{
            var actor=tiki.encounter().king();Vec3d position=actor.body().getPos();
            ctx.assertTrue(position.subtract(tiki.getPos()).horizontalLength()+actor.body().getWidth()/2d<=80.001,
                    "Flee must stay inside eighty blocks of the Guardian, including body width and inertia");
            double step=position.subtract(previous[0]).horizontalLength();maximum[0]=Math.max(maximum[0],step);travelled[0]+=step;previous[0]=position;
        },admin);
        at(ctx,112,()->{
            org.slf4j.LoggerFactory.getLogger("hexautils-test").info("King flee movement: maximum={} blocks/tick, travelled={} blocks",maximum[0],travelled[0]);
            ctx.assertTrue(maximum[0]>0.22&&maximum[0]<0.34&&travelled[0]>8,"King should run near ordinary sprint speed and find lateral routes: maxStep="+maximum[0]+", travelled="+travelled[0]);
            tiki.encounter().damageKing(1000);
            // Probe the same boundary in RETURN, independent of the King's random flee direction.
            var boundary=ModEntities.TIKI_KING.create(ctx.getWorld());boundary.bind(tiki);
            boundary.setPosition(tiki.getPos().add(79.2,0,0));
            boundary.move(net.minecraft.entity.MovementType.SELF,new Vec3d(4,0,0));
            ctx.assertTrue(boundary.getPos().subtract(tiki.getPos()).horizontalLength()>80,"RETURN must ignore the flee radius constraint");
            cleanup(admin);ctx.complete();
        },admin);
    }

    private static void spinFrontTest(TestContext ctx,double speed){
        var tiki=encounterBoss(ctx);var victim=player(ctx,8,3,100);var above=player(ctx,8,3,100);tiki.settings().setSpin(35,speed);
        at(ctx,66,()->{
            ctx.assertTrue(tiki.combat().startSpin(),"Spin must start for its moving-front test");var wave=new TikiSpinWave(tiki);
            // At 16 ticks a randomly short/slow crescent can still be within 5.5 blocks.
            // 22 ticks puts even its smallest variation beyond the immediate attack radius.
            Vec3d front=wave.arc(0,0,22).point(0.5);
            ctx.assertTrue(front.subtract(tiki.getPos()).horizontalLength()>5.5,"The selected energy front must be outside the old immediate hit radius");
            place3d(victim,new Vec3d(front.x,tiki.getY(),front.z));place3d(above,new Vec3d(front.x,tiki.getY()+14,front.z));
        },victim,above);
        at(ctx,67,()->ctx.assertTrue(victim.getHealth()==100,"An outgoing front cannot hit its destination immediately"),victim,above);
        if(speed==8)at(ctx,78,()->ctx.assertTrue(!tiki.combat().active(),"Fast clip must finish while its already emitted waves continue travelling"),victim,above);
        at(ctx,110,()->{
            ctx.assertTrue(victim.getHealth()==65&&above.getHealth()==100,"The real travelling Spin front must strike once, without filling a giant damage cylinder"+diagnostics(tiki,victim));
            ctx.assertTrue(Math.abs(victim.strongestImpulse.horizontalLength()-2)<1e-6&&Math.abs(victim.strongestImpulse.y-0.22)<1e-6,"Distant waves must keep the existing Spin knockback");
            victim.timeUntilRegen=0;
        },victim,above);
        at(ctx,125,()->{
            ctx.assertTrue(victim.getHealth()==65,"All fronts of one Spin share one logical victim hit");cleanup(victim,above);ctx.complete();
        },victim,above);
    }
    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-spin-front",tickLimit=140)
    public void spinFrontHitsOutsideTheImmediateBossBody(TestContext ctx){spinFrontTest(ctx,1);}
    @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tiki-spin-tail",tickLimit=140)
    public void emittedSpinFrontStillHitsAfterAFastClipEnds(TestContext ctx){spinFrontTest(ctx,8);}
}
