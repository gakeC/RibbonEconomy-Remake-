package io.github.ilongake.ribboneconomy.feature.jobs.lumberjack;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 特殊キノコ（木こりの特殊アイテム）
 *
 * 木こりLv.30以上が木を切ると確率で手に入る。
 * レベルが高いほど確率が上がる。
 * 使い道はまだない（将来ポーション素材などの想定）。
 *
 * 目印としてPDCに special_mushroom = 1 を付けている。
 */
public class SpecialMushroom {

    private final NamespacedKey key;

    public SpecialMushroom(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "special_mushroom");
    }

    /**
     * ドロップする最低レベル
     */
    public static final int UNLOCK_LEVEL = 30;

    /**
     * ドロップ確率（0.0～1.0）
     * Lv.30で0.5%、レベルが1上がるごとに+0.5%
     * （Lv.40で5.5%、Lv.50で10.5%）
     */
    public static double dropChance(int lumberjackLevel) {

        if (lumberjackLevel < UNLOCK_LEVEL) {
            return 0.0;
        }

        return (lumberjackLevel - (UNLOCK_LEVEL - 1)) * 0.005;
    }

    /**
     * 特殊キノコを作る
     */
    public ItemStack create(int amount) {

        ItemStack item = new ItemStack(Material.BROWN_MUSHROOM, Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "特殊キノコ");
            meta.setLore(List.of(
                    ChatColor.GRAY + "木こりが森で見つけた",
                    ChatColor.GRAY + "珍しいキノコ",
                    ChatColor.DARK_GRAY + "使い道はまだない"
            ));
            meta.getPersistentDataContainer().set(
                    key, PersistentDataType.BYTE, (byte) 1
            );
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * 特殊キノコかどうか
     */
    public boolean isSpecialMushroom(ItemStack item) {

        if (item == null || item.getType() != Material.BROWN_MUSHROOM) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        return meta.getPersistentDataContainer().has(
                key, PersistentDataType.BYTE
        );
    }
}
