package io.github.ilongake.ribboneconomy.feature.ownerboss;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Syoveの残骸（オーナーボスダンジョンの報酬）
 *
 * 難易度Lv1〜4があり、そのレベルをクリアすると1個ドロップする。
 * 将来の特殊武器の素材。目印にPDC syove_remnant = レベル を付けている。
 */
public class SyoveRemnant {

    private final NamespacedKey key;

    public SyoveRemnant(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "syove_remnant");
    }

    public ItemStack create(int level) {

        ItemStack item = new ItemStack(Material.ECHO_SHARD);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    ChatColor.DARK_PURPLE + "" + ChatColor.BOLD
                            + "Syovuの残骸 Lv" + level
            );
            meta.setLore(List.of(
                    ChatColor.GRAY + "ワールドオーナーを倒した証。",
                    ChatColor.GRAY + "特殊武器を作るための素材らしい。"
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(
                    key, PersistentDataType.INTEGER, level
            );
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * Syoveの残骸ならレベル（1〜4）、違えば0
     */
    public int levelOf(ItemStack item) {

        if (item == null || item.getType() != Material.ECHO_SHARD) {
            return 0;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return 0;
        }

        Integer level = meta.getPersistentDataContainer().get(
                key, PersistentDataType.INTEGER
        );

        return level == null ? 0 : level;
    }
}
