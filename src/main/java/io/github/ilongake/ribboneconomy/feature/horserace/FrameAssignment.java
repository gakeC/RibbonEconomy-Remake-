package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.List;

/**
 * 枠番の割り当て（JRA方式、Bukkit非依存）。
 *
 * <ul>
 *   <li>8頭以下：枠番 = 馬番（各枠1頭）</li>
 *   <li>9頭以上：8枠に振り分け、大きい馬番側の枠から2頭ずつ入る。
 *       例（12頭立て）：枠1〜4は1頭、枠5〜8は2頭。
 *       馬番は枠の小さい順に振られる（枠5 = 馬番5・6、枠8 = 馬番11・12）</li>
 * </ul>
 *
 * <p>枠色はJRAの帽子の色：1白・2黒・3赤・4青・5黄・6緑・7橙・8桃。</p>
 */
public final class FrameAssignment {

    /** 枠色の表示名（index = 枠番 − 1）。 */
    private static final String[] COLOR_NAMES = {"白", "黒", "赤", "青", "黄", "緑", "橙", "桃"};

    /** 枠色のチャットカラーコード（index = 枠番 − 1）。 */
    private static final String[] COLOR_CODES = {"§f", "§8", "§c", "§9", "§e", "§a", "§6", "§d"};

    private FrameAssignment() {
    }

    /** 枠の総数（8頭以下は頭数と同じ、それ以上は8）。 */
    public static int frameCount(int fieldSize) {
        return Math.min(8, Math.max(1, fieldSize));
    }

    /**
     * 馬番（1始まり）→ 枠番（1始まり）。
     *
     * @param horseNumber 馬番
     * @param fieldSize   出走頭数
     */
    public static int frameOf(int horseNumber, int fieldSize) {
        if (fieldSize <= 8) {
            return horseNumber;
        }
        // 2頭入りの枠の数と、その開始枠
        int doubleFrames = fieldSize - 8;
        int startDouble = 8 - doubleFrames + 1;
        if (horseNumber < startDouble) {
            return horseNumber;
        }
        int offset = horseNumber - (startDouble - 1); // 2頭枠ゾーン内の通し番号（1始まり）
        return startDouble + (offset - 1) / 2;
    }

    /**
     * 枠番 → その枠に入る馬番のリスト（1〜2件、馬番順）。
     */
    public static List<Integer> horsesInFrame(int frame, int fieldSize) {
        List<Integer> result = new ArrayList<>();
        if (frame < 1 || frame > frameCount(fieldSize)) {
            return result;
        }
        if (fieldSize <= 8) {
            result.add(frame);
            return result;
        }
        int doubleFrames = fieldSize - 8;
        int startDouble = 8 - doubleFrames + 1;
        if (frame < startDouble) {
            result.add(frame);
        } else {
            int first = (startDouble - 1) + (frame - startDouble) * 2 + 1;
            result.add(first);
            if (first + 1 <= fieldSize) {
                result.add(first + 1);
            }
        }
        return result;
    }

    /** 枠色の表示名（例: 「赤」）。 */
    public static String colorName(int frame) {
        if (frame < 1 || frame > COLOR_NAMES.length) {
            return "";
        }
        return COLOR_NAMES[frame - 1];
    }

    /** 枠色のチャットカラーコード（例: 3枠なら §c）。 */
    public static String colorCode(int frame) {
        if (frame < 1 || frame > COLOR_CODES.length) {
            return "§f";
        }
        return COLOR_CODES[frame - 1];
    }

    /** 枠の表示ラベル（例: 「3枠（赤）」）。 */
    public static String frameLabel(int frame) {
        return frame + "枠（" + colorName(frame) + "）";
    }
}
