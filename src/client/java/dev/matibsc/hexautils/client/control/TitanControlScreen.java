package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import static dev.matibsc.hexautils.network.TitanActionPayload.*;

public final class TitanControlScreen extends TitanScreen {
    private int row, col, second, firstY, combatY;
    private ButtonWidget defending, targeting, stopped, roll;
    TitanControlScreen(TitanPanelSession session) { super(session, "hexautils.ui.titan_panel"); }
    public static void initialize() { TitanPanelSession.initialize(); }
    @Override protected void init() {
        layout(PANEL_HEIGHT);
        row = Math.max(14, Math.min(20, (panelHeight - 85) / 7));
        col = (panelWidth - 28) / 2; second = left + panelWidth - col - 10;
        firstY = top + 32;
        button("hexautils.ui.walk_admin", left + 10, firstY, col, row - 2, () -> session.send(WALK_ADMIN));
        button("hexautils.ui.walk_player", left + 10, firstY + row, col, row - 2, () -> session.send(WALK_PLAYER));
        button("hexautils.ui.clear_walk", left + 10, firstY + row * 2, col, row - 2, () -> session.send(CLEAR_WALK));
        defending = button("", second, firstY, col, row - 2, () -> session.send(DEFENDING));
        targeting = button("", second, firstY + row, col, row - 2, () -> session.send(TARGETING));
        stopped = button("", second, firstY + row * 2, col, row - 2, () -> session.send(STOP));
        combatY = firstY + row * 3 + (panelHeight < 180 ? 0 : 12);
        roll = ability("hexautils.ui.titan_roll", 0, ROLL, TitanAttackConfigScreen.Attack.ROLL);
        ability("hexautils.ui.titan_fireball", 1, FIREBALL, TitanAttackConfigScreen.Attack.FIREBALL);
        ability("hexautils.ui.titan_punch", 2, PUNCH, TitanAttackConfigScreen.Attack.PUNCH);
        ability("hexautils.ui.titan_jump", 3, JUMP, TitanAttackConfigScreen.Attack.JUMP);
        button("hexautils.ui.stats", second, combatY, col, row - 2, () -> client.setScreen(new TitanStatsScreen(session)));
        button("hexautils.ui.stop_tasks", second, combatY + row, col, row - 2, () -> session.send(STOP_TASKS));
        var reload = button("hexautils.ui.reload_ai", second, combatY + row * 2, col, row - 2, () -> session.send(RELOAD_AI));
        reload.setMessage(PanelText.button("hexautils.ui.reload_ai").styled(style -> style.withColor(0xDB4242)));
        button("hexautils.ui.commands", second, combatY + row * 3, col, row - 2, () -> {}).active = false;
        button("hexautils.ui.close", left + (panelWidth - 100) / 2, top + panelHeight - 35, 100, 20, this::close);
    }
    private ButtonWidget ability(String name, int index, int action, TitanAttackConfigScreen.Attack attack) {
        int gear = Math.max(16, row - 2);
        var button = button(name, left + 10, combatY + index * row, col - gear - 4, row - 2, () -> session.send(action));
        button.active = action >= 0;
        button("\u2699", left + 10 + col - gear, combatY + index * row, gear, row - 2,
                () -> client.setScreen(new TitanAttackConfigScreen(session, attack))).active = action >= 0;
        return button;
    }
    @Override void drawLabels(DrawContext context) {
        defending.setMessage(PanelText.button("hexautils.ui.defending", session.state.defending() ? "ON" : "OFF"));
        targeting.setMessage(PanelText.button("hexautils.ui.targeting", session.state.targeting() ? "ON" : "OFF"));
        stopped.setMessage(PanelText.button("hexautils.ui.stopped", session.state.stopped() ? "ON" : "OFF"));
        roll.setMessage(PanelText.button(session.state.rolling() ? "hexautils.ui.titan_roll_active" : "hexautils.ui.titan_roll"));
        section(context, "hexautils.ui.movement", left + 10, firstY - 12);
        section(context, "hexautils.ui.toggles", second, firstY - 12);
        if (panelHeight >= 180) {
            section(context, "hexautils.ui.combat", left + 10, combatY - 12);
            section(context, "hexautils.ui.utils", second, combatY - 12);
        }
    }
}
