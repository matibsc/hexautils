package dev.matibsc.hexautils.item;

import dev.matibsc.hexautils.registry.ModEntities;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import java.util.List;

public final class GuardianTikiSpawnEggItem extends SpawnEggItem {
    // Vanilla ItemColors registers every spawn egg and tints generated layer0 (tintindex=0).
    // White preserves the already colored PNG in the GUI, inventory and hand.
    public GuardianTikiSpawnEggItem() { super(ModEntities.GUARDIAN_TIKI, 0xFFFFFF, 0xFFFFFF, new Item.Settings()); }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        super.appendTooltip(stack, context, tooltip, type);
        tooltip.add(Text.translatable("tooltip.hexautils.guardian_tiki.title").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("tooltip.hexautils.guardian_tiki.description").formatted(Formatting.GRAY));
    }
}
