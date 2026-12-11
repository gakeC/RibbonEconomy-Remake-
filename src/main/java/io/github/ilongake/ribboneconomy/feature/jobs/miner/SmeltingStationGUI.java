package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import io.github.ilongake.ribboneconomy.core.PlayerHeadCreator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * 精錬台のGUI（54スロット）。プレイヤーごとに1つ作る。
 *
 * レイアウト（ファーマーの料理台と共通の骨格）：
 * ・10 … ガイド
 * ・13 … 鉱石ブロックを置く場所
 * ・16 … 研磨剤を置く場所
 * ・34 … バフレベルを上げる
 * ・37 … 完成品の表示（クリックで受け取り）
 * ・40 … 精錬ボタン
 * ・43 … 現在のバフレベル表示
 * ・52 … バフレベルを下げる
 */
public class SmeltingStationGUI implements InventoryHolder {

    public static final int SLOT_GUIDE = 10;
    public static final int SLOT_ORE = 13;
    public static final int SLOT_AGENT = 16;
    public static final int SLOT_BUFF_UP = 34;
    public static final int SLOT_OUTPUT = 37;
    public static final int SLOT_SMELT = 40;
    public static final int SLOT_BUFF_INFO = 43;
    public static final int SLOT_BUFF_DOWN = 52;

    private final Inventory inventory;
    private int buffLevel = 0;

    public SmeltingStationGUI(JavaPlugin plugin) {
        this.inventory = plugin.getServer().createInventory(this, 54);
        setup();
    }

    private void setup() {

        // =========================
        // 枠（色ガラス）
        // =========================

        fill(Material.GRAY_STAINED_GLASS_PANE, 3, 5);
        fill(Material.LIGHT_GRAY_STAINED_GLASS_PANE, 0, 2, 6, 8, 18, 26);
        fill(Material.YELLOW_STAINED_GLASS_PANE, 19, 20, 21, 22, 23, 24, 25, 30, 31, 32, 48, 50);
        fill(Material.BLACK_STAINED_GLASS_PANE, 1, 4, 7, 9, 11, 12, 14, 15, 17);
        fill(Material.WHITE_STAINED_GLASS_PANE, 27, 28, 29, 36, 38, 45, 46, 47);
        fill(Material.ORANGE_STAINED_GLASS_PANE, 39, 41, 49);
        fill(Material.BROWN_STAINED_GLASS_PANE, 33, 35, 42, 44, 51, 53);

        // =========================
        // ガイド
        // =========================

        ItemStack guide = new ItemStack(Material.BOOK);
        ItemMeta guideMeta = guide.getItemMeta();
        guideMeta.displayName(Component.text("精錬のやり方").color(NamedTextColor.YELLOW));
        guideMeta.lore(List.of(
                Component.text("① 真ん中に鉱石ブロックを置く").color(NamedTextColor.GRAY),
                Component.text("② 右に研磨剤を置く").color(NamedTextColor.GRAY),
                Component.text("③ 矢印でバフレベルを選ぶ").color(NamedTextColor.GRAY),
                Component.text("④ 「これで精錬する」を押す").color(NamedTextColor.GRAY)
        ));
        guide.setItemMeta(guideMeta);
        inventory.setItem(SLOT_GUIDE, guide);

        // =========================
        // 完成品の表示（初期は空表示）
        // =========================

        clearOutput();

        // =========================
        // 精錬ボタン
        // =========================

        ItemStack createButton = new ItemStack(Material.BLAST_FURNACE);
        ItemMeta createButtonMeta = createButton.getItemMeta();
        createButtonMeta.displayName(MiniMessage.miniMessage().deserialize("<gradient:#F5A623:#F56F53>これで精錬する</gradient>"));
        createButton.setItemMeta(createButtonMeta);
        inventory.setItem(SLOT_SMELT, createButton);

        // =========================
        // バフのレベル調整
        // =========================

        String arrowTexture = "http://textures.minecraft.net/texture/55149dddaded20d244e0bb62a2d9fa0dc6c6a7862559328a94f77725f53c358";

        ItemStack arrowUp = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta arrowUpMeta = PlayerHeadCreator.createCustomHead(arrowUp, arrowTexture);
        arrowUpMeta.displayName(Component.text("バフのレベルを上げる").color(NamedTextColor.GOLD));
        arrowUp.setItemMeta(arrowUpMeta);
        inventory.setItem(SLOT_BUFF_UP, arrowUp);

        ItemStack arrowDown = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta arrowDownMeta = PlayerHeadCreator.createCustomHead(arrowDown, arrowTexture);
        arrowDownMeta.displayName(Component.text("バフのレベルを下げる").color(NamedTextColor.GOLD));
        arrowDown.setItemMeta(arrowDownMeta);
        inventory.setItem(SLOT_BUFF_DOWN, arrowDown);

        refreshBuffInfo();
    }

    // 名前なしの色ガラスを置く
    private void fill(Material material, int... slots) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        meta.displayName(Component.text(""));
        pane.setItemMeta(meta);
        for (int slot : slots) {
            inventory.setItem(slot, pane);
        }
    }

    // =========================
    // バフレベル
    // =========================

    public int getBuffLevel() {
        return buffLevel;
    }

    public void setBuffLevel(int level) {
        if (level < 0) {
            level = 0;
        }
        if (level > Smelter.MAX_BUFF_LEVEL) {
            level = Smelter.MAX_BUFF_LEVEL;
        }
        this.buffLevel = level;
        refreshBuffInfo();
    }

    private void refreshBuffInfo() {
        ItemStack buffInfo = new ItemStack(Material.GOLDEN_PICKAXE);
        ItemMeta meta = buffInfo.getItemMeta();
        meta.displayName(Component.text("現在のバフレベル: " + buffLevel).color(NamedTextColor.WHITE));
        meta.lore(List.of(
                Component.text("研磨剤の消費: " + buffLevel + "個").color(NamedTextColor.GRAY),
                Component.text("幸運レベル: " + buffLevel).color(NamedTextColor.GRAY),
                Component.text("最強鉱石の確率: " + String.format("%.1f%%", supremeChancePercent())).color(NamedTextColor.GRAY)
        ));
        buffInfo.setItemMeta(meta);
        inventory.setItem(SLOT_BUFF_INFO, buffInfo);
    }

    private double supremeChancePercent() {
        double[] chances = {0.0, 0.3, 0.6, 1.0};
        return chances[buffLevel];
    }

    // =========================
    // 入力・出力スロット
    // =========================

    public ItemStack getOreItem() {
        return inventory.getItem(SLOT_ORE);
    }

    public ItemStack getAgentItem() {
        return inventory.getItem(SLOT_AGENT);
    }

    public boolean hasOutput() {
        ItemStack item = inventory.getItem(SLOT_OUTPUT);
        return item != null && item.getType() != Material.STRUCTURE_VOID;
    }

    public ItemStack getOutput() {
        return inventory.getItem(SLOT_OUTPUT);
    }

    public void setOutput(ItemStack item) {
        inventory.setItem(SLOT_OUTPUT, item);
    }

    public void clearOutput() {
        ItemStack outputOverlay = new ItemStack(Material.STRUCTURE_VOID);
        ItemMeta outputOverlayMeta = outputOverlay.getItemMeta();
        outputOverlayMeta.displayName(Component.text("完成品がありません").color(NamedTextColor.RED));
        outputOverlay.setItemMeta(outputOverlayMeta);
        inventory.setItem(SLOT_OUTPUT, outputOverlay);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return this.inventory;
    }
}
