package io.github.ilongake.ribboneconomy.feature.mission;

import java.util.UUID;

public class PlayerMissionProgress {

    public enum Status {
        ACCEPTED,
        COMPLETED,
        CLAIMED
    }

    private final UUID playerUuid;
    private final int missionId;
    private Status status;
    private long lastClaimedAt;
    private int completionCount;

    // 目標の進捗カウント（自動判定用）
    private int count;

    /**
     * 新規受注用
     */
    public PlayerMissionProgress(
            UUID playerUuid,
            int missionId
    ) {
        this.playerUuid = playerUuid;
        this.missionId = missionId;
        this.status = Status.ACCEPTED;
        this.lastClaimedAt = 0L;
        this.completionCount = 0;
        this.count = 0;
    }

    /**
     * 読み込み用
     */
    public PlayerMissionProgress(
            UUID playerUuid,
            int missionId,
            Status status,
            long lastClaimedAt,
            int completionCount,
            int count
    ) {
        this.playerUuid = playerUuid;
        this.missionId = missionId;
        this.status = status;
        this.lastClaimedAt = lastClaimedAt;
        this.completionCount = completionCount;
        this.count = count;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public int getMissionId() {
        return missionId;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public long getLastClaimedAt() {
        return lastClaimedAt;
    }

    public void setLastClaimedAt(long lastClaimedAt) {
        this.lastClaimedAt = lastClaimedAt;
    }

    public int getCompletionCount() {
        return completionCount;
    }

    public void setCompletionCount(int completionCount) {
        this.completionCount = completionCount;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }
}
