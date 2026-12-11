package io.github.ilongake.ribboneconomy.feature.mission;

import org.bukkit.entity.EntityType;

public class Mission {

    public enum Type {
        MAIN,
        DAILY,
        WEEKLY,
        EVENT
    }

    /**
     * 目標の種類
     * NONE：目標なし（従来どおり完了は自己申告）
     * KILL：指定エンティティを規定数倒すと自動完了
     */
    public enum ObjectiveType {
        NONE,
        KILL
    }

    private final int id;
    private final String title;
    private final String description;
    private final double reward;
    private final Type type;

    // 目標（自動判定用）
    private final ObjectiveType objectiveType;
    private final EntityType target;
    private final int targetCount;

    /**
     * 目標なし（従来形式）
     */
    public Mission(
            int id,
            String title,
            String description,
            double reward,
            Type type
    ) {
        this(
                id,
                title,
                description,
                reward,
                type,
                ObjectiveType.NONE,
                null,
                0
        );
    }

    /**
     * 目標あり
     */
    public Mission(
            int id,
            String title,
            String description,
            double reward,
            Type type,
            ObjectiveType objectiveType,
            EntityType target,
            int targetCount
    ) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.reward = reward;
        this.type = type;
        this.objectiveType =
                objectiveType == null
                        ? ObjectiveType.NONE
                        : objectiveType;
        this.target = target;
        this.targetCount = targetCount;
    }

    /**
     * 自動判定の目標があるかどうか
     */
    public boolean hasObjective() {
        return objectiveType == ObjectiveType.KILL
                && target != null
                && targetCount > 0;
    }

    public int getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public double getReward() {
        return reward;
    }

    public Type getType() {
        return type;
    }

    public ObjectiveType getObjectiveType() {
        return objectiveType;
    }

    public EntityType getTarget() {
        return target;
    }

    public int getTargetCount() {
        return targetCount;
    }
}
