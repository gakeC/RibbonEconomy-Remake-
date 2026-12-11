package io.github.ilongake.ribboneconomy.feature.market;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class TradeGUI {

    public static final String MAIN_TITLE =
            ChatColor.DARK_GREEN
                    + "マーケット";

    public static final String MARKET_TITLE =
            ChatColor.GREEN
                    + "🛒 ユーザー間売買";

    public static final String MY_TRADES_TITLE =
            ChatColor.YELLOW
                    + "📦 自分の出品";

    public static final String DELIVERY_TITLE =
            ChatColor.BLUE
                    + "📦 今週の納品";

    private final TradeManager tradeManager;

    public TradeGUI(
            TradeManager tradeManager
    ) {

        this.tradeManager = tradeManager;
    }

    /*
     * ==========================================================
     * メインメニュー
     * ==========================================================
     */

    public  void openMainMenu(
            Player player
    ) {

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        27,
                        MAIN_TITLE
                );

        fillBorder(inventory);

        /*
         * ======================================================
         * ユーザー間売買
         * ======================================================
         *
         * 全職業・全レベルで使用可能。
         */

        inventory.setItem(
                11,
                createItem(
                        Material.EMERALD,

                        ChatColor.GREEN
                                + "🛒 ユーザー間売買",

                        ChatColor.GRAY
                                + "プレイヤーが出品した"
                                + "アイテムを購入できます。",

                        "",

                        ChatColor.GREEN
                                + "✔ 全職業で利用可能",

                        "",

                        ChatColor.YELLOW
                                + "クリックして開く"
                )
        );

        /*
         * ======================================================
         * 自分の出品
         * ======================================================
         */


        inventory.setItem(
                13,
                createItem(
                        Material.CHEST,

                        ChatColor.YELLOW
                                + "📦 自分の出品",

                        ChatColor.GRAY
                                + "自分が出品している"
                                + "商品を確認できます。",

                        "",

                        tradeManager.canSell(player.getUniqueId())
                                ? ChatColor.GREEN
                                  + "✔ 出品可能"
                                : ChatColor.RED
                                  + "🔒 出品は合計レベル50以上",

                        "",

                        ChatColor.YELLOW
                                + "クリックして開く"
                )
        );



        /*
         * ======================================================
         * 農作物を出品
         * ======================================================
         */


        inventory.setItem(
                15,
                createItem(
                        Material.SHULKER_BOX,

                        ChatColor.GREEN
                                + "物を出品",

                        ChatColor.GRAY
                                + "手持ちの物を"
                                + "マーケットへ出品します。",

                        "",

                        tradeManager.canSell(player.getUniqueId())
                                ? ChatColor.GREEN
                                  + "✔ 合計レベル50以上"
                                : ChatColor.RED
                                  + "🔒 合計レベル50以上で解放",

                        "",

                        ChatColor.YELLOW
                                + "クリックして出品"
                )
        );

        /*
         * ======================================================
         * 最低保証売買
         * ======================================================
         */

        inventory.setItem(
                20,
                createItem(
                        Material.BARREL,

                        ChatColor.AQUA
                                + "📦 今週の納品",

                        ChatColor.GRAY
                                + "週替わりの注文に納品して"
                                + "お金がもらえます。",

                        "",

                        ChatColor.YELLOW
                                + "クリックして開く"
                )
        );

        player.openInventory(inventory);
    }

    /*
     * ==========================================================
     * ユーザー間マーケット
     * ==========================================================
     */

    /*
     * ==========================================================
     * 今週の納品
     * ==========================================================
     */

    public void openDelivery(
            Player player
    ) {

        List<TradeManager.DeliveryRequest> requests =
                tradeManager.getWeeklyRequests();

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        27,
                        DELIVERY_TITLE
                );

        fillBorder(inventory);

        int[] slots = {11, 13, 15};

        for (int i = 0; i < requests.size(); i++) {

            TradeManager.DeliveryRequest request =
                    requests.get(i);

            int delivered =
                    tradeManager.getDelivered(
                            player.getUniqueId(),
                            request.material()
                    );

            int remaining =
                    request.cap() - delivered;

            // 所持数（通常品のみ）
            int held = 0;

            for (ItemStack item
                    : player.getInventory().getContents()) {

                if (item != null
                        && item.getType() == request.material()
                        && !item.hasItemMeta()) {

                    held += item.getAmount();
                }
            }

            inventory.setItem(
                    slots[i],
                    createItem(
                            request.material(),

                            ChatColor.AQUA
                                    + request.material().name(),

                            ChatColor.GRAY
                                    + "単価: "
                                    + ChatColor.GOLD
                                    + (long) request.price()
                                    + "円",

                            ChatColor.GRAY
                                    + "納品済み: "
                                    + delivered
                                    + " / "
                                    + request.cap(),

                            ChatColor.GRAY
                                    + "あと納品できる: "
                                    + remaining,

                            ChatColor.GRAY
                                    + "所持数: "
                                    + held,

                            "",

                            remaining <= 0
                                    ? ChatColor.RED
                                      + "今週は上限です"
                                    : ChatColor.YELLOW
                                      + "クリックでまとめて納品"
                    )
            );
        }

        inventory.setItem(
                22,
                createItem(
                        Material.ARROW,

                        ChatColor.RED
                                + "戻る",

                        ChatColor.GRAY
                                + "マーケットに戻ります。"
                )
        );

        player.openInventory(inventory);
    }

    public void openMarket(
            Player player
    ) {

        /*
         * 全職業・全レベルOK
         */

        List<TradeManager.Trade> trades =
                tradeManager.getTrades();

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        54,
                        MARKET_TITLE
                );

        int slot = 0;

        for (TradeManager.Trade trade :
                trades) {

            if (slot >= 45) {
                break;
            }

            ItemStack display =
                    trade.getItem();

            ItemMeta meta =
                    display.getItemMeta();

            if (meta != null) {

                List<String> lore =
                        meta.getLore();

                if (lore == null) {

                    lore =
                            new ArrayList<>();

                } else {

                    lore =
                            new ArrayList<>(
                                    lore
                            );
                }

                appendShulkerContents(
                        lore,
                        display
                );

                lore.add("");

                lore.add(
                        ChatColor.GOLD
                                + "価格: "
                                + ChatColor.WHITE
                                + formatPrice(
                                trade.getPrice()
                        )
                                + "円"
                );

                lore.add(
                        ChatColor.GRAY
                                + "出品者: "
                                + getSellerName(trade)
                );

                lore.add(
                        ChatColor.GRAY
                                + "数量: "
                                + ChatColor.WHITE
                                + trade.getItem()
                                .getAmount()
                                + "個"
                );

                lore.add("");

                lore.add(
                        ChatColor.GREEN
                                + "✔ 購入可能"
                );

                lore.add("");

                lore.add(
                        ChatColor.YELLOW
                                + "クリックして購入"
                );

                meta.setLore(lore);

                display.setItemMeta(meta);
            }

            inventory.setItem(
                    slot,
                    display
            );

            slot++;
        }

        /*
         * 出品がない場合
         */

        if (trades.isEmpty()) {

            inventory.setItem(
                    22,
                    createItem(
                            Material.PAPER,

                            ChatColor.GRAY
                                    + "現在出品されている"
                                    + "商品はありません。"
                    )
            );
        }

        /*
         * 戻る
         */

        inventory.setItem(
                49,
                createItem(
                        Material.BARRIER,

                        ChatColor.RED
                                + "戻る",

                        ChatColor.GRAY
                                + "メインメニューへ戻る"
                )
        );

        player.openInventory(inventory);
    }

    /*
     * ==========================================================
     * 自分の出品
     * ==========================================================
     */

    public void openMyTrades(
            Player player
    ) {

        /*
         * この画面自体も
         * 出品権限がある場合のみ開く想定。
         */

        List<TradeManager.Trade> trades =
                tradeManager.getTrades(
                        player.getUniqueId()
                );

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        54,
                        MY_TRADES_TITLE
                );

        /*
         * 新規出品
         */

        inventory.setItem(
                48,
                createItem(
                        Material.WHEAT,

                        ChatColor.GREEN
                                + "新しく出品する",

                        ChatColor.GRAY
                                + "手持ちの物を"
                                + "マーケットへ出品します。",

                        "",

                        ChatColor.YELLOW
                                + "クリックして出品"
                )
        );

        /*
         * 出品一覧
         */

        int slot = 0;

        for (TradeManager.Trade trade :
                trades) {

            if (slot >= 45) {
                break;
            }

            ItemStack display =
                    trade.getItem();

            ItemMeta meta =
                    display.getItemMeta();

            if (meta != null) {

                List<String> lore =
                        meta.getLore();

                if (lore == null) {

                    lore =
                            new ArrayList<>();

                } else {

                    lore =
                            new ArrayList<>(
                                    lore
                            );
                }

                appendShulkerContents(
                        lore,
                        display
                );

                lore.add("");

                lore.add(
                        ChatColor.GOLD
                                + "価格: "
                                + ChatColor.WHITE
                                + formatPrice(
                                trade.getPrice()
                        )
                                + "円"
                );

                lore.add(
                        ChatColor.GRAY
                                + "数量: "
                                + ChatColor.WHITE
                                + trade.getItem()
                                .getAmount()
                                + "個"
                );

                lore.add("");

                lore.add(
                        ChatColor.GRAY
                                + "出品ID: "
                                + ChatColor.DARK_GRAY
                                + trade.getId()
                                .toString()
                                .substring(0, 8)
                );

                lore.add("");

                lore.add(
                        ChatColor.RED
                                + "クリックして出品取消"
                );

                meta.setLore(lore);

                display.setItemMeta(meta);
            }

            inventory.setItem(
                    slot,
                    display
            );

            slot++;
        }

        /*
         * 戻る
         */

        inventory.setItem(
                49,
                createItem(
                        Material.BARRIER,

                        ChatColor.RED
                                + "戻る",

                        ChatColor.GRAY
                                + "メインメニューへ戻る"
                )
        );

        player.openInventory(inventory);
    }

    /*
     * ==========================================================
     * アイテム作成
     * ==========================================================
     */

    private ItemStack createItem(
            Material material,
            String name,
            String... lore
    ) {

        ItemStack item =
                new ItemStack(material);

        ItemMeta meta =
                item.getItemMeta();

        if (meta != null) {

            meta.setDisplayName(name);

            List<String> loreList =
                    new ArrayList<>();

            for (String line : lore) {

                loreList.add(line);
            }

            meta.setLore(loreList);

            item.setItemMeta(meta);
        }

        return item;
    }

    /*
     * ==========================================================
     * 枠
     * ==========================================================
     */

    private void fillBorder(
            Inventory inventory
    ) {

        ItemStack glass =
                createItem(
                        Material.GREEN_STAINED_GLASS_PANE,
                        " "
                );

        for (int i = 0; i < 9; i++) {

            inventory.setItem(
                    i,
                    glass
            );
        }

        for (int i = 18; i < 27; i++) {

            inventory.setItem(
                    i,
                    glass
            );
        }

        inventory.setItem(
                9,
                glass
        );

        inventory.setItem(
                17,
                glass
        );
    }

    /*
     * ==========================================================
     * 出品者名
     * ==========================================================
     */

    private String getSellerName(
            TradeManager.Trade trade
    ) {

        Player player =
                Bukkit.getPlayer(
                        trade.getSeller()
                );

        if (player != null) {

            return ChatColor.WHITE
                    + player.getName();
        }

        return ChatColor.GRAY
                + "オフライン";
    }

    /*
     * ==========================================================
     * シュルカーボックスの中身表示
     * ==========================================================
     */

    /**
     * 出品アイテムがシュルカーボックスなら、
     * 中身の一覧を lore に追加する（購入者向け表示）。
     */
    private void appendShulkerContents(
            List<String> lore,
            ItemStack item
    ) {

        List<ItemStack> contents =
                TradeManager.getShulkerContents(item);

        if (contents.isEmpty()) {
            return;
        }

        /*
         * 同種アイテムをまとめて数える
         */
        List<ItemStack> kinds =
                new ArrayList<>();

        List<Integer> counts =
                new ArrayList<>();

        for (ItemStack content : contents) {

            int index = -1;

            for (int i = 0; i < kinds.size(); i++) {

                ItemStack kind =
                        kinds.get(i);

                ItemStack single =
                        content.clone();

                single.setAmount(1);

                ItemStack kindSingle =
                        kind.clone();

                kindSingle.setAmount(1);

                if (kindSingle.isSimilar(single)) {
                    index = i;
                    break;
                }
            }

            if (index >= 0) {

                counts.set(
                        index,
                        counts.get(index) + content.getAmount()
                );

            } else {

                kinds.add(content.clone());
                counts.add(content.getAmount());
            }
        }

        lore.add("");

        lore.add(
                ChatColor.AQUA
                        + "📦 中身:"
        );

        int shown = 0;

        for (int i = 0; i < kinds.size(); i++) {

            if (shown >= 10) {

                lore.add(
                        ChatColor.GRAY
                                + "…他 "
                                + (kinds.size() - shown)
                                + " 種"
                );

                break;
            }

            ItemStack kind =
                    kinds.get(i);

            String name;

            if (kind.hasItemMeta()
                    && kind.getItemMeta() != null
                    && kind.getItemMeta().hasDisplayName()) {

                name = kind.getItemMeta().getDisplayName();

            } else {

                name = ChatColor.WHITE
                        + kind.getType().name();
            }

            lore.add(
                    ChatColor.GRAY
                            + "・ "
                            + name
                            + ChatColor.GRAY
                            + " × "
                            + ChatColor.WHITE
                            + counts.get(i)
            );

            shown++;
        }
    }

    /*
     * ==========================================================
     * 金額表示
     * ==========================================================
     */

    private String formatPrice(
            double price
    ) {

        if (price == Math.floor(price)) {

            return String.format(
                    "%,.0f",
                    price
            );
        }

        return String.format(
                "%,.2f",
                price
        );
    }
}