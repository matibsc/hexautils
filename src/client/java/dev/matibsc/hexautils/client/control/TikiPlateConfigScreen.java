package dev.matibsc.hexautils.client.control;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

final class TikiPlateConfigScreen extends TikiScreen {
    private TextFieldWidget[] fields;
    private int firstY, step;
    private final boolean anvil;
    TikiPlateConfigScreen(TikiPanelSession session) { this(session,false); }
    TikiPlateConfigScreen(TikiPanelSession session,boolean anvil) { super(session, anvil?"hexautils.ui.anvil_config":"hexautils.ui.plate_config");this.anvil=anvil; }
    @Override protected void init() {
        String[] previous = fields == null ? null : java.util.Arrays.stream(fields).map(TextFieldWidget::getText).toArray(String[]::new);
        layout(PANEL_HEIGHT);
        firstY = top + 40; step = 32;
        int[] values = anvil?new int[]{session.state.anvilX(),session.state.anvilY(),session.state.anvilZ()}
                :new int[]{session.state.plateX(), session.state.plateY(), session.state.plateZ()};
        fields = new TextFieldWidget[3];
        for (int i = 0; i < 3; i++) {
            fields[i] = new TextFieldWidget(textRenderer, left + 12, firstY + i * step, panelWidth - 24, 18, PanelText.text(label(i)));
            fields[i].setMaxLength(11);
            fields[i].setTextPredicate(value -> value.matches("[-+0-9]*"));
            fields[i].setText(previous == null ? Integer.toString(values[i]) : previous[i]);
            addDrawableChild(fields[i]);
        }
        button("hexautils.ui.save", left + (panelWidth - 80) / 2, top + panelHeight - 60, 80, 20, this::save);
        navigation(() -> client.setScreen(new TikiCommandsScreen(session)));
        setInitialFocus(fields[0]);
    }
    private static String label(int i) { return switch (i) { case 0 -> "X"; case 1 -> "Y"; default -> "Z"; }; }
    private void save() {
        try {
            int x = Integer.parseInt(fields[0].getText()), y = Integer.parseInt(fields[1].getText()), z = Integer.parseInt(fields[2].getText());
            session.send(anvil?SAVE_ANVIL:SAVE_PLATES, x, y, z);
        } catch (NumberFormatException error) { session.message = "hexautils.message.valid_coordinates"; }
    }
    @Override void drawLabels(DrawContext context) {
        for (int i = 0; i < 3; i++) section(context, label(i), left + 12, firstY + i * step - 11);
    }
}
