package io.github.ilongake.ribboneconomy.feature.mission;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class MissionGUI {

    public static final String TITLE = "ミッション一覧";

    private final MissionManager missionManager;

    public MissionGUI(
            MissionManager missionManager
    ) {
        this.missionManager = missionManager;
    }

    /**
     * ミッション一覧を開く
     */
    public void open(
            Player player
    ) {
        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        54,
                        TITLE
                );

        for (Mission mission : missionManager.getAllMissions()) {

            // 54枠を超えたら追加しない
            if (inventory.firstEmpty() == -1) {
                break;
            }

            inventory.addItem(
                    createMissionItem(player, mission)
            );
        }

        player.openInventory(inventory);
    }

    /**
     * ミッション表示用アイテムを作成
     */
    private ItemStack createMissionItem(
            Player player,
            Mission mission
    ) {
        PlayerMissionProgress progress =
                missionManager.getProgress(
                        player.getUniqueId(),
                        mission.getId()
                );

        boolean canAccept =
                missionManager.canAccept(
                        player.getUniqueId(),
                        mission
                );

        Material material;
        String status;

        if (progress == null) {
            material = Material.BOOK;
            status = "受注可能";
        } else {
            switch (progress.getStatus()) {
                case ACCEPTED:
                    material = Material.COMPASS;
                    status = "受注中";
                    break;

                case COMPLETED:
                    material = Material.WRITABLE_BOOK;
                    status = "報酬受取可能";
                    break;

                case CLAIMED:
                default:
                    if (canAccept) {
                        material = Material.BOOK;
                        status = "受注可能";
                    } else {
                        material = Material.BARRIER;
                        status = "完了済み";
                    }
                    break;
            }
        }

        ItemStack item =
                new ItemStack(material);

        ItemMeta meta =
                item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    ChatColor.YELLOW
                            + mission.getTitle()
            );

            List<String> lore =
                    new ArrayList<>();

            lore.add(
                    ChatColor.GRAY
                            + "ID: "
                            + mission.getId()
            );
            lore.add(
                    ChatColor.GRAY
                            + "種類: "
                            + mission.getType()
            );
            lore.add(
                    ChatColor.GRAY
                            + "報酬: "
                            + mission.getReward()
                            + "円"
            );
            lore.add(
                    ChatColor.GRAY
                            + "内容: "
                            + mission.getDescription()
            );
            lore.add(
                    ChatColor.GRAY
                            + "状態: "
                            + status
            );

            if (progress != null) {
                lore.add(
                        ChatColor.GRAY
                                + "完了回数: "
                                + progress.getCompletionCount()
                );
            }

            if (canAccept) {
                lore.add(
                        ChatColor.GREEN
                                + "クリックで受注"
                );
            }

            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }
}