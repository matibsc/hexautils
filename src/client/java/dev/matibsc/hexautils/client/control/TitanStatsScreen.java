package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import java.util.Locale;
import static dev.matibsc.hexautils.network.TitanActionPayload.*;

final class TitanStatsScreen extends TitanScreen {
    private int healthY, resistanceY, speedY, killY;
    private ButtonWidget healthMinus, healthPlus, resistanceMinus, resistancePlus, speedMinus, speedPlus, kill, yes, cancel;
    TitanStatsScreen(TitanPanelSession session) { super(session, "hexautils.ui.titan_stats"); }
    @Override protected void init() {
        layout(PANEL_HEIGHT);
        killY = top + panelHeight - 57;
        healthY = top + 28;
        int spacing = Math.min(35, (killY - 13 - healthY - 20) / 2);
        resistanceY = healthY + spacing; speedY = resistanceY + spacing;
        healthMinus = button("-", left + panelWidth - 68, healthY + 8, 24, 18, () -> session.send(HEALTH_MINUS));
        healthPlus = button("+", left + panelWidth - 40, healthY + 8, 24, 18, () -> session.send(HEALTH_PLUS));
        resistanceMinus = button("-", left + panelWidth - 68, resistanceY + 8, 24, 18, () -> session.send(RESISTANCE_MINUS));
        resistancePlus = button("+", left + panelWidth - 40, resistanceY + 8, 24, 18, () -> session.send(RESISTANCE_PLUS));
        speedMinus = button("-", left + panelWidth - 68, speedY + 8, 24, 18, () -> session.send(WALK_SPEED_MINUS));
        speedPlus = button("+", left + panelWidth - 40, speedY + 8, 24, 18, () -> session.send(WALK_SPEED_PLUS));
        kill = button("hexautils.ui.kill", left + 12, killY, panelWidth - 24, 18, () -> session.send(REQUEST_KILL));
        kill.setMessage(PanelText.button("hexautils.ui.kill").styled(style -> style.withColor(0xFF5555)));
        int half = (panelWidth - 28) / 2;
        yes = button("hexautils.ui.yes", left + 12, killY, half, 18, () -> session.send(CONFIRM_KILL));
        yes.setMessage(PanelText.button("hexautils.ui.yes").styled(style -> style.withColor(0xFF5555)));
        cancel = button("hexautils.ui.cancel", left + 16 + half, killY, half, 18, () -> session.send(CANCEL_KILL));
        navigation(() -> { cancelConfirmation(); client.setScreen(new TitanControlScreen(session)); });
        updateButtons(); session.send(REFRESH_STATS);
    }
    private double fraction() { return Math.clamp(session.state.health() / session.state.maxHealth(), 0, 1); }
    private void updateButtons() {
        healthMinus.active = fraction() > 0; healthPlus.active = fraction() < 1;
        resistanceMinus.active = session.state.resistance() > 0; resistancePlus.active = session.state.resistance() < 95;
        speedMinus.active = session.state.walkingSpeed() > LimboTitanEntity.MIN_WALK_SPEED;
        speedPlus.active = session.state.walkingSpeed() < LimboTitanEntity.MAX_WALK_SPEED;
        boolean confirm = session.state.killConfirmation();
        kill.visible = !confirm; kill.active = session.state.health() > 0;
        yes.visible = cancel.visible = confirm;
    }
    private void cancelConfirmation() { if (session.state.killConfirmation()) session.send(CANCEL_KILL); }
    @Override public void close() { cancelConfirmation(); super.close(); }
    @Override public void tick() { super.tick(); if (client != null && client.currentScreen == this) updateButtons(); }
    @Override void drawLabels(DrawContext context) {
        section(context, "hexautils.ui.health", left + 12, healthY);
        section(context, PanelText.text("hexautils.ui.health_percent", Math.round(fraction() * 100)).getString(), left + 92, healthY);
        bar(context, healthY + 12, fraction(), 0xFF52B83B);
        section(context, "hexautils.ui.resistance", left + 12, resistanceY);
        section(context, PanelText.text("hexautils.ui.resistance_percent", session.state.resistance()).getString(), left + 92, resistanceY);
        bar(context, resistanceY + 12, session.state.resistance() / 100d, 0xFF6E9ED1);
        section(context, "hexautils.ui.titan_walk_speed", left + 12, speedY);
        section(context, String.format(Locale.ROOT, "%.2f", session.state.walkingSpeed()), left + 92, speedY);
        bar(context, speedY + 12, (session.state.walkingSpeed() - LimboTitanEntity.MIN_WALK_SPEED)
                / (LimboTitanEntity.MAX_WALK_SPEED - LimboTitanEntity.MIN_WALK_SPEED), 0xFFE6AE48);
        if (session.state.killConfirmation()) section(context, "hexautils.ui.confirm_kill", left + 12, killY - 11);
        if (mouseOverBar()) context.drawTooltip(textRenderer,
                PanelText.text("hexautils.ui.health_points", Math.round(session.state.health()), Math.round(session.state.maxHealth())),
                (int)(client.mouse.getX() * width / client.getWindow().getWidth()), (int)(client.mouse.getY() * height / client.getWindow().getHeight()));
    }
    private boolean mouseOverBar() {
        double x = client.mouse.getX() * width / client.getWindow().getWidth(), y = client.mouse.getY() * height / client.getWindow().getHeight();
        return x >= left + 12 && x < left + panelWidth - 80 && y >= healthY + 12 && y < healthY + 20;
    }
    private void bar(DrawContext context, int y, double fraction, int color) {
        int x = left + 12, width = panelWidth - 92;
        context.fill(x - 1, y - 1, x + width + 1, y + 9, 0xFF57624B);
        context.fill(x, y, x + width, y + 8, 0xEE111511);
        context.fill(x, y, x + (int)Math.round(width * fraction), y + 8, color);
    }
}
