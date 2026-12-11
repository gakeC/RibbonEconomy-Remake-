package io.github.ilongake.ribboneconomy.feature.horserace;

/**
 * 馬ごとの固有色パレット（Bukkit非依存）。馬番順に割り当てる。
 *
 * <p>位置ゲージ（アクションバー）の点と、観戦GUIの点（羊毛）の両方が
 * このパレットを基準にするため、同じ馬はどちらの表示でも同じ色になる。
 * 羊毛側の対応は {@code KeibaGUI.HORSE_MATERIALS} が同じ並び順で保持する。
 * 馬番ゼッケン（TextDisplay）の背景色は、このパレットのRGB値テーブル
 * （{@link #rgb(int)}）を使うため、ゼッケンも同じ色になる：</p>
 *
 * <pre>
 * 馬番:  1     2     3       4       5     6     7     8     9       10        11    12    13      14    15    16
 * 色名:  白    黄    水色    ライム  桃    赤    橙    青    シアン  マゼンタ  緑    茶    薄灰    紫    灰    黒
 * 羊毛:  WHITE YELLOW LIGHT_BLUE LIME  PINK  RED   ORANGE BLUE  CYAN    MAGENTA   GREEN BROWN LIGHT_GRAY PURPLE GRAY  BLACK
 * </pre>
 *
 * <p>並びは視認性の高い色から先に割り当て、暗背景で見づらい色
 * （紫・灰・黒など）は頭数の多いレースで後ろの馬番に回るようにしている。
 * 16頭立て（最大）でも全頭が異なる色になる。</p>
 */
public final class HorsePalette {

    /** パレットの色数（＝最大出走頭数）。 */
    public static final int SIZE = 16;

    /** 馬番順のカラーコード（index = 馬番 − 1）。 */
    private static final String[] COLOR_CODES = {
            "§f", // 1 白
            "§e", // 2 黄
            "§b", // 3 水色
            "§a", // 4 ライム
            "§d", // 5 桃
            "§c", // 6 赤
            "§6", // 7 橙
            "§9", // 8 青
            "§3", // 9 シアン
            "§5", // 10 マゼンタ
            "§2", // 11 緑
            "§4", // 12 茶
            "§7", // 13 薄灰
            "§1", // 14 紫
            "§8", // 15 灰
            "§0"  // 16 黒
    };

    /** 馬番順の色名（index = 馬番 − 1）。 */
    private static final String[] COLOR_NAMES = {
            "白", "黄", "水色", "ライム", "桃", "赤", "橙", "青",
            "シアン", "マゼンタ", "緑", "茶", "薄灰", "紫", "灰", "黒"
    };

    /**
     * 馬番順のRGB値（0xRRGGBB、index = 馬番 − 1）。
     * カラーコード（§）が実際に表示される色に合わせた値で、
     * 馬番ゼッケン（TextDisplay）の背景色などベタ塗りに使う。
     */
    private static final int[] RGB_VALUES = {
            0xFFFFFF, // 1 白 §f
            0xFFFF55, // 2 黄 §e
            0x55FFFF, // 3 水色 §b
            0x55FF55, // 4 ライム §a
            0xFF55FF, // 5 桃 §d
            0xFF5555, // 6 赤 §c
            0xFFAA00, // 7 橙 §6
            0x5555FF, // 8 青 §9
            0x00AAAA, // 9 シアン §3
            0xAA00AA, // 10 マゼンタ §5
            0x00AA00, // 11 緑 §2
            0xAA0000, // 12 茶 §4
            0xAAAAAA, // 13 薄灰 §7
            0x0000AA, // 14 紫 §1
            0x555555, // 15 灰 §8
            0x000000  // 16 黒 §0
    };

    private HorsePalette() {
    }

    /** 馬番（1始まり）→ パレットの index（0始まり）。範囲外は循環させる。 */
    public static int indexOf(int horseNumber) {
        return Math.floorMod(horseNumber - 1, SIZE);
    }

    /** 馬番（1始まり）→ ゲージの点に使うカラーコード。 */
    public static String colorCode(int horseNumber) {
        return COLOR_CODES[indexOf(horseNumber)];
    }

    /** 馬番（1始まり）→ 色名（例: 「水色」）。 */
    public static String colorName(int horseNumber) {
        return COLOR_NAMES[indexOf(horseNumber)];
    }

    /** 馬番（1始まり）→ RGB値（0xRRGGBB）。ベタ塗りの背景色に使う。 */
    public static int rgb(int horseNumber) {
        return RGB_VALUES[indexOf(horseNumber)];
    }

    /**
     * 馬番（1始まり）→ その色が暗い背景かどうか（輝度ベースの判定）。
     * ゼッケンのように背景色の上に文字を載せる表示で、文字色（白／黒）を選ぶのに使う。
     */
    public static boolean isDark(int horseNumber) {
        int rgb = rgb(horseNumber);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        double luminance = 0.299 * r + 0.587 * g + 0.114 * b;
        return luminance < 140.0;
    }

    /** 馬番（1始まり）→ ベタ塗り背景の上に載せる文字のカラーコード（暗い背景は白、明るい背景は黒）。 */
    public static String textColorCode(int horseNumber) {
        return isDark(horseNumber) ? "§f" : "§0";
    }
}
