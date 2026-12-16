package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

final class TikiCommandsScreen extends TikiScreen {
    private int arenaY, controlY, col, second;
    private ButtonWidget stun, removeStun;
    TikiCommandsScreen(TikiPanelSession session) { super(session, "hexautils.ui.commands_panel"); }
    @Override protected void init() {
        layout(PANEL_HEIGHT);
        col = (panelWidth - 28) / 2; second = left + panelWidth - col - 10;
        arenaY = top + 41; controlY = arenaY;
        button("hexautils.ui.place_plates", left + 10, arenaY, col - 22, 20, () -> session.send(PLACE_PLATE));
        button("⚙", left + 10 + col - 18, arenaY, 18, 20, () -> client.setScreen(new TikiPlateConfigScreen(session)));
        button("hexautils.ui.remove_plates", left + 10, arenaY + 23, col, 20, () -> session.send(REMOVE_PLATE));
        button("hexautils.ui.spawn_anvil",left+10,arenaY+46,col-22,20,()->session.send(SPAWN_ANVIL));
        button("⚙",left+10+col-18,arenaY+46,18,20,()->client.setScreen(new TikiPlateConfigScreen(session,true)));
        stun = button("hexautils.ui.stun", second, controlY, col, 20, () -> session.send(STUN));
        removeStun = button("hexautils.ui.remove_stun", second, controlY + 23, col, 20, () -> session.send(REMOVE_STUN));
        button("hexautils.ui.reset_animation", second, controlY + 46, col, 20, () -> session.send(RESET_ANIMATION));
        navigation(() -> client.setScreen(new TikiControlScreen(session)));
    }
    @Override void drawLabels(DrawContext context) {
        section(context, "hexautils.ui.world_arena", left + 10, arenaY - 13);
        section(context, "hexautils.ui.control", second, controlY - 13);
        var tiki = guardian();
        boolean stunned = tiki == null ? session.state.stunned() : tiki.isStunned();
        stun.active = !stunned; removeStun.active = stunned;
    }
}
