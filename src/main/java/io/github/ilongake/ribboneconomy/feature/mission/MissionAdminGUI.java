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

public class MissionAdminGUI {

    public static final String TITLE = "ミッション管理";

    private final MissionManager missionManager;

    public MissionAdminGUI(
            MissionManager missionManager
    ) {
        this.missionManager = missionManager;
    }

    /**
     * ミッション管理画面を開く
     *
     * 上段45枠にミッション一覧、下段に作成ボタンと閉じるボタンを配置する
     */
    public void open(
            Player player
    ) {
        // 管理者専用
        if (!player.isOp()) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを管理できるのは管理者のみです。"
            );
            return;
        }

        Inventory inventory =
                Bukkit.createInventory(
                        null,
                        54,
                        TITLE
                );

        int slot = 0;

        for (Mission mission : missionManager.getAllMissions()) {

            // 下段はボタン用に空ける
            if (slot >= 45) {
                break;
            }

            inventory.setItem(
                    slot,
                    createMissionItem(mission)
            );

            slot++;
        }

        // 作成ボタン
        inventory.setItem(
                45,
                createCreateItem(Mission.Type.MAIN)
        );
        inventory.setItem(
                46,
                createCreateItem(Mission.Type.DAILY)
        );
        inventory.setItem(
                47,
                createCreateItem(Mission.Type.WEEKLY)
        );
        inventory.setItem(
                48,
                createCreateItem(Mission.Type.EVENT)
        );

        // 閉じるボタン
        inventory.setItem(
                53,
                createCloseItem()
        );

        player.openInventory(inventory);
    }

    /**
     * 種類ごとのアイコン
     */
    private Material getTypeMaterial(
            Mission.Type type
    ) {
        switch (type) {
            case MAIN:
                return Material.NETHER_STAR;

            case DAILY:
                return Material.CLOCK;

            case WEEKLY:
                return Material.COMPASS;

            case EVENT:
            default:
                return Material.FIREWORK_ROCKET;
        }
    }

    /**
     * ミッション表示用アイテムを作成
     */
    private ItemStack createMissionItem(
            Mission mission
    ) {
        ItemStack item =
                new ItemStack(
                        getTypeMaterial(mission.getType())
                );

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
                    ChatColor.RED
                            + "クリックで削除"
            );

            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * ミッション作成ボタン用アイテムを作成
     *
     * タイトルや報酬はGUIでは入力できないため、
     * クリック時はListenerからコマンドの使用方法を表示する
     */
    private ItemStack createCreateItem(
            Mission.Type type
    ) {
        ItemStack item =
                new ItemStack(
                        getTypeMaterial(type)
                );

        ItemMeta meta =
                item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    ChatColor.GREEN
                            + type.toString()
                            + "ミッションを作成"
            );

            List<String> lore =
                    new ArrayList<>();

            lore.add(
                    ChatColor.GRAY
                            + "種類: "
                            + type
            );
            lore.add(
                    ChatColor.GRAY
                            + "使用方法: /mission create <タイトル> <報酬> "
                            + type
                            + " <内容>"
            );
            lore.add(
                    ChatColor.GREEN
                            + "クリックで使用方法を表示"
            );

            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * 閉じるボタン用アイテムを作成
     */
    private ItemStack createCloseItem() {
        ItemStack item =
                new ItemStack(Material.BARRIER);

        ItemMeta meta =
                item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    ChatColor.RED
                            + "閉じる"
            );

            meta.setLore(
                    List.of(
                            ChatColor.GREEN
                                    + "クリックで閉じる"
                    )
            );
            item.setItemMeta(meta);
        }

        return item;
    }
}