package io.github.ilongake.ribboneconomy.feature.jobs.miner;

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
 * 研磨剤の定義。
 *
 * 精錬台で使う触媒。セットした数だけ精錬のバフレベルが上がり、
 * 幸運相当の倍率と「最強鉱石」の確率が伸びる。
 *
 * 材料：備長炭（木こりの特殊石炭）＋フリント を作業台でクラフト。
 * 偽物と区別するため、アイテム自体に目印（PDC）を付けている。
 */
public class PolishingAgent {

    private final NamespacedKey key;

    public PolishingAgent(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "polishing_agent");
    }

    public ItemStack create(int amount) {
        ItemStack item = new ItemStack(Material.GUNPOWDER, amount);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("研磨剤")
                .color(NamedTextColor.AQUA)
                .decorate(TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("精錬台で使う触媒")
                        .color(NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("精錬のバフレベルを上げる")
                        .color(NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isAgent(ItemStack item) {
        if (item == null || item.getType() != Material.GUNPOWDER) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
