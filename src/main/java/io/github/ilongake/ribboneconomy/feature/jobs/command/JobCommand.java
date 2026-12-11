package io.github.ilongake.ribboneconomy.feature.jobs.command;

import io.github.ilongake.ribboneconomy.feature.jobs.JobLevel;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import io.github.ilongake.ribboneconomy.feature.jobs.LumberjackSpeed;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerChestManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class JobCommand implements CommandExecutor {

    private final JobManager jobManager;

    public JobCommand(JobManager jobManager) {
        this.jobManager = jobManager;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        if (!(sender instanceof Player player)) {
            sender.sendMessage("このコマンドはプレイヤーのみ使用できます。");
            return true;
        }

        // /job
        if (args.length == 0) {

            JobType job = jobManager.getJob(
                    player.getUniqueId()
            );

            player.sendMessage(
                    "§6現在の職業: §e"
                            + job.getDisplayName()
                            + " §7Lv." + jobManager.getCurrentJobLevel(player.getUniqueId())
            );

            player.sendMessage(
                    "§7職業を変更するには"
            );

            player.sendMessage(
                    "§a/job miner §7/ §a/job farmer §7/ §a/job hunter §7/ §a/job lumberjack"
            );

            player.sendMessage(
                    "§a/job levels §7で全職業のレベルが見られます。"
            );

            player.sendMessage(
                    "§a/job farmerchest §7でファーマーチェストが入手できます（農家Lv"
                            + FarmerChestManager.CHEST_UNLOCK_LEVEL + "以上）。"
            );

            player.sendMessage(
                    "§c/job leave §7で職業を辞められます。"
            );

            return true;
        }

        String jobName = args[0].toLowerCase();

        switch (jobName) {

            case "miner":

                jobManager.setJob(
                        player.getUniqueId(),
                        JobType.MINER
                );

                player.sendMessage(
                        "§a職業を「採掘師」に変更しました！"
                );

                LumberjackSpeed.refresh(player, jobManager);

                break;

            case "farmer":

                jobManager.setJob(
                        player.getUniqueId(),
                        JobType.FARMER
                );

                player.sendMessage(
                        "§a職業を「農家」に変更しました！"
                );

                LumberjackSpeed.refresh(player, jobManager);

                break;

            case "hunter":

                jobManager.setJob(
                        player.getUniqueId(),
                        JobType.HUNTER
                );

                player.sendMessage(
                        "§a職業を「狩人」に変更しました！"
                );

                LumberjackSpeed.refresh(player, jobManager);

                break;

            case "lumberjack":

                jobManager.setJob(
                        player.getUniqueId(),
                        JobType.LUMBERJACK
                );

                player.sendMessage(
                        "§a職業を「木こり」に変更しました！"
                );

                LumberjackSpeed.refresh(player, jobManager);

                break;

            case "farmerchest":

                giveFarmerChest(player);

                break;

            case "levels":

                showLevels(player);

                break;

            case "leave":

                jobManager.leaveJob(
                        player.getUniqueId()
                );

                player.sendMessage(
                        "§c職業を辞めました。"
                );

                LumberjackSpeed.refresh(player, jobManager);

                break;

            default:

                player.sendMessage(
                        "§cその職業は存在しません。"
                );

                player.sendMessage(
                        "§7使用可能: miner / farmer / hunter / lumberjack / farmerchest / levels / leave"
                );

                break;
        }

        return true;
    }

    /**
     * /job farmerchest：ファーマーチェスト（専用アイテム）を入手する。
     * 条件：職業が農家（FARMER）かつ農家Lv20以上。
     */
    private void giveFarmerChest(Player player) {

        if (jobManager.getJob(player.getUniqueId()) != JobType.FARMER) {

            player.sendMessage(
                    "§cファーマーチェストは農家（ファーマー）専用です。"
            );

            return;
        }

        int level = jobManager.getJobLevel(
                player.getUniqueId(),
                JobType.FARMER
        );

        if (level < FarmerChestManager.CHEST_UNLOCK_LEVEL) {

            player.sendMessage(
                    "§cファーマーチェストは農家Lv"
                            + FarmerChestManager.CHEST_UNLOCK_LEVEL
                            + "以上で入手できます（現在Lv" + level + "）"
            );

            return;
        }

        java.util.HashMap<Integer, org.bukkit.inventory.ItemStack> leftover =
                player.getInventory().addItem(
                        FarmerChestManager.createChestItem()
                );

        for (org.bukkit.inventory.ItemStack stack : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), stack);
        }

        player.sendMessage(
                "§aファーマーチェストを入手しました！"
                        + "設置すると自動で登録され、寝て朝を迎えると中の作物が売れます。"
        );
    }

    /**
     * /job levels：全職業のレベルと進捗を一覧表示（目印: showLevels）。
     */
    private void showLevels(Player player) {

        JobType current = jobManager.getJob(player.getUniqueId());

        player.sendMessage("§6===== §e職業レベル一覧 §6=====");

        for (JobType type : JobType.values()) {

            if (type == JobType.NONE) {
                continue;
            }

            int level = jobManager.getJobLevel(player.getUniqueId(), type);
            long progress = jobManager.getJobProgress(player.getUniqueId(), type);

            StringBuilder line = new StringBuilder();
            line.append(type == current ? "§a▶ " : "§7・ ");
            line.append("§e").append(type.getDisplayName());
            line.append(" §7Lv.").append(level);

            if (level >= 50) {
                line.append(" §6MAX");
            } else {
                line.append(" §8(進捗 ").append(progress)
                        .append(" / 次のLvまで ").append(JobLevel.getRemaining(progress))
                        .append(")");
            }

            if (type == current) {
                line.append(" §a← 現在の職業");
            }

            player.sendMessage(line.toString());
        }
    }
}
