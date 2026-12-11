package io.github.ilongake.ribboneconomy.feature.mission;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

public class MissionListener implements Listener {

    private final MissionManager missionManager;

    public MissionListener(
            MissionManager missionManager
    ) {
        this.missionManager = missionManager;
    }

    /**
     * 討伐ミッションの自動判定
     *
     * プレイヤーが倒したモブを数えて、
     * 目標に届いたミッションを完了にする。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(
            EntityDeathEvent event
    ) {
        Player killer = event.getEntity().getKiller();

        if (killer == null) {
            return;
        }

        List<Mission> completed =
                missionManager.addKillProgress(
                        killer.getUniqueId(),
                        event.getEntity().getType()
                );

        for (Mission mission : completed) {

            killer.sendMessage(
                    ChatColor.GOLD
                            + "ミッション完了！「"
                            + mission.getTitle()
                            + "」"
            );

            killer.sendMessage(
                    ChatColor.YELLOW
                            + "/mission claim "
                            + mission.getId()
                            + " で報酬を受け取れます。"
            );

            killer.playSound(
                    killer.getLocation(),
                    Sound.ENTITY_PLAYER_LEVELUP,
                    1.0f,
                    1.0f
            );
        }
    }

    @EventHandler
    public void onInventoryClick(
            InventoryClickEvent event
    ) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        String title = event.getView().getTitle();

        if (title.equals(MissionGUI.TITLE)) {
            handleMissionGUI(event, player);
        } else if (title.equals(MissionAdminGUI.TITLE)) {
            handleMissionAdminGUI(event, player);
        }
    }

    /**
     * プレイヤー用GUIのクリック処理
     *
     * 受注可能なら受注、COMPLETEDなら報酬受取
     */
    private void handleMissionGUI(
            InventoryClickEvent event,
            Player player
    ) {
        event.setCancelled(true);

        // 上段のGUI以外をクリックした場合は無視
        if (event.getClickedInventory() == null
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        int slot = event.getSlot();

        List<Mission> missions =
                missionManager.getAllMissions();

        if (slot < 0 || slot >= missions.size()) {
            return;
        }

        Mission mission = missions.get(slot);

        PlayerMissionProgress progress =
                missionManager.getProgress(
                        player.getUniqueId(),
                        mission.getId()
                );

        // 受注
        if (missionManager.canAccept(
                player.getUniqueId(),
                mission
        )) {
            if (missionManager.acceptMission(
                    player.getUniqueId(),
                    mission.getId()
            )) {
                player.sendMessage(
                        ChatColor.GREEN
                                + "ミッションを受注しました！"
                );
                new MissionGUI(missionManager).open(player);
            } else {
                player.sendMessage(
                        ChatColor.RED
                                + "ミッションを受注できませんでした。"
                );
            }
            return;
        }

        // 報酬受取
        if (progress != null
                && progress.getStatus()
                == PlayerMissionProgress.Status.COMPLETED) {
            if (missionManager.claimMission(
                    player.getUniqueId(),
                    mission.getId()
            )) {
                player.sendMessage(
                        ChatColor.GREEN
                                + "報酬を受け取りました！ "
                                + mission.getReward()
                                + "円"
                );
                new MissionGUI(missionManager).open(player);
            } else {
                player.sendMessage(
                        ChatColor.RED
                                + "報酬を受け取れませんでした。"
                );
            }
            return;
        }

        // 受注中
        if (progress != null
                && progress.getStatus()
                == PlayerMissionProgress.Status.ACCEPTED) {

            if (mission.hasObjective()) {

                player.sendMessage(
                        ChatColor.YELLOW
                                + "受注中です。進捗: "
                                + progress.getCount()
                                + " / "
                                + mission.getTargetCount()
                                + "（自動で数えられます）"
                );

            } else {

                player.sendMessage(
                        ChatColor.YELLOW
                                + "受注中のミッションです。完了したら "
                                + "/mission complete "
                                + mission.getId()
                                + " で報告してください。"
                );
            }
            return;
        }

        player.sendMessage(
                ChatColor.YELLOW
                        + "このミッションは完了済みです。"
        );
    }

    /**
     * 管理者用GUIのクリック処理
     *
     * ミッションは削除、作成ボタンは使用方法を表示、53番は閉じる
     */
    private void handleMissionAdminGUI(
            InventoryClickEvent event,
            Player player
    ) {
        event.setCancelled(true);

        // 上段のGUI以外をクリックした場合は無視
        if (event.getClickedInventory() == null
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        // 管理者専用
        if (!player.isOp()) {
            player.closeInventory();
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを管理できるのは管理者のみです。"
            );
            return;
        }

        int slot = event.getSlot();

        // 閉じるボタン
        if (slot == 53) {
            player.closeInventory();
            return;
        }

        // 作成ボタン
        if (slot >= 45 && slot <= 48) {
            Mission.Type type;

            switch (slot) {
                case 45:
                    type = Mission.Type.MAIN;
                    break;

                case 46:
                    type = Mission.Type.DAILY;
                    break;

                case 47:
                    type = Mission.Type.WEEKLY;
                    break;

                case 48:
                default:
                    type = Mission.Type.EVENT;
                    break;
            }

            player.closeInventory();
            player.sendMessage(
                    ChatColor.YELLOW
                            + "使用方法: /mission create <タイトル> <報酬> "
                            + type
                            + " <内容>"
            );
            player.sendMessage(
                    ChatColor.YELLOW
                            + "討伐: /mission create <タイトル> <報酬> "
                            + type
                            + " kill <モブ> <数> <内容>"
            );
            return;
        }

        // ミッション削除
        if (slot < 0 || slot >= 45) {
            return;
        }

        List<Mission> missions =
                missionManager.getAllMissions();

        if (slot >= missions.size()) {
            return;
        }

        Mission mission = missions.get(slot);

        if (missionManager.removeMission(mission.getId())) {
            player.sendMessage(
                    ChatColor.GREEN
                            + "ミッションを削除しました: "
                            + mission.getTitle()
            );
            new MissionAdminGUI(missionManager).open(player);
        } else {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを削除できませんでした。"
            );
        }
    }
}
