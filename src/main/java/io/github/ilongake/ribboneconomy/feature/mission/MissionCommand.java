package io.github.ilongake.ribboneconomy.feature.mission;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.util.List;

public class MissionCommand implements CommandExecutor {

    private final MissionManager missionManager;

    public MissionCommand(
            MissionManager missionManager
    ) {
        this.missionManager = missionManager;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        // プレイヤー専用
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    ChatColor.RED
                            + "このコマンドはプレイヤー専用です。"
            );
            return true;
        }

        // 引数なし
        if (args.length == 0) {
            sendHelp(player);
            return true;
        }

        String subCommand =
                args[0].toLowerCase();

        switch (subCommand) {
            case "create":
                createMission(player, args);
                break;

            case "list":
                listMissions(player);
                break;

            case "my":
                myMissions(player);
                break;

            case "accept":
                acceptMission(player, args);
                break;

            case "complete":
                completeMission(player, args);
                break;

            case "claim":
                claimMission(player, args);
                break;

            case "remove":
                removeMission(player, args);
                break;

            default:
                sendHelp(player);
                break;
        }

        return true;
    }

    /**
     * ヘルプ表示
     */
    private void sendHelp(
            Player player
    ) {
        player.sendMessage(
                ChatColor.GOLD
                        + "===== ミッションシステム ====="
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission list"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission my"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission accept <ID>"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission complete <ID>"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission claim <ID>"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission create <タイトル> <報酬> <種類> <内容> (管理者のみ)"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission create <タイトル> <報酬> <種類> kill <モブ> <数> <内容> (管理者のみ・自動判定)"
        );
        player.sendMessage(
                ChatColor.YELLOW
                        + "/mission remove <ID> (管理者のみ)"
        );
    }

    /**
     * ミッション作成
     *
     * questと違い管理者のみ作成できる
     *
     * 通常: create タイトル 報酬 種類 内容
     * 討伐: create タイトル 報酬 種類 kill モブ 数 内容
     */
    private void createMission(
            Player player,
            String[] args
    ) {
        if (!player.isOp()) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを作成できるのは管理者のみです。"
            );
            return;
        }

        if (args.length < 5) {
            player.sendMessage(
                    ChatColor.RED
                            + "使用方法: "
                            + "/mission create <タイトル> <報酬> <種類> <内容>"
            );
            player.sendMessage(
                    ChatColor.RED
                            + "討伐用: "
                            + "/mission create <タイトル> <報酬> <種類> kill <モブ> <数> <内容>"
            );
            player.sendMessage(
                    ChatColor.RED
                            + "種類: MAIN / DAILY / WEEKLY / EVENT"
            );
            return;
        }

        String title = args[1];

        double reward;

        try {
            reward = Double.parseDouble(
                    args[2]
            );
        } catch (NumberFormatException e) {
            player.sendMessage(
                    ChatColor.RED
                            + "報酬金額は数字で入力してください。"
            );
            return;
        }

        Mission.Type type;

        try {
            type = Mission.Type.valueOf(
                    args[3].toUpperCase()
            );
        } catch (IllegalArgumentException e) {
            player.sendMessage(
                    ChatColor.RED
                            + "種類は MAIN / DAILY / WEEKLY / EVENT で入力してください。"
            );
            return;
        }

        // 討伐形式かどうか
        boolean killForm =
                args.length >= 7
                        && args[4].equalsIgnoreCase("kill");

        Mission mission;

        if (killForm) {

            EntityType target;

            try {
                target = EntityType.valueOf(
                        args[5].toUpperCase()
                );
            } catch (IllegalArgumentException e) {
                player.sendMessage(
                        ChatColor.RED
                                + "モブ名が不正です（例: ZOMBIE / SKELETON / CREEPER）。"
                );
                return;
            }

            int count;

            try {
                count = Integer.parseInt(args[6]);
            } catch (NumberFormatException e) {
                player.sendMessage(
                        ChatColor.RED
                                + "数は数字で入力してください。"
                );
                return;
            }

            if (count <= 0) {
                player.sendMessage(
                        ChatColor.RED
                                + "数は1以上で入力してください。"
                );
                return;
            }

            // 内容（省略時は自動生成）
            String description;

            if (args.length >= 8) {
                description = joinArgs(args, 7);
            } else {
                description =
                        target.name()
                                + " を "
                                + count
                                + " 体倒す";
            }

            mission =
                    missionManager.createMission(
                            title,
                            description,
                            reward,
                            type,
                            Mission.ObjectiveType.KILL,
                            target,
                            count
                    );

        } else {

            // ミッション内容を結合
            String description = joinArgs(args, 4);

            mission =
                    missionManager.createMission(
                            title,
                            description,
                            reward,
                            type
                    );
        }

        // 作成失敗
        if (mission == null) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを作成できませんでした。"
                            + "金額が不正です。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GREEN
                        + "ミッションを作成しました！"
        );
        showMission(player, mission);
    }

    /**
     * argsのstart以降を空白で結合
     */
    private String joinArgs(
            String[] args,
            int start
    ) {
        StringBuilder builder =
                new StringBuilder();

        for (int i = start; i < args.length; i++) {
            if (i > start) {
                builder.append(" ");
            }
            builder.append(args[i]);
        }

        return builder.toString();
    }

    /**
     * 受注可能なミッション一覧
     */
    private void listMissions(
            Player player
    ) {
        List<Mission> missions =
                missionManager.getAvailableMissions(
                        player.getUniqueId()
                );

        if (missions.isEmpty()) {
            player.sendMessage(
                    ChatColor.YELLOW
                            + "現在受注可能なミッションはありません。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GOLD
                        + "===== 受注可能なミッション ====="
        );

        for (Mission mission : missions) {
            showMission(
                    player,
                    mission
            );
        }
    }

    /**
     * 自分のミッション進捗
     */
    private void myMissions(
            Player player
    ) {
        List<PlayerMissionProgress> progresses =
                missionManager.getPlayerProgress(
                        player.getUniqueId()
                );

        if (progresses.isEmpty()) {
            player.sendMessage(
                    ChatColor.YELLOW
                            + "現在受注しているミッションはありません。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GOLD
                        + "===== 自分のミッション ====="
        );

        for (PlayerMissionProgress progress : progresses) {
            Mission mission =
                    missionManager.getMission(
                            progress.getMissionId()
                    );

            if (mission == null) {
                continue;
            }

            showMission(
                    player,
                    mission
            );
            player.sendMessage(
                    ChatColor.GRAY
                            + "状態: "
                            + progress.getStatus()
            );

            if (mission.hasObjective()
                    && progress.getStatus()
                    == PlayerMissionProgress.Status.ACCEPTED) {

                player.sendMessage(
                        ChatColor.GRAY
                                + "進捗: "
                                + progress.getCount()
                                + " / "
                                + mission.getTargetCount()
                );
            }

            player.sendMessage(
                    ChatColor.GRAY
                            + "完了回数: "
                            + progress.getCompletionCount()
            );
        }
    }

    /**
     * ミッション受注
     */
    private void acceptMission(
            Player player,
            String[] args
    ) {
        Integer missionId = parseMissionId(player, args);

        if (missionId == null) {
            return;
        }

        boolean success =
                missionManager.acceptMission(
                        player.getUniqueId(),
                        missionId
                );

        if (!success) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを受注できませんでした。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GREEN
                        + "ミッションを受注しました！"
        );
    }

    /**
     * ミッション完了報告
     *
     * 討伐ミッションは自動判定なので、
     * 目標未達なら進捗を案内する。
     */
    private void completeMission(
            Player player,
            String[] args
    ) {
        Integer missionId = parseMissionId(player, args);

        if (missionId == null) {
            return;
        }

        Mission mission =
                missionManager.getMission(missionId);

        PlayerMissionProgress progress =
                missionManager.getProgress(
                        player.getUniqueId(),
                        missionId
                );

        // 討伐ミッションは自動判定
        if (mission != null
                && mission.hasObjective()
                && progress != null
                && progress.getStatus()
                == PlayerMissionProgress.Status.ACCEPTED) {

            player.sendMessage(
                    ChatColor.YELLOW
                            + "このミッションは自動判定です。進捗: "
                            + progress.getCount()
                            + " / "
                            + mission.getTargetCount()
            );
            return;
        }

        boolean success =
                missionManager.completeMission(
                        player.getUniqueId(),
                        missionId
                );

        if (!success) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを完了報告できませんでした。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GREEN
                        + "ミッションを完了報告しました！"
                        + "/mission claim <ID> で報酬を受け取ってください。"
        );
    }

    /**
     * 報酬受け取り
     */
    private void claimMission(
            Player player,
            String[] args
    ) {
        Integer missionId = parseMissionId(player, args);

        if (missionId == null) {
            return;
        }

        Mission mission =
                missionManager.getMission(missionId);

        boolean success =
                missionManager.claimMission(
                        player.getUniqueId(),
                        missionId
                );

        if (!success) {
            player.sendMessage(
                    ChatColor.RED
                            + "報酬を受け取れませんでした。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GREEN
                        + "報酬を受け取りました！"
        );

        if (mission != null) {
            player.sendMessage(
                    ChatColor.GRAY
                            + "報酬: "
                            + mission.getReward()
                            + "円"
            );
        }
    }

    /**
     * ミッション削除
     */
    private void removeMission(
            Player player,
            String[] args
    ) {
        if (!player.isOp()) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを削除できるのは管理者のみです。"
            );
            return;
        }

        Integer missionId = parseMissionId(player, args);

        if (missionId == null) {
            return;
        }

        boolean success =
                missionManager.removeMission(missionId);

        if (!success) {
            player.sendMessage(
                    ChatColor.RED
                            + "ミッションを削除できませんでした。"
            );
            return;
        }

        player.sendMessage(
                ChatColor.GREEN
                        + "ミッションを削除しました。"
        );
    }

    /**
     * IDを検証して取得
     */
    private Integer parseMissionId(
            Player player,
            String[] args
    ) {
        if (args.length < 2) {
            player.sendMessage(
                    ChatColor.RED
                            + "使用方法: "
                            + "/mission "
                            + args[0].toLowerCase()
                            + " <ID>"
            );
            return null;
        }

        try {
            return Integer.parseInt(
                    args[1]
            );
        } catch (NumberFormatException e) {
            player.sendMessage(
                    ChatColor.RED
                            + "IDは数字で入力してください。"
            );
            return null;
        }
    }

    /**
     * ミッション情報表示
     */
    private void showMission(
            Player player,
            Mission mission
    ) {
        player.sendMessage(
                ChatColor.YELLOW
                        + "ID: "
                        + mission.getId()
        );
        player.sendMessage(
                ChatColor.WHITE
                        + "タイトル: "
                        + mission.getTitle()
        );
        player.sendMessage(
                ChatColor.GRAY
                        + "種類: "
                        + mission.getType()
        );
        player.sendMessage(
                ChatColor.GRAY
                        + "報酬: "
                        + mission.getReward()
                        + "円"
        );

        if (mission.hasObjective()) {
            player.sendMessage(
                    ChatColor.GRAY
                            + "目標: "
                            + mission.getTarget().name()
                            + " を "
                            + mission.getTargetCount()
                            + " 体倒す（自動判定）"
            );
        }

        player.sendMessage(
                ChatColor.GRAY
                        + "内容: "
                        + mission.getDescription()
        );
    }
}
