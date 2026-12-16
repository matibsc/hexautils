package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import java.util.Locale;
import static dev.matibsc.hexautils.network.TikiActionPayload.*;

final class TikiStatsScreen extends TikiScreen {
    private int healthY, resistanceY, killY, refreshTicks, selectorY;
    private ButtonWidget selector, guardianOption, kingOption, maximumSave, healthMinus, healthPlus, resistanceMinus, resistancePlus, kill, yes, cancel;
    private TextFieldWidget maximumField;
    private boolean dropdownOpen, displayedKing;
    private Boolean pendingKing;
    private double displayedMaximum;
    TikiStatsScreen(TikiPanelSession session) { super(session, "hexautils.ui.stats_panel"); }
    @Override protected void init() {
        String draft = maximumField != null && displayedKing == session.state.kingStats() ? maximumField.getText() : null;
        layout(PANEL_HEIGHT);
        selectorY = top + 25; healthY = top + 70; resistanceY = top + 99; killY = top + panelHeight - 57;
        selector = button("", left + 12, selectorY, panelWidth - 24, 20, () -> setDropdown(!dropdownOpen));
        int maximumX = left + 18 + textRenderer.getWidth(PanelText.text("hexautils.ui.max_health"));
        maximumField = new TextFieldWidget(textRenderer, maximumX, top + 49,
                left + panelWidth - 69 - maximumX, 18, PanelText.text("hexautils.ui.max_health"));
        maximumField.setMaxLength(10); maximumField.setTextPredicate(value -> value.matches("[0-9]*"));
        addDrawableChild(maximumField);
        maximumSave = button("hexautils.ui.save", left + panelWidth - 63, top + 49, 51, 20, this::saveMaximum);
        healthMinus = button("-", left + panelWidth - 68, healthY + 8, 24, 18, () -> session.send(HEALTH_MINUS));
        healthPlus = button("+", left + panelWidth - 40, healthY + 8, 24, 18, () -> session.send(HEALTH_PLUS));
        resistanceMinus = button("-", left + panelWidth - 68, resistanceY + 8, 24, 18, () -> session.send(RESISTANCE_MINUS));
        resistancePlus = button("+", left + panelWidth - 40, resistanceY + 8, 24, 18, () -> session.send(RESISTANCE_PLUS));
        kill = button("hexautils.ui.kill", left + 12, killY, panelWidth - 24, 18, () -> session.send(REQUEST_KILL));
        kill.setMessage(PanelText.button("hexautils.ui.kill").styled(style -> style.withColor(0xFF5555)));
        int half = (panelWidth - 28) / 2;
        yes = button("hexautils.ui.yes", left + 12, killY, half, 18, () -> session.send(CONFIRM_KILL));
        yes.setMessage(PanelText.button("hexautils.ui.yes").styled(style -> style.withColor(0xFF5555)));
        cancel = button("hexautils.ui.cancel", left + 16 + half, killY, half, 18, () -> session.send(CANCEL_KILL));
        navigation(() -> { cancelConfirmation(); client.setScreen(new TikiControlScreen(session)); });
        guardianOption = option("hexautils.ui.stats_guardian", selectorY + 18, false);
        kingOption = option("hexautils.ui.stats_king", selectorY + 37, true);
        displayedKing = session.state.kingStats(); displayedMaximum = maximum();
        maximumField.setText(draft == null ? String.format(Locale.ROOT, "%.0f", displayedMaximum) : draft);
        setDropdown(false); updateButtons(); session.send(REFRESH_STATS);
    }
    private ButtonWidget option(String label, int y, boolean king) {
        return addSelectableChild(ButtonWidget.builder(PanelText.button(label), ignored -> {
            if (king != session.state.kingStats()) {
                pendingKing = king;
                session.send(SELECT_STATS, king ? 1 : 0, 0, 0);
            }
            setDropdown(false);
        }).dimensions(left + 12, y, panelWidth - 24, 18).build());
    }
    private void setDropdown(boolean open) {
        dropdownOpen = open; guardianOption.visible = kingOption.visible = open;
        setFocused(open ? (session.state.kingStats() ? kingOption : guardianOption) : selector);
        updateButtons();
    }
    private double health() { return session.state.kingStats() ? session.state.kingHealth() : session.state.health(); }
    private double maximum() { return session.state.kingStats() ? session.state.kingMaxHealth() : session.state.maxHealth(); }
    private double fraction() { return Math.clamp(health() / maximum(), 0, 1); }
    private int resistance() { return session.state.kingStats() ? session.state.kingResistance() : session.state.resistance(); }
    private void saveMaximum() {
        try { session.send(SET_MAX_HEALTH, Long.parseLong(maximumField.getText()), 0, 0); }
        catch (NumberFormatException error) { session.message = "hexautils.message.invalid_max_health"; }
    }
    private void updateButtons() {
        boolean ready = !dropdownOpen && pendingKing == null;
        selector.active = pendingKing == null;
        maximumField.active = maximumSave.active = ready;
        maximumField.setEditable(ready);
        boolean editable = ready && (!session.state.kingStats() || session.state.kingHealthEditable());
        healthMinus.active = editable && fraction() > 0; healthPlus.active = editable && fraction() < 1;
        resistanceMinus.active = ready && resistance() > 0;
        resistancePlus.active = ready && resistance() < GuardianTikiEntity.MAX_RESISTANCE_PERCENT;
        boolean confirm = session.state.killConfirmation();
        kill.visible = !confirm; kill.active = ready && health() > 0;
        yes.visible = cancel.visible = confirm; yes.active = cancel.active = ready;
        selector.setMessage(PanelText.button(session.state.kingStats() ? "hexautils.ui.stats_king" : "hexautils.ui.stats_guardian")
                .append(dropdownOpen ? "  ^" : "  v"));
    }
    private void cancelConfirmation() { if (session.state.killConfirmation()) session.send(CANCEL_KILL); }
    @Override public void close() { cancelConfirmation(); super.close(); }
    @Override public void tick() {
        super.tick();
        if (client == null || client.currentScreen != this) return;
        if (pendingKing != null && pendingKing == session.state.kingStats()) pendingKing = null;
        boolean changedTarget = displayedKing != session.state.kingStats();
        if (changedTarget || !maximumField.isFocused() && displayedMaximum != maximum()) {
            maximumField.setText(String.format(Locale.ROOT, "%.0f", maximum()));
            displayedMaximum = maximum(); displayedKing = session.state.kingStats();
            if (changedTarget) session.message = "";
        }
        updateButtons();
        if (++refreshTicks >= 20) { refreshTicks = 0; session.send(REFRESH_STATS); }
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (!dropdownOpen) return;
        context.getMatrices().push(); context.getMatrices().translate(0, 0, 400);
        context.fill(left + 10, selectorY + 16, left + panelWidth - 10, selectorY + 57, 0xF0101710);
        guardianOption.render(context, mouseX, mouseY, delta); kingOption.render(context, mouseX, mouseY, delta);
        context.getMatrices().pop();
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dropdownOpen) {
            if (guardianOption.mouseClicked(mouseX, mouseY, button) || kingOption.mouseClicked(mouseX, mouseY, button)) return true;
            setDropdown(false); return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdownOpen && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { setDropdown(false); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    @Override void drawLabels(DrawContext context) {
        section(context, "hexautils.ui.max_health", left + 12, top + 54);
        section(context, "hexautils.ui.health", left + 12, healthY);
        section(context, PanelText.text("hexautils.ui.health_percent", Math.round(fraction() * 100)).getString(), left + 92, healthY);
        bar(context, healthY + 14, fraction(), 0xFF52B83B);
        section(context, "hexautils.ui.resistance", left + 12, resistanceY);
        section(context, PanelText.text("hexautils.ui.resistance_percent", resistance()).getString(), left + 92, resistanceY);
        bar(context, resistanceY + 14, resistance() / 100d, 0xFF6E9ED1);
        if (session.state.killConfirmation()) section(context, "hexautils.ui.confirm_kill", left + 12, killY - 11);
        if (!dropdownOpen && mouseOverBar())
            context.drawTooltip(textRenderer, PanelText.text("hexautils.ui.health_points", Math.round(health()), Math.round(maximum())),
                    (int)(client.mouse.getX() * width / client.getWindow().getWidth()), (int)(client.mouse.getY() * height / client.getWindow().getHeight()));
    }
    private boolean mouseOverBar() {
        double x = client.mouse.getX() * width / client.getWindow().getWidth(), y = client.mouse.getY() * height / client.getWindow().getHeight();
        return x >= left + 12 && x < left + panelWidth - 80 && y >= healthY + 12 && y < healthY + 26;
    }
    private void bar(DrawContext context, int y, double fraction, int color) {
        int x = left + 12, width = panelWidth - 92;
        context.fill(x - 1, y - 1, x + width + 1, y + 11, 0xFF57624B);
        context.fill(x, y, x + width, y + 10, 0xEE111511);
        context.fill(x, y, x + (int)Math.round(width * fraction), y + 10, color);
    }
}
