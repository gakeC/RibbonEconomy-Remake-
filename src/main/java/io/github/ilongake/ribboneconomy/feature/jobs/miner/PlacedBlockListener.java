package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

/**
 * 設置ブロックの記録係。
 *
 * 判定は MinerRewardListener 側で行い、
 * ここは記録の追加と後片付けだけをする。
 */
public class PlacedBlockListener implements Listener {

    private final PlacedBlockTracker tracker;

    public PlacedBlockListener(PlacedBlockTracker tracker) {
        this.tracker = tracker;
    }

    // 置いたブロックを記録
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        tracker.mark(event.getBlock());
    }

    // 掘られたら記録を消す（報酬判定より後に実行される）
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        tracker.unmark(event.getBlock());
    }
}
