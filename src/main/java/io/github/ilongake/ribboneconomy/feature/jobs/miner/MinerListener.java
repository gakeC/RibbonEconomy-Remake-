package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 精錬台まわりのリスナー。
 *
 * ・精錬台を右クリック → GUIを開く（採掘師Lv.20以上、GUIは1人1つ）
 * ・GUI内の操作：素材の配置、バフレベル選択、精錬の実行、完成品の受け取り
 * ・閉じたときに置きっぱなしのアイテムは持ち主に返す
 */
public class MinerListener implements Listener {

    private final MinerStation minerStation;
    private final JobManager jobs;
    private final JavaPlugin plugin;
    private final Smelter smelter;
    private final SpecialOre specialOre;
    private final int UNLOCK_LEVEL = 20;

    public MinerListener(MinerStation minerStation, JobManager jobs, JavaPlugin plugin, Smelter smelter, SpecialOre specialOre) {
        this.minerStation = minerStation;
        this.jobs = jobs;
        this.plugin = plugin;
        this.smelter = smelter;
        this.specialOre = specialOre;
    }

    // =========================
    // 精錬台を開く
    // =========================

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Block target = event.getClickedBlock();
        Player player = event.getPlayer();
        if (target == null) { return; }
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!minerStation.match(target.getLocation())) { return; }
        if (jobs.getJob(player.getUniqueId()) != JobType.MINER) { return; }
        if (jobs.getJobLevel(player.getUniqueId(), JobType.MINER) < UNLOCK_LEVEL) { return; }
        event.setCancelled(true);
        SmeltingStationGUI gui = new SmeltingStationGUI(plugin);
        player.openInventory(gui.getInventory());
    }

    // =========================
    // GUIのクリック
    // =========================

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory inv = event.getInventory();
        if (!(inv.getHolder() instanceof SmeltingStationGUI gui)) return;

        // シフトクリックで下のインベントリから一気に入れるのは防ぐ
        if (event.getClick() == ClickType.SHIFT_LEFT
                || event.getClick() == ClickType.SHIFT_RIGHT) {
            event.setCancelled(true);
            return;
        }

        // 下のインベントリ（自分の持ち物）側は自由
        if (event.getRawSlot() >= inv.getSize()) {
            return;
        }

        switch (event.getRawSlot()) {
            case SmeltingStationGUI.SLOT_ORE, SmeltingStationGUI.SLOT_AGENT -> {
                // 素材スロットだけ配置・取り出し自由
            }
            case SmeltingStationGUI.SLOT_BUFF_UP -> {
                event.setCancelled(true);
                gui.setBuffLevel(gui.getBuffLevel() + 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            }
            case SmeltingStationGUI.SLOT_BUFF_DOWN -> {
                event.setCancelled(true);
                gui.setBuffLevel(gui.getBuffLevel() - 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 0.8f);
            }
            case SmeltingStationGUI.SLOT_SMELT -> {
                event.setCancelled(true);
                handleSmelt(player, gui);
            }
            case SmeltingStationGUI.SLOT_OUTPUT -> {
                event.setCancelled(true);
                handleTakeOutput(player, gui);
            }
            default -> event.setCancelled(true);
        }
    }

    // ドラッグで素材スロット以外に広げるのを防ぐ
    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory inv = event.getInventory();
        if (!(inv.getHolder() instanceof SmeltingStationGUI)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < inv.getSize()
                    && rawSlot != SmeltingStationGUI.SLOT_ORE
                    && rawSlot != SmeltingStationGUI.SLOT_AGENT) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // 閉じたら置きっぱなしのアイテムを返す
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SmeltingStationGUI gui)) return;
        if (!(event.getPlayer() instanceof Player player)) return;

        returnItem(player, gui.getOreItem());
        returnItem(player, gui.getAgentItem());
        if (gui.hasOutput()) {
            returnItem(player, gui.getOutput());
        }
    }

    private void returnItem(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        player.getInventory().addItem(item).values()
                .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
    }

    // =========================
    // 精錬の実行
    // =========================

    private void handleSmelt(Player player, SmeltingStationGUI gui) {

        if (gui.hasOutput()) {
            player.sendMessage("§c先に完成品を受け取ってください。");
            return;
        }

        ItemStack oreItem = gui.getOreItem();
        if (oreItem == null || !smelter.isOreBlock(oreItem.getType())) {
            player.sendMessage("§c真ん中に鉱石ブロックを置いてください。");
            return;
        }

        int level = gui.getBuffLevel();

        ItemStack agentItem = gui.getAgentItem();
        int agentCount = 0;
        if (agentItem != null && smelter.isAgent(agentItem)) {
            agentCount = agentItem.getAmount();
        }
        if (agentCount < level) {
            player.sendMessage("§c研磨剤が足りません（バフレベル" + level + "には" + level + "個必要）。");
            return;
        }

        // 消費（種類は先に控えておく）
        org.bukkit.Material oreType = oreItem.getType();
        oreItem.setAmount(oreItem.getAmount() - 1);
        if (agentItem != null && level > 0) {
            agentItem.setAmount(agentItem.getAmount() - level);
        }

        // 精錬
        ItemStack result = smelter.smelt(oreType, level);
        gui.setOutput(result);

        if (specialOre.isSpecialOre(result)) {
            SpecialOre.OreType specialType = specialOre.typeOf(result);
            player.sendMessage("");
            player.sendMessage("§d§l" + (specialType == null ? "特殊鉱石" : specialType.japanese() + "特殊鉱石") + "が生まれた！！");
            player.sendMessage("§7作業台の真ん中に1個置くと、その素材の武器・装備が作れる。");
            player.sendMessage("");
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 1.0f, 1.0f);
        }
    }

    // =========================
    // 完成品の受け取り
    // =========================

    private void handleTakeOutput(Player player, SmeltingStationGUI gui) {
        if (!gui.hasOutput()) {
            return;
        }
        ItemStack output = gui.getOutput().clone();
        gui.clearOutput();
        returnItem(player, output);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.0f);
    }
}
