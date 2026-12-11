package io.github.ilongake.ribboneconomy.feature.gem;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 換金宝石（全職共通のレアドロップ）
 *
 * 職業の作業中にまれに手に入る。
 * 手に持って右クリックすると、そのままお金に換わる。
 *
 * 大きさは3段階：小（500円）・中（2,000円）・大（10,000円）。
 * 目印としてPDCに cash_gem = 1 と cash_gem_value = 金額 を付けている。
 */
public class CashGem {

    public enum Tier {
        SMALL(500, "小さな換金宝石", ChatColor.WHITE),
        MEDIUM(2000, "換金宝石", ChatColor.AQUA),
        LARGE(10000, "大きな換金宝石", ChatColor.LIGHT_PURPLE);

        private final int value;
        private final String displayName;
        private final ChatColor color;

        Tier(int value, String displayName, ChatColor color) {
            this.value = value;
            this.displayName = displayName;
            this.color = color;
        }

        public int value() {
            return value;
        }
    }

    private final NamespacedKey key;
    private final NamespacedKey valueKey;

    public CashGem(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "cash_gem");
        this.valueKey = new NamespacedKey(plugin, "cash_gem_value");
    }

    /**
     * 大きさの抽選（小80% / 中17% / 大3%）
     */
    public static Tier rollTier() {

        double roll = ThreadLocalRandom.current().nextDouble();

        if (roll < 0.03) {
            return Tier.LARGE;
        }

        if (roll < 0.20) {
            return Tier.MEDIUM;
        }

        return Tier.SMALL;
    }

    /**
     * 換金宝石を作る
     */
    public ItemStack create(Tier tier) {

        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    tier.color + "" + ChatColor.BOLD + tier.displayName
            );
            meta.setLore(List.of(
                    ChatColor.GRAY + "右クリックで換金できる",
                    ChatColor.GOLD + "価値: " + tier.value + "円"
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(
                    key, PersistentDataType.BYTE, (byte) 1
            );
            meta.getPersistentDataContainer().set(
                    valueKey, PersistentDataType.INTEGER, tier.value
            );
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * 換金宝石かどうか
     */
    public boolean isCashGem(ItemStack item) {

        if (item == null || item.getType() != Material.AMETHYST_SHARD) {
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
     * 1個あたりの金額（換金宝石でなければ0）
     */
    public int valueOf(ItemStack item) {

        if (!isCashGem(item)) {
            return 0;
        }

        Integer value = item.getItemMeta()
                .getPersistentDataContainer()
                .get(valueKey, PersistentDataType.INTEGER);

        return value == null ? 0 : value;
    }
}
