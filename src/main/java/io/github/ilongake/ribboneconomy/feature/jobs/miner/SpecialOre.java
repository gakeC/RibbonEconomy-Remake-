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
 * 特殊鉱石（マイナーの特殊アイテム）
 *
 * 精錬で鉱石ごとに生まれる：
 * 鉄鉱石→鉄特殊鉱石、金鉱石→金特殊鉱石、銅鉱石→銅特殊鉱石、
 * ダイヤ鉱石→ダイヤ特殊鉱石、古代の残骸→ネザライト特殊鉱石。
 *
 * 使い道：作業台の真ん中に1個置くと、その素材の武器・装備を
 * 好きなもの1つに変えられる（ForgeListener）。
 *
 * 目印としてPDCに special_ore = 1 と special_ore_type = 素材ID を
 * 付けているので、名前を変えただけの偽物とは区別できる。
 */
public class SpecialOre {

    public enum OreType {
        IRON("iron", "鉄", Material.IRON_INGOT, ChatColor.WHITE),
        GOLD("gold", "金", Material.GOLD_INGOT, ChatColor.YELLOW),
        COPPER("copper", "銅", Material.COPPER_INGOT, ChatColor.GOLD),
        DIAMOND("diamond", "ダイヤ", Material.DIAMOND, ChatColor.AQUA),
        NETHERITE("netherite", "ネザライト", Material.NETHERITE_INGOT, ChatColor.LIGHT_PURPLE);

        private final String id;
        private final String japanese;
        private final Material base;
        private final ChatColor color;

        OreType(String id, String japanese, Material base, ChatColor color) {
            this.id = id;
            this.japanese = japanese;
            this.base = base;
            this.color = color;
        }

        public String id() {
            return id;
        }

        /** 素材名（鉄・金・銅・ダイヤ・ネザライト） */
        public String japanese() {
            return japanese;
        }

        public Material base() {
            return base;
        }

        public ChatColor color() {
            return color;
        }

        /** 表示名（例：ダイヤ特殊鉱石） */
        public String displayName() {
            return color + "" + ChatColor.BOLD + japanese + "特殊鉱石";
        }

        public static OreType fromId(String id) {
            if (id == null) {
                return null;
            }
            for (OreType type : values()) {
                if (type.id.equalsIgnoreCase(id)) {
                    return type;
                }
            }
            return null;
        }
    }

    private final NamespacedKey key;
    private final NamespacedKey typeKey;

    public SpecialOre(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "special_ore");
        this.typeKey = new NamespacedKey(plugin, "special_ore_type");
    }

    /**
     * 特殊鉱石を作る
     */
    public ItemStack create(int amount, OreType type) {

        ItemStack item = new ItemStack(type.base(), Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(type.displayName());
            meta.setLore(List.of(
                    ChatColor.GRAY + "精錬で生まれた特殊な鉱石",
                    ChatColor.GRAY + "作業台の真ん中に置くと",
                    ChatColor.GRAY + "その素材の武器・装備が作れる"
            ));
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
     * 特殊鉱石かどうか
     */
    public boolean isSpecialOre(ItemStack item) {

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

    /**
     * 特殊鉱石の素材（特殊鉱石でなければnull）
     */
    public OreType typeOf(ItemStack item) {

        if (!isSpecialOre(item)) {
            return null;
        }

        String id = item.getItemMeta()
                .getPersistentDataContainer()
                .get(typeKey, PersistentDataType.STRING);

        return OreType.fromId(id);
    }
}
