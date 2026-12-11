package io.github.ilongake.ribboneconomy.feature.horserace;

/**
 * 脚質（レース中の位置取りの傾向）。
 * 実競馬と同じ4分類。
 */
public enum RunningStyle {

    /** 逃げ：スタートから先頭を奪って押し切る */
    NIGE("逃げ"),
    /** 先行：好位（2〜4番手）につけて抜け出す */
    SENKO("先行"),
    /** 差し：中団に控えて直線で伸びる */
    SASHI("差し"),
    /** 追込：後方に控えて最後の直線で一気に伸びる */
    OIKOMI("追込");

    private final String displayName;

    RunningStyle(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static RunningStyle fromName(String name) {
        if (name == null) {
            return SENKO;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return SENKO;
        }
    }
}
