package io.github.ilongake.ribboneconomy.feature.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * ショップのGUI。開くたびに新しいインスタンスを作る（プレイヤー間で共有しない）。
 * category が null のときはカテゴリ選択画面、それ以外は商品一覧画面。
 */
public class ShopGUI implements InventoryHolder {

    /** 商品一覧で1ページに表示する数（54スロット中、上5行分）。 */
    public static final int PAGE_SIZE = 45;

    public static final int SLOT_PREV = 45;
    public static final int SLOT_BACK = 49;
    public static final int SLOT_NEXT = 53;

    private final Inventory inventory;
    private final ShopCategory category;
    private final int page;

    private ShopGUI(JavaPlugin plugin, ShopCategory category, int page) {
        this.category = category;
        this.page = page;
        if (category == null) {
            this.inventory = plugin.getServer().createInventory(this, 54,
                    Component.text("ショップ - カテゴリ選択"));
            setupCategorySelect();
        } else {
            this.inventory = plugin.getServer().createInventory(this, 54,
                    Component.text("ショップ - " + category.displayName()));
            setupCategoryView();
        }
    }

    public static ShopGUI categorySelect(JavaPlugin plugin) {
        return new ShopGUI(plugin, null, 0);
    }

    public static ShopGUI categoryView(JavaPlugin plugin, ShopCategory category, int page) {
        return new ShopGUI(plugin, category, page);
    }

    private void setupCategorySelect() {
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, filler());
        }
        ShopCategory[] values = ShopCategory.values();
        for (int i = 0; i < values.length; i++) {
            inventory.setItem(slotOf(i), categoryIcon(values[i]));
        }
    }

    /** カテゴリ選択画面での配置スロット（values() の順番と対応、目印: slotOf）。 */
    public static int slotOf(int index) {
        return 10 + (index / 7) * 9 + (index % 7);
    }

    /** そのスロットに置かれているカテゴリ。なければ null。 */
    public static ShopCategory categoryAt(int slot) {
        ShopCategory[] values = ShopCategory.values();
        for (int i = 0; i < values.length; i++) {
            if (slotOf(i) == slot) {
                return values[i];
            }
        }
        return null;
    }

    private ItemStack categoryIcon(ShopCategory category) {
        ItemStack icon = new ItemStack(category.icon());
        ItemMeta meta = icon.getItemMeta();
        meta.displayName(Component.text(category.displayName()).color(NamedTextColor.GOLD));
        meta.lore(List.of(
                Component.text("クリックで開く").color(NamedTextColor.GRAY)
        ));
        icon.setItemMeta(meta);
        return icon;
    }

    private void setupCategoryView() {
        List<ShopItem> items = ShopCatalog.itemsOf(category);
        int start = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < items.size(); i++) {
            inventory.setItem(i, displayItem(items.get(start + i)));
        }
        // 最下段は操作用
        for (int i = PAGE_SIZE; i < inventory.getSize(); i++) {
            inventory.setItem(i, filler());
        }
        if (page > 0) {
            inventory.setItem(SLOT_PREV, named(Material.ARROW, "前のページ"));
        }
        inventory.setItem(SLOT_BACK, named(Material.CHEST, "カテゴリ選択に戻る"));
        if (hasNextPage()) {
            inventory.setItem(SLOT_NEXT, named(Material.ARROW, "次のページ"));
        }
    }

    private ItemStack displayItem(ShopItem item) {
        ItemStack stack = new ItemStack(item.material());
        ItemMeta meta = stack.getItemMeta();
        meta.lore(List.of(
                Component.text("価格: " + item.price()).color(NamedTextColor.YELLOW),
                Component.text("左クリック: 1個購入").color(NamedTextColor.GRAY),
                Component.text("Shift+左クリック: 64個購入").color(NamedTextColor.GRAY)
        ));
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack filler() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        meta.displayName(Component.text(""));
        pane.setItemMeta(meta);
        return pane;
    }

    private ItemStack named(Material material, String name) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name).color(NamedTextColor.WHITE));
        stack.setItemMeta(meta);
        return stack;
    }

    /** 指定スロット（0〜44）に表示されている商品。なければ null。 */
    public ShopItem itemAt(int slot) {
        if (category == null || slot < 0 || slot >= PAGE_SIZE) {
            return null;
        }
        List<ShopItem> items = ShopCatalog.itemsOf(category);
        int index = page * PAGE_SIZE + slot;
        if (index >= items.size()) {
            return null;
        }
        return items.get(index);
    }

    public boolean hasNextPage() {
        if (category == null) {
            return false;
        }
        return (page + 1) * PAGE_SIZE < ShopCatalog.itemsOf(category).size();
    }

    public ShopCategory getCategory() {
        return category;
    }

    public int getPage() {
        return page;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return this.inventory;
    }
}
