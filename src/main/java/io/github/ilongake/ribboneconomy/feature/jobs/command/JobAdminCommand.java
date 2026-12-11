package io.github.ilongake.ribboneconomy.feature.jobs.command;

import io.github.ilongake.ribboneconomy.core.DataManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import io.github.ilongake.ribboneconomy.feature.gem.CashGem;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.SpecialBread;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.SpecialCharcoal;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.SpecialMushroom;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PolishingAgent;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.SpecialGear;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.SpecialOre;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class JobAdminCommand implements CommandExecutor {

    private final JobManager jobManager;
    private final DataManager dataManager;
    private final JavaPlugin plugin;

    public JobAdminCommand(
            JobManager jobManager,
            DataManager dataManager,
            JavaPlugin plugin
    ) {

        this.jobManager = jobManager;
        this.dataManager = dataManager;
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        // =========================
        // OPチェック
        // =========================

        if (!sender.isOp()) {

            sender.sendMessage(
                    ChatColor.RED
                            + "このコマンドはOP専用です。"
            );

            return true;
        }

        // =========================
        // 引数チェック
        // =========================

        if (args.length == 0) {

            sendUsage(sender);

            return true;
        }

        // =========================
        // level
        // =========================

        if (args[0].equalsIgnoreCase("level")) {

            handleLevel(
                    sender,
                    args
            );

            return true;
        }

        // =========================
        // give
        // =========================

        if (args[0].equalsIgnoreCase("give")) {

            handleGive(
                    sender,
                    args
            );

            return true;
        }

        // =========================
        // 不明なサブコマンド
        // =========================

        sender.sendMessage(
                ChatColor.RED
                        + "不明なサブコマンドです。"
        );

        sendUsage(sender);

        return true;
    }

    /**
     * レベル変更処理
     */
    private void handleLevel(
            CommandSender sender,
            String[] args
    ) {

        // /jobadmin level <player> <job> <level>

        if (args.length != 4) {

            sender.sendMessage(
                    ChatColor.RED
                            + "使い方: "
                            + "/jobadmin level "
                            + "<プレイヤー> "
                            + "<職業> "
                            + "<レベル>"
            );

            return;
        }

        String playerName =
                args[1];

        String jobName =
                args[2];

        int level;

        // =========================
        // レベルを数値に変換
        // =========================

        try {

            level =
                    Integer.parseInt(
                            args[3]
                    );

        } catch (NumberFormatException e) {

            sender.sendMessage(
                    ChatColor.RED
                            + "レベルは数字で指定してください。"
            );

            return;
        }

        // =========================
        // レベル範囲
        // =========================

        if (level < 1 || level > 50) {

            sender.sendMessage(
                    ChatColor.RED
                            + "レベルは1～50の範囲で指定してください。"
            );

            return;
        }

        // =========================
        // 職業変換
        // =========================

        JobType jobType;

        try {

            jobType =
                    JobType.valueOf(
                            jobName.toUpperCase()
                    );

        } catch (IllegalArgumentException e) {

            sender.sendMessage(
                    ChatColor.RED
                            + "存在しない職業です。"
            );

            sendJobList(sender);

            return;
        }

        // =========================
        // NONE禁止
        // =========================

        if (jobType == JobType.NONE) {

            sender.sendMessage(
                    ChatColor.RED
                            + "NONEを指定することはできません。"
            );

            return;
        }

        // =========================
        // プレイヤー取得
        // =========================

        OfflinePlayer target =
                Bukkit.getOfflinePlayer(
                        playerName
                );

        // =========================
        // データ存在確認
        // =========================

        if (!target.hasPlayedBefore()
                && !target.isOnline()) {

            sender.sendMessage(
                    ChatColor.RED
                            + "そのプレイヤーのデータが見つかりません。"
            );

            return;
        }

        // =========================
        // UUID
        // =========================

        var uuid =
                target.getUniqueId();

        // =========================
        // PlayerData存在確認
        // =========================

        if (dataManager.getPlayerData(uuid) == null) {

            sender.sendMessage(
                    ChatColor.RED
                            + "プレイヤーデータが見つかりません。"
            );

            return;
        }

        // =========================
        // 変更前レベル
        // =========================

        int oldLevel =
                jobManager.getJobLevel(
                        uuid,
                        jobType
                );

        // =========================
        // レベル変更
        // =========================

        boolean success =
                jobManager.setJobLevel(
                        uuid,
                        jobType,
                        level
                );

        if (!success) {

            sender.sendMessage(
                    ChatColor.RED
                            + "職業レベルの変更に失敗しました。"
            );

            return;
        }

        // =========================
        // 成功メッセージ
        // =========================

        sender.sendMessage("");

        sender.sendMessage(
                ChatColor.GOLD
                        + "===== 職業レベル変更 ====="
        );

        sender.sendMessage(
                ChatColor.YELLOW
                        + "プレイヤー: "
                        + ChatColor.WHITE
                        + target.getName()
        );

        sender.sendMessage(
                ChatColor.YELLOW
                        + "職業: "
                        + ChatColor.WHITE
                        + jobType.name()
        );

        sender.sendMessage(
                ChatColor.YELLOW
                        + "レベル: "
                        + ChatColor.RED
                        + oldLevel
                        + ChatColor.GRAY
                        + " → "
                        + ChatColor.GREEN
                        + level
        );

        sender.sendMessage("");

        // =========================
        // 対象プレイヤーにも通知
        // =========================

        if (target.isOnline()) {

            target.getPlayer().sendMessage("");

            target.getPlayer().sendMessage(
                    ChatColor.GOLD
                            + "§l職業レベルが変更されました！"
            );

            target.getPlayer().sendMessage(
                    ChatColor.YELLOW
                            + "職業: "
                            + ChatColor.WHITE
                            + jobType.name()
            );

            target.getPlayer().sendMessage(
                    ChatColor.YELLOW
                            + "レベル: "
                            + ChatColor.RED
                            + oldLevel
                            + ChatColor.GRAY
                            + " → "
                            + ChatColor.GREEN
                            + level
            );

            target.getPlayer().sendMessage("");
        }
    }

    /**
     * 特殊アイテム配布処理
     * /jobadmin give special <素材> [個数] [対象プレイヤー]
     * /jobadmin give bread|mushroom|agent|charcoal [個数] [対象プレイヤー]
     * /jobadmin give gem <small|medium|large> [個数] [対象プレイヤー]
     * /jobadmin give gear <素材> <部位> [個数] [対象プレイヤー]
     * 対象プレイヤーを省略すると実行者自身（コンソールからは省略不可）。
     */
    private void handleGive(
            CommandSender sender,
            String[] args
    ) {

        // "give" を除いた引数リスト
        List<String> a = new ArrayList<>(
                Arrays.asList(args).subList(1, args.length)
        );

        // 末尾がオンラインプレイヤー名なら対象プレイヤーとして取り出す
        Player target = null;

        if (a.size() >= 2) {

            String last = a.get(a.size() - 1);

            if (!isInteger(last)) {

                Player p = Bukkit.getPlayerExact(last);

                if (p != null) {
                    target = p;
                    a.remove(a.size() - 1);
                }
            }
        }

        if (target == null) {

            if (sender instanceof Player player) {
                target = player;
            } else {

                sender.sendMessage(
                        ChatColor.RED
                                + "コンソールからは、最後に対象プレイヤー名を指定してください。"
                );

                return;
            }
        }

        if (a.isEmpty()) {

            sendGiveUsage(sender);

            return;
        }

        String kind = a.get(0).toLowerCase();

        ItemStack item = null;
        String itemName = null;
        int count = 1;

        // ===== 特殊鉱石 =====
        if (kind.equals("special")) {

            if (a.size() < 2
                    || SpecialOre.OreType.fromId(a.get(1)) == null) {

                sendGiveUsage(sender);

                return;
            }

            count = parseCount(sender, a, 2);

            if (count < 0) {
                return;
            }

            SpecialOre.OreType oreType =
                    SpecialOre.OreType.fromId(a.get(1));

            item = new SpecialOre(plugin).create(count, oreType);
            itemName = oreType.japanese() + "特殊鉱石";

            // ===== 特殊パン・特殊キノコ・研磨剤・備長炭 =====
        } else if (kind.equals("bread")
                || kind.equals("mushroom")
                || kind.equals("agent")
                || kind.equals("charcoal")) {

            count = parseCount(sender, a, 1);

            if (count < 0) {
                return;
            }

            switch (kind) {

                case "bread" -> {
                    item = new SpecialBread(plugin).create(count);
                    itemName = "特殊パン";
                }

                case "mushroom" -> {
                    item = new SpecialMushroom(plugin).create(count);
                    itemName = "特殊キノコ";
                }

                case "agent" -> {
                    item = new PolishingAgent(plugin).create(count);
                    itemName = "研磨剤";
                }

                default -> {
                    item = new SpecialCharcoal(plugin).create(count);
                    itemName = "備長炭";
                }
            }

            // ===== 換金宝石 =====
        } else if (kind.equals("gem")) {

            if (a.size() < 2) {

                sendGiveUsage(sender);

                return;
            }

            CashGem.Tier tier = switch (a.get(1).toLowerCase()) {
                case "small" -> CashGem.Tier.SMALL;
                case "medium" -> CashGem.Tier.MEDIUM;
                case "large" -> CashGem.Tier.LARGE;
                default -> null;
            };

            if (tier == null) {

                sendGiveUsage(sender);

                return;
            }

            count = parseCount(sender, a, 2);

            if (count < 0) {
                return;
            }

            item = new CashGem(plugin).create(tier);
            item.setAmount(count);
            itemName = switch (tier) {
                case SMALL -> "小さな換金宝石";
                case MEDIUM -> "換金宝石";
                case LARGE -> "大きな換金宝石";
            };

            // ===== 特殊装備 =====
        } else if (kind.equals("gear")) {

            if (a.size() < 3
                    || SpecialOre.OreType.fromId(a.get(1)) == null) {

                sendGiveUsage(sender);

                return;
            }

            SpecialGear.Piece piece;

            try {
                piece = SpecialGear.Piece.valueOf(
                        a.get(2).toUpperCase()
                );
            } catch (IllegalArgumentException e) {

                sendGiveUsage(sender);

                return;
            }

            count = parseCount(sender, a, 3);

            if (count < 0) {
                return;
            }

            SpecialOre.OreType oreType =
                    SpecialOre.OreType.fromId(a.get(1));

            SpecialGear gear = new SpecialGear(plugin);

            // 装備は重ならないので1個ずつ作って渡す
            for (int i = 0; i < count; i++) {

                ItemStack gearItem = gear.create(oreType, piece);

                if (gearItem == null) {

                    sender.sendMessage(
                            ChatColor.RED
                                    + "その組み合わせの装備は作れません。"
                    );

                    return;
                }

                giveItem(target, gearItem);
            }

            itemName = "特殊" + oreType.japanese()
                    + "の" + piece.japanese();
            item = null;

        } else {

            sendGiveUsage(sender);

            return;
        }

        if (item != null) {
            giveItem(target, item);
        }

        sender.sendMessage(
                ChatColor.GREEN
                        + itemName
                        + " ×" + count
                        + " を " + target.getName() + " に渡しました。"
        );

        if (!target.equals(sender)) {

            target.sendMessage(
                    ChatColor.GREEN
                            + itemName
                            + " ×" + count
                            + " を受け取りました。"
            );
        }
    }

    /**
     * 個数を取り出す（なければ1、エラーなら-1）
     * index: 個数が書かれている位置
     */
    private int parseCount(
            CommandSender sender,
            List<String> a,
            int index
    ) {

        if (a.size() <= index) {
            return 1;
        }

        int count;

        try {
            count = Integer.parseInt(a.get(index));
        } catch (NumberFormatException e) {

            sender.sendMessage(
                    ChatColor.RED
                            + "個数は数字で指定してください。"
            );

            return -1;
        }

        if (count < 1 || count > 64) {

            sender.sendMessage(
                    ChatColor.RED
                            + "個数は1～64の範囲で指定してください。"
            );

            return -1;
        }

        return count;
    }

    private boolean isInteger(String s) {

        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * アイテムを渡す（入りきらない分は足元にドロップ）
     */
    private void giveItem(Player target, ItemStack item) {

        target.getInventory()
                .addItem(item)
                .values()
                .forEach(leftover ->
                        target.getWorld().dropItemNaturally(
                                target.getLocation(),
                                leftover
                        )
                );
    }

    private void sendGiveUsage(CommandSender sender) {

        sender.sendMessage(
                ChatColor.RED
                        + "使い方: /jobadmin give <種類> ... [個数] [対象プレイヤー]"
        );

        sender.sendMessage(
                ChatColor.GRAY
                        + "special <iron|gold|copper|diamond|netherite> / bread / mushroom / agent（研磨剤） / charcoal（備長炭） / gem <small|medium|large> / gear <素材> <sword|axe|pickaxe|shovel|hoe|helmet|chestplate|leggings|boots>"
        );
    }

    /**
     * 使用方法
     */
    private void sendUsage(
            CommandSender sender
    ) {

        sender.sendMessage("");

        sender.sendMessage(
                ChatColor.GOLD
                        + "===== JobAdmin ====="
        );

        sender.sendMessage(
                ChatColor.YELLOW
                        + "/jobadmin level "
                        + "<プレイヤー> "
                        + "<職業> "
                        + "<レベル>"
        );

        sender.sendMessage(
                ChatColor.YELLOW
                        + "/jobadmin give <special|bread|mushroom|agent|charcoal|gem|gear> ... [個数] [対象プレイヤー]"
        );

        sender.sendMessage("");

        sendJobList(sender);
    }

    /**
     * 職業一覧
     */
    private void sendJobList(
            CommandSender sender
    ) {

        sender.sendMessage(
                ChatColor.GRAY
                        + "職業:"
        );

        sender.sendMessage(
                ChatColor.WHITE
                        + "FARMER"
        );

        sender.sendMessage(
                ChatColor.WHITE
                        + "MINER"
        );

        sender.sendMessage(
                ChatColor.WHITE
                        + "HUNTER"
        );

        sender.sendMessage(
                ChatColor.WHITE
                        + "LUMBERJACK"
        );
    }
}