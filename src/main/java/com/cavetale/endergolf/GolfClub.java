package com.cavetale.endergolf;

import com.cavetale.mytems.Mytems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.List;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import static io.papermc.paper.datacomponent.item.ItemLore.lore;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextDecoration.*;

public final class GolfClub {
    private static final Key MODEL = Mytems.GOLDEN_GOLF_CLUB.getNamespacedKey();

    private GolfClub() { }

    public static ItemStack createItemStack() {
        final ItemStack result = new ItemStack(Material.STICK);
        result.setData(DataComponentTypes.ITEM_MODEL, MODEL);
        result.setData(DataComponentTypes.ITEM_NAME, text("Golf Club", GOLD));
        result.setData(DataComponentTypes.LORE, lore(List.of(
            textOfChildren(Mytems.MOUSE_LEFT, text(" Lock Aim", GREEN)).decoration(ITALIC, false),
            text("Look up or down to set power", GRAY).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_LEFT, text(" Shoot", GREEN)).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_RIGHT, text(" Re-aim", GRAY)).decoration(ITALIC, false)
        )));
        return result;
    }

    public static boolean isClub(final ItemStack item) {
        return item != null && item.getType() == Material.STICK && MODEL.equals(item.getData(DataComponentTypes.ITEM_MODEL));
    }
}
