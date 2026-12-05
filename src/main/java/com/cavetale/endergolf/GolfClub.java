package com.cavetale.endergolf;

import com.cavetale.mytems.Mytems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.List;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import static io.papermc.paper.datacomponent.item.ItemLore.lore;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextDecoration.*;

public final class GolfClub {
    private static final NamespacedKey MODEL = Mytems.IRON_GOLF_CLUB.getNamespacedKey();

    private GolfClub() { }

    public static ItemStack createItemStack() {
        final ItemStack result = new ItemStack(Material.STICK);
        result.setData(DataComponentTypes.ITEM_MODEL, MODEL);
        result.setData(DataComponentTypes.ITEM_NAME, text("Golf Club", GOLD));
        result.setData(DataComponentTypes.LORE, lore(List.of(
            text("Aim at your ball to steer", GRAY).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_RIGHT, text(" Change Power", GREEN)).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_LEFT, text(" Hit Ball", GREEN)).decoration(ITALIC, false)
        )));
        return result;
    }

    public static boolean isClub(final ItemStack item) {
        return item != null && item.getType() == Material.STICK && MODEL.equals(item.getData(DataComponentTypes.ITEM_MODEL));
    }

    @Getter
    @RequiredArgsConstructor
    public enum Power {
        LOW(0.25, "Low"),
        MEDIUM(1.0, "Medium"),
        HIGH(2.5, "High"),
        ;

        private final double strength;
        private final String displayName;

        public Power next() {
            return switch (this) {
            case LOW -> MEDIUM;
            case MEDIUM -> HIGH;
            case HIGH -> LOW;
            };
        }
    }
}
