package io.github.ilongake.ribboneconomy.feature.horserace;

/**
 * レースの格付け（クラス）。実競馬のクラス分けに倣った4段階。
 * 生成される馬の能力ベース値が変わる。
 */
public enum RaceGrade {

    /** 新馬戦：デビュー馬のみ。能力低め */
    SHINBA("新馬", 62),
    /** 未勝利戦 */
    MISHORI("未勝利", 66),
    /** 条件戦：通常のレース */
    JOKEN("条件", 74),
    /** 重賞：強い馬が集まる大きなレース */
    JUSHO("重賞", 82);

    private final String displayName;
    private final int baseRating;

    RaceGrade(String displayName, int baseRating) {
        this.displayName = displayName;
        this.baseRating = baseRating;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** このクラスの馬の能力ベース値（能力生成の平均）。 */
    public int getBaseRating() {
        return baseRating;
    }

    public static RaceGrade fromName(String name) {
        if (name == null) {
            return JOKEN;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return JOKEN;
        }
    }
}
