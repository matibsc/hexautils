package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

final class TikiAttackConfigScreen extends TikiScreen {
    private final boolean dash;
    private TextFieldWidget[] fields;
    private int firstY, step;
    TikiAttackConfigScreen(TikiPanelSession session, boolean dash) {
        super(session, dash ? "hexautils.ui.dash_config" : "hexautils.ui.spin_config"); this.dash = dash;
    }
    @Override protected void init() {
        String[] previous = fields == null ? null : java.util.Arrays.stream(fields).map(TextFieldWidget::getText).toArray(String[]::new);
        layout(PANEL_HEIGHT);
        firstY = top + 40; step = Math.max(30, (panelHeight - 78) / 3);
        double[] values = dash ? new double[]{session.state.dashMinimumDistance(), session.state.dashSpeed(), session.state.dashDuration()}
                : new double[]{session.state.spinDamage(), session.state.spinSpeed()};
        fields = new TextFieldWidget[values.length];
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new TextFieldWidget(textRenderer, left + 12, firstY + i * step, panelWidth - 24, 18, PanelText.text(label(i)));
            fields[i].setMaxLength(16);
            fields[i].setText(previous == null ? Double.toString(values[i]) : previous[i]);
            fields[i].setTextPredicate(value -> value.matches("[-+0-9.eE]*"));
            addDrawableChild(fields[i]);
        }
        int y = top + panelHeight - 35;
        int usable = panelWidth - 24, gap = 4;
        int small = Math.max(22, usable / 9), large = (usable - small * 2 - gap * 4) / 3;
        int x = left + 12;
        button("hexautils.ui.save", x, y, large, 20, this::save); x += large + gap;
        button("<", x, y, small, 20, () -> client.setScreen(new TikiAttackConfigScreen(session, !dash))); x += small + gap;
        button("hexautils.ui.close", x, y, large, 20, this::close); x += large + gap;
        button(">", x, y, small, 20, () -> client.setScreen(new TikiAttackConfigScreen(session, !dash))); x += small + gap;
        button("hexautils.ui.back", x, y, large, 20, () -> client.setScreen(new TikiControlScreen(session)));
        setInitialFocus(fields[0]);
    }
    private String label(int index) {
        if (!dash) return index == 0 ? "hexautils.ui.spin_damage" : "hexautils.ui.spin_speed";
        return switch (index) { case 0 -> "hexautils.ui.dash_distance"; case 1 -> "hexautils.ui.dash_speed"; default -> "hexautils.ui.dash_duration"; };
    }
    private void save() {
        try {
            double a = Double.parseDouble(fields[0].getText()), b = Double.parseDouble(fields[1].getText());
            double c = dash ? Double.parseDouble(fields[2].getText()) : 0;
            if (!Double.isFinite(a) || !Double.isFinite(b) || !Double.isFinite(c)) throw new NumberFormatException();
            session.send(dash ? SAVE_DASH : SAVE_SPIN, a, b, c);
        } catch (NumberFormatException error) { session.message = "hexautils.message.valid_numbers"; }
    }
    @Override void drawLabels(DrawContext context) {
        for (int i = 0; i < fields.length; i++) section(context, label(i), left + 12, firstY + i * step - 12);
    }
}
