package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

public final class TikiControlScreen extends TikiScreen {
    private int row, col, second, firstY, combatY;
    private ButtonWidget defending, targeting, stopped;
    TikiControlScreen(TikiPanelSession session) { super(session, "hexautils.ui.tiki_panel"); }
    public static void initialize() { TikiPanelSession.initialize(); }
    @Override protected void init() {
        layout(PANEL_HEIGHT);
        row = Math.max(14, Math.min(20, (panelHeight - 65) / 7));
        col = (panelWidth - 28) / 2; second = left + panelWidth - col - 10;
        firstY = top + 32;
        button("hexautils.ui.walk_admin", left + 10, firstY, col, row - 2, () -> session.send(WALK_ADMIN));
        button("hexautils.ui.walk_player", left + 10, firstY + row, col, row - 2, () -> session.send(WALK_PLAYER));
        button("hexautils.ui.clear_walk", left + 10, firstY + row * 2, col, row - 2, () -> session.send(CLEAR_WALK));
        defending = button("", second, firstY, col, row - 2, () -> session.send(DEFENDING));
        targeting = button("", second, firstY + row, col, row - 2, () -> session.send(TARGETING));
        stopped = button("", second, firstY + row * 2, col, row - 2, () -> session.send(STOP));
        combatY = firstY + row * 3 + 12;
        ability("hexautils.ui.invocation", 0, -1, false);
        ability("hexautils.ui.spin", 1, SPIN, false);
        ability("hexautils.ui.sword", 2, -1, false);
        ability("hexautils.ui.dash", 3, DASH, true);
        button("hexautils.ui.stats", second, combatY, col, row - 2, () -> client.setScreen(new TikiStatsScreen(session)));
        button("hexautils.ui.stop_tasks", second, combatY + row, col, row - 2, () -> session.send(STOP_TASKS));
        ButtonWidget reload = button("hexautils.ui.reload_ai", second, combatY + row * 2, col, row - 2, () -> session.send(RELOAD_AI));
        reload.setMessage(PanelText.button("hexautils.ui.reload_ai").styled(style -> style.withColor(0xDB4242)));
        button("hexautils.ui.commands", second, combatY + row * 3, col, row - 2, () -> client.setScreen(new TikiCommandsScreen(session)));
    }
    private void ability(String name, int index, int action, boolean dash) {
        int gear = Math.max(16, row - 2);
        button(name, left + 10, combatY + index * row, col - gear - 4, row - 2, () -> session.send(action)).active = action >= 0;
        button("⚙", left + 10 + col - gear, combatY + index * row, gear, row - 2,
                () -> client.setScreen(new TikiAttackConfigScreen(session, dash))).active = action >= 0;
    }
    @Override void drawLabels(DrawContext context) {
        defending.setMessage(PanelText.button("hexautils.ui.defending", session.state.defending() ? "ON" : "OFF"));
        targeting.setMessage(PanelText.button("hexautils.ui.targeting", session.state.targeting() ? "ON" : "OFF"));
        stopped.setMessage(PanelText.button("hexautils.ui.stopped", session.state.stopped() ? "ON" : "OFF"));
        section(context, "hexautils.ui.movement", left + 10, firstY - 12);
        section(context, "hexautils.ui.toggles", second, firstY - 12);
        section(context, "hexautils.ui.combat", left + 10, combatY - 12);
        section(context, "hexautils.ui.utils", second, combatY - 12);
    }
}
