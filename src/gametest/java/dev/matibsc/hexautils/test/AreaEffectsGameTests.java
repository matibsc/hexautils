package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.area.*;
import dev.matibsc.hexautils.config.AreaEffectsConfig;
import dev.matibsc.hexautils.effect.*;
import dev.matibsc.hexautils.network.*;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.impl.networking.*;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.packet.s2c.common.CustomPayloadS2CPacket;
import net.minecraft.server.network.*;
import net.minecraft.test.*;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import java.util.*;

/** Exercises actual server item use, mutation hooks, command parsing, disk saves and transition packets. */
public final class AreaEffectsGameTests implements FabricGameTest {
    private static int execute(net.minecraft.server.command.ServerCommandSource source, String command) {
        try { return source.getServer().getCommandManager().getDispatcher().execute(command, source); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException expected) { return 0; }
    }
    private static final Identifier OVERWORLD = World.OVERWORLD.getValue(), NETHER = World.NETHER.getValue();
    private static final class Player extends ServerPlayerEntity {
        final boolean operator;
        int selectionMessages;
        Player(TestContext ctx, ConnectedClientData data, boolean operator) {
            super(ctx.getWorld().getServer(), ctx.getWorld(), data.gameProfile(), data.syncedOptions()); this.operator = operator;
        }
        @Override protected int getPermissionLevel() { return operator ? 2 : 0; }
        @Override public void sendMessage(net.minecraft.text.Text message, boolean overlay) {
            if (message.getContent() instanceof net.minecraft.text.TranslatableTextContent text
                    && (text.getKey().equals("area.hexautils.pos1") || text.getKey().equals("area.hexautils.pos2"))) selectionMessages++;
            super.sendMessage(message, overlay);
        }
    }
    private static final class Scope implements AutoCloseable {
        final TestContext ctx; final List<Player> players = new ArrayList<>();
        final List<String> areas = new ArrayList<>(); final Map<Player, EmbeddedChannel> channels = new HashMap<>();
        Scope(TestContext ctx) {
            this.ctx = ctx;
            var chunk = new ChunkPos(ctx.getAbsolutePos(BlockPos.ORIGIN)); ctx.getWorld().setChunkForced(chunk.x, chunk.z, true);
            for (int x = 0; x < 12; x++) for (int z = 0; z < 8; z++) {
                ctx.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y < 7; y++) ctx.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        Player player(boolean operator) {
            var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "area" + UUID.randomUUID().toString().substring(0, 8)), false);
            var p = new Player(ctx, data, operator); var connection = new ClientConnection(NetworkSide.SERVERBOUND);
            var channel = new EmbeddedChannel(connection); channels.put(p, channel);
            p.getServer().getPlayerManager().onPlayerConnect(connection, p, data); p.changeGameMode(GameMode.CREATIVE);
            var pos = ctx.getAbsolutePos(new BlockPos(2, 2, 2)); p.teleport(ctx.getWorld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            players.add(p); return p;
        }
        AreaManager manager() { return AreaManager.get(ctx.getWorld().getServer()); }
        AreaRegion area(BlockPos a, BlockPos b) {
            var r = AreaRegion.between("test_" + UUID.randomUUID(), ctx.getWorld().getRegistryKey().getValue(), ctx.getAbsolutePos(a), ctx.getAbsolutePos(b));
            manager().create(r); areas.add(r.name()); return r;
        }
        void register(Player p) {
            ((AbstractChanneledNetworkAddon<?>)((NetworkHandlerExtensions)p.networkHandler).getAddon()).handle(
                    new RegistrationPayload(RegistrationPayload.REGISTER, List.of(EarthquakePayload.ID.id(), AreaWarningPayload.ID.id())));
        }
        List<net.minecraft.network.packet.CustomPayload> packets(Player p) {
            channels.get(p).runPendingTasks();
            // Commands run inside the world tick, where vanilla temporarily batches network writes.
            channels.get(p).flushOutbound();
            var result = new ArrayList<net.minecraft.network.packet.CustomPayload>(); Object packet;
            while ((packet = channels.get(p).readOutbound()) != null) {
                if (packet instanceof CustomPayloadS2CPacket custom) result.add(custom.payload());
            }
            return result;
        }
        @Override public void close() {
            for (var name : areas) manager().remove(name);
            for (var p : players) { p.getServer().getPlayerManager().remove(p); channels.get(p).finishAndReleaseAll(); }
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void selectorsCancelClicksAndDoNotShareSelections(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var first = s.player(true); var second = s.player(true); var denied = s.player(false);
            var tool = AreaSelectionManager.selector();
            ctx.assertTrue(AreaSelectionManager.isSelector(tool) && !AreaSelectionManager.isSelector(new ItemStack(Items.STICK)), "Selector marker must distinguish a normal stick");
            ctx.assertTrue(tool.contains(DataComponentTypes.CUSTOM_NAME) && tool.get(DataComponentTypes.LORE).lines().size() == 3, "Selector needs a name and three tooltip lines");
            first.setStackInHand(Hand.MAIN_HAND, tool);
            var pos = ctx.getAbsolutePos(new BlockPos(2, 1, 2));
            var left = AttackBlockCallback.EVENT.invoker().interact(first, ctx.getWorld(), Hand.MAIN_HAND, pos, Direction.UP);
            AttackBlockCallback.EVENT.invoker().interact(first, ctx.getWorld(), Hand.MAIN_HAND, pos, Direction.UP);
            var hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
            var right = UseBlockCallback.EVENT.invoker().interact(first, ctx.getWorld(), Hand.MAIN_HAND, hit);
            UseBlockCallback.EVENT.invoker().interact(first, ctx.getWorld(), Hand.MAIN_HAND, hit);
            ctx.assertTrue(first.selectionMessages == 2, "Repeated unchanged selection packets must not spam confirmations");
            ctx.assertTrue(left == ActionResult.SUCCESS && right == ActionResult.SUCCESS && !first.interactionManager.tryBreakBlock(pos), "Both selection clicks must cancel vanilla interaction and breaking");
            ctx.assertTrue(ctx.getWorld().getBlockState(pos).isOf(Blocks.STONE), "Selector must preserve the selected block");
            ctx.assertTrue(AreaSelectionManager.get(first.getUuid()).first().equals(pos) && AreaSelectionManager.get(first.getUuid()).second().equals(pos), "Left/right select separate positions");
            AreaSelectionManager.select(second, pos.up(), true); AreaSelectionManager.select(denied, pos, true);
            ctx.assertTrue(AreaSelectionManager.get(second.getUuid()).second() == null && AreaSelectionManager.get(denied.getUuid()) == null, "Selections must be per player and operator-only");
            ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void cuboidsNormalizeEveryCornerOrderAndRespectDimension(TestContext ctx) {
        for (int bits = 0; bits < 8; bits++) {
            var a = new BlockPos((bits & 1) == 0 ? -70 : 130, (bits & 2) == 0 ? -10 : 40, (bits & 4) == 0 ? -20 : 150);
            var b = new BlockPos((bits & 1) == 0 ? 130 : -70, (bits & 2) == 0 ? 40 : -10, (bits & 4) == 0 ? 150 : -20);
            var r = AreaRegion.between("corners", OVERWORLD, a, b);
            ctx.assertTrue(r.min().equals(new BlockPos(-70, -10, -20)) && r.max().equals(new BlockPos(130, 40, 150)), "All corner orderings must normalize");
            ctx.assertTrue(r.contains(OVERWORLD, r.min()) && r.contains(OVERWORLD, r.max()) && !r.contains(OVERWORLD, r.max().up()) && !r.contains(NETHER, r.min()), "Bounds must be inclusive in exactly one dimension");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void overlapUsesRestrictivePermissionsAndWarningUnion(TestContext ctx) {
        var m = new AreaManager();
        var a = AreaRegion.between("a", OVERWORLD, new BlockPos(-5, 0, 0), new BlockPos(5, 10, 5)).withWarning(true);
        var b = AreaRegion.between("b", OVERWORLD, new BlockPos(0, 0, 0), new BlockPos(10, 10, 5))
                .withPermission(AreaPermissions.Rule.BUILD_BLOCKS, false).withWarning(true);
        m.create(a); m.create(b);
        ctx.assertTrue(!m.allows(OVERWORLD, new BlockPos(2, 2, 2), AreaPermissions.Rule.BUILD_BLOCKS)
                && m.allows(OVERWORLD, new BlockPos(-2, 2, 2), AreaPermissions.Rule.BUILD_BLOCKS), "A deny must dominate an overlapping allow");
        m.remove("a"); ctx.assertTrue(m.warningAt(OVERWORLD, new BlockPos(2, 2, 2)), "Leaving/removing A must retain B's warning");
        m.update(b.withWarning(false)); ctx.assertTrue(!m.warningAt(OVERWORLD, new BlockPos(2, 2, 2)), "Disabling the last warning must stop it");
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void indexHandlesNegativeCellsAndHugeRegionsWithoutExpansion(TestContext ctx) {
        var m = new AreaManager();
        var r = AreaRegion.between("global", OVERWORLD, new BlockPos(-29999984, -64, -29999984), new BlockPos(29999984, 319, 29999984))
                .withPermission(AreaPermissions.Rule.BREAK_BLOCKS, false).withWarning(true);
        m.create(r);
        ctx.assertTrue(m.warningAt(OVERWORLD, new BlockPos(-64, -20, -65)) && !m.allows(OVERWORLD, new BlockPos(29999980, 100, 29999980), AreaPermissions.Rule.BREAK_BLOCKS), "Huge region must use bounded fallback lookup");
        ctx.assertTrue(!m.warningAt(NETHER, BlockPos.ORIGIN) && m.allows(OVERWORLD, new BlockPos(0, 320, 0), AreaPermissions.Rule.BREAK_BLOCKS), "Large-region lookup must still check height and dimension");
        m.remove("global"); ctx.assertTrue(m.allows(OVERWORLD, BlockPos.ORIGIN, AreaPermissions.Rule.BREAK_BLOCKS), "Remove must rebuild the index"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void commandsCreateModifyInfoListRemoveAndCheckAuthority(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var normal = s.player(false); var commands = p.getServer().getCommandManager();
            var name = "cmd_" + UUID.randomUUID(); s.areas.add(name);
            ctx.assertTrue(execute(normal.getCommandSource(), "hexautils area give stick") == 0, "Non-operator cannot receive selectors");
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area create " + name) == 0, "Create requires two positions");
            AreaSelectionManager.select(p, ctx.getAbsolutePos(new BlockPos(6, 4, 6)), true);
            AreaSelectionManager.select(p, ctx.getAbsolutePos(new BlockPos(1, 2, 1)), false);
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area create " + name) == 1, "Valid selection must create region");
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area create " + name.toUpperCase(Locale.ROOT)) == 0, "Names must be unique regardless of case");
            for (String rule : List.of("throwenderpearl", "buildblocks", "breakblocks"))
                ctx.assertTrue(execute(p.getCommandSource(), "hexautils area modify " + name + " perms " + rule + " disable") == 1, "Permission subcommands must work");
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area modify " + name + " warning enable") == 1, "Warning subcommand must work");
            var r = s.manager().find(name);
            ctx.assertTrue(r.warning() && !r.permissions().throwEnderPearl() && !r.permissions().buildBlocks() && !r.permissions().breakBlocks(), "Commands must modify stored permissions");
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area info " + name) == 1 && execute(p.getCommandSource(), "hexautils area list") >= 1, "Info and list must execute");
            var untouched = ctx.getAbsolutePos(new BlockPos(2, 1, 2));
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area remove " + name) == 1 && s.manager().find(name) == null && ctx.getWorld().getBlockState(untouched).isOf(Blocks.STONE), "Remove must delete region only");
            ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void persistenceWritesAndReloadsRealWorldData(TestContext ctx) throws java.io.IOException {
        try (var s = new Scope(ctx)) {
            var r = s.area(new BlockPos(1, 1, 1), new BlockPos(5, 4, 5)).withWarning(true).withPermission(AreaPermissions.Rule.BUILD_BLOCKS, false);
            s.manager().update(r); var server = ctx.getWorld().getServer();
            server.getOverworld().getPersistentStateManager().save();
            var file = server.getSavePath(WorldSavePath.ROOT).resolve("data/" + AreaManager.SAVE_ID + ".dat");
            var root = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
            var restored = AreaManager.readNbt(root.getCompound("data"), server.getRegistryManager());
            ctx.assertTrue(r.equals(restored.find(r.name())) && !restored.allows(r.dimension(), r.min(), AreaPermissions.Rule.BUILD_BLOCKS), "Disk reload must preserve bounds, dimension, warning and permissions");
            s.manager().remove(r.name()); server.getOverworld().getPersistentStateManager().save();
            var removed = AreaManager.readNbt(NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"), server.getRegistryManager());
            ctx.assertTrue(removed.find(r.name()) == null, "Removal must persist to disk"); ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void serverDeniesBlockPlacementAtProtectedTarget(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var r = s.area(new BlockPos(4, 2, 2), new BlockPos(4, 3, 2));
            s.manager().update(r.withPermission(AreaPermissions.Rule.BUILD_BLOCKS, false));
            var block = ctx.getAbsolutePos(new BlockPos(4, 1, 2));
            var stack = new ItemStack(Items.COBBLESTONE); p.setStackInHand(Hand.MAIN_HAND, stack);
            var result = stack.useOnBlock(new ItemUsageContext(p, Hand.MAIN_HAND, new BlockHitResult(Vec3d.ofCenter(block), Direction.UP, block, false)));
            ctx.assertTrue(!result.isAccepted() && ctx.getWorld().getBlockState(block.up()).isAir() && stack.getCount() == 1, "Server must reject actual placement even by an operator outside the region");
            s.manager().update(r); result = stack.useOnBlock(new ItemUsageContext(p, Hand.MAIN_HAND, new BlockHitResult(Vec3d.ofCenter(block), Direction.UP, block, false)));
            ctx.assertTrue(result.isAccepted() && ctx.getWorld().getBlockState(block.up()).isOf(Blocks.COBBLESTONE), "Enabling build must permit actual placement"); ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void serverDeniesCreativeBreakingAndCanEnableIt(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var r = s.area(new BlockPos(4, 1, 2), new BlockPos(4, 1, 2)); var pos = r.min();
            s.manager().update(r.withPermission(AreaPermissions.Rule.BREAK_BLOCKS, false));
            ctx.assertTrue(!p.interactionManager.tryBreakBlock(pos) && ctx.getWorld().getBlockState(pos).isOf(Blocks.STONE), "Creative/operator must not bypass block-breaking rules");
            s.manager().update(r); ctx.assertTrue(p.interactionManager.tryBreakBlock(pos) && ctx.getWorld().getBlockState(pos).isAir(), "Reenabled permission must break normally"); ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void pearlsBlockedOnServerWithoutConsumptionOrProjectile(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var r = s.area(new BlockPos(1, 1, 1), new BlockPos(3, 5, 3));
            s.manager().update(r.withPermission(AreaPermissions.Rule.THROW_ENDER_PEARL, false));
            var stack = new ItemStack(Items.ENDER_PEARL, 3); p.setStackInHand(Hand.MAIN_HAND, stack);
            var result = Items.ENDER_PEARL.use(ctx.getWorld(), p, Hand.MAIN_HAND);
            ctx.assertTrue(result.getResult() == ActionResult.FAIL && stack.getCount() == 3 && !p.getItemCooldownManager().isCoolingDown(Items.ENDER_PEARL), "Blocked pearl must not consume, add cooldown or launch");
            ctx.assertTrue(ctx.getWorld().getEntitiesByType(EntityType.ENDER_PEARL, p.getBoundingBox().expand(5), e -> true).isEmpty(), "No pearl projectile may appear");
            s.manager().update(r); result = Items.ENDER_PEARL.use(ctx.getWorld(), p, Hand.MAIN_HAND);
            ctx.assertTrue(result.getResult().isAccepted(), "Reenabled pearl use must succeed"); ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doorsAndFluidsCannotCrossProtectedBuildBoundary(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var r = s.area(new BlockPos(4, 3, 2), new BlockPos(4, 3, 2));
            s.manager().update(r.withPermission(AreaPermissions.Rule.BUILD_BLOCKS, false));
            var block = ctx.getAbsolutePos(new BlockPos(4, 1, 2));
            var stack = new ItemStack(Items.OAK_DOOR); p.setStackInHand(Hand.MAIN_HAND, stack);
            var result = stack.useOnBlock(new ItemUsageContext(p, Hand.MAIN_HAND, new BlockHitResult(Vec3d.ofCenter(block), Direction.UP, block, false)));
            ctx.assertTrue(!result.isAccepted() && ctx.getWorld().getBlockState(block.up()).isAir() && ctx.getWorld().getBlockState(block.up(2)).isAir(), "Door must not place either half across a protected boundary");
            ctx.assertTrue(!((BucketItem)Items.WATER_BUCKET).placeFluid(p, ctx.getWorld(), r.min(), null) && ctx.getWorld().getFluidState(r.min()).isEmpty(), "Bucket must not place fluid in protected region"); ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void operatorBypassIsOptIn(TestContext ctx) {
        boolean old = AreaEffectsConfig.get().operatorAreaBypass;
        try (var s = new Scope(ctx)) {
            var p = s.player(true); var normal = s.player(false); var r = s.area(new BlockPos(1, 1, 1), new BlockPos(4, 4, 4));
            s.manager().update(r.withPermission(AreaPermissions.Rule.BUILD_BLOCKS, false));
            AreaEffectsConfig.get().operatorAreaBypass = false;
            ctx.assertTrue(!AreaProtection.allows(p, ctx.getWorld(), r.min(), AreaPermissions.Rule.BUILD_BLOCKS), "Operators are restricted by default");
            AreaEffectsConfig.get().operatorAreaBypass = true;
            ctx.assertTrue(AreaProtection.allows(p, ctx.getWorld(), r.min(), AreaPermissions.Rule.BUILD_BLOCKS) && !AreaProtection.allows(normal, ctx.getWorld(), r.min(), AreaPermissions.Rule.BUILD_BLOCKS), "Configured bypass must apply only to operators"); ctx.complete();
        } finally { AreaEffectsConfig.get().operatorAreaBypass = old; }
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void warningTransitionsEmitOnceAndRespectOverlaps(TestContext ctx) {
        var tracker = new AreaWarningTracker(); var id = UUID.randomUUID(); var m = new AreaManager();
        var a = AreaRegion.between("a", OVERWORLD, new BlockPos(0, 0, 0), new BlockPos(4, 4, 4)).withWarning(true);
        var b = AreaRegion.between("b", OVERWORLD, new BlockPos(3, 0, 0), new BlockPos(8, 4, 4)).withWarning(true); m.create(a); m.create(b);
        ctx.assertTrue(tracker.update(id, OVERWORLD, false) == null, "Outside does not need an initial event");
        int starts = 0, stops = 0;
        for (var p : List.of(new BlockPos(1, 2, 2), new BlockPos(4, 2, 2), new BlockPos(6, 2, 2), new BlockPos(9, 2, 2))) {
            var change = tracker.update(id, OVERWORLD, m.warningAt(OVERWORLD, p));
            if (change != null) { if (change.active()) starts++; else stops++; }
            ctx.assertTrue(tracker.update(id, OVERWORLD, m.warningAt(OVERWORLD, p)) == null, "Standing still cannot restart warning");
        }
        ctx.assertTrue(starts == 1 && stops == 1, "A → overlap → B → outside needs one sound start and one stop");
        ctx.assertTrue(tracker.update(id, OVERWORLD, true).active(), "Reentry restarts once");
        ctx.assertTrue(!tracker.update(id, NETHER, false).active(), "Dimension change exits old warning");
        tracker.forget(id); ctx.assertTrue(tracker.update(id, OVERWORLD, true).active(), "New session must be able to start again"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void warningFadeReversesSmoothlyAndCoverPreservesRatio(TestContext ctx) {
        var fade = new WarningFade(); fade.set(true, 0, 0.3);
        ctx.assertTrue(fade.opacity(0, 0.3) == 0 && fade.opacity(0.3, 0.3) == 1, "Fade-in reaches full opacity at configured time");
        fade.set(false, 0.5, 0.3); double mid = fade.opacity(0.65, 0.3); fade.set(true, 0.65, 0.3);
        ctx.assertTrue(Math.abs(fade.opacity(0.65, 0.3) - mid) < 1e-9 && fade.opacity(0.95, 0.3) > 0.9999, "Fast reentry must preserve fade continuity");
        fade.set(false, 1, 0.3); ctx.assertTrue(fade.opacity(1.3, 0.3) < 1e-9, "Fade-out must disappear completely");
        for (var size : List.of(new int[]{1920,1080}, new int[]{1024,768}, new int[]{3440,1440}, new int[]{1080,1920})) {
            var cover = WarningOverlayLayout.cover(size[0], size[1]);
            ctx.assertTrue(1920 * cover.scale() >= size[0] && 1080 * cover.scale() >= size[1]
                    && cover.x() <= 0 && cover.y() <= 0, "Cover must fill any aspect ratio without stretching");
        }
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void audioDurationAndEarthquakeEnvelopeUseFinalSample(TestContext ctx) {
        double duration = EffectAudio.EARTHQUAKE_DURATION; var c = AreaEffectsConfig.get();
        ctx.assertTrue(Math.abs(duration - 403172.0 / 44100) < 1e-12 && Math.abs(EffectAudio.WARNING_DURATION - 453054.0 / 44100) < 1e-12, "Duration must match exact Vorbis final sample");
        ctx.assertTrue(EarthquakeMotion.envelope(0, duration, c) == 0 && EarthquakeMotion.envelope(duration, duration, c) == 0, "Shake must start and finish at exactly zero");
        ctx.assertTrue(Math.abs(EarthquakeMotion.envelope(1.5, duration, c) - 0.3) < 1e-9 && EarthquakeMotion.envelope(3, duration, c) == 1
                && EarthquakeMotion.envelope(duration - 2, duration, c) == 1 && EarthquakeMotion.envelope(duration - 1, duration, c) == 0.5, "Intensity phases must follow audio timings");
        for (double boundary : new double[]{1.5, 3, duration - 2})
            ctx.assertTrue(Math.abs(EarthquakeMotion.envelope(boundary - 1e-5, duration, c) - EarthquakeMotion.envelope(boundary + 1e-5, duration, c)) < 1e-4, "Phase boundaries must be continuous");
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void earthquakeMotionIsCoherentBoundedAndStops(TestContext ctx) {
        var c = AreaEffectsConfig.get(); var previous = EarthquakeMotion.at(0, EffectAudio.EARTHQUAKE_DURATION, 123, c);
        for (double t = 0.001; t < EffectAudio.EARTHQUAKE_DURATION; t += 0.001) {
            var motion = EarthquakeMotion.at(t, EffectAudio.EARTHQUAKE_DURATION, 123, c);
            ctx.assertTrue(Math.abs(motion.x()) <= c.cameraTranslationStrength && Math.abs(motion.yaw()) <= c.cameraRotationStrength, "Motion must remain bounded and playable");
            ctx.assertTrue(Math.abs(motion.x() - previous.x()) < 0.01 && Math.abs(motion.yaw() - previous.yaw()) < 0.1, "Noise must be continuous instead of independent per frame"); previous = motion;
        }
        ctx.assertTrue(EarthquakeMotion.at(EffectAudio.EARTHQUAKE_DURATION, EffectAudio.EARTHQUAKE_DURATION, 123, c).equals(EarthquakeMotion.Offset.ZERO), "Exact audio endpoint must produce no transform"); ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 40)
    public void earthquakeCommandsSendOneEventAndFilterPlayers(TestContext ctx) {
        var s = new Scope(ctx); var a = s.player(true); var b = s.player(false); s.register(a); s.register(b);
        var tag = "eq_" + UUID.randomUUID(); a.addCommandTag(tag); b.addCommandTag(tag);
        var pig = ctx.spawnEntity(EntityType.PIG, new BlockPos(5, 2, 4)); pig.addCommandTag(tag);
        ctx.runAtTick(3, () -> {
            try {
                var cmd = a.getServer().getCommandManager(); s.packets(a); s.packets(b);
                var pos = a.getPos(); float yaw = a.getYaw(), pitch = a.getPitch();
                int capable = (int)a.getServer().getPlayerManager().getPlayerList().stream()
                        .filter(p -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p, EarthquakePayload.ID)).count();
                ctx.assertTrue(execute(a.getCommandSource(), "hexautils effect earthquake @a") == capable, "@a must send to every connected effect-capable player");
                var packets = s.packets(a).stream().filter(EarthquakePayload.class::isInstance).toList();
                ctx.assertTrue(packets.size() == 1 && s.packets(b).stream().filter(EarthquakePayload.class::isInstance).count() == 1, "Each target gets one initial event, not per-tick packets");
                var event = (EarthquakePayload)packets.getFirst();
                ctx.assertTrue(event.startTick() == a.getWorld().getTime() + EarthquakeManager.START_LEAD_TICKS && event.duration() == EffectAudio.EARTHQUAKE_DURATION, "Server must synchronize initial tick and exact audio duration");
                ctx.assertTrue(execute(a.getCommandSource(), "hexautils effect earthquake " + b.getGameProfile().getName()) == 1 && s.packets(a).stream().noneMatch(EarthquakePayload.class::isInstance)
                        && s.packets(b).stream().filter(EarthquakePayload.class::isInstance).count() == 1, "A specific name must target exactly that player");
                ctx.assertTrue(execute(a.getCommandSource(), "hexautils effect earthquake @e[tag=" + tag + "]") == 2, "@e must accept entity selectors and filter out the pig");
                ctx.assertTrue(EarthquakeManager.players(List.of(a, pig, b)).size() == 2 && a.getPos().equals(pos) && a.getYaw() == yaw && a.getPitch() == pitch, "Effect command must not modify real player pose");
                ctx.assertTrue(execute(a.getCommandSource(), "hexautils effect earthquake @e[tag=" + tag + ",type=minecraft:pig]") == 0, "Mob-only selections should respond cleanly");
                ctx.complete();
            } finally { s.close(); }
        });
    }
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void changingDimensionsClearsMixedCornerSelection(TestContext ctx) {
        try (var s = new Scope(ctx)) {
            var p = s.player(true);
            var first = ctx.getAbsolutePos(new BlockPos(1, 1, 1));
            AreaSelectionManager.select(p, first, true); AreaSelectionManager.select(p, first.up(), false);
            p.teleport(p.getServer().getWorld(World.NETHER), 0.5, 100, 0.5, 0, 0);
            String name = "dim_" + UUID.randomUUID(); s.areas.add(name);
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area create " + name) == 0, "Old-dimension selection must not create from new dimension");
            AreaSelectionManager.select(p, new BlockPos(1, 100, 1), true);
            ctx.assertTrue(AreaSelectionManager.get(p.getUuid()).dimension().equals(NETHER) && AreaSelectionManager.get(p.getUuid()).second() == null, "First click in new dimension must discard both old corners");
            AreaSelectionManager.select(p, new BlockPos(-1, 103, -1), false);
            ctx.assertTrue(execute(p.getCommandSource(), "hexautils area create " + name) == 1 && s.manager().find(name).dimension().equals(NETHER), "Completed new-dimension selection must create normally in shared persistent store");
            ctx.complete();
        }
    }
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 280)
    public void actualWarningPacketsDoNotRestartAcrossLoopOrOverlaps(TestContext ctx) {
        var s = new Scope(ctx); var p = s.player(true); s.register(p);
        var a = s.area(new BlockPos(1, 1, 1), new BlockPos(3, 5, 3));
        var b = s.area(new BlockPos(3, 1, 1), new BlockPos(6, 5, 3));
        s.manager().update(a.withWarning(true)); s.manager().update(b.withWarning(true));
        java.util.function.Consumer<Runnable> check = task -> { try { task.run(); } catch (RuntimeException | Error e) { s.close(); throw e; } };
        ctx.runAtTick(4, () -> check.accept(() -> ctx.assertTrue(s.packets(p).stream().filter(AreaWarningPayload.class::isInstance).count() == 1, "Entering after channel registration must send exactly one start")));
        ctx.runAtTick(240, () -> check.accept(() -> {
            ctx.assertTrue(s.packets(p).stream().noneMatch(AreaWarningPayload.class::isInstance), "Staying longer than a full warning audio loop must not send/restart another event");
            var pos = ctx.getAbsolutePos(new BlockPos(3, 2, 2)); p.teleport(ctx.getWorld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        }));
        ctx.runAtTick(242, () -> check.accept(() -> {
            ctx.assertTrue(s.packets(p).stream().noneMatch(AreaWarningPayload.class::isInstance), "A to overlapping B must not restart");
            var pos = ctx.getAbsolutePos(new BlockPos(5, 2, 2)); p.teleport(ctx.getWorld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        }));
        ctx.runAtTick(244, () -> check.accept(() -> {
            ctx.assertTrue(s.packets(p).stream().noneMatch(AreaWarningPayload.class::isInstance), "Leaving A while staying in B must keep warning active");
            var pos = ctx.getAbsolutePos(new BlockPos(8, 2, 2)); p.teleport(ctx.getWorld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        }));
        ctx.runAtTick(246, () -> check.accept(() -> {
            var changes = s.packets(p).stream().filter(AreaWarningPayload.class::isInstance).map(AreaWarningPayload.class::cast).toList();
            ctx.assertTrue(changes.size() == 1 && !changes.getFirst().active(), "Leaving union must send one stop");
            var pos = ctx.getAbsolutePos(new BlockPos(5, 2, 2)); p.teleport(ctx.getWorld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        }));
        ctx.runAtTick(248, () -> check.accept(() -> {
            var changes = s.packets(p).stream().filter(AreaWarningPayload.class::isInstance).map(AreaWarningPayload.class::cast).toList();
            ctx.assertTrue(changes.size() == 1 && changes.getFirst().active(), "Reentry must restart once from beginning"); s.manager().remove(b.name());
        }));
        ctx.runAtTick(250, () -> {
            try {
                var changes = s.packets(p).stream().filter(AreaWarningPayload.class::isInstance).map(AreaWarningPayload.class::cast).toList();
                ctx.assertTrue(changes.size() == 1 && !changes.getFirst().active(), "Removing occupied last-warning region must send stop"); ctx.complete();
            } finally { s.close(); }
        });
    }
}
