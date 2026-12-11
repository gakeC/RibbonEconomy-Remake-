package io.github.ilongake.ribboneconomy.feature.jobs.rewards;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

public class RewardListener implements Listener {
    private final EconomyService economy;
    private final RewardManager rewards;
    private final JobManager jobManager;
    private final Map<Material, Double> farmingRewards;
    private final Map<Material, Double> lumberjackRewards;
    private final Map<EntityType, Double> hunterRewards;


    public RewardListener(
            JobManager jobManager,
            RewardManager rewards,
            EconomyService economy
    ) {
        this.economy = economy;
        this.rewards = rewards;
        this.jobManager = jobManager;
        // 農家の報酬
        this.farmingRewards = rewards.getBreakReward(JobType.FARMER);
        // 木こりの報酬
        this.lumberjackRewards = rewards.getBreakReward(JobType.LUMBERJACK);
        this.hunterRewards = rewards.getKillReward(JobType.HUNTER);
    }

    @EventHandler(
            priority = EventPriority.HIGHEST
    )
    public void onBlockBreak(
            BlockBreakEvent event
    ) {

        Player player =
                event.getPlayer();

        // =========================
        // プレイヤーデータ取得
        // =========================

        JobType job = jobManager.getJob(player.getUniqueId());

        if (job == null) {
            return;
        }

        // =========================
        // 壊したブロック
        // =========================

        Block block =
                event.getBlock();

        Material material =
                block.getType();

        // =========================
        // 農家
        // =========================

        if (job
                == JobType.FARMER) {

            handleFarming(
                    player,
                    block,
                    material
            );

            return;
        }

        // =========================
        // 木こり
        // =========================

        if (job
                == JobType.LUMBERJACK) {

            handleLumberjack(
                    player,
                    block,
                    material
            );
        }
    }

    @EventHandler(
            priority = EventPriority.HIGHEST
    )
    public void onKillEnemy(EntityDeathEvent event){
        Player player = event.getEntity().getKiller();
        // プレイヤーが倒していなければ終了
        if (player == null) {
            return;
        }
        JobType job = jobManager.getJob(player.getUniqueId());
        // ハンター職か確認
        if (job != JobType.HUNTER) {
            return;
        }
        EntityType entityType = event.getEntity().getType();
        handleHunter(player,entityType);
    }

    /**
     * =========================
     * 農家の処理
     * =========================
     */
    private void handleFarming(
            Player player,
            Block block,
            Material material
    ) {

        Double rewardPerItem =
                farmingRewards.get(material);

        if (rewardPerItem == null) {
            return;
        }

        // =========================
        // 成長状態を確認
        // =========================

        if (block.getBlockData()
                instanceof Ageable ageable) {

            if (ageable.getAge()
                    < ageable.getMaximumAge()) {

                return;
            }
        }

        // =========================
        // 使用しているツール
        // =========================

        ItemStack tool =
                player.getInventory()
                        .getItemInMainHand();

        // =========================
        // 実際のドロップ数を取得
        // =========================

        int dropAmount = 0;

        for (ItemStack drop :
                block.getDrops(
                        tool,
                        player
                )) {

            dropAmount +=
                    drop.getAmount();
        }

        if (dropAmount <= 0) {
            return;
        }

        // =========================
        // 報酬計算
        // =========================

        double totalReward =
                rewardPerItem
                        * dropAmount;

        // =========================
        // 農民の活動数を追加
        //
        // 実際に収穫した個数を
        // そのままカウントする
        // =========================

        int oldLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.FARMER
                );

        jobManager.addJobProgress(
                player.getUniqueId(),
                JobType.FARMER,
                dropAmount
        );

        int newLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.FARMER
                );

        // =========================
        // お金を追加
        // =========================

        economy.deposit(player.getUniqueId(),totalReward);

        // =========================
        // レベルアップ通知
        // =========================

        if (newLevel > oldLevel) {

            player.sendMessage("");

            player.sendMessage(
                    "§6§l職業レベルアップ！"
            );

            player.sendMessage(
                    "§e農家 §fLv."
                            + oldLevel
                            + " §7→ §aLv."
                            + newLevel
            );

            player.sendMessage(
                    "§7農民としての活動を続けて"
                            + "さらにレベルを上げよう！"
            );

            player.sendMessage("");
        }

        // =========================
        // 報酬通知
        // =========================

        player.sendMessage(
                "§a農家報酬: §e+"
                        + totalReward
                        + "円 §7("
                        + dropAmount
                        + "個)"
        );
    }

    /**
     * =========================
     * 木こりの処理
     * =========================
     */
    private void handleLumberjack(
            Player player,
            Block block,
            Material material
    ) {

        // =========================
        // 報酬設定がないブロックは無視
        // =========================

        Double rewardPerItem =
                lumberjackRewards.get(material);

        if (rewardPerItem == null) {
            return;
        }

        // =========================
        // 使用しているツール
        // =========================

        ItemStack tool =
                player.getInventory()
                        .getItemInMainHand();

        // =========================
        // 実際のドロップ数を取得
        // =========================

        int dropAmount = 0;

        for (ItemStack drop :
                block.getDrops(
                        tool,
                        player
                )) {

            dropAmount +=
                    drop.getAmount();
        }

        // =========================
        // ドロップがない場合
        // =========================

        if (dropAmount <= 0) {
            return;
        }

        // =========================
        // 報酬計算
        // =========================

        double totalReward =
                rewardPerItem
                        * dropAmount;

        // =========================
        // お金を追加
        // =========================

        economy.deposit(player.getUniqueId(),totalReward);

        // =========================
        // 進捗（レベル）
        // =========================

        int oldLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.LUMBERJACK
                );

        jobManager.addJobProgress(
                player.getUniqueId(),
                JobType.LUMBERJACK,
                dropAmount
        );

        int newLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.LUMBERJACK
                );

        // =========================
        // 通知
        // =========================

        player.sendMessage(
                "§a木こり報酬: §e+"
                        + totalReward
                        + "円 §7("
                        + dropAmount
                        + "個)"
        );

        // =========================
        // レベルアップ通知
        // =========================

        if (newLevel > oldLevel) {

            player.sendMessage("");

            player.sendMessage(
                    "§6§l職業レベルアップ！"
            );

            player.sendMessage(
                    "§e木こり §fLv."
                            + oldLevel
                            + " §7→ §aLv."
                            + newLevel
            );

            player.sendMessage(
                    "§7木こりとしての活動を続けて"
                            + "さらにレベルを上げよう！"
            );

            player.sendMessage("");
        }
    }

    private void handleHunter(Player killer,EntityType target){
        Double reward = hunterRewards.get(target);

        // 報酬設定がないモブは無視
        if (reward == null) {
            return;
        }

        economy.deposit(killer,reward);

        // =========================
        // 進捗（レベル）：1キルで+1
        // =========================

        int oldLevel =
                jobManager.getJobLevel(
                        killer.getUniqueId(),
                        JobType.HUNTER
                );

        jobManager.addJobProgress(
                killer.getUniqueId(),
                JobType.HUNTER,
                1
        );

        int newLevel =
                jobManager.getJobLevel(
                        killer.getUniqueId(),
                        JobType.HUNTER
                );

        // メッセージ表示
        killer.sendMessage(
                "§a[ハンター] §f"
                        + getMobName(target)
                        + "を倒した！ §6+"
                        + reward
                        + "円"
        );

        // =========================
        // レベルアップ通知
        // =========================

        if (newLevel > oldLevel) {

            killer.sendMessage("");

            killer.sendMessage(
                    "§6§l職業レベルアップ！"
            );

            killer.sendMessage(
                    "§e狩人 §fLv."
                            + oldLevel
                            + " §7→ §aLv."
                            + newLevel
            );

            killer.sendMessage(
                    "§7狩人としての活動を続けて"
                            + "さらにレベルを上げよう！"
            );

            killer.sendMessage("");
        }
    }

    /**
     * Mobの表示名を取得
     */
    private String getMobName(EntityType entityType) {

        switch (entityType) {

            case ZOMBIE:
                return "ゾンビ";

            case SKELETON:
                return "スケルトン";

            case CREEPER:
                return "クリーパー";

            case SPIDER:
                return "クモ";

            case ENDERMAN:
                return "エンダーマン";

            case BLAZE:
                return "ブレイズ";

            case WITHER_SKELETON:
                return "ウィザースケルトン";

            case ENDER_DRAGON:
                return "エンダードラゴン";

            default:
                return "Mob";
        }
    }
}