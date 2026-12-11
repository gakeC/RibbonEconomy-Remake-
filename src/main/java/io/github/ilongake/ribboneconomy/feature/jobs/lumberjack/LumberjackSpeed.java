package io.github.ilongake.ribboneconomy.feature.jobs;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 木こり特典：職業が木こりで斧を手に持っている間、
 * ブロック破壊速度 +10%（目印: lumberjack_speed）。
 * 適用条件の再判定は refresh()。職業変更直後は JobCommand からも呼ばれる。
 */
public class LumberjackSpeed implements Listener {

    private static final NamespacedKey KEY =
            new NamespacedKey("ribboneconomy", "lumberjack_speed");

    /** 速度ボーナス（+10%） */
    private static final double BONUS = 0.10;

    private final JavaPlugin plugin;
    private final JobManager jobManager;

    public LumberjackSpeed(JavaPlugin plugin, JobManager jobManager) {
        this.plugin = plugin;
        this.jobManager = jobManager;
    }

    /**
     * 現在の状態（職業・手持ち）を見て、速度ボーナスを付け直す。
     */
    public static void refresh(Player player, JobManager jobManager) {
        AttributeInstance attr = player.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (attr == null) {
            return;
        }

        // 既存の自前モディファイアを一旦外す
        for (AttributeModifier mod : List.copyOf(attr.getModifiers())) {
            if (mod.getKey().equals(KEY)) {
                attr.removeModifier(mod);
            }
        }

        boolean active = jobManager.getJob(player.getUniqueId()) == JobType.LUMBERJACK
                && player.getInventory().getItemInMainHand()
                .getType().name().endsWith("_AXE");

        if (active) {
            attr.addModifier(new AttributeModifier(
                    KEY, BONUS, AttributeModifier.Operation.ADD_SCALAR));
        }
    }

    /** 手持ちが実際に切り替わった直後（次tick）に判定し直す。 */
    private void refreshNextTick(Player player) {
        plugin.getServer().getScheduler().runTask(plugin,
                () -> refresh(player, jobManager));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshNextTick(event.getPlayer());
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        refreshNextTick(event.getPlayer());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        refreshNextTick(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        refreshNextTick(event.getPlayer());
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        refreshNextTick(event.getPlayer());
    }
}
