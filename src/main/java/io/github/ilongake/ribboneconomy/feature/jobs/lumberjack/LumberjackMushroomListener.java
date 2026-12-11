package io.github.ilongake.ribboneconomy.feature.jobs.lumberjack;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PlacedBlockTracker;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 特殊キノコのドロップ
 *
 * 木こりLv.30以上が原木系ブロックを壊すと確率でドロップ。
 * 確率はレベルが上がるほど高くなる（確定ドロップにはならない）。
 * 自分で置いた原木からは出ない（設置ブロック記録で判定）。
 */
public class LumberjackMushroomListener implements Listener {

    private final JobManager jobs;
    private final PlacedBlockTracker placedBlocks;
    private final SpecialMushroom specialMushroom;

    public LumberjackMushroomListener(
            JobManager jobs,
            PlacedBlockTracker placedBlocks,
            SpecialMushroom specialMushroom
    ) {
        this.jobs = jobs;
        this.placedBlocks = placedBlocks;
        this.specialMushroom = specialMushroom;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {

        Player player = event.getPlayer();
        Block block = event.getBlock();

        if (!isLog(block)) {
            return;
        }

        if (jobs.getJob(player.getUniqueId()) != JobType.LUMBERJACK) {
            return;
        }

        int level =
                jobs.getJobLevel(
                        player.getUniqueId(),
                        JobType.LUMBERJACK
                );

        double chance =
                SpecialMushroom.dropChance(level);

        if (chance <= 0.0) {
            return;
        }

        // 自分で置いた原木からは出ない
        if (placedBlocks.isPlaced(block)) {
            return;
        }

        if (ThreadLocalRandom.current().nextDouble() >= chance) {
            return;
        }

        block.getWorld().dropItemNaturally(
                block.getLocation().add(0.5, 0.5, 0.5),
                specialMushroom.create(1)
        );

        player.sendMessage(
                "§a特殊キノコを見つけた！"
        );
    }

    /**
     * 原木系ブロックかどうか
     * （原木・木・キノコの茎ブロック系）
     */
    private boolean isLog(Block block) {

        String name = block.getType().name();

        return name.endsWith("_LOG")
                || name.endsWith("_WOOD")
                || name.endsWith("_STEM")
                || name.endsWith("_HYPHAE");
    }
}
