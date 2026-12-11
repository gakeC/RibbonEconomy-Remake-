package io.github.ilongake.ribboneconomy.feature.horserace;

/**
 * 券種（JRAの全8種）。
 *
 * <p>各券種は「必要な選択数」「順序付きかどうか」「枠番で選ぶかどうか」を持ち、
 * GUIの選択フローと購入時のバリデーションはこれに従う。</p>
 */
public enum BetType {

    /** 単勝：1着を当てる */
    WIN("単勝", 1, false, false),
    /** 複勝：3着以内を当てる */
    PLACE("複勝", 1, false, false),
    /** 枠連：1・2着の枠番の組合せを順不同で当てる（同枠も可） */
    WAKUREN("枠連", 2, false, true),
    /** 馬連：1・2着の組合せを順不同で当てる */
    QUINELLA("馬連", 2, false, false),
    /** ワイド：選んだ2頭が両方とも3着以内（順不同） */
    WIDE("ワイド", 2, false, false),
    /** 馬単：1着・2着を順序どおり当てる */
    EXACTA("馬単", 2, true, false),
    /** 三連複：1〜3着の3頭を順不同で当てる */
    TRIO("三連複", 3, false, false),
    /** 三連単：1・2・3着を順序どおり当てる */
    TRIFECTA("三連単", 3, true, false);

    private final String displayName;
    /** 選択が必要な数（馬の頭数、枠連は枠の数）。 */
    private final int pickCount;
    /** 順序付きか（馬単・三連単）。 */
    private final boolean ordered;
    /** 枠番で選ぶか（枠連）。 */
    private final boolean frameBased;

    BetType(String displayName, int pickCount, boolean ordered, boolean frameBased) {
        this.displayName = displayName;
        this.pickCount = pickCount;
        this.ordered = ordered;
        this.frameBased = frameBased;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** 選択が必要な数。 */
    public int getPickCount() {
        return pickCount;
    }

    /** 順序付きの券種か（選択順が着順に対応する）。 */
    public boolean isOrdered() {
        return ordered;
    }

    /** 枠番で選択する券種か（枠連）。 */
    public boolean isFrameBased() {
        return frameBased;
    }

    /** 選択値の単位ラベル（枠連は「枠」、それ以外は「番」）。 */
    public String getUnitLabel() {
        return frameBased ? "枠" : "番";
    }

    public static BetType fromName(String name) {
        if (name == null) {
            return WIN;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return WIN;
        }
    }
}
