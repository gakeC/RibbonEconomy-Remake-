package io.github.ilongake.ribboneconomy.feature.shop;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public class ShopListener implements Listener {

    private final JavaPlugin plugin;
    private final EconomyService economy;

    public ShopListener(JavaPlugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ShopGUI gui)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        // 自分のインベントリ側の操作は通常通り。ただしShiftクリックでGUIへ
        // アイテムが流れ込むのは防ぐ（閉じたときに消えてしまうため）
        if (event.getRawSlot() >= event.getInventory().getSize()) {
            if (event.isShiftClick()) {
                event.setCancelled(true);
            }
            return;
        }
        event.setCancelled(true);

        int slot = event.getRawSlot();

        // カテゴリ選択画面
        if (gui.getCategory() == null) {
            ShopCategory category = ShopGUI.categoryAt(slot);
            if (category != null) {
                player.openInventory(ShopGUI.categoryView(plugin, category, 0).getInventory());
            }
            return;
        }

        // 商品一覧画面
        switch (slot) {
            case ShopGUI.SLOT_PREV -> {
                if (gui.getPage() > 0) {
                    player.openInventory(ShopGUI.categoryView(plugin, gui.getCategory(), gui.getPage() - 1).getInventory());
                }
            }
            case ShopGUI.SLOT_BACK ->
                    player.openInventory(ShopGUI.categorySelect(plugin).getInventory());
            case ShopGUI.SLOT_NEXT -> {
                if (gui.hasNextPage()) {
                    player.openInventory(ShopGUI.categoryView(plugin, gui.getCategory(), gui.getPage() + 1).getInventory());
                }
            }
            default -> {
                ShopItem item = gui.itemAt(slot);
                if (item != null) {
                    buy(player, item, event.isShiftClick() ? 64 : 1);
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof ShopGUI) {
            event.setCancelled(true);
        }
    }

    private void buy(Player player, ShopItem item, int amount) {
        long total = item.price() * amount;
        if (!economy.withdraw(player.getUniqueId(), total)) {
            player.sendMessage(Component.text("お金が足りません（必要: " + total + "）")
                    .color(NamedTextColor.RED));
            return;
        }

        ItemStack stack = new ItemStack(item.material(), amount);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
        if (!leftover.isEmpty()) {
            int returned = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
            economy.deposit(player.getUniqueId(), item.price() * returned);
            player.sendMessage(Component.text("インベントリに空きがなく、" + returned + "個分を返金しました")
                    .color(NamedTextColor.YELLOW));
            amount -= returned;
        }

        if (amount > 0) {
            long balance = (long) economy.getBalance(player.getUniqueId());
            player.sendMessage(Component.text("")
                    .append(new ItemStack(item.material()).displayName())
                    .append(Component.text(" ×" + amount + " を購入しました（残高: " + balance + "）"))
                    .color(NamedTextColor.GREEN));
        }
    }
}
