package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Shared compact layout and unblurred background for Hexa Utils panels. */
abstract class PanelScreen extends Screen {
    static final int PANEL_WIDTH = 300, MIN_READABLE_WIDTH = 260, PANEL_HEIGHT = 205;
    static final double SCREEN_WIDTH_FRACTION = 0.38;
    static final int BORDER_COLOR = 0x83182116, INTERIOR_COLOR = 0x38101710;
    int left, top, panelWidth, panelHeight;
    PanelScreen(String title) { super(PanelText.text(title)); }
    void layout(int preferredHeight) {
        panelWidth = Math.min(PANEL_WIDTH, Math.min(width - 16,
                Math.max(MIN_READABLE_WIDTH, (int) (width * SCREEN_WIDTH_FRACTION))));
        panelHeight = Math.min(preferredHeight, height - 12);
        left = (width - panelWidth) / 2; top = (height - panelHeight) / 2;
    }
    ButtonWidget button(String label, int x, int y, int w, int h, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(PanelText.button(label), ignored -> action.run())
                .dimensions(x, y, w, Math.max(14, (int)Math.round(h * 0.9))).build());
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Four separate border strips: no opaque outer rectangle underneath the transparent interior.
        context.fill(left - 2, top - 2, left + panelWidth + 2, top, BORDER_COLOR);
        context.fill(left - 2, top + panelHeight, left + panelWidth + 2, top + panelHeight + 2, BORDER_COLOR);
        context.fill(left - 2, top, left, top + panelHeight, BORDER_COLOR);
        context.fill(left + panelWidth, top, left + panelWidth + 2, top + panelHeight, BORDER_COLOR);
        context.fill(left, top, left + panelWidth, top + panelHeight, INTERIOR_COLOR);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top + 8, 0xF2F2E5);
        drawLabels(context);
        String status = PanelText.text(status()).getString();
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(status, panelWidth - 20), left + 10, top + panelHeight - 13, 0xC2C7B8);
        if (!status.isEmpty() && mouseY >= top + panelHeight - 16 && mouseY < top + panelHeight)
            context.drawTooltip(textRenderer, PanelText.text(status), mouseX, mouseY);
    }
    abstract void drawLabels(DrawContext context);
    abstract String status();
    void section(DrawContext context, String text, int x, int y) { context.drawTextWithShadow(textRenderer, PanelText.text(text), x, y, 0xF2F2E5); }
    void navigation(Runnable back) {
        int y = top + panelHeight - 35, w = (panelWidth - 28) / 2;
        button("hexautils.ui.close", left + 12, y, w, 20, this::close);
        button("hexautils.ui.back", left + 16 + w, y, w, 20, back);
    }
}
