package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 特殊鉱石 → 特殊装備の変換（鍛造）
 *
 * 作業台（3×3）の真ん中に特殊鉱石を1個だけ置くと、
 * その素材の武器・装備を選ぶ画面が開く。
 * 1つ選ぶと鉱石1個と引き換えに装備が手に入る。
 * 選ばずに閉じると鉱石は手元に戻る。
 */
public class ForgeListener implements Listener {

    public static final String TITLE_PREFIX =
            ChatColor.DARK_PURPLE + "特殊鍛造";

    private final JavaPlugin plugin;
    private final SpecialOre specialOre;
    private final SpecialGear specialGear;

    // 変換中のプレイヤー → 鉱石の素材
    private final Map<UUID, SpecialOre.OreType> pending = new HashMap<>();

    // 変換中のプレイヤー → 選べる部位（表示順）
    private final Map<UUID, List<SpecialGear.Piece>> pendingPieces = new HashMap<>();

    public ForgeListener(
            JavaPlugin plugin,
            SpecialOre specialOre,
            SpecialGear specialGear
    ) {
        this.plugin = plugin;
        this.specialOre = specialOre;
        this.specialGear = specialGear;
    }

    // =========================
    // 作業台の真ん中チェック
    // =========================

    @EventHandler
    public void onClick(InventoryClickEvent event) {

        if (event.getWhoClicked() instanceof Player player) {
            scheduleCheck(player);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {

        if (event.getWhoClicked() instanceof Player player) {
            scheduleCheck(player);
        }
    }

    private void scheduleCheck(Player player) {

        if (pending.containsKey(player.getUniqueId())) {
            return;
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                checkCraftingGrid(player);
            }
        }.runTaskLater(plugin, 1L);
    }

    private void checkCraftingGrid(Player player) {

        if (!player.isOnline()
                || pending.containsKey(player.getUniqueId())) {
            return;
        }

        Inventory top = player.getOpenInventory().getTopInventory();

        if (!(top instanceof CraftingInventory crafting)) {
            return;
        }

        ItemStack[] matrix = crafting.getMatrix();

        // 作業台は3×3（プレイヤーの2×2には真ん中がない）
        if (matrix.length != 9) {
            return;
        }

        ItemStack center = matrix[4];

        if (!specialOre.isSpecialOre(center)) {
            return;
        }

        // 真ん中以外が埋まっていたら変換しない
        for (int i = 0; i < matrix.length; i++) {

            if (i == 4) {
                continue;
            }

            ItemStack item = matrix[i];

            if (item != null && !item.getType().isAir()) {
                return;
            }
        }

        SpecialOre.OreType type =
                specialOre.typeOf(center);

        if (type == null) {
            return;
        }

        // 鉱石を預かる（真ん中を空にする）
        ItemStack[] newMatrix = matrix.clone();
        newMatrix[4] = null;
        crafting.setMatrix(newMatrix);

        openForge(player, type);
    }

    // =========================
    // 選択画面
    // =========================

    private void openForge(
            Player player,
            SpecialOre.OreType type
    ) {

        List<SpecialGear.Piece> pieces = new ArrayList<>();

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        9,
                        TITLE_PREFIX + "：" + type.japanese()
                );

        int slot = 0;

        for (SpecialGear.Piece piece : SpecialGear.Piece.values()) {

            ItemStack gear =
                    specialGear.create(type, piece);

            if (gear == null) {
                continue;
            }

            inventory.setItem(slot, gear);
            pieces.add(piece);
            slot++;
        }

        pending.put(player.getUniqueId(), type);
        pendingPieces.put(player.getUniqueId(), pieces);

        player.openInventory(inventory);

        player.sendMessage(
                ChatColor.LIGHT_PURPLE
                        + type.japanese()
                        + "特殊鉱石を置いた。作りたい装備を選ぼう！"
        );
    }

    @EventHandler
    public void onForgeClick(InventoryClickEvent event) {

        if (!event.getView().getTitle().startsWith(TITLE_PREFIX)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        SpecialOre.OreType type =
                pending.get(player.getUniqueId());

        List<SpecialGear.Piece> pieces =
                pendingPieces.get(player.getUniqueId());

        if (type == null || pieces == null) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= pieces.size()) {
            return;
        }

        if (event.getCurrentItem() == null) {
            return;
        }

        SpecialGear.Piece piece = pieces.get(slot);

        ItemStack gear =
                specialGear.create(type, piece);

        if (gear == null) {
            return;
        }

        // 先に変換を確定させてから閉じる（閉じたときの返却と競合させない）
        pending.remove(player.getUniqueId());
        pendingPieces.remove(player.getUniqueId());

        player.closeInventory();

        player.getInventory()
                .addItem(gear)
                .values()
                .forEach(leftover ->
                        player.getWorld().dropItemNaturally(
                                player.getLocation(),
                                leftover
                        )
                );

        player.sendMessage(
                ChatColor.GREEN
                        + "特殊装備「"
                        + "特殊" + type.japanese() + "の" + piece.japanese()
                        + "」を作った！"
        );

        player.playSound(
                player.getLocation(),
                Sound.BLOCK_ANVIL_USE,
                1.0f,
                1.0f
        );
    }

    // =========================
    // 選ばずに閉じたら鉱石を返す
    // =========================

    @EventHandler
    public void onClose(InventoryCloseEvent event) {

        if (!event.getView().getTitle().startsWith(TITLE_PREFIX)) {
            return;
        }

        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        SpecialOre.OreType type =
                pending.remove(player.getUniqueId());

        pendingPieces.remove(player.getUniqueId());

        if (type == null) {
            return;
        }

        returnOre(player, type);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {

        Player player = event.getPlayer();

        SpecialOre.OreType type =
                pending.remove(player.getUniqueId());

        pendingPieces.remove(player.getUniqueId());

        if (type == null) {
            return;
        }

        // ログアウト時は足元に落として失くさないようにする
        player.getWorld().dropItemNaturally(
                player.getLocation(),
                specialOre.create(1, type)
        );
    }

    private void returnOre(
            Player player,
            SpecialOre.OreType type
    ) {

        player.getInventory()
                .addItem(specialOre.create(1, type))
                .values()
                .forEach(leftover ->
                        player.getWorld().dropItemNaturally(
                                player.getLocation(),
                                leftover
                        )
                );

        player.sendMessage(
                ChatColor.GRAY
                        + "特殊鉱石を手元に戻した。"
        );
    }
}
