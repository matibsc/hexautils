package dev.matibsc.hexautils.test;

import dev.matibsc.hexautils.effect.LimboEntryPresentation;
import dev.matibsc.hexautils.network.LimboEntryPayload;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

import java.util.UUID;

/** Screen-independent title timing/layout and server arrival notification encoding. */
public final class LimboPresentationGameTests implements FabricGameTest {
    private static void opacity(TestContext ctx, double seconds, float expected, String message) {
        float actual = LimboEntryPresentation.opacity(seconds);
        ctx.assertTrue(Math.abs(actual - expected) < 0.00001f, message + "; expected=" + expected + ", actual=" + actual);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-presentation")
    public void titleFadesQuicklyHoldsThreeSecondsAndDisappearsCleanly(TestContext ctx) {
        double fadeIn = LimboEntryPresentation.FADE_IN_SECONDS;
        double holdEnd = fadeIn + LimboEntryPresentation.HOLD_SECONDS;
        double end = LimboEntryPresentation.DURATION_SECONDS;
        ctx.assertTrue(fadeIn <= 0.3 && LimboEntryPresentation.HOLD_SECONDS == 3,
                "The title must enter quickly and remain fully visible for exactly three seconds");
        opacity(ctx, -1, 0, "A title has no visible content before its arrival");
        opacity(ctx, 0, 0, "The fade-in begins transparent");
        opacity(ctx, fadeIn / 2, 0.5f, "The fade-in has a smooth midpoint");
        opacity(ctx, fadeIn, 1, "The fade-in must reach full opacity");
        opacity(ctx, fadeIn + 1.5, 1, "The hold must keep the title fully visible");
        opacity(ctx, holdEnd, 1, "The full three-second hold includes its final boundary");
        opacity(ctx, holdEnd + LimboEntryPresentation.FADE_OUT_SECONDS / 2, 0.5f, "The fade-out has a smooth midpoint");
        opacity(ctx, end, 0, "The completed presentation must be fully transparent");
        opacity(ctx, end + 20, 0, "Expired events must not reappear");
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
            opacity(ctx, invalid, 0, "Malformed elapsed times must not produce visible or NaN alpha");
        float previous = 0;
        for (int step = 1; step <= 100; step++) {
            float value = LimboEntryPresentation.opacity(fadeIn * step / 100);
            ctx.assertTrue(value >= previous && value >= 0 && value <= 1, "Fade-in alpha must rise continuously within valid render bounds");
            previous = value;
        }
        previous = 1;
        for (int step = 1; step <= 100; step++) {
            float value = LimboEntryPresentation.opacity(holdEnd + LimboEntryPresentation.FADE_OUT_SECONDS * step / 100);
            ctx.assertTrue(value <= previous && value >= 0 && value <= 1, "Fade-out alpha must decrease continuously within valid render bounds");
            previous = value;
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-presentation")
    public void titleMaintainsItsAspectAndFitsSmallNormalAndUltrawideScreens(TestContext ctx) {
        int sourceWidth = LimboEntryPresentation.SOURCE_WIDTH;
        int sourceHeight = LimboEntryPresentation.SOURCE_HEIGHT;
        ctx.assertTrue(LimboEntryPresentation.SOURCE_X >= 0 && LimboEntryPresentation.SOURCE_Y >= 0
                        && LimboEntryPresentation.SOURCE_X + sourceWidth <= LimboEntryPresentation.TEXTURE_WIDTH
                        && LimboEntryPresentation.SOURCE_Y + sourceHeight <= LimboEntryPresentation.TEXTURE_HEIGHT,
                "The drawn title region must stay entirely within the supplied texture");
        for (var size : new int[][]{{320, 180}, {854, 480}, {1920, 1080}, {3440, 1440}}) {
            var layout = LimboEntryPresentation.layout(size[0], size[1]);
            double width = sourceWidth * layout.scale(), height = sourceHeight * layout.scale();
            ctx.assertTrue(Double.isFinite(layout.scale()) && layout.scale() > 0,
                    "Every supported screen must have a finite positive title scale");
            ctx.assertTrue(Math.abs(width / height - (double)sourceWidth / sourceHeight) < 1e-9,
                    "The title must keep its original aspect ratio without stretching");
            ctx.assertTrue(layout.x() >= 0 && layout.y() >= 0
                            && layout.x() + width <= size[0] && layout.y() + height <= size[1],
                    "The title must remain inside the viewport without clipping at " + size[0] + "x" + size[1]);
            ctx.assertTrue(Math.abs(layout.x() + width / 2 - size[0] / 2.0) < 1e-9,
                    "The presentation must remain horizontally centered across screen sizes");
            ctx.assertTrue(layout.y() + height <= size[1] / 3.0,
                    "The arrival title must remain in the upper HUD area");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "limbo-presentation")
    public void arrivalPayloadPreservesOneServerIssuedEventIdWithoutCoordinates(TestContext ctx) {
        var buffer = new RegistryByteBuf(Unpooled.buffer(), ctx.getWorld().getRegistryManager());
        try {
            for (var event : new UUID[]{new UUID(0, 0), new UUID(-1, -1), UUID.randomUUID()}) {
                buffer.clear();
                var original = new LimboEntryPayload(event);
                LimboEntryPayload.CODEC.encode(buffer, original);
                ctx.assertTrue(buffer.readableBytes() == 16,
                        "An arrival notification must carry only its event UUID, without client-supplied teleport data");
                var decoded = LimboEntryPayload.CODEC.decode(buffer);
                ctx.assertEquals(event, decoded.eventId(), "The codec must preserve the identity used to suppress duplicate local effects");
                ctx.assertEquals(LimboEntryPayload.ID, decoded.getId(), "The decoded event must retain its dedicated arrival channel");
                ctx.assertTrue(buffer.readableBytes() == 0, "The event codec must consume the entire notification");
            }
        } finally { buffer.release(); }
        ctx.complete();
    }
}
