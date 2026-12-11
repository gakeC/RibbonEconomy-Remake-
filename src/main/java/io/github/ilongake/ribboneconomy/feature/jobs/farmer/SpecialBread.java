package io.github.ilongake.ribboneconomy.feature.jobs.farmer;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 特殊パン（ファーマーの特殊アイテム）
 *
 * 作り方：ファーマーが普通にパンを作る（作業台で小麦×3）と、
 * ファーマーのレベルに応じたレベルの特殊パンになる。
 * レベルは農家Lv.10ごとに+1（Lv.10→パンLv.1、Lv.50→パンLv.5）。
 * Lv.10未満は通常のパンのまま。
 *
 * 効果：食べると通常のパンの回復に加えて、
 * パンのレベルが高いほど満腹度の回復量が増える。
 * （ボーナスは FarmerBreadListener が付けている）
 *
 * 目印としてPDCに special_bread = 1 と special_bread_level = レベル を
 * 付けているので、名前を変えただけの普通のパンとは区別できる。
 */
public class SpecialBread {

    private final NamespacedKey key;
    private final NamespacedKey levelKey;

    public SpecialBread(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "special_bread");
        this.levelKey = new NamespacedKey(plugin, "special_bread_level");
    }

    /**
     * ファーマーのレベル → 特殊パンのレベル
     * （10レベルごとに+1、最大5。Lv.10未満は0＝通常のパン）
     */
    public static int breadLevel(int farmerLevel) {
        return Math.min(5, farmerLevel / 10);
    }

    /**
     * 満腹度ボーナス（パンのレベル × 2）
     */
    public static int foodBonus(int breadLevel) {
        return breadLevel * 2;
    }

    /**
     * 特殊パンを作る（レベル指定）
     */
    public ItemStack create(int amount, int breadLevel) {

        int level = Math.max(1, Math.min(5, breadLevel));

        ItemStack item = new ItemStack(Material.BREAD, Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    ChatColor.GOLD + "" + ChatColor.BOLD
                            + "特殊パン Lv." + level
            );
            meta.setLore(List.of(
                    ChatColor.GRAY + "農家が丹精込めて焼き上げた",
                    ChatColor.GRAY + "特別なパン",
                    ChatColor.GREEN + "満腹度回復ボーナス +" + foodBonus(level)
            ));
            meta.getPersistentDataContainer().set(
                    key, PersistentDataType.BYTE, (byte) 1
            );
            meta.getPersistentDataContainer().set(
                    levelKey, PersistentDataType.INTEGER, level
            );
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * 特殊パンを作る（レベル1、配布コマンド用）
     */
    public ItemStack create(int amount) {
        return create(amount, 1);
    }

    /**
     * 特殊パンかどうか
     */
    public boolean isSpecialBread(ItemStack item) {

        if (item == null || item.getType() != Material.BREAD) {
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

    /**
     * 特殊パンのレベル（特殊パンでなければ0）
     */
    public int getBreadLevel(ItemStack item) {

        if (!isSpecialBread(item)) {
            return 0;
        }

        Integer level = item.getItemMeta()
                .getPersistentDataContainer()
                .get(levelKey, PersistentDataType.INTEGER);

        return level == null ? 1 : level;
    }
}
