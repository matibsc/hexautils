package dev.matibsc.hexautils.client.resurrection;

import dev.matibsc.hexautils.network.*;
import dev.matibsc.hexautils.registry.ModSounds;
import dev.matibsc.hexautils.resurrection.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import java.util.UUID;
import static dev.matibsc.hexautils.resurrection.ResurrectionPanelLayout.*;

/** The reference's head selector uses the existing bounded, server-paged ban list. */
public final class ResurrectionScreen extends Screen {
    private static final Identifier PANEL = texture("panel"), REVIVE = texture("revive"), REVIVE_HOVERED = texture("revive_hovered"),
            PREVIOUS = texture("previous"), PREVIOUS_HOVERED = texture("previous_hovered"),
            NEXT = texture("next"), NEXT_HOVERED = texture("next_hovered");
    private final ResurrectionPanelState model;
    private ResurrectionPanelLayout.Layout layout;
    private IconButton previous, next, revive;
    private boolean closed;
    private long lastPageRequest, lastNavigationSound;
    public ResurrectionScreen(ResurrectionPanelPayload snapshot) {
        super(Text.literal("Resurrección")); model = new ResurrectionPanelState(snapshot); model.selectVisibleEntry();
    }
    private static Identifier texture(String name) { return Identifier.of("hexautils", "textures/gui/resurrection/" + name + ".png"); }
    public UUID session() { return model.session(); }
    public void update(ResurrectionPanelPayload snapshot) {
        if (model.update(snapshot)) { model.selectVisibleEntry(); refreshButtons(); }
    }
    @Override protected void init() {
        layout = ResurrectionPanelLayout.fit(width, height);
        previous = addDrawableChild(new IconButton(PREVIOUS_X, ARROW_Y, ARROW_WIDTH, ARROW_HEIGHT,
                PREVIOUS, PREVIOUS_HOVERED, 16, 14, "Anterior", () -> navigate(model.offset() - 1)));
        next = addDrawableChild(new IconButton(NEXT_X, ARROW_Y, ARROW_WIDTH, ARROW_HEIGHT,
                NEXT, NEXT_HOVERED, 16, 14, "Siguiente", () -> navigate(model.offset() + 1)));
        revive = addDrawableChild(new IconButton(BUTTON_X, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT,
                REVIVE, REVIVE_HOVERED, 22, 21, "Revivir", this::confirm));
        refreshButtons();
    }
    private void refreshButtons() {
        if (revive == null) return;
        previous.active = !model.isConfirming() && model.offset() > 0;
        next.active = !model.isConfirming() && model.offset() < model.maximumOffset();
        revive.active = model.canConfirm();
    }
    @Override public void tick() {
        if (client.player == null || client.world == null || !client.player.isAlive()
                || !client.world.getRegistryKey().getValue().equals(model.snapshot().dimension())
                || client.player.squaredDistanceTo(model.snapshot().campfire().toCenterPos()) > ResurrectionManager.INTERACTION_RANGE * ResurrectionManager.INTERACTION_RANGE) {
            close(); return;
        }
        long now = System.nanoTime();
        if (!model.isConfirming() && now - lastPageRequest >= 100_000_000L) {
            int missing = model.nextMissingPage(now);
            if (missing >= 0 && ResurrectionPanelClient.send(session(), ResurrectionPanelActionPayload.PAGE, missing, ResurrectionPanelClient.NO_TARGET)) {
                model.requested(missing, now); lastPageRequest = now;
            }
        }
        model.selectVisibleEntry(); refreshButtons();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.getMatrices().push();
        try {
            context.getMatrices().translate(layout.left(), layout.top(), 0);
            context.getMatrices().scale((float)layout.scale(), (float)layout.scale(), 1);
            context.drawTexture(PANEL, 0, 0, 0, 0, WIDTH, HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            var selected = model.selected();
            if (selected != null) {
                label(context, selected.name(), NAME_Y, 3.5f, 0x843820);
                PlayerSkinDrawer.draw(context, ResurrectionHeadCache.get(client, selected.uuid(), selected.name()), HEAD_X, HEAD_Y, HEAD_SIZE);
            } else label(context, model.snapshot().totalBanned() == 0 ? "No hay jugadores baneados" : "Cargando…", NAME_Y, 2.8f, 0x843820);
        } finally { context.getMatrices().pop(); }
        super.render(context, mouseX, mouseY, delta);
        if (!model.error().isBlank()) context.drawTextWrapped(textRenderer, Text.literal(model.error()),
                layout.x(0), layout.y(HEIGHT) + 5, layout.size(WIDTH), 0xFF7777);
    }
    private void label(DrawContext draw, String text, int y, float scale, int color) {
        draw.getMatrices().push();
        try {
            draw.getMatrices().translate(WIDTH / 2.0, y, 0); draw.getMatrices().scale(scale, scale, 1);
            String name = textRenderer.trimToWidth(text, (int)(420 / scale));
            draw.drawText(textRenderer, name, -textRenderer.getWidth(name) / 2, 0, color, false);
        } finally { draw.getMatrices().pop(); }
    }
    private void navigate(int index) {
        if (!model.navigate(index)) return;
        refreshButtons(); long now = System.nanoTime();
        if (now - lastNavigationSound >= 100_000_000L) { ResurrectionPanelSounds.play(ModSounds.REVIVE_CLICK); lastNavigationSound = now; }
    }
    private void confirm() {
        if (!model.beginConfirmation()) return;
        refreshButtons(); ResurrectionPanelSounds.play(ModSounds.REVIVE_CLICK);
        if (!ResurrectionPanelClient.send(session(), ResurrectionPanelActionPayload.REVIVE, model.offset() / ResurrectionPanelState.PAGE_SIZE, model.selected().uuid())) {
            model.failConfirmation("No se pudo enviar la solicitud de resurrección.");
            ResurrectionPanelSounds.play(ModSounds.REVIVE_ERROR); refreshButtons();
        }
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (!layout.contains(mouseX, mouseY) || vertical == 0) return false;
        navigate(model.offset() + (vertical > 0 ? -1 : 1)); return true;
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_UP -> navigate(model.offset() - 1);
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_DOWN -> navigate(model.offset() + 1);
            case GLFW.GLFW_KEY_PAGE_UP -> navigate(model.offset() - ResurrectionPanelState.PAGE_SIZE);
            case GLFW.GLFW_KEY_PAGE_DOWN -> navigate(model.offset() + ResurrectionPanelState.PAGE_SIZE);
            case GLFW.GLFW_KEY_HOME -> navigate(0);
            case GLFW.GLFW_KEY_END -> navigate(model.maximumOffset());
            default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
        }
        return true;
    }
    @Override public void close() {
        if (closed) return; closed = true;
        ResurrectionPanelClient.send(session(), ResurrectionPanelActionPayload.CLOSE, 0, ResurrectionPanelClient.NO_TARGET);
        ResurrectionPanelSounds.play(ModSounds.REVIVE_CLOSE); super.close();
    }
    @Override public void removed() {
        if (!closed) { closed = true; ResurrectionPanelClient.send(session(), ResurrectionPanelActionPayload.CLOSE, 0, ResurrectionPanelClient.NO_TARGET); }
    }
    public void finish() { closed = true; if (client != null && client.currentScreen == this) client.setScreen(null); }
    private final class IconButton extends PressableWidget {
        private final Identifier normal, hovered;
        private final int sourceWidth, sourceHeight;
        private final Runnable action;
        IconButton(int x, int y, int w, int h, Identifier normal, Identifier hovered, int sourceWidth, int sourceHeight, String label, Runnable action) {
            super(layout.x(x), layout.y(y), layout.size(w), layout.size(h), Text.literal(label));
            this.normal = normal; this.hovered = hovered; this.sourceWidth = sourceWidth; this.sourceHeight = sourceHeight; this.action = action;
        }
        @Override public void onPress() { action.run(); }
        @Override public void playDownSound(SoundManager soundManager) {}
        @Override protected void renderWidget(DrawContext draw, int mouseX, int mouseY, float delta) {
            float scale = Math.min(getWidth() / (float)sourceWidth, getHeight() / (float)sourceHeight);
            draw.getMatrices().push();
            try {
                draw.getMatrices().translate(getX() + (getWidth() - sourceWidth * scale) / 2, getY() + (getHeight() - sourceHeight * scale) / 2, 0);
                draw.getMatrices().scale(scale, scale, 1);
                draw.drawTexture(isHovered() ? hovered : normal,
                        0, 0, 0, 0, sourceWidth, sourceHeight, sourceWidth, sourceHeight);
            } finally { draw.getMatrices().pop(); }
        }
        @Override protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
    }
}
