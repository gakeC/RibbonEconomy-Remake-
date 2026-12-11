package io.github.ilongake.ribboneconomy.feature.ownerboss;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * ボスプレイヤーの所持可能アイテム（難易度ごとの蓄積テーブル）
 *
 * ・食料の金の人参は最初から（入れ替え時にまとめて渡す）
 * ・装備は 剣→頭→体→脚→足 の順に、難易度の間隔で1個ずつたまる
 * ・Lv3はトーテムが30秒ごと、Lv4は1分でメイス＋ウィンドチャージ、その後トーテムが30秒ごと
 */
public final class BossLoadout {

    private BossLoadout() {
    }

    /**
     * 装備が1個たまる間隔（秒）
     */
    public static int gearIntervalSeconds(int difficulty) {
        return (difficulty <= 2) ? 30 : 15;
    }

    /**
     * 装備シーケンス（剣→頭→体→脚→足）
     */
    public static List<ItemStack> gearSequence(int difficulty) {

        boolean netherite = difficulty >= 2;

        List<ItemStack> gear = new ArrayList<>();
        gear.add(sword(netherite ? Material.NETHERITE_SWORD : Material.DIAMOND_SWORD));
        gear.add(armor(netherite ? Material.NETHERITE_HELMET : Material.DIAMOND_HELMET, true));
        gear.add(armor(netherite ? Material.NETHERITE_CHESTPLATE : Material.DIAMOND_CHESTPLATE, false));
        gear.add(armor(netherite ? Material.NETHERITE_LEGGINGS : Material.DIAMOND_LEGGINGS, false));
        gear.add(boots(netherite ? Material.NETHERITE_BOOTS : Material.DIAMOND_BOOTS));

        return gear;
    }

    public static ItemStack carrots() {
        return new ItemStack(Material.GOLDEN_CARROT, 64);
    }

    public static ItemStack totem() {
        return new ItemStack(Material.TOTEM_OF_UNDYING);
    }

    public static ItemStack mace() {
        return new ItemStack(Material.MACE);
    }

    public static ItemStack windCharges() {
        return new ItemStack(Material.WIND_CHARGE, 64);
    }

    private static ItemStack armor(Material material, boolean helmet) {

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.addEnchant(Enchantment.PROTECTION, 4, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            if (helmet) {
                meta.addEnchant(Enchantment.RESPIRATION, 3, true);
                meta.addEnchant(Enchantment.AQUA_AFFINITY, 1, true);
            }
            item.setItemMeta(meta);
        }

        return item;
    }

    private static ItemStack boots(Material material) {

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.addEnchant(Enchantment.PROTECTION, 4, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            meta.addEnchant(Enchantment.FEATHER_FALLING, 4, true);
            item.setItemMeta(meta);
        }

        return item;
    }

    private static ItemStack sword(Material material) {

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            item.setItemMeta(meta);
        }

        return item;
    }
}
