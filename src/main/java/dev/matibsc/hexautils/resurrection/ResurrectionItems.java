package dev.matibsc.hexautils.resurrection;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

/** Resolves original external items; ordinary cutlery never pays for a resurrection. */
public final class ResurrectionItems {
    private ResurrectionItems() {}
    public static boolean isValid(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var id = Registries.ITEM.getId(stack.getItem());
        return id.equals(ResurrectionManager.SPOON_ID) || id.equals(ResurrectionManager.FORK_ID);
    }
    public static int findSlot(PlayerEntity player) {
        var inventory = player.getInventory();
        if (isValid(inventory.getStack(inventory.selectedSlot))) return inventory.selectedSlot;
        for (int slot = 0; slot < inventory.size(); slot++) if (isValid(inventory.getStack(slot))) return slot;
        return -1;
    }
}
