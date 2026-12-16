package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.network.AdminPanelPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Vanilla options.txt persists bindings; opening requests are authorized by the server. */
public final class AdminPanelClient {
    private static final String CATEGORY = "key.categories.hexautils";
    static KeyBinding adminKey, tikiKey, titanKey;
    private AdminPanelClient() {}
    public static void initialize() {
        adminKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hexautils.admin_panel", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY));
        tikiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hexautils.guardian_tiki_panel", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY));
        titanKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hexautils.limbo_titan_panel", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY));
        ClientPlayNetworking.registerGlobalReceiver(AdminPanelPayload.ID, (payload, context) -> {
            if (payload.panel() == AdminPanelPayload.GLOBAL) context.client().setScreen(new AdminPanelScreen());
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (adminKey.wasPressed()) if (client.currentScreen == null) request(AdminPanelPayload.GLOBAL);
            while (tikiKey.wasPressed()) if (client.currentScreen == null) request(AdminPanelPayload.GUARDIAN_TIKI);
            while (titanKey.wasPressed()) if (client.currentScreen == null) request(AdminPanelPayload.LIMBO_TITAN);
        });
    }
    static void request(int panel) {
        var client = MinecraftClient.getInstance();
        if (client.player != null && ClientPlayNetworking.canSend(AdminPanelPayload.ID))
            ClientPlayNetworking.send(new AdminPanelPayload(panel));
    }
    /** Restrict capture to ordinary keys and reject conflicts with all registered game controls. */
    static String bindTiki(MinecraftClient client, int key, int scan, int modifiers) {
        return bind(client, tikiKey, key, scan, modifiers);
    }
    static String bindTitan(MinecraftClient client, int key, int scan, int modifiers) {
        return bind(client, titanKey, key, scan, modifiers);
    }
    private static String bind(MinecraftClient client, KeyBinding target, int key, int scan, int modifiers) {
        boolean allowed = key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z
                || key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9
                || key >= GLFW.GLFW_KEY_F6 && key <= GLFW.GLFW_KEY_F10;
        if (!allowed || modifiers != 0) return "hexautils.message.key_invalid";
        for (KeyBinding binding : client.options.allKeys)
            if (binding != target && binding.matchesKey(key, scan)) return "hexautils.message.key_conflict|" + net.minecraft.text.Text.translatable(binding.getTranslationKey()).getString();
        target.setBoundKey(InputUtil.fromKeyCode(key, scan));
        KeyBinding.updateKeysByCode();
        client.options.write();
        return "";
    }
}
