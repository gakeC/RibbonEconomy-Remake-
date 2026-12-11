package io.github.ilongake.ribboneconomy.feature.jobs.lumberjack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 特殊石炭「備長炭」の定義。
 *
 * 木こりが原木を焼くと手に入る専用アイテム。
 * 研磨剤の材料になる（バニラの木炭では代用できない）。
 *
 * 金床で名前を変えただけの偽物と区別するため、
 * アイテム自体に目印（PDC）を付けている。
 */
public class SpecialCharcoal {

    private final NamespacedKey key;

    public SpecialCharcoal(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "special_charcoal");
    }

    public ItemStack create(int amount) {
        ItemStack item = new ItemStack(Material.CHARCOAL, amount);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("備長炭")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("木こりが丁寧に焼き上げた高級木炭")
                        .color(NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("研磨剤の材料になる")
                        .color(NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isSpecial(ItemStack item) {
        if (item == null || item.getType() != Material.CHARCOAL) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
