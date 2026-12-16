package dev.matibsc.hexautils.test;

import com.mojang.authlib.GameProfile;
import dev.matibsc.hexautils.network.ResurrectionNetworking;
import dev.matibsc.hexautils.network.ResurrectionPanelActionPayload;
import dev.matibsc.hexautils.network.ResurrectionPanelPayload;
import dev.matibsc.hexautils.resurrection.ResurrectionManager;
import dev.matibsc.hexautils.resurrection.ResurrectionPanelLayout;
import dev.matibsc.hexautils.resurrection.ResurrectionPanelState;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Codec limits and real page/selection state can be checked on a dedicated server without loading GUI classes. */
public final class ResurrectionPanelGameTests implements FabricGameTest {
    private static final Identifier DIMENSION = Identifier.of("minecraft", "overworld");
    private static final BlockPos POSITION = new BlockPos(-13, 73, 24);

    private static ResurrectionManager.OpenSession session(int count) {
        var profiles = new ArrayList<GameProfile>();
        for (int index = 0; index < count; index++) profiles.add(new GameProfile(new UUID(2, index + 1), "Banned" + index));
        return new ResurrectionManager.OpenSession(UUID.randomUUID(), UUID.randomUUID(), DIMENSION, POSITION, 1, profiles, 12000);
    }

    private static ResurrectionPanelPayload page(ResurrectionManager.OpenSession session, int page) {
        return ResurrectionNetworking.page(session, page, 1, ResurrectionPanelPayload.UPDATE, "");
    }

    private static void rejected(TestContext ctx, Runnable operation, String message) {
        boolean rejected = false;
        try { operation.run(); }
        catch (RuntimeException expected) { rejected = true; }
        ctx.assertTrue(rejected, message);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void pagesStayBoundedPreserveOrderAndClampEmptyNegativeAndExtremeIndices(TestContext ctx) {
        var session = session(67);
        for (int index = 0; index < 3; index++) {
            var result = page(session, index);
            ctx.assertEquals(index, result.page(), "A valid page index must remain unchanged");
            ctx.assertEquals(67, result.totalBanned(), "All pages use the same complete server ban-list count");
            int expectedCount = index < 2 ? 32 : 3;
            ctx.assertEquals(expectedCount, result.entries().size(), "The last page must contain only its actual remaining entries");
            for (int entry = 0; entry < expectedCount; entry++)
                ctx.assertEquals(session.targets().get(index * 32 + entry).getId(), result.entries().get(entry).uuid(),
                        "Pagination may not reorder, duplicate or skip UUIDs");
        }
        ctx.assertEquals(0, page(session, Integer.MIN_VALUE).page(), "Negative requests clamp safely to the first page");
        ctx.assertEquals(2, page(session, Integer.MAX_VALUE).page(), "Extreme indices clamp before multiplying page size");
        for (int requested : new int[]{Integer.MIN_VALUE, 0, Integer.MAX_VALUE}) {
            var empty = page(session(0), requested);
            ctx.assertTrue(empty.page() == 0 && empty.totalBanned() == 0 && empty.entries().isEmpty(),
                    "An empty server ban list must produce an empty first page without subList errors");
        }
        var full = page(session(32), Integer.MAX_VALUE);
        ctx.assertTrue(full.page() == 0 && full.entries().size() == 32, "An exact page boundary cannot produce a phantom empty page");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void panelAndIntentCodecsPreserveSessionCoordinatesNamesBalancesAndTargetUUID(TestContext ctx) {
        var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
        try {
            var entries = List.of(new ResurrectionPanelPayload.Entry(new UUID(-1, -1), "Jugador_Ñ"),
                    new ResurrectionPanelPayload.Entry(new UUID(0, 0), "Player"));
            var original = new ResurrectionPanelPayload(UUID.randomUUID(), POSITION, DIMENSION, 0, 2,
                    123456, entries, ResurrectionPanelPayload.ERROR, "No dispones de un alma para revivir a otro jugador.");
            ResurrectionPanelPayload.CODEC.encode(buffer, original);
            ctx.assertEquals(original, ResurrectionPanelPayload.CODEC.decode(buffer),
                    "The full bounded server snapshot must roundtrip without altering names, UUIDs, position or feedback");
            ctx.assertEquals(0, buffer.readableBytes(), "The server snapshot decoder must consume exactly its payload");
            for (int action : new int[]{ResurrectionPanelActionPayload.PAGE, ResurrectionPanelActionPayload.REVIVE, ResurrectionPanelActionPayload.CLOSE}) {
                buffer.clear();
                var request = new ResurrectionPanelActionPayload(original.session(), action, 2, entries.getFirst().uuid());
                ResurrectionPanelActionPayload.CODEC.encode(buffer, request);
                ctx.assertEquals(request, ResurrectionPanelActionPayload.CODEC.decode(buffer), "Intent codecs preserve only session, action, page and target");
                ctx.assertEquals(0, buffer.readableBytes(), "Client intents may not append authoritative balances, player names or world coordinates");
            }
        } finally { buffer.release(); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void malformedPanelsRejectOversizedListsNegativeFieldsUnknownStatusesAndLongStrings(TestContext ctx) {
        var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
        try {
            for (var invalid : new int[][]{{0,0,0,0,-1}, {0,33,0,0,33}, {-1,0,0,0,0},
                    {0,-1,0,0,0}, {0,0,-1,0,0}, {0,0,0,-1,0}, {0,0,0,5,0}}) {
                buffer.clear();
                buffer.writeUuid(UUID.randomUUID()); buffer.writeBlockPos(POSITION); buffer.writeIdentifier(DIMENSION);
                for (int value : invalid) buffer.writeVarInt(value);
                rejected(ctx, () -> ResurrectionPanelPayload.CODEC.decode(buffer), "Malformed fields must fail before allocating any page: " + java.util.Arrays.toString(invalid));
            }
            var oversized = new ArrayList<ResurrectionPanelPayload.Entry>();
            for (int index = 0; index < 33; index++) oversized.add(new ResurrectionPanelPayload.Entry(new UUID(0, index), "Player"));
            buffer.clear();
            var tooMany = new ResurrectionPanelPayload(UUID.randomUUID(), POSITION, DIMENSION, 0, 33, 1, oversized, 0, "");
            rejected(ctx, () -> ResurrectionPanelPayload.CODEC.encode(buffer, tooMany), "Encoding cannot bypass the same 32-entry bound");
            for (var invalid : List.of(
                    new ResurrectionPanelPayload(UUID.randomUUID(), POSITION, DIMENSION, 0, 1, 1,
                            List.of(new ResurrectionPanelPayload.Entry(UUID.randomUUID(), "x".repeat(65))), 0, ""),
                    new ResurrectionPanelPayload(UUID.randomUUID(), POSITION, DIMENSION, 0, 0, 1,
                            List.of(), 0, "x".repeat(513)))) {
                buffer.clear();
                rejected(ctx, () -> ResurrectionPanelPayload.CODEC.encode(buffer, invalid), "Names and server messages retain explicit size limits");
            }
            buffer.clear();
            buffer.writeUuid(UUID.randomUUID()); buffer.writeBlockPos(POSITION); buffer.writeIdentifier(DIMENSION);
            buffer.writeVarInt(0); buffer.writeVarInt(1); buffer.writeVarInt(1); buffer.writeVarInt(0); buffer.writeVarInt(1);
            buffer.writeUuid(UUID.randomUUID()); buffer.writeString("x".repeat(65)); buffer.writeString("");
            rejected(ctx, () -> ResurrectionPanelPayload.CODEC.decode(buffer), "A hostile oversized name must also fail on the receiving side");
        } finally { buffer.release(); }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void responsivePanelPreservesArtworkAspectAndKeepsItsInteractiveRegionsInsideTheFrame(TestContext ctx) {
        ctx.assertTrue(ResurrectionPanelLayout.SOURCE_X + ResurrectionPanelLayout.WIDTH <= ResurrectionPanelLayout.TEXTURE_WIDTH
                        && ResurrectionPanelLayout.SOURCE_Y + ResurrectionPanelLayout.HEIGHT <= ResurrectionPanelLayout.TEXTURE_HEIGHT,
                "Only the original artwork's visible UV footprint may be drawn");
        for (var screen : new int[][]{{160,120}, {320,180}, {512,288}, {854,480}, {1920,1080}, {3440,1440}}) {
            var layout = ResurrectionPanelLayout.fit(screen[0], screen[1]);
            double width = layout.scale() * ResurrectionPanelLayout.WIDTH, height = layout.scale() * ResurrectionPanelLayout.HEIGHT;
            ctx.assertTrue(Double.isFinite(layout.scale()) && layout.scale() > 0, "Small screens must still have a finite positive scale");
            ctx.assertTrue(layout.left() >= 0 && layout.top() >= 0 && layout.left() + width <= screen[0]
                            && layout.top() + height <= screen[1], "Panel bounds must stay within every supported viewport");
            ctx.assertTrue(Math.abs(width / height - 500.0 / 400) < 1e-9, "The cyan frame cannot be stretched out of its original aspect");
            for (var region : new int[][]{{ResurrectionPanelLayout.PREVIOUS_X, ResurrectionPanelLayout.ARROW_Y,
                            ResurrectionPanelLayout.ARROW_WIDTH, ResurrectionPanelLayout.ARROW_HEIGHT},
                    {ResurrectionPanelLayout.NEXT_X, ResurrectionPanelLayout.ARROW_Y, ResurrectionPanelLayout.ARROW_WIDTH, ResurrectionPanelLayout.ARROW_HEIGHT},
                    {ResurrectionPanelLayout.BUTTON_X, ResurrectionPanelLayout.BUTTON_Y, ResurrectionPanelLayout.BUTTON_WIDTH, ResurrectionPanelLayout.BUTTON_HEIGHT},
                    {ResurrectionPanelLayout.HEAD_X, ResurrectionPanelLayout.HEAD_Y, ResurrectionPanelLayout.HEAD_SIZE, ResurrectionPanelLayout.HEAD_SIZE}}) {
                ctx.assertTrue(region[0] >= 0 && region[1] >= 0 && region[0] + region[2] < ResurrectionPanelLayout.WIDTH
                                && region[1] + region[3] < ResurrectionPanelLayout.HEIGHT, "List, scrollbar, visual and button must remain inside their wooden frame");
                double x = layout.left() + (region[0] + region[2] / 2.0) * layout.scale();
                double y = layout.top() + (region[1] + region[3] / 2.0) * layout.scale();
                ctx.assertTrue(layout.contains(x, y), "Transformed interaction centers must agree with the visible frame");
                ctx.assertTrue(Math.abs(layout.sourceX(x) - (region[0] + region[2] / 2.0)) < 1e-8
                                && Math.abs(layout.sourceY(y) - (region[1] + region[3] / 2.0)) < 1e-8,
                        "Mouse hit coordinates must invert the artwork scale accurately");
            }
            ctx.assertTrue(!layout.contains(layout.left() - 1, layout.top()), "Clicks outside the wooden panel cannot capture its scrollbar");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void virtualizedPagesEvictOldDataAndRetryMissingPagesWithoutRepeatedRequests(TestContext ctx) {
        var session = session(1000);
        var state = new ResurrectionPanelState(page(session, 0));
        ctx.assertTrue(state.entry(-1) == null && state.entry(1000) == null, "No out-of-range player may be selected");
        state.scroll(32);
        ctx.assertEquals(1, state.nextMissingPage(100), "A visible row spanning a 32-entry boundary must request its second page");
        state.requested(1, 100);
        ctx.assertEquals(-1, state.nextMissingPage(5_000_000_100L), "An in-flight page must not be requested again before its timeout");
        ctx.assertEquals(1, state.nextMissingPage(5_000_000_101L), "A lost reply becomes retryable after the bounded wait");
        state.update(page(session, 1));
        ctx.assertEquals(session.targets().get(32).getId(), state.entry(32).uuid(), "A page reply fills missing rows at their absolute list indices");
        for (int index = 2; index < 8; index++) state.update(page(session, index));
        ctx.assertEquals(ResurrectionPanelState.MAX_CACHED_PAGES, state.cachedPageCount(), "Thousands of bans cannot cause an unbounded client page cache");
        ctx.assertTrue(state.entry(0) == null && state.entry(7 * 32) != null, "Eviction removes old pages while retaining the recent visible data");
        state.scroll(Integer.MAX_VALUE);
        ctx.assertEquals(1000 - ResurrectionPanelLayout.VISIBLE_ROWS, state.offset(), "Dragging to the end clamps to the last complete viewport");
        state.scroll(Integer.MIN_VALUE);
        ctx.assertEquals(0, state.offset(), "Dragging above the list clamps to the first row");
        ctx.assertEquals(0, state.nextMissingPage(6_000_000_000L), "Returning to an evicted page requests fresh data rather than phantom rows");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void headNavigationAcrossAnUnloadedPageCannotConfirmThePreviousPlayer(TestContext ctx) {
        var session = session(67); var state = new ResurrectionPanelState(page(session, 0));
        state.selectVisibleEntry();
        ctx.assertEquals(state.entry(0), state.selected(), "The first available head is selected on open");
        state.navigate(31);
        ctx.assertEquals(state.entry(31), state.selected(), "The arrow changes the selected UUID");
        state.navigate(32);
        ctx.assertTrue(state.selected() == null && !state.canConfirm(), "A missing page cannot leave the previous head as a hidden confirmation target");
        ctx.assertEquals(1, state.nextMissingPage(100), "Crossing the page boundary requests the same bounded server page");
        state.update(page(session, 1)); state.selectVisibleEntry();
        ctx.assertEquals(session.targets().get(32).getId(), state.selected().uuid(), "A delayed response selects the current absolute head");
        state.navigate(Integer.MAX_VALUE);
        ctx.assertEquals(66, state.offset(), "Navigation stops on the final banned player");
        ctx.assertTrue(state.selected() == null, "Skipping into another unloaded page again disables confirmation");
        state.update(page(session, 2)); state.selectVisibleEntry();
        ctx.assertEquals(session.targets().get(66).getId(), state.selected().uuid(), "End navigation retains the correct last player");
        ctx.assertTrue(state.beginConfirmation() && !state.navigate(0), "Confirmation freezes arrow navigation until the server responds");
        ctx.complete();
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "resurrection-panel")
    public void selectionAndConfirmationRemainStableAcrossScrollErrorsAndStaleSessionReplies(TestContext ctx) {
        var session = session(67);
        var state = new ResurrectionPanelState(page(session, 0));
        ctx.assertTrue(!state.canConfirm() && !state.beginConfirmation(), "No button confirmation is permitted before selecting a server entry");
        var chosen = state.entry(2);
        state.select(chosen); state.scroll(30); state.update(page(session, 1));
        ctx.assertEquals(chosen, state.selected(), "Scrolling into another page must retain the selected player UUID");
        ctx.assertTrue(state.beginConfirmation() && !state.beginConfirmation(), "The first confirmation locks out a second click immediately");
        state.select(state.entry(32));
        ctx.assertTrue(!state.scroll(0) && state.nextMissingPage(0) == -1, "Confirmation freezes selection, scrolling and new page requests until the server responds");
        ctx.assertEquals(chosen, state.selected(), "A pending operation cannot silently change its target");
        int offset = state.offset();
        ctx.assertTrue(!state.update(page(session(0), 0)), "Replies from a replaced session nonce must be ignored");
        ctx.assertTrue(state.isConfirming() && state.snapshot().totalBanned() == 67 && state.offset() == offset,
                "An unrelated response cannot unlock or replace the current session");
        var rejection = ResurrectionNetworking.page(session, 0, 0, ResurrectionPanelPayload.ERROR, "No dispones de un alma para revivir a otro jugador.");
        state.update(rejection);
        ctx.assertTrue(!state.isConfirming() && state.snapshot().souls() == 0 && state.error().equals(rejection.message()),
                "A server rejection restores interaction and its authoritative soul balance and Spanish reason");
        ctx.assertEquals(chosen, state.selected(), "A recoverable server error may not select a different player");
        state.select(state.entry(1));
        ctx.assertTrue(state.error().isEmpty(), "Choosing another player clears the previous selection's error");
        ctx.complete();
    }
}
