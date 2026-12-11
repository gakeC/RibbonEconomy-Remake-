package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 特殊装備（特殊鉱石から作る武器・防具）
 *
 * 性能はバニラの同素材装備そのまま。
 * 名前・説明・きらめきとPDCの目印だけが付いた特別仕様。
 */
public class SpecialGear {

    public enum Piece {
        SWORD("剣"),
        AXE("斧"),
        PICKAXE("ツルハシ"),
        SHOVEL("シャベル"),
        HOE("クワ"),
        HELMET("兜"),
        CHESTPLATE("胸当て"),
        LEGGINGS("脚当て"),
        BOOTS("靴");

        private final String japanese;

        Piece(String japanese) {
            this.japanese = japanese;
        }

        public String japanese() {
            return japanese;
        }
    }

    private final NamespacedKey key;
    private final NamespacedKey typeKey;

    public SpecialGear(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "special_gear");
        this.typeKey = new NamespacedKey(plugin, "special_gear_type");
    }

    /**
     * 素材×部位のバニラMaterial
     * （存在しない組み合わせならnull）
     */
    public Material materialOf(SpecialOre.OreType type, Piece piece) {
        return Material.getMaterial(type.name() + "_" + piece.name());
    }

    /**
     * 特殊装備を作る（作れない組み合わせならnull）
     */
    public ItemStack create(SpecialOre.OreType type, Piece piece) {

        Material material = materialOf(type, piece);

        if (material == null) {
            return null;
        }

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    type.color() + "" + ChatColor.BOLD
                            + "特殊" + type.japanese() + "の" + piece.japanese()
            );
            meta.setLore(List.of(
                    ChatColor.GRAY + type.japanese() + "特殊鉱石から作られた",
                    ChatColor.GRAY + "特別な装備"
            ));
            // 特別感のきらめき（エンチャントは付けない）
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(
                    key, PersistentDataType.BYTE, (byte) 1
            );
            meta.getPersistentDataContainer().set(
                    typeKey, PersistentDataType.STRING, type.id()
            );
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * 特殊装備かどうか
     */
    public boolean isSpecialGear(ItemStack item) {

        if (item == null || item.getType().isAir()) {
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
