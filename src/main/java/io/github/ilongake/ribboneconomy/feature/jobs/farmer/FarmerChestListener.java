package io.github.ilongake.ribboneconomy.feature.jobs.farmer;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBedLeaveEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public class FarmerChestListener implements Listener {

    private final JavaPlugin plugin;
    private final FarmerChestManager manager;

    public FarmerChestListener(
            JavaPlugin plugin,
            FarmerChestManager manager
    ) {

        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * ==========================================================
     * 設置：専用アイテムなら登録（ダブルチェストは両半分）
     * ==========================================================
     */

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {

        ItemStack inHand = event.getItemInHand();

        if (!FarmerChestManager.isFarmerChestItem(inHand)) {
            return;
        }

        Player player = event.getPlayer();
        Block placed = event.getBlockPlaced();

        manager.register(placed.getLocation(), player.getUniqueId());

        player.sendMessage(
                "§aファーマーチェストとして登録しました。"
                        + "寝て朝を迎えると、中の作物が自動で売れます。"
        );

        /*
         * ダブルチェスト化した場合は、もう半分も同じ設置者で登録する。
         * 結合が確定する翌ティックに確認する。
         */
        Bukkit.getScheduler().runTask(plugin, () -> {

            if (!(placed.getState() instanceof Chest chest)) {
                return;
            }

            InventoryHolder holder = chest.getInventory().getHolder();

            if (holder instanceof DoubleChest doubleChest) {

                registerHalf(doubleChest.getLeftSide(), player.getUniqueId());
                registerHalf(doubleChest.getRightSide(), player.getUniqueId());
            }
        });
    }

    private void registerHalf(InventoryHolder side, UUID owner) {

        if (side instanceof Chest half) {

            Location location = half.getBlock().getLocation();

            // 既に登録済みの半分（他人の分を含む）は上書きしない
            if (!manager.isRegistered(location)) {
                manager.register(location, owner);
            }
        }
    }

    /*
     * ==========================================================
     * 破壊：登録解除し、専用アイテムとして戻す
     * ==========================================================
     */

    @EventHandler
    public void onBreak(BlockBreakEvent event) {

        Block block = event.getBlock();

        if (block.getType() != Material.CHEST) {
            return;
        }

        Location location = block.getLocation();

        if (!manager.isRegistered(location)) {
            return;
        }

        manager.unregister(location);

        event.getPlayer().sendMessage(
                "§7ファーマーチェストの登録を解除しました。"
        );

        if (event.isDropItems()
                && event.getPlayer().getGameMode() != GameMode.CREATIVE) {

            event.setDropItems(false);

            block.getWorld().dropItemNaturally(
                    location.clone().add(0.5, 0.5, 0.5),
                    FarmerChestManager.createChestItem()
            );
        }
    }

    /*
     * ==========================================================
     * 爆発：壊れた登録チェストは登録解除
     * ==========================================================
     */

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {

        for (Block block : event.blockList()) {

            if (block.getType() == Material.CHEST) {
                manager.unregister(block.getLocation());
            }
        }
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {

        for (Block block : event.blockList()) {

            if (block.getType() == Material.CHEST) {
                manager.unregister(block.getLocation());
            }
        }
    }

    /*
     * ==========================================================
     * オープン制限：開けるのは設置した本人だけ
     * （判定は登録済みの設置者UUID。ダブルチェスト両半分とも対象）
     * ==========================================================
     */

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Block block = event.getClickedBlock();

        if (block == null
                || block.getType() != Material.CHEST) {

            return;
        }

        UUID owner = manager.getOwner(block.getLocation());

        if (owner == null) {
            return;
        }

        Player player = event.getPlayer();

        if (!owner.equals(player.getUniqueId())) {

            event.setCancelled(true);

            player.sendMessage(
                    "§cこれは他のプレイヤーのファーマーチェストです。"
            );
        }
    }

    /**
     * 念のための二重ガード：
     * 通常チェストと結合したダブルチェストなど、
     * 未登録の半分から開かれるケースもここで止める。
     */
    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {

        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        InventoryHolder holder = event.getInventory().getHolder();

        if (holder instanceof DoubleChest doubleChest) {

            if (isOthersChest(doubleChest.getLeftSide(), player)
                    || isOthersChest(doubleChest.getRightSide(), player)) {

                event.setCancelled(true);
                sendDenyMessage(player);
            }

            return;
        }

        if (holder instanceof Chest chest
                && isOthersChest(chest, player)) {

            event.setCancelled(true);
            sendDenyMessage(player);
        }
    }

    private boolean isOthersChest(InventoryHolder side, Player player) {

        if (!(side instanceof Chest chest)) {
            return false;
        }

        UUID owner = manager.getOwner(chest.getBlock().getLocation());

        return owner != null && !owner.equals(player.getUniqueId());
    }

    private void sendDenyMessage(Player player) {

        player.sendMessage(
                "§cこれは他のプレイヤーのファーマーチェストです。"
        );
    }

    /*
     * ==========================================================
     * 就寝：朝を迎えたら自分のファーマーチェストを売却
     * ==========================================================
     */

    @EventHandler
    public void onBedLeave(PlayerBedLeaveEvent event) {

        Player player = event.getPlayer();

        /*
         * 夜が明けずにベッドを離れた場合は対象外。
         * 時刻が 0〜1000 にリセットされている場合のみ売却する。
         */
        long time = player.getWorld().getTime();

        if (time < 0 || time > 1000) {
            return;
        }

        manager.sellAllFor(player);
    }
}
