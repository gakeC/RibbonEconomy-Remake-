package io.github.ilongake.ribboneconomy.feature.gem;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PlacedBlockTracker;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 換金宝石のドロップと換金
 *
 * ドロップ（職業の作業中のみ）：
 * ・採掘師：鉱石を掘る 0.5%
 * ・木こり：原木を切る 0.3%
 * ・農家：育ちきった作物を収穫 0.3%
 * ・狩人：モンスターを倒す 1.0%
 * 自分で置いたブロックからは出ない。
 *
 * 換金：手に持って右クリックで、そのスタック分を全部お金に変える。
 */
public class CashGemListener implements Listener {

    private final JobManager jobs;
    private final EconomyService economy;
    private final PlacedBlockTracker placedBlocks;
    private final CashGem cashGem;

    private static final double MINER_CHANCE = 0.005;
    private static final double LUMBERJACK_CHANCE = 0.003;
    private static final double FARMER_CHANCE = 0.003;
    private static final double HUNTER_CHANCE = 0.010;

    private static final Set<Material> CROPS = Set.of(
            Material.WHEAT,
            Material.CARROTS,
            Material.POTATOES,
            Material.BEETROOTS,
            Material.NETHER_WART
    );

    public CashGemListener(
            JobManager jobs,
            EconomyService economy,
            PlacedBlockTracker placedBlocks,
            CashGem cashGem
    ) {
        this.jobs = jobs;
        this.economy = economy;
        this.placedBlocks = placedBlocks;
        this.cashGem = cashGem;
    }

    // =========================
    // ドロップ（ブロック）
    // =========================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {

        Player player = event.getPlayer();
        Block block = event.getBlock();
        Material type = block.getType();
        JobType job = jobs.getJob(player.getUniqueId());

        double chance;

        if (job == JobType.MINER
                && (type.name().endsWith("_ORE")
                || type == Material.ANCIENT_DEBRIS)) {

            chance = MINER_CHANCE;

        } else if (job == JobType.LUMBERJACK
                && (type.name().endsWith("_LOG")
                || type.name().endsWith("_WOOD")
                || type.name().endsWith("_STEM")
                || type.name().endsWith("_HYPHAE"))) {

            chance = LUMBERJACK_CHANCE;

        } else if (job == JobType.FARMER
                && CROPS.contains(type)
                && block.getBlockData() instanceof Ageable ageable
                && ageable.getAge() >= ageable.getMaximumAge()) {

            chance = FARMER_CHANCE;

        } else {
            return;
        }

        // 自分で置いたブロックからは出ない
        if (placedBlocks.isPlaced(block)) {
            return;
        }

        if (ThreadLocalRandom.current().nextDouble() >= chance) {
            return;
        }

        dropGem(player, block);
    }

    // =========================
    // ドロップ（狩人）
    // =========================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {

        if (!(event.getEntity() instanceof Monster)) {
            return;
        }

        Player killer = event.getEntity().getKiller();

        if (killer == null) {
            return;
        }

        if (jobs.getJob(killer.getUniqueId()) != JobType.HUNTER) {
            return;
        }

        if (ThreadLocalRandom.current().nextDouble() >= HUNTER_CHANCE) {
            return;
        }

        dropGem(
                killer,
                event.getEntity().getLocation().getBlock()
        );
    }

    private void dropGem(Player player, Block block) {

        CashGem.Tier tier = CashGem.rollTier();

        block.getWorld().dropItemNaturally(
                block.getLocation().add(0.5, 0.5, 0.5),
                cashGem.create(tier)
        );

        player.sendMessage(
                "§d換金宝石を見つけた！"
                        + "（価値 " + tier.value() + "円）"
        );

        player.playSound(
                player.getLocation(),
                Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                1.0f,
                1.2f
        );
    }

    // =========================
    // 右クリックで換金
    // =========================

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {

        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        ItemStack item = event.getItem();

        if (!cashGem.isCashGem(item)) {
            return;
        }

        event.setCancelled(true);

        Player player = event.getPlayer();

        int amount = item.getAmount();
        int total = cashGem.valueOf(item) * amount;

        item.setAmount(0);

        economy.deposit(player.getUniqueId(), total);

        player.sendMessage(
                "§a換金宝石 ×" + amount
                        + " を §6" + total + "円"
                        + " §aに換金しました！"
        );

        player.playSound(
                player.getLocation(),
                Sound.ENTITY_VILLAGER_YES,
                1.0f,
                1.0f
        );
    }
}
