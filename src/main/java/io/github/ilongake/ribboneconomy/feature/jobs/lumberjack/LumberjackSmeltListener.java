package io.github.ilongake.ribboneconomy.feature.jobs.lumberjack;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockState;
import org.bukkit.block.Furnace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * 木こりが原木を焼くと、木炭が特殊石炭「備長炭」になる仕組み。
 *
 * かまどを開けた人を「焼いている人」として、かまど自体に記録する。
 * 精錬の瞬間にその人の職業を見て、木こりなら結果を備長炭に差し替える。
 *
 * ・ホッパーで自動化した場合は記録がないので、通常の木炭になる
 * ・焼いている人がオフラインの場合は判定できないため、通常の木炭になる
 */
public class LumberjackSmeltListener implements Listener {

    private final JobManager jobs;
    private final SpecialCharcoal specialCharcoal;
    private final NamespacedKey operatorKey;

    // 備長炭が作れるようになるレベル（プレイヤー間売買の解放と同時）
    private static final int UNLOCK_LEVEL = 20;

    public LumberjackSmeltListener(JavaPlugin plugin, JobManager jobs, SpecialCharcoal specialCharcoal) {
        this.jobs = jobs;
        this.specialCharcoal = specialCharcoal;
        this.operatorKey = new NamespacedKey(plugin, "furnace_operator");
    }

    // かまどを開けた人を記録
    @EventHandler
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getInventory().getHolder() instanceof Furnace furnace)) {
            return;
        }
        furnace.getPersistentDataContainer().set(
                operatorKey,
                PersistentDataType.STRING,
                event.getPlayer().getUniqueId().toString()
        );
        furnace.update();
    }

    // 精錬時：焼いている人が木こりなら、木炭を備長炭に差し替え
    @EventHandler
    public void onSmelt(FurnaceSmeltEvent event) {
        if (event.getResult().getType() != Material.CHARCOAL) {
            return;
        }

        BlockState state = event.getBlock().getState();
        if (!(state instanceof Furnace furnace)) {
            return;
        }

        String operator = furnace.getPersistentDataContainer()
                .get(operatorKey, PersistentDataType.STRING);
        if (operator == null) {
            return;
        }

        UUID uuid;
        try {
            uuid = UUID.fromString(operator);
        } catch (IllegalArgumentException e) {
            return;
        }

        if (jobs.getJob(uuid) != JobType.LUMBERJACK) {
            return;
        }

        // 備長炭を作れるのは木こりLv.20以上
        if (jobs.getJobLevel(uuid, JobType.LUMBERJACK) < UNLOCK_LEVEL) {
            return;
        }

        ItemStack result = event.getResult();
        event.setResult(specialCharcoal.create(result.getAmount()));
    }
}
