package io.github.ilongake.ribboneconomy.feature.market;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

public class TradeCommand implements CommandExecutor {

    private final TradeManager tradeManager;
    private final TradeGUI tradeGUI;

    public TradeCommand(
            TradeManager tradeManager, TradeGUI tradeGUI
    ) {
        this.tradeManager = tradeManager;
        this.tradeGUI = tradeGUI;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        /*
         * ==========================================================
         * プレイヤー専用
         * ==========================================================
         */

        if (!(sender instanceof Player player)) {

            sender.sendMessage(
                    "このコマンドはプレイヤーのみ使用できます。"
            );

            return true;
        }

        /*
         * ==========================================================
         * /market
         * ==========================================================
         *
         * マーケットを見るだけなら
         * 全職業・全レベルで使用可能。
         */

        if (args.length == 0) {

            tradeGUI.openMainMenu(player);

            return true;
        }

        /*
         * ==========================================================
         * /market help
         * ==========================================================
         */

        if (args[0].equalsIgnoreCase("help")) {

            sendHelp(player);

            return true;
        }

        /*
         * ==========================================================
         * /market sell
         * ==========================================================
         *
         * 出品には全職業の合計レベル50以上が必要。
         */

        if (args[0].equalsIgnoreCase("sell")) {
            handleSell(
                    player,
                    args
            );

            return true;
        }

        /*
         * ==========================================================
         * 未知のコマンド
         * ==========================================================
         */

        player.sendMessage(
                ChatColor.RED
                        + "使用方法: /market"
        );

        player.sendMessage(
                ChatColor.GRAY
                        + "/market help"
                        + ChatColor.WHITE
                        + " でヘルプを確認できます。"
        );

        return true;
    }

    /*
     * ==========================================================
     * 出品処理
     * ==========================================================
     */

    private void handleSell(
            Player player,
            String[] args
    ) {

        /*
         * ======================================================
         * マーケット解放条件（全職業の合計レベル50以上）
         * ======================================================
         */
        if (!tradeManager.isUnlocked(
                player.getUniqueId()
        )) {

            player.sendMessage(
                    ChatColor.RED
                            + "マーケット出品は"
                            + "全職業の合計レベル50以上で"
                            + "解放されます（現在：合計"
                            + tradeManager.getTotalJobLevel(
                            player.getUniqueId()
                    )
                            + "）"
            );

            return;
        }

        /*
         * 腐った肉は固定価格で即出品
         * （個数・価格の入力なし、マーケットに並ぶ）
         */

        ItemStack handItem =
                player.getInventory()
                        .getItemInMainHand();

        /*
         * ショップ購入品は出品不可
         */
        if (tradeManager.isShopPurchased(handItem)) {

            player.sendMessage(
                    ChatColor.RED
                            + "ショップで買ったアイテムは"
                            + "マーケットに出品できません。"
            );

            return;
        }

        /*
         * シュルカーボックスの中身に出品禁止アイテムが
         * 入っていれば出品不可
         */
        if (handItem != null
                && TradeManager.isShulkerBox(handItem.getType())
                && TradeManager.containsUnlistableItem(handItem)) {

            player.sendMessage(
                    ChatColor.RED
                            + "出品できないアイテムが"
                            + "入っているため、"
                            + "このシュルカーボックスは"
                            + "出品できません。"
            );

            return;
        }

        if (handItem != null
                && handItem.getType() == Material.ROTTEN_FLESH) {

            TradeManager.Trade fleshTrade =
                    tradeManager.createTrade(
                            player.getUniqueId(),
                            new ItemStack(
                                    Material.ROTTEN_FLESH,
                                    TradeManager.FLESH_UNIT_AMOUNT
                            ),
                            TradeManager.FLESH_UNIT_PRICE
                    );

            if (fleshTrade == null) {

                player.sendMessage(
                        ChatColor.RED
                                + "腐った肉が"
                                + TradeManager.FLESH_UNIT_AMOUNT
                                + "個必要です。"
                );

                return;
            }

            player.sendMessage(
                    ChatColor.GREEN
                            + "腐った肉 "
                            + TradeManager.FLESH_UNIT_AMOUNT
                            + "個 を "
                            + (long) TradeManager.FLESH_UNIT_PRICE
                            + "円 で出品しました！"
            );

            return;
        }

        /*
         * /market sell <個数> <価格>
         */

        if (args.length != 3) {

            player.sendMessage(
                    ChatColor.RED
                            + "使用方法: /market sell <個数> <価格>"
            );

            player.sendMessage(
                    ChatColor.GRAY
                            + "例: /market sell 32 500"
            );

            return;
        }

        /*
         * ======================================================
         * 個数
         * ======================================================
         */

        int amount;

        try {

            amount =
                    Integer.parseInt(
                            args[1]
                    );

        } catch (NumberFormatException e) {

            player.sendMessage(
                    ChatColor.RED
                            + "個数には整数を指定してください。"
            );

            return;
        }

        if (amount <= 0) {

            player.sendMessage(
                    ChatColor.RED
                            + "個数は1以上にしてください。"
            );

            return;
        }

        if (amount > 64) {

            player.sendMessage(
                    ChatColor.RED
                            + "1回の出品は64個までです。"
            );

            return;
        }

        /*
         * ======================================================
         * 価格
         * ======================================================
         */

        double price;

        try {

            price =
                    Double.parseDouble(
                            args[2]
                    );

        } catch (NumberFormatException e) {

            player.sendMessage(
                    ChatColor.RED
                            + "価格には数字を指定してください。"
            );

            return;
        }

        if (Double.isNaN(price)
                || Double.isInfinite(price)
                || price <= 0) {

            player.sendMessage(
                    ChatColor.RED
                            + "価格は0より大きい数字にしてください。"
            );

            return;
        }

        /*
         * ======================================================
         * メインハンド
         * ======================================================
         */

        ItemStack held =
                player.getInventory()
                        .getItemInMainHand();

        if (held == null
                || held.getType().isAir()) {

            player.sendMessage(
                    ChatColor.RED
                            + "出品するアイテムを手に持ってください。"
            );

            return;
        }

        /*
         * ======================================================
         * 所持数確認
         * ======================================================
         */

        if (held.getAmount() < amount) {

            player.sendMessage(
                    ChatColor.RED
                            + "手に持っているアイテムが足りません。"
            );

            player.sendMessage(
                    ChatColor.GRAY
                            + "所持数: "
                            + held.getAmount()
                            + "個"
            );

            return;
        }

        /*
         * ======================================================
         * 出品用ItemStack
         * ======================================================
         */

        ItemStack tradeItem =
                held.clone();

        tradeItem.setAmount(
                amount
        );

        /*
         * ======================================================
         * 出品
         * ======================================================
         */

        TradeManager.Trade trade =
                tradeManager.createTrade(
                        player.getUniqueId(),
                        tradeItem,
                        price
                );

        /*
         * ======================================================
         * 失敗
         * ======================================================
         */

        if (trade == null) {

            player.sendMessage(
                    ChatColor.RED
                            + "出品に失敗しました。"
            );

            return;
        }

        /*
         * ======================================================
         * 成功
         * ======================================================
         */

        player.sendMessage("");

        player.sendMessage(
                ChatColor.GREEN
                        + "✔ 出品しました！"
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "商品: "
                        + ChatColor.WHITE
                        + tradeItem.getType().name()
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "個数: "
                        + ChatColor.WHITE
                        + amount
                        + "個"
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "価格: "
                        + ChatColor.WHITE
                        + formatPrice(price)
                        + "円"
        );

        player.sendMessage("");
    }

    /*
     * ==========================================================
     * ヘルプ
     * ==========================================================
     */

    private void sendHelp(
            Player player
    ) {

        player.sendMessage("");

        player.sendMessage(
                ChatColor.GOLD
                        + "========== マーケット =========="
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "/market"
                        + ChatColor.WHITE
                        + " - マーケットを開く"
        );

        player.sendMessage(
                ChatColor.GRAY
                        + "全職業・全レベルで閲覧できます。"
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "/market sell <個数> <価格>"
                        + ChatColor.WHITE
                        + " - アイテムを出品"
        );

        player.sendMessage(
                ChatColor.GRAY
                        + "※出品には全職業の合計レベル50以上が必要です。"
        );

        player.sendMessage(
                ChatColor.GRAY
                        + "例: /market sell 32 500"
        );

        player.sendMessage(
                ChatColor.YELLOW
                        + "/market help"
                        + ChatColor.WHITE
                        + " - ヘルプを表示"
        );

        player.sendMessage(
                ChatColor.GOLD
                        + "===================================="
        );

        player.sendMessage("");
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