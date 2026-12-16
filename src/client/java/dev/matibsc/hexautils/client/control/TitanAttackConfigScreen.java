package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import static dev.matibsc.hexautils.network.TitanActionPayload.*;

final class TitanAttackConfigScreen extends TitanScreen {
    enum Attack { ROLL, FIREBALL, PUNCH, JUMP }
    private final Attack attack;
    private TextFieldWidget[] fields;
    private int firstY, step;
    TitanAttackConfigScreen(TitanPanelSession session, Attack attack) {
        super(session, "hexautils.ui.titan_" + attack.name().toLowerCase(java.util.Locale.ROOT) + "_config"); this.attack = attack;
    }
    @Override protected void init() {
        String[] previous = fields == null ? null : java.util.Arrays.stream(fields).map(TextFieldWidget::getText).toArray(String[]::new);
        layout(PANEL_HEIGHT);
        firstY = top + 40; step = Math.max(30, (panelHeight - 78) / 3);
        double[] values = switch (attack) {
            case ROLL -> new double[]{session.state.rollDamage(), session.state.rollSpeed()};
            case FIREBALL -> new double[]{session.state.fireballDamage(), session.state.fireballSpeed(), session.state.fireballGhosts()};
            case PUNCH -> new double[]{session.state.punchDamage(), session.state.punchSpeed(), session.state.punchRange()};
            case JUMP -> new double[]{session.state.jumpDamage(), session.state.jumpSpeed()};
        };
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
        button("<", x, y, small, 20, () -> navigate(-1)); x += small + gap;
        button("hexautils.ui.close", x, y, large, 20, this::close); x += large + gap;
        button(">", x, y, small, 20, () -> navigate(1)); x += small + gap;
        button("hexautils.ui.back", x, y, large, 20, () -> client.setScreen(new TitanControlScreen(session)));
        setInitialFocus(fields[0]);
    }
    private void navigate(int direction) {
        Attack[] values = Attack.values();
        client.setScreen(new TitanAttackConfigScreen(session, values[Math.floorMod(attack.ordinal() + direction, values.length)]));
    }
    private String label(int index) {
        return switch (index) {
            case 0 -> "hexautils.ui.titan_damage";
            case 1 -> switch (attack) {
                case ROLL -> "hexautils.ui.titan_roll_speed";
                case FIREBALL -> "hexautils.ui.titan_fireball_speed";
                default -> "hexautils.ui.titan_wave_speed";
            };
            default -> attack == Attack.FIREBALL ? "hexautils.ui.titan_fireball_ghosts" : "hexautils.ui.titan_wave_range";
        };
    }
    private void save() {
        try {
            double a = Double.parseDouble(fields[0].getText()), b = Double.parseDouble(fields[1].getText());
            double c = fields.length == 3 ? Double.parseDouble(fields[2].getText()) : 0;
            if (!Double.isFinite(a) || !Double.isFinite(b) || !Double.isFinite(c)) throw new NumberFormatException();
            session.send(switch (attack) { case ROLL -> SAVE_ROLL; case FIREBALL -> SAVE_FIREBALL; case PUNCH -> SAVE_PUNCH; case JUMP -> SAVE_JUMP; }, a, b, c);
        } catch (NumberFormatException error) { session.message = "hexautils.message.valid_numbers"; }
    }
    @Override void drawLabels(DrawContext context) {
        for (int i = 0; i < fields.length; i++) section(context, label(i), left + 12, firstY + i * step - 12);
    }
}
