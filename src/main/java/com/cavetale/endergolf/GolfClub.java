package com.cavetale.endergolf;

import com.cavetale.mytems.Mytems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.List;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import static io.papermc.paper.datacomponent.item.ItemLore.lore;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextDecoration.*;

public final class GolfClub {
    private GolfClub() { }

    public static ItemStack createItemStack(final Power power) {
        final ItemStack result = new ItemStack(Material.STICK);
        result.setData(DataComponentTypes.ITEM_MODEL, power.getModel());
        result.setData(DataComponentTypes.ITEM_NAME, text("Golf Club", GOLD));
        result.setData(DataComponentTypes.LORE, lore(List.of(
            text("Aim at your ball to steer", GRAY).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_RIGHT, text(" Change Power", GREEN)).decoration(ITALIC, false),
            textOfChildren(Mytems.MOUSE_LEFT, text(" Hit Ball", GREEN)).decoration(ITALIC, false)
        )));
        return result;
    }

    public static boolean isClub(final ItemStack item) {
        if (item == null || item.getType() != Material.STICK) return false;
        final Key model = item.getData(DataComponentTypes.ITEM_MODEL);
        for (Power power : Power.values()) {
            if (power.getModel().equals(model)) return true;
        }
        return false;
    }

    @Getter
    @RequiredArgsConstructor
    public enum Power {
        LOW(0.25, "Low", Mytems.COPPER_GOLF_CLUB.getNamespacedKey()),
        MEDIUM(1.0, "Medium", Mytems.GOLDEN_GOLF_CLUB.getNamespacedKey()),
        HIGH(2.5, "High", Mytems.DIAMOND_GOLF_CLUB.getNamespacedKey()),
        ;

        private final double strength;
        private final String displayName;
        private final Key model;

        public Power next() {
            return switch (this) {
            case LOW -> MEDIUM;
            case MEDIUM -> HIGH;
            case HIGH -> LOW;
            };
        }
    }
}
