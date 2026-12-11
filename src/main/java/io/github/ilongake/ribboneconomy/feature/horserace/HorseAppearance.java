package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 競走馬の見た目（毛色 × 模様）。Bukkit非依存で保持し、
 * スポーン時に {@code org.bukkit.entity.Horse} の Color / Style へ
 * 列挙名そのままで変換する（名前は Bukkit 側の列挙と完全一致させてある）。
 *
 * <p>毛色7種 × 模様5種 ＝ 35通り。1レース最大16頭なので、
 * {@link #assignUnique(int, Random)} でレース内では必ず重複なしに割り当てられる。
 * 割り当て結果は {@link RaceHorse} がデータとして保持するため、
 * 同じ馬は常に同じ見た目になる（将来の馬主システムでもそのまま使える）。</p>
 */
public final class HorseAppearance {

    /** 毛色。名前は org.bukkit.entity.Horse.Color と完全一致。 */
    public enum CoatColor {
        WHITE("白毛"),
        CREAMY("クリーム"),
        CHESTNUT("栗毛"),
        BROWN("鹿毛"),
        BLACK("青毛"),
        GRAY("芦毛"),
        DARK_BROWN("青鹿毛");

        private final String displayName;

        CoatColor(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        /** 名前から復元する。不正な名前は WHITE。 */
        public static CoatColor fromName(String name) {
            if (name != null) {
                for (CoatColor c : values()) {
                    if (c.name().equals(name)) {
                        return c;
                    }
                }
            }
            return WHITE;
        }
    }

    /** 模様（斑）。名前は org.bukkit.entity.Horse.Style と完全一致。 */
    public enum CoatStyle {
        NONE("模様なし"),
        WHITE("白斑"),
        WHITEFIELD("白斑・大"),
        WHITE_DOTS("白玉斑"),
        BLACK_DOTS("黒玉斑");

        private final String displayName;

        CoatStyle(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        /** 名前から復元する。不正な名前は NONE。 */
        public static CoatStyle fromName(String name) {
            if (name != null) {
                for (CoatStyle s : values()) {
                    if (s.name().equals(name)) {
                        return s;
                    }
                }
            }
            return NONE;
        }
    }

    /** バリアント総数（7 × 5 = 35）。 */
    public static final int TOTAL_VARIANTS = CoatColor.values().length * CoatStyle.values().length;

    private final CoatColor coatColor;
    private final CoatStyle coatStyle;

    public HorseAppearance(CoatColor coatColor, CoatStyle coatStyle) {
        this.coatColor = coatColor != null ? coatColor : CoatColor.WHITE;
        this.coatStyle = coatStyle != null ? coatStyle : CoatStyle.NONE;
    }

    public CoatColor getCoatColor() {
        return coatColor;
    }

    public CoatStyle getCoatStyle() {
        return coatStyle;
    }

    /** 0〜34 の通し番号（永続化やフォールバック決定に使う）。 */
    public int variantIndex() {
        return coatColor.ordinal() * CoatStyle.values().length + coatStyle.ordinal();
    }

    /** 通し番号から復元する。範囲外は丸める。 */
    public static HorseAppearance fromVariantIndex(int index) {
        int idx = Math.floorMod(index, TOTAL_VARIANTS);
        int styleCount = CoatStyle.values().length;
        return new HorseAppearance(
                CoatColor.values()[idx / styleCount],
                CoatStyle.values()[idx % styleCount]);
    }

    /**
     * レース内で重複しない見た目を count 件割り当てる。
     * 全35通りをシャッフルして先頭から取るため、count ≤ 35 の範囲で必ず全て相異なる。
     */
    public static List<HorseAppearance> assignUnique(int count, Random random) {
        List<HorseAppearance> all = new ArrayList<>();
        for (int i = 0; i < TOTAL_VARIANTS; i++) {
            all.add(fromVariantIndex(i));
        }
        Collections.shuffle(all, random);
        int n = Math.max(0, Math.min(count, TOTAL_VARIANTS));
        return new ArrayList<>(all.subList(0, n));
    }

    /** ランダムな見た目を1件返す（重複を問わない場面用）。 */
    public static HorseAppearance randomOne(Random random) {
        return fromVariantIndex(random.nextInt(TOTAL_VARIANTS));
    }

    /**
     * 永続化データに見た目が無い旧データ向けの決定論的フォールバック。
     * 馬IDから安定して決まるため、再読み込みしても同じ馬は同じ見た目になる。
     */
    public static HorseAppearance defaultFor(String horseId) {
        int hash = horseId != null ? horseId.hashCode() : 0;
        return fromVariantIndex(hash);
    }

    /** 表示名（例: 「栗毛・白斑」）。 */
    public String getDisplayName() {
        if (coatStyle == CoatStyle.NONE) {
            return coatColor.getDisplayName();
        }
        return coatColor.getDisplayName() + "・" + coatStyle.getDisplayName();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof HorseAppearance other)) {
            return false;
        }
        return coatColor == other.coatColor && coatStyle == other.coatStyle;
    }

    @Override
    public int hashCode() {
        return variantIndex();
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
