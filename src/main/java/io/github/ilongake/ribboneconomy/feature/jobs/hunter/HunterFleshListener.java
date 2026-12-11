package io.github.ilongake.ribboneconomy.feature.jobs.hunter;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 狩人の腐肉ドロップ倍増
 *
 * 狩人がゾンビ系を倒したとき、腐った肉のドロップが
 * レベルに応じて増える。
 * 倍率 = レベル ÷ 10（Lv.20で2倍、Lv.30で3倍、Lv.50で5倍）
 * Lv.20未満は等倍（変化なし）。
 */
public class HunterFleshListener implements Listener {

    private final JobManager jobs;

    // 腐った肉を落とすゾンビ系
    private static final Set<EntityType> ZOMBIE_TYPES = Set.of(
            EntityType.ZOMBIE,
            EntityType.ZOMBIE_VILLAGER,
            EntityType.HUSK,
            EntityType.DROWNED,
            EntityType.ZOMBIFIED_PIGLIN
    );

    public HunterFleshListener(JobManager jobs) {
        this.jobs = jobs;
    }

    /**
     * 腐肉の倍率（レベル ÷ 10、最低1）
     */
    public static int fleshMultiplier(int hunterLevel) {
        return Math.max(1, hunterLevel / 10);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {

        if (!ZOMBIE_TYPES.contains(event.getEntityType())) {
            return;
        }

        Player killer = event.getEntity().getKiller();

        if (killer == null) {
            return;
        }

        if (jobs.getJob(killer.getUniqueId()) != JobType.HUNTER) {
            return;
        }

        int level =
                jobs.getJobLevel(
                        killer.getUniqueId(),
                        JobType.HUNTER
                );

        int multiplier = fleshMultiplier(level);

        if (multiplier <= 1) {
            return;
        }

        List<ItemStack> drops = event.getDrops();
        List<ItemStack> extra = new ArrayList<>();

        for (ItemStack drop : drops) {

            if (drop.getType() != Material.ROTTEN_FLESH) {
                continue;
            }

            int total = drop.getAmount() * multiplier;

            // 最初のスタックは上限まで増やし、余りは別スタックで追加
            int first = Math.min(64, total);
            drop.setAmount(first);
            total -= first;

            while (total > 0) {
                int amount = Math.min(64, total);
                extra.add(new ItemStack(Material.ROTTEN_FLESH, amount));
                total -= amount;
            }
        }

        drops.addAll(extra);
    }
}
