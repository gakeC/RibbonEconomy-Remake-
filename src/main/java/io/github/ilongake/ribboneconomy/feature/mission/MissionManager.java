package io.github.ilongake.ribboneconomy.feature.mission;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MissionManager {

    // ミッション定義
    private final List<Mission> missions =
            new ArrayList<>();

    // プレイヤー別進捗
    private final List<PlayerMissionProgress> progresses =
            new ArrayList<>();

    // 経済データ管理
    private final EconomyService economy;

    // プラグイン
    private final JavaPlugin plugin;

    // 定義保存ファイル
    private final File file;

    // 進捗保存ファイル
    private final File progressFile;

    // YAML設定
    private FileConfiguration config;
    private FileConfiguration progressConfig;

    // 次に使うミッションID
    private int nextId = 1;

    /**
     * MissionManager作成
     */
    public MissionManager(
            JavaPlugin plugin,
            EconomyService economy
    ) {
        this.plugin = plugin;
        this.economy = economy;

        // missions.yml
        file = new File(
                plugin.getDataFolder(),
                "missions.yml"
        );

        // mission_progress.yml
        progressFile = new File(
                plugin.getDataFolder(),
                "mission_progress.yml"
        );

        // フォルダがなければ作成
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        // ファイルがなければ作成
        createFile(file);
        createFile(progressFile);

        // YAML読み込み
        config =
                YamlConfiguration
                        .loadConfiguration(file);

        progressConfig =
                YamlConfiguration
                        .loadConfiguration(progressFile);

        // 読み込み
        loadMissions();
        loadProgress();
    }

    private void createFile(File target) {
        if (!target.exists()) {
            try {
                target.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * 新しいミッションを作成（目標なし）
     *
     * questと違い管理者が作成するため、報酬の引き出しはしない
     */
    public Mission createMission(
            String title,
            String description,
            double reward,
            Mission.Type type
    ) {
        return createMission(
                title,
                description,
                reward,
                type,
                Mission.ObjectiveType.NONE,
                null,
                0
        );
    }

    /**
     * 新しいミッションを作成（目標あり）
     */
    public Mission createMission(
            String title,
            String description,
            double reward,
            Mission.Type type,
            Mission.ObjectiveType objectiveType,
            EntityType target,
            int targetCount
    ) {
        // 報酬が0以下
        if (reward <= 0) {
            return null;
        }

        // 討伐目標の検証
        if (objectiveType == Mission.ObjectiveType.KILL
                && (target == null || targetCount <= 0)) {
            return null;
        }

        Mission mission =
                new Mission(
                        nextId,
                        title,
                        description,
                        reward,
                        type,
                        objectiveType,
                        target,
                        targetCount
                );

        nextId++;

        missions.add(mission);

        saveMissions();

        return mission;
    }

    /**
     * すべてのミッションを取得
     */
    public List<Mission> getAllMissions() {
        return missions;
    }

    /**
     * IDからミッションを探す
     */
    public Mission getMission(int missionId) {
        for (Mission mission : missions) {
            if (mission.getId() == missionId) {
                return mission;
            }
        }

        return null;
    }

    /**
     * ミッションを削除
     *
     * 関連するプレイヤー進捗も削除する
     */
    public boolean removeMission(int missionId) {
        Mission mission = getMission(missionId);

        if (mission == null) {
            return false;
        }

        boolean removed = missions.remove(mission);

        if (removed) {
            progresses.removeIf(progress ->
                    progress.getMissionId() == missionId
            );

            saveMissions();
            saveProgress();

            return true;
        }

        return false;
    }

    /**
     * プレイヤーの特定ミッションの進捗を取得
     */
    public PlayerMissionProgress getProgress(
            UUID playerUuid,
            int missionId
    ) {
        for (PlayerMissionProgress progress : progresses) {
            if (progress.getPlayerUuid().equals(playerUuid)
                    && progress.getMissionId() == missionId) {
                return progress;
            }
        }

        return null;
    }

    /**
     * プレイヤーの全進捗を取得
     */
    public List<PlayerMissionProgress> getPlayerProgress(UUID playerUuid) {
        List<PlayerMissionProgress> result =
                new ArrayList<>();

        for (PlayerMissionProgress progress : progresses) {
            if (progress.getPlayerUuid().equals(playerUuid)) {
                result.add(progress);
            }
        }

        return result;
    }

    /**
     * 受注できるかどうか
     *
     * 進捗なしなら可
     * ACCEPTED / COMPLETED 中は不可
     * CLAIMED後はMAIN / EVENTは不可、DAILY / WEEKLYは期間経過後のみ可
     */
    public boolean canAccept(
            UUID playerUuid,
            Mission mission
    ) {
        PlayerMissionProgress progress =
                getProgress(playerUuid, mission.getId());

        if (progress == null) {
            return true;
        }

        if (progress.getStatus()
                != PlayerMissionProgress.Status.CLAIMED) {
            return false;
        }

        return canReaccept(mission, progress);
    }

    private boolean canReaccept(
            Mission mission,
            PlayerMissionProgress progress
    ) {
        long lastClaimedAt = progress.getLastClaimedAt();

        if (lastClaimedAt <= 0L) {
            return true;
        }

        LocalDate claimedDate =
                Instant.ofEpochMilli(lastClaimedAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate();

        switch (mission.getType()) {
            case DAILY:
                // 前回受取日より今日が後なら可
                return claimedDate.isBefore(LocalDate.now());

            case WEEKLY:
                // 今週の月曜日より前に受け取っていたら可
                LocalDate monday =
                        LocalDate.now().with(DayOfWeek.MONDAY);
                return claimedDate.isBefore(monday);

            case MAIN:
            case EVENT:
            default:
                return false;
        }
    }

    /**
     * 受注可能なミッションだけ取得
     */
    public List<Mission> getAvailableMissions(UUID playerUuid) {
        List<Mission> result =
                new ArrayList<>();

        for (Mission mission : missions) {
            if (canAccept(playerUuid, mission)) {
                result.add(mission);
            }
        }

        return result;
    }

    /**
     * ミッションを受注する
     */
    public boolean acceptMission(
            UUID playerUuid,
            int missionId
    ) {
        Mission mission = getMission(missionId);

        if (mission == null) {
            return false;
        }

        if (!canAccept(playerUuid, mission)) {
            return false;
        }

        PlayerMissionProgress progress =
                getProgress(playerUuid, missionId);

        if (progress == null) {
            progresses.add(
                    new PlayerMissionProgress(playerUuid, missionId)
            );
        } else {
            // DAILY / WEEKLYの再受注。lastClaimedAtと回数は残す
            progress.setStatus(
                    PlayerMissionProgress.Status.ACCEPTED
            );
            // 目標カウントはリセット
            progress.setCount(0);
        }

        saveProgress();

        return true;
    }

    /**
     * 討伐の進捗を進める（自動判定）
     *
     * 受注中（ACCEPTED）で目標が一致するミッションの
     * カウントを+1し、目標に届いたらCOMPLETEDにする。
     *
     * @return 今回新たに完了したミッション
     */
    public List<Mission> addKillProgress(
            UUID playerUuid,
            EntityType entityType
    ) {
        List<Mission> completed =
                new ArrayList<>();

        boolean changed = false;

        for (PlayerMissionProgress progress : progresses) {

            if (!progress.getPlayerUuid().equals(playerUuid)) {
                continue;
            }

            if (progress.getStatus()
                    != PlayerMissionProgress.Status.ACCEPTED) {
                continue;
            }

            Mission mission =
                    getMission(progress.getMissionId());

            if (mission == null
                    || !mission.hasObjective()
                    || mission.getTarget() != entityType) {
                continue;
            }

            progress.setCount(
                    progress.getCount() + 1
            );
            changed = true;

            if (progress.getCount()
                    >= mission.getTargetCount()) {

                progress.setStatus(
                        PlayerMissionProgress.Status.COMPLETED
                );

                completed.add(mission);
            }
        }

        if (changed) {
            saveProgress();
        }

        return completed;
    }

    /**
     * ミッションを完了報告する
     *
     * 目標ありミッションは、カウントが目標に届くまで
     * 手動では完了できない（自動判定のみ）。
     */
    public boolean completeMission(
            UUID playerUuid,
            int missionId
    ) {
        PlayerMissionProgress progress =
                getProgress(playerUuid, missionId);

        if (progress == null) {
            return false;
        }

        if (progress.getStatus()
                != PlayerMissionProgress.Status.ACCEPTED) {
            return false;
        }

        Mission mission = getMission(missionId);

        if (mission != null
                && mission.hasObjective()
                && progress.getCount()
                < mission.getTargetCount()) {
            return false;
        }

        progress.setStatus(
                PlayerMissionProgress.Status.COMPLETED
        );

        saveProgress();

        return true;
    }

    /**
     * 報酬を受け取る
     *
     * questのapproveに相当。承認者はいないので本人が受け取る
     */
    public boolean claimMission(
            UUID playerUuid,
            int missionId
    ) {
        Mission mission = getMission(missionId);
        PlayerMissionProgress progress =
                getProgress(playerUuid, missionId);

        if (mission == null || progress == null) {
            return false;
        }

        if (progress.getStatus()
                != PlayerMissionProgress.Status.COMPLETED) {
            return false;
        }

        economy.deposit(playerUuid, mission.getReward());

        progress.setStatus(
                PlayerMissionProgress.Status.CLAIMED
        );
        progress.setLastClaimedAt(System.currentTimeMillis());
        progress.setCompletionCount(
                progress.getCompletionCount() + 1
        );

        saveProgress();

        return true;
    }

    /**
     * 定義と進捗を両方保存する
     *
     * BootstrapWithMyPlugin.stop()からはこれを呼ぶ
     */
    public void saveAll() {
        saveMissions();
        saveProgress();
    }

    /**
     * ミッション定義を保存
     */
    public void saveMissions() {
        config.set("missions", null);

        for (Mission mission : missions) {
            String path = "missions." + mission.getId();

            config.set(path + ".title", mission.getTitle());
            config.set(path + ".description", mission.getDescription());
            config.set(path + ".reward", mission.getReward());
            config.set(path + ".type", mission.getType().name());
            config.set(
                    path + ".objective",
                    mission.getObjectiveType().name()
            );
            config.set(
                    path + ".target",
                    mission.getTarget() == null
                            ? ""
                            : mission.getTarget().name()
            );
            config.set(
                    path + ".target-count",
                    mission.getTargetCount()
            );
        }

        try {
            config.save(file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * プレイヤー進捗を保存
     */
    public void saveProgress() {
        progressConfig.set("progress", null);

        for (PlayerMissionProgress progress : progresses) {
            String path = "progress."
                    + progress.getPlayerUuid()
                    + "." + progress.getMissionId();

            progressConfig.set(path + ".status", progress.getStatus().name());
            progressConfig.set(path + ".last-claimed-at", progress.getLastClaimedAt());
            progressConfig.set(path + ".completion-count", progress.getCompletionCount());
            progressConfig.set(path + ".count", progress.getCount());
        }

        try {
            progressConfig.save(progressFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * ミッション定義を読み込み
     */
    private void loadMissions() {
        ConfigurationSection section =
                config.getConfigurationSection("missions");

        if (section == null) {
            return;
        }

        for (String key : section.getKeys(false)) {
            int id;

            try {
                id = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                continue;
            }

            String path = "missions." + key;

            String title =
                    config.getString(path + ".title", "");
            String description =
                    config.getString(path + ".description", "");
            double reward =
                    config.getDouble(path + ".reward", 0.0);

            Mission.Type type;

            try {
                type = Mission.Type.valueOf(
                        config.getString(path + ".type", "MAIN")
                );
            } catch (IllegalArgumentException e) {
                type = Mission.Type.MAIN;
            }

            // 目標（旧データには無いのでNONE扱い）
            Mission.ObjectiveType objectiveType;

            try {
                objectiveType = Mission.ObjectiveType.valueOf(
                        config.getString(path + ".objective", "NONE")
                );
            } catch (IllegalArgumentException e) {
                objectiveType = Mission.ObjectiveType.NONE;
            }

            EntityType target = null;

            String targetName =
                    config.getString(path + ".target", "");

            if (targetName != null && !targetName.isEmpty()) {
                try {
                    target = EntityType.valueOf(targetName);
                } catch (IllegalArgumentException e) {
                    target = null;
                }
            }

            int targetCount =
                    config.getInt(path + ".target-count", 0);

            missions.add(
                    new Mission(
                            id,
                            title,
                            description,
                            reward,
                            type,
                            objectiveType,
                            target,
                            targetCount
                    )
            );

            if (id >= nextId) {
                nextId = id + 1;
            }
        }
    }

    /**
     * プレイヤー進捗を読み込み
     */
    private void loadProgress() {
        ConfigurationSection section =
                progressConfig.getConfigurationSection("progress");

        if (section == null) {
            return;
        }

        for (String playerKey : section.getKeys(false)) {
            UUID playerUuid;

            try {
                playerUuid = UUID.fromString(playerKey);
            } catch (IllegalArgumentException e) {
                continue;
            }

            ConfigurationSection playerSection =
                    section.getConfigurationSection(playerKey);

            if (playerSection == null) {
                continue;
            }

            for (String missionKey : playerSection.getKeys(false)) {
                int missionId;

                try {
                    missionId = Integer.parseInt(missionKey);
                } catch (NumberFormatException e) {
                    continue;
                }

                String path = "progress." + playerKey + "." + missionKey;

                PlayerMissionProgress.Status status;

                try {
                    status = PlayerMissionProgress.Status.valueOf(
                            progressConfig.getString(path + ".status", "ACCEPTED")
                    );
                } catch (IllegalArgumentException e) {
                    status = PlayerMissionProgress.Status.ACCEPTED;
                }

                long lastClaimedAt =
                        progressConfig.getLong(path + ".last-claimed-at", 0L);
                int completionCount =
                        progressConfig.getInt(path + ".completion-count", 0);
                int count =
                        progressConfig.getInt(path + ".count", 0);

                progresses.add(
                        new PlayerMissionProgress(
                                playerUuid,
                                missionId,
                                status,
                                lastClaimedAt,
                                completionCount,
                                count
                        )
                );
            }
        }
    }
}
