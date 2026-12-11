package io.github.ilongake.ribboneconomy.feature.jobs.farmer;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * 特殊パンの変換と効果
 *
 * ・ファーマーが普通にパンを作ると、農家レベルに応じた
 *   レベルの特殊パンに置き換わる（Lv.10未満は通常のパンのまま）
 * ・特殊パンを食べると、パンのレベルに応じて
 *   満腹度と隠し満腹度にボーナスが付く（誰が食べてもOK）
 */
public class FarmerBreadListener implements Listener {

    private final JavaPlugin plugin;
    private final JobManager jobs;
    private final SpecialBread specialBread;

    public FarmerBreadListener(
            JavaPlugin plugin,
            JobManager jobs,
            SpecialBread specialBread
    ) {
        this.plugin = plugin;
        this.jobs = jobs;
        this.specialBread = specialBread;
    }

    // =========================
    // パン作り → 特殊パンに変換
    // =========================

    @EventHandler
    public void onCraft(CraftItemEvent event) {

        ItemStack result = event.getRecipe().getResult();

        if (result.getType() != Material.BREAD) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (jobs.getJob(player.getUniqueId()) != JobType.FARMER) {
            return;
        }

        int farmerLevel =
                jobs.getJobLevel(
                        player.getUniqueId(),
                        JobType.FARMER
                );

        int breadLevel =
                SpecialBread.breadLevel(farmerLevel);

        // Lv.10未満は通常のパンのまま
        if (breadLevel <= 0) {
            return;
        }

        event.getInventory().setResult(
                specialBread.create(
                        result.getAmount(),
                        breadLevel
                )
        );
    }

    // =========================
    // 食べたときの回復ボーナス
    // =========================

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent event) {

        ItemStack item = event.getItem();

        if (!specialBread.isSpecialBread(item)) {
            return;
        }

        int breadLevel =
                specialBread.getBreadLevel(item);

        Player player = event.getPlayer();

        int bonus =
                SpecialBread.foodBonus(breadLevel);

        // バニラの回復が適用された後にボーナスを足す（1tick後）
        new BukkitRunnable() {
            @Override
            public void run() {

                if (!player.isOnline()) {
                    return;
                }

                int food = Math.min(
                        20,
                        player.getFoodLevel() + bonus
                );

                player.setFoodLevel(food);

                float saturation = Math.min(
                        (float) food,
                        player.getSaturation() + bonus * 1.2f
                );

                player.setSaturation(saturation);
            }
        }.runTaskLater(plugin, 1L);
    }
}
