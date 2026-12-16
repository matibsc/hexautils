package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.network.AdminPanelPayload;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

final class AdminPanelScreen extends PanelScreen {
    private int listening = -1;
    private String message = "";
    private int firstY, permissionX, keyX, permissionWidth;
    private ButtonWidget keyButton, titanKeyButton;
    AdminPanelScreen() { super("hexautils.ui.admin_panel"); }
    @Override protected void init() {
        layout(PANEL_HEIGHT);
        int keyWidth = 40, gap = 4; permissionWidth = 60;
        int panelColumn = panelWidth - 24 - keyWidth - permissionWidth - gap * 2;
        permissionX = left + 12 + panelColumn + gap; keyX = permissionX + permissionWidth + gap;
        firstY = top + 53;
        button("hexautils.ui.tiki_button", left + 12, firstY, panelColumn, 20, () -> AdminPanelClient.request(AdminPanelPayload.GUARDIAN_TIKI));
        keyButton = button("", keyX, firstY, keyWidth, 20, () -> { listening = 0; message = ""; });
        button("hexautils.ui.titan_panel_button", left + 12, firstY + 26, panelColumn, 20, () -> AdminPanelClient.request(AdminPanelPayload.LIMBO_TITAN));
        titanKeyButton = button("", keyX, firstY + 26, keyWidth, 20, () -> { listening = 1; message = ""; });
        button("hexautils.ui.hydra_panel", left + 12, firstY + 52, panelColumn, 20, () -> {}).active = false;
        button("-", keyX, firstY + 52, keyWidth, 20, () -> {}).active = false;
        button("hexautils.ui.reviil_panel", left + 12, firstY + 78, panelColumn, 20, () -> {}).active = false;
        button("-", keyX, firstY + 78, keyWidth, 20, () -> {}).active = false;
        button("hexautils.ui.close", left + (panelWidth - 100) / 2, top + panelHeight - 39, 100, 20, this::close);
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listening < 0) return super.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { listening = -1; message = ""; return true; }
        String error = listening == 0 ? AdminPanelClient.bindTiki(client, keyCode, scanCode, modifiers)
                : AdminPanelClient.bindTitan(client, keyCode, scanCode, modifiers);
        if (error.isEmpty()) { listening = -1; message = ""; }
        else message = error;
        return true;
    }
    @Override public void tick() { if (client == null || client.world == null || client.player == null) close(); }
    @Override void drawLabels(DrawContext context) {
        section(context, "PANEL", left + 12, firstY - 13);
        section(context, "hexautils.ui.permission", permissionX, firstY - 13);
        section(context, "hexautils.ui.key", keyX, firstY - 13);
        context.drawCenteredTextWithShadow(textRenderer, PanelText.text("hexautils.ui.operator"), permissionX + permissionWidth / 2, firstY + 6, 0xF2F2E5);
        context.drawCenteredTextWithShadow(textRenderer, PanelText.text("hexautils.ui.operator"), permissionX + permissionWidth / 2, firstY + 32, 0xF2F2E5);
        context.drawCenteredTextWithShadow(textRenderer, PanelText.text("-"), permissionX + permissionWidth / 2, firstY + 58, 0x777777);
        context.drawCenteredTextWithShadow(textRenderer, PanelText.text("-"), permissionX + permissionWidth / 2, firstY + 84, 0x777777);
        keyButton.setMessage(listening == 0 ? PanelText.text("...") : AdminPanelClient.tikiKey.getBoundKeyLocalizedText());
        titanKeyButton.setMessage(listening == 1 ? PanelText.text("...") : AdminPanelClient.titanKey.getBoundKeyLocalizedText());
    }
    @Override String status() { return message; }
}
