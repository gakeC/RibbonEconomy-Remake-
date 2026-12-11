package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import io.github.ilongake.ribboneconomy.feature.jobs.rewards.RewardManager;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Set;

/**
 * 採掘師の報酬・進捗処理。
 *
 * ・鉱石：お金＋進捗（jobsReward.yml の MINER 設定）
 * ・石系ブロック：進捗のみ（お金なし）
 * ・プレイヤーが設置したブロック：どちらも無効
 */
public class MinerRewardListener implements Listener {

    private final EconomyService economy;
    private final JobManager jobManager;
    private final PlacedBlockTracker placedBlocks;
    private final Map<Material, Double> miningRewards;

    // 石系ブロック（掘ると進捗だけが入る）
    private static final Set<Material> STONE_BLOCKS = Set.of(
            Material.STONE,
            Material.COBBLESTONE,
            Material.MOSSY_COBBLESTONE,
            Material.DEEPSLATE,
            Material.COBBLED_DEEPSLATE,
            Material.ANDESITE,
            Material.GRANITE,
            Material.DIORITE,
            Material.BASALT,
            Material.SMOOTH_BASALT,
            Material.TUFF,
            Material.CALCITE,
            Material.NETHERRACK,
            Material.END_STONE
    );

    // 石系ブロック1個あたりの進捗
    private static final long STONE_PROGRESS = 1;

    public MinerRewardListener(
            JobManager jobManager,
            RewardManager rewards,
            EconomyService economy,
            PlacedBlockTracker placedBlocks
    ) {
        this.economy = economy;
        this.jobManager = jobManager;
        this.placedBlocks = placedBlocks;
        this.miningRewards = rewards.getBreakReward(JobType.MINER);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent event) {

        Player player = event.getPlayer();

        if (jobManager.getJob(player.getUniqueId()) != JobType.MINER) {
            return;
        }

        Block block = event.getBlock();
        Material material = block.getType();

        // =========================
        // プレイヤーが設置したブロックは無効
        // （置いて掘り直す無限稼ぎ対策）
        // =========================

        if (placedBlocks.isPlaced(block)) {
            return;
        }

        Double rewardPerItem = miningRewards.get(material);

        if (rewardPerItem == null) {

            // 鉱石でなくても、石系なら進捗だけ入る
            handleStoneProgress(player, material);

            return;
        }

        handleOreReward(player, block, rewardPerItem);
    }

    /**
     * =========================
     * 鉱石の報酬処理（お金＋進捗）
     * =========================
     */
    private void handleOreReward(
            Player player,
            Block block,
            double rewardPerItem
    ) {

        ItemStack tool =
                player.getInventory()
                        .getItemInMainHand();

        // =========================
        // シルクタッチなら報酬なし
        // =========================

        if (tool.containsEnchantment(
                Enchantment.SILK_TOUCH
        )) {

            return;
        }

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

        economy.deposit(player.getUniqueId(), totalReward);

        int oldLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.MINER
                );

        jobManager.addJobProgress(
                player.getUniqueId(),
                JobType.MINER,
                dropAmount
        );

        int newLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.MINER
                );

        // =========================
        // 通知
        // =========================

        player.sendMessage(
                "§a採掘報酬: §e+"
                        + totalReward
                        + "円 §7("
                        + dropAmount
                        + "個)"
        );

        if (newLevel > oldLevel) {

            sendLevelUp(
                    player,
                    oldLevel,
                    newLevel
            );
        }
    }

    /**
     * =========================
     * 石系ブロックの進捗処理
     * （お金はなし、進捗のみ）
     * =========================
     */
    private void handleStoneProgress(
            Player player,
            Material material
    ) {

        if (!STONE_BLOCKS.contains(material)) {
            return;
        }

        int oldLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.MINER
                );

        jobManager.addJobProgress(
                player.getUniqueId(),
                JobType.MINER,
                STONE_PROGRESS
        );

        int newLevel =
                jobManager.getJobLevel(
                        player.getUniqueId(),
                        JobType.MINER
                );

        if (newLevel > oldLevel) {

            sendLevelUp(
                    player,
                    oldLevel,
                    newLevel
            );
        }
    }

    /**
     * =========================
     * レベルアップ通知
     * =========================
     */
    private void sendLevelUp(
            Player player,
            int oldLevel,
            int newLevel
    ) {

        player.sendMessage("");

        player.sendMessage(
                "§6§l職業レベルアップ！"
        );

        player.sendMessage(
                "§e採掘師 §fLv."
                        + oldLevel
                        + " §7→ §aLv."
                        + newLevel
        );

        player.sendMessage(
                "§7採掘師としての活動を続けて"
                        + "さらにレベルを上げよう！"
        );

        player.sendMessage("");
    }
}
